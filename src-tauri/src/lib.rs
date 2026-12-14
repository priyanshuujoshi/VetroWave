use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex as StdMutex};
use std::time::Duration;

use serde::Serialize;
use tauri::{AppHandle, Emitter, Manager, State};
use ytm_core::audio::{AudioEngine, PlaybackSnapshot};
use ytm_core::error::YtmError;
use ytm_core::innertube::YtmClient;
use ytm_core::models::{
    ArtistPage, BrandChannel, BrowsePage, CollectionPage, CommentsPage, HistorySection, HomePage,
    LibraryPage, LibrarySection, LibrarySort, Lyrics, MoodChip, PlaylistCard, Rating, RelatedPage,
    SearchFilter, SearchResults, SearchSuggestions, Track, WatchNext,
};
use ytm_core::session::{YouTubeSession, ROTATION_INTERVAL};
use ytm_core::vault::{
    app_data_dir, clear_persisted_session_at, decrypt_cookie_string, encrypt_cookie_string,
    load_persisted_session_from, save_persisted_session_to, session_file_path, PersistedSession,
};

#[derive(Serialize)]
struct AppInfo {
    name: &'static str,
    version: &'static str,
    backend: &'static str,
}

#[derive(Debug, Clone, Default, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct AuthState {
    pub signed_in: bool,
    pub account_id: Option<String>,
    pub name: Option<String>,
    pub handle: Option<String>,
    pub photo: Option<String>,
    pub auth_user: u32,
    pub page_id: Option<String>,
    pub is_premium: Option<bool>,
    pub channels: Vec<BrandChannel>,
}

struct AppState {
    rt: Arc<tokio::runtime::Runtime>,
    ytm: Arc<YtmClient>,
    audio: Arc<AudioEngine>,
    auth: Arc<StdMutex<AuthState>>,
    persisted: Arc<StdMutex<Option<PersistedSession>>>,
}

fn save_session_cookies(
    persisted_lock: &Arc<StdMutex<Option<PersistedSession>>>,
    cookies: &str,
) {
    let Ok(encrypted) = encrypt_cookie_string(cookies) else {
        return;
    };
    let snapshot = {
        let mut guard = match persisted_lock.lock() {
            Ok(g) => g,
            Err(_) => return,
        };
        if let Some(ref mut p) = *guard {
            p.encrypted_cookies_b64 = encrypted;
            Some(p.clone())
        } else {
            None
        }
    };
    if let Some(record) = snapshot {
        let _ = save_persisted_session_to(&session_file_path(), &record);
    }
}

fn make_session(
    ytm: &YtmClient,
    persisted_lock: &Arc<StdMutex<Option<PersistedSession>>>,
    cookies: &str,
    auth_user: u32,
    page_id: Option<String>,
) -> Arc<YouTubeSession> {
    let persisted_cb = Arc::clone(persisted_lock);
    let cb = Arc::new(move |updated_cookies: &str| {
        save_session_cookies(&persisted_cb, updated_cookies);
    });
    Arc::new(YouTubeSession::new(
        cookies,
        auth_user,
        page_id,
        ytm.http().clone(),
        cb,
    ))
}

async fn apply_signed_out(
    ytm: &YtmClient,
    auth_lock: &Arc<StdMutex<AuthState>>,
    persisted_lock: &Arc<StdMutex<Option<PersistedSession>>>,
    app: Option<&AppHandle>,
) -> AuthState {
    ytm.set_auth(None).await;
    if let Ok(mut guard) = persisted_lock.lock() {
        *guard = None;
    }
    clear_persisted_session_at(&session_file_path());
    let next = AuthState::default();
    if let Ok(mut guard) = auth_lock.lock() {
        *guard = next.clone();
    }
    if let Some(handle) = app {
        let _ = handle.emit("auth-changed", &next);
    }
    next
}

async fn refresh_account_metadata(
    ytm: &YtmClient,
    auth_lock: &Arc<StdMutex<AuthState>>,
    persisted_lock: &Arc<StdMutex<Option<PersistedSession>>>,
    app: Option<&AppHandle>,
) -> Result<AuthState, YtmError> {
    let info = match ytm.account().await {
        Ok(i) => i,
        Err(YtmError::SignedOut) => {
            apply_signed_out(ytm, auth_lock, persisted_lock, app).await;
            return Err(YtmError::SignedOut);
        }
        Err(e) => return Err(e),
    };
    let list = ytm.account_list().await.ok();
    let (auth_user, page_id) = match ytm.current_auth().await {
        Some(sess) => (sess.auth_user(), sess.page_id().map(str::to_string)),
        None => (0, None),
    };

    let next = AuthState {
        signed_in: true,
        account_id: list.as_ref().and_then(|l| l.account_id.clone()),
        name: Some(info.name.clone()),
        handle: info.handle.clone(),
        photo: info.photo.clone(),
        auth_user,
        page_id: page_id.clone(),
        is_premium: info.is_premium,
        channels: list.map(|l| l.channels).unwrap_or_default(),
    };

    if let Ok(mut guard) = auth_lock.lock() {
        *guard = next.clone();
    }
    let updated_persisted = {
        let mut guard = persisted_lock.lock().ok();
        if let Some(ref mut opt) = guard.as_deref_mut() {
            if let Some(ref mut p) = *opt {
                p.account_id = next.account_id.clone();
                p.name = next.name.clone();
                p.handle = next.handle.clone();
                p.photo = next.photo.clone();
                p.auth_user = next.auth_user;
                p.page_id = page_id;
                p.is_premium = next.is_premium;
                Some(p.clone())
            } else {
                None
            }
        } else {
            None
        }
    };
    if let Some(record) = updated_persisted {
        let _ = save_persisted_session_to(&session_file_path(), &record);
    }
    if let Some(handle) = app {
        let _ = handle.emit("auth-changed", &next);
    }
    Ok(next)
}

async fn establish_session(
    ytm: &YtmClient,
    auth_lock: &Arc<StdMutex<AuthState>>,
    persisted_lock: &Arc<StdMutex<Option<PersistedSession>>>,
    app: &AppHandle,
    cookies: String,
    auth_user: u32,
    page_id: Option<String>,
) -> Result<AuthState, YtmError> {
    let encrypted = encrypt_cookie_string(&cookies)?;
    let initial_record = PersistedSession {
        account_id: None,
        name: None,
        handle: None,
        photo: None,
        auth_user,
        page_id: page_id.clone(),
        is_premium: None,
        encrypted_cookies_b64: encrypted,
    };
    if let Ok(mut guard) = persisted_lock.lock() {
        *guard = Some(initial_record.clone());
    }
    save_persisted_session_to(&session_file_path(), &initial_record)?;

    let session = make_session(ytm, persisted_lock, &cookies, auth_user, page_id.clone());
    ytm.set_auth(Some(session)).await;

    let placeholder = AuthState {
        signed_in: true,
        auth_user,
        page_id,
        ..AuthState::default()
    };
    if let Ok(mut guard) = auth_lock.lock() {
        *guard = placeholder.clone();
    }
    let _ = app.emit("auth-changed", &placeholder);

    match refresh_account_metadata(ytm, auth_lock, persisted_lock, Some(app)).await {
        Ok(state) => Ok(state),
        Err(YtmError::SignedOut) => Err(YtmError::SignedOut),
        Err(_) => Ok(placeholder),
    }
}

#[tauri::command]
fn app_info() -> AppInfo {
    let core = ytm_core::core_info();
    AppInfo {
        name: "ytms",
        version: core.version,
        backend: core.crate_name,
    }
}

#[tauri::command]
fn auth_state(state: State<'_, AppState>) -> AuthState {
    state
        .auth
        .lock()
        .map(|g| g.clone())
        .unwrap_or_default()
}

#[tauri::command]
async fn open_sign_in_window(app: AppHandle, state: State<'_, AppState>) -> Result<(), String> {
    if let Some(existing) = app.get_webview_window("sign-in") {
        let _ = existing.show();
        let _ = existing.set_focus();
        return Ok(());
    }

    let sign_in_url = tauri::Url::parse(
        "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fmusic.youtube.com%2F",
    )
    .map_err(|e| e.to_string())?;

    let handled = Arc::new(AtomicBool::new(false));
    let app_for_load = app.clone();
    let rt_for_load = Arc::clone(&state.rt);
    let ytm_for_load = Arc::clone(&state.ytm);
    let auth_for_load = Arc::clone(&state.auth);
    let persisted_for_load = Arc::clone(&state.persisted);

    tauri::WebviewWindowBuilder::new(&app, "sign-in", tauri::WebviewUrl::External(sign_in_url))
        .title("Sign in to YouTube Music")
        .inner_size(520.0, 700.0)
        .center()
        .data_directory(app_data_dir().join("signin-webview"))
        .incognito(true)
        .on_page_load(move |window, payload| {
            if !matches!(payload.event(), tauri::webview::PageLoadEvent::Finished) {
                return;
            }
            if payload.url().host_str() != Some("music.youtube.com") {
                return;
            }
            if handled.load(Ordering::SeqCst) {
                return;
            }
            let Ok(ytm_url) = tauri::Url::parse("https://music.youtube.com/") else {
                return;
            };
            let win = window.clone();
            let app_handle = app_for_load.clone();
            let rt = Arc::clone(&rt_for_load);
            let ytm = Arc::clone(&ytm_for_load);
            let auth_lock = Arc::clone(&auth_for_load);
            let persisted_lock = Arc::clone(&persisted_for_load);
            let handled_flag = Arc::clone(&handled);

            std::thread::spawn(move || {
                let mut pairs: Vec<(String, String)> = win
                    .cookies_for_url(ytm_url)
                    .unwrap_or_default()
                    .into_iter()
                    .map(|c| (c.name().to_string(), c.value().to_string()))
                    .collect();

                let has_sapisid = |list: &[(String, String)]| {
                    list.iter().any(|(name, val)| {
                        matches!(
                            name.as_str(),
                            "SAPISID" | "__Secure-1PAPISID" | "__Secure-3PAPISID"
                        ) && !val.is_empty()
                    })
                };

                if !has_sapisid(&pairs) {
                    if let Ok(all) = win.cookies() {
                        pairs = all
                            .into_iter()
                            .filter(|c| {
                                c.domain()
                                    .map(|d| d == ".youtube.com" || d.ends_with("youtube.com"))
                                    .unwrap_or(false)
                            })
                            .map(|c| (c.name().to_string(), c.value().to_string()))
                            .collect();
                    }
                }

                if !has_sapisid(&pairs) || handled_flag.swap(true, Ordering::SeqCst) {
                    return;
                }

                let cookie_header = pairs
                    .into_iter()
                    .map(|(k, v)| format!("{k}={v}"))
                    .collect::<Vec<_>>()
                    .join("; ");
                let _ = win.close();
                rt.spawn(async move {
                    let _ = establish_session(
                        &ytm,
                        &auth_lock,
                        &persisted_lock,
                        &app_handle,
                        cookie_header,
                        0,
                        None,
                    )
                    .await;
                });
            });
        })
        .build()
        .map_err(|e| e.to_string())?;

    Ok(())
}

#[tauri::command]
async fn sign_out(app: AppHandle, state: State<'_, AppState>) -> Result<AuthState, String> {
    if let Some(win) = app.get_webview_window("sign-in") {
        let _ = win.close();
    }
    let _ = std::fs::remove_dir_all(app_data_dir().join("signin-webview"));
    let ytm = Arc::clone(&state.ytm);
    let auth_lock = Arc::clone(&state.auth);
    let persisted_lock = Arc::clone(&state.persisted);
    let next = state
        .rt
        .spawn(async move { apply_signed_out(&ytm, &auth_lock, &persisted_lock, Some(&app)).await })
        .await
        .map_err(|e| e.to_string())?;
    Ok(next)
}

#[tauri::command]
async fn switch_brand_channel(
    app: AppHandle,
    state: State<'_, AppState>,
    page_id: Option<String>,
) -> Result<AuthState, String> {
    let ytm = Arc::clone(&state.ytm);
    let auth_lock = Arc::clone(&state.auth);
    let persisted_lock = Arc::clone(&state.persisted);
    state
        .rt
        .spawn(async move {
            let Some(current) = ytm.current_auth().await else {
                return Err("Not signed in".to_string());
            };
            let cookies = current.cookie_header().await;
            establish_session(
                &ytm,
                &auth_lock,
                &persisted_lock,
                &app,
                cookies,
                0,
                page_id,
            )
            .await
            .map_err(|e| e.to_string())
        })
        .await
        .map_err(|e| e.to_string())?
}

#[tauri::command]
async fn refresh_auth(app: AppHandle, state: State<'_, AppState>) -> Result<AuthState, String> {
    let ytm = Arc::clone(&state.ytm);
    let auth_lock = Arc::clone(&state.auth);
    let persisted_lock = Arc::clone(&state.persisted);
    state
        .rt
        .spawn(async move {
            refresh_account_metadata(&ytm, &auth_lock, &persisted_lock, Some(&app)).await
        })
        .await
        .map_err(|e| e.to_string())?
        .map_err(|e| e.to_string())
}

#[tauri::command]
async fn home(state: State<'_, AppState>, chip_params: Option<String>) -> Result<HomePage, String> {
    let ytm = Arc::clone(&state.ytm);
    let chip = chip_params.map(|params| MoodChip {
        title: String::new(),
        params,
    });
    state
        .rt
        .spawn(async move { ytm.home(chip.as_ref()).await })
        .await
        .map_err(|e| e.to_string())?
        .map_err(|e| e.to_string())
}

#[tauri::command]
async fn home_continuation(state: State<'_, AppState>, token: String) -> Result<HomePage, String> {
    let ytm = Arc::clone(&state.ytm);
    state
        .rt
        .spawn(async move { ytm.home_continuation(&token).await })
        .await
        .map_err(|e| e.to_string())?
        .map_err(|e| e.to_string())
}

#[tauri::command]
async fn browse(
    state: State<'_, AppState>,
    browse_id: String,
    params: Option<String>,
) -> Result<BrowsePage, String> {
    let ytm = Arc::clone(&state.ytm);
    state
        .rt
        .spawn(async move { ytm.browse(&browse_id, params.as_deref()).await })
        .await
        .map_err(|e| e.to_string())?
        .map_err(|e| e.to_string())
}

#[tauri::command]
async fn collection(
    state: State<'_, AppState>,
    browse_id: String,
) -> Result<CollectionPage, String> {
    let ytm = Arc::clone(&state.ytm);
    state
        .rt
        .spawn(async move { ytm.collection(&browse_id).await })
        .await
        .map_err(|e| e.to_string())?
        .map_err(|e| e.to_string())
}

#[tauri::command]
async fn collection_continuation(
    state: State<'_, AppState>,
    token: String,
) -> Result<(Vec<Track>, Option<String>), String> {
    let ytm = Arc::clone(&state.ytm);
    state
        .rt
        .spawn(async move { ytm.collection_continuation(&token).await })
        .await
        .map_err(|e| e.to_string())?
        .map_err(|e| e.to_string())
}

#[tauri::command]
async fn artist(state: State<'_, AppState>, browse_id: String) -> Result<ArtistPage, String> {
    let ytm = Arc::clone(&state.ytm);
    state
        .rt
        .spawn(async move { ytm.artist(&browse_id).await })
        .await
        .map_err(|e| e.to_string())?
        .map_err(|e| e.to_string())
}

#[tauri::command]
async fn liked_songs(app: AppHandle, state: State<'_, AppState>) -> Result<Vec<Track>, String> {
    let ytm = Arc::clone(&state.ytm);
    let auth_lock = Arc::clone(&state.auth);
    let persisted_lock = Arc::clone(&state.persisted);
    let res = state
        .rt
        .spawn(async move {
            let r = ytm.liked_songs().await;
            if matches!(r, Err(YtmError::SignedOut)) {
                apply_signed_out(&ytm, &auth_lock, &persisted_lock, Some(&app)).await;
            }
            r
        })
        .await
        .map_err(|e| e.to_string())?;
    res.map_err(|e| e.to_string())
}

#[tauri::command]
async fn library(
    app: AppHandle,
    state: State<'_, AppState>,
    section: LibrarySection,
    sort: Option<LibrarySort>,
) -> Result<LibraryPage, String> {
    let ytm = Arc::clone(&state.ytm);
    let auth_lock = Arc::clone(&state.auth);
    let persisted_lock = Arc::clone(&state.persisted);
    let res = state
        .rt
        .spawn(async move {
            let r = ytm.library(section, sort.as_ref()).await;
            if matches!(r, Err(YtmError::SignedOut)) {
                apply_signed_out(&ytm, &auth_lock, &persisted_lock, Some(&app)).await;
            }
            r
        })
        .await
        .map_err(|e| e.to_string())?;
    res.map_err(|e| e.to_string())
}

#[tauri::command]
async fn library_continuation(
    app: AppHandle,
    state: State<'_, AppState>,
    token: String,
) -> Result<LibraryPage, String> {
    let ytm = Arc::clone(&state.ytm);
    let auth_lock = Arc::clone(&state.auth);
    let persisted_lock = Arc::clone(&state.persisted);
    let res = state
        .rt
        .spawn(async move {
            let r = ytm.library_continuation(&token).await;
            if matches!(r, Err(YtmError::SignedOut)) {
                apply_signed_out(&ytm, &auth_lock, &persisted_lock, Some(&app)).await;
            }
            r
        })
        .await
        .map_err(|e| e.to_string())?;
    res.map_err(|e| e.to_string())
}

#[tauri::command]
async fn user_playlists(
    app: AppHandle,
    state: State<'_, AppState>,
) -> Result<Vec<PlaylistCard>, String> {
    let ytm = Arc::clone(&state.ytm);
    let auth_lock = Arc::clone(&state.auth);
    let persisted_lock = Arc::clone(&state.persisted);
    let res = state
        .rt
        .spawn(async move {
            let r = ytm.playlists().await;
            if matches!(r, Err(YtmError::SignedOut)) {
                apply_signed_out(&ytm, &auth_lock, &persisted_lock, Some(&app)).await;
            }
            r
        })
        .await
        .map_err(|e| e.to_string())?;
    res.map_err(|e| e.to_string())
}

#[tauri::command]
async fn history(
    app: AppHandle,
    state: State<'_, AppState>,
) -> Result<Vec<HistorySection>, String> {
    let ytm = Arc::clone(&state.ytm);
    let auth_lock = Arc::clone(&state.auth);
    let persisted_lock = Arc::clone(&state.persisted);
    let res = state
        .rt
        .spawn(async move {
            let r = ytm.history().await;
            if matches!(r, Err(YtmError::SignedOut)) {
                apply_signed_out(&ytm, &auth_lock, &persisted_lock, Some(&app)).await;
            }
            r
        })
        .await
        .map_err(|e| e.to_string())?;
    res.map_err(|e| e.to_string())
}

#[tauri::command]
async fn remove_from_history(
    state: State<'_, AppState>,
    feedback_token: String,
) -> Result<(), String> {
    let ytm = Arc::clone(&state.ytm);
    state
        .rt
        .spawn(async move { ytm.remove_from_history(&feedback_token).await })
        .await
        .map_err(|e| e.to_string())?
        .map_err(|e| e.to_string())
}

#[tauri::command]
async fn rate_song(
    state: State<'_, AppState>,
    video_id: String,
    rating: Rating,
) -> Result<(), String> {
    let ytm = Arc::clone(&state.ytm);
    state
        .rt
        .spawn(async move { ytm.rate(&video_id, rating).await })
        .await
        .map_err(|e| e.to_string())?
        .map_err(|e| e.to_string())
}

#[tauri::command]
async fn subscribe_channel(
    state: State<'_, AppState>,
    channel_id: String,
    subscribed: bool,
) -> Result<(), String> {
    let ytm = Arc::clone(&state.ytm);
    state
        .rt
        .spawn(async move { ytm.subscribe(&channel_id, subscribed).await })
        .await
        .map_err(|e| e.to_string())?
        .map_err(|e| e.to_string())
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct ResolvedLink {
    track: Option<Track>,
    list_id: Option<String>,
    start_secs: Option<f64>,
}

#[tauri::command]
async fn watch_next(state: State<'_, AppState>, video_id: String) -> Result<WatchNext, String> {
    let ytm = Arc::clone(&state.ytm);
    state
        .rt
        .spawn(async move { ytm.watch_next(&video_id).await })
        .await
        .map_err(|e| e.to_string())?
        .map_err(|e| e.to_string())
}

#[tauri::command]
async fn ytm_lyrics(
    state: State<'_, AppState>,
    browse_id: Option<String>,
    title: String,
    artist: String,
    album: Option<String>,
    duration: Option<f64>,
) -> Result<Option<Lyrics>, String> {
    let ytm = Arc::clone(&state.ytm);
    state
        .rt
        .spawn(async move {
            ytm.best_lyrics(
                browse_id.as_deref(),
                &title,
                &artist,
                album.as_deref(),
                duration,
            )
            .await
        })
        .await
        .map_err(|e| e.to_string())?
        .map_err(|e| e.to_string())
}

#[tauri::command]
async fn related_page(
    state: State<'_, AppState>,
    browse_id: String,
) -> Result<RelatedPage, String> {
    let ytm = Arc::clone(&state.ytm);
    state
        .rt
        .spawn(async move { ytm.related(&browse_id).await })
        .await
        .map_err(|e| e.to_string())?
        .map_err(|e| e.to_string())
}

#[tauri::command]
async fn comments_page(
    state: State<'_, AppState>,
    token: String,
) -> Result<CommentsPage, String> {
    let ytm = Arc::clone(&state.ytm);
    state
        .rt
        .spawn(async move { ytm.comments(&token).await })
        .await
        .map_err(|e| e.to_string())?
        .map_err(|e| e.to_string())
}

#[tauri::command]
async fn resolve_youtube_link(
    state: State<'_, AppState>,
    input: String,
) -> Result<Option<ResolvedLink>, String> {
    let Some(target) = YtmClient::parse_youtube_url(&input) else {
        return Ok(None);
    };
    let ytm = Arc::clone(&state.ytm);
    let track = if let Some(ref vid) = target.video_id {
        let v = vid.clone();
        state
            .rt
            .spawn(async move { ytm.resolve_link_track(&v).await })
            .await
            .map_err(|e| e.to_string())?
            .ok()
    } else {
        None
    };
    Ok(Some(ResolvedLink {
        track,
        list_id: target.list_id,
        start_secs: target.start_secs,
    }))
}

#[tauri::command]
fn toggle_fullscreen(window: tauri::WebviewWindow) -> Result<bool, String> {
    let current = window.is_fullscreen().map_err(|e| e.to_string())?;
    let next = !current;
    window.set_fullscreen(next).map_err(|e| e.to_string())?;
    Ok(next)
}

#[tauri::command]
async fn fetch_thumbnail_data_url(
    state: State<'_, AppState>,
    url: String,
) -> Result<String, String> {
    let ytm = Arc::clone(&state.ytm);
    state
        .rt
        .spawn(async move { ytm.fetch_image_data_url(&url).await })
        .await
        .map_err(|e| e.to_string())?
        .map_err(|e| e.to_string())
}

#[tauri::command]
async fn search(
    state: State<'_, AppState>,
    query: String,
    filter: Option<SearchFilter>,
) -> Result<SearchResults, String> {
    let ytm = Arc::clone(&state.ytm);
    state
        .rt
        .spawn(async move { ytm.search(&query, filter).await })
        .await
        .map_err(|e| e.to_string())?
        .map_err(|e| e.to_string())
}

#[tauri::command]
async fn search_suggestions(
    state: State<'_, AppState>,
    input: String,
) -> Result<SearchSuggestions, String> {
    let ytm = Arc::clone(&state.ytm);
    state
        .rt
        .spawn(async move { ytm.search_suggestions(&input).await })
        .await
        .map_err(|e| e.to_string())?
        .map_err(|e| e.to_string())
}

#[tauri::command]
async fn search_continuation(
    state: State<'_, AppState>,
    token: String,
) -> Result<SearchResults, String> {
    let ytm = Arc::clone(&state.ytm);
    state
        .rt
        .spawn(async move { ytm.search_continuation(&token).await })
        .await
        .map_err(|e| e.to_string())?
        .map_err(|e| e.to_string())
}

#[tauri::command]
fn play_track(state: State<'_, AppState>, track: Track) -> PlaybackSnapshot {
    state
        .audio
        .play_track(track, Arc::clone(&state.ytm), state.rt.handle().clone());
    state.audio.snapshot()
}

#[tauri::command]
fn toggle_play(state: State<'_, AppState>) -> PlaybackSnapshot {
    state.audio.toggle_play();
    state.audio.snapshot()
}

#[tauri::command]
fn pause_playback(state: State<'_, AppState>) -> PlaybackSnapshot {
    state.audio.set_playing(false);
    state.audio.snapshot()
}

#[tauri::command]
fn resume_playback(state: State<'_, AppState>) -> PlaybackSnapshot {
    state.audio.set_playing(true);
    state.audio.snapshot()
}

#[tauri::command]
fn seek_playback(state: State<'_, AppState>, seconds: f64) -> PlaybackSnapshot {
    state.audio.seek(seconds);
    state.audio.snapshot()
}

#[tauri::command]
fn set_volume(state: State<'_, AppState>, volume: f32) -> PlaybackSnapshot {
    state.audio.set_volume(volume);
    state.audio.snapshot()
}

#[tauri::command]
fn player_state(state: State<'_, AppState>) -> PlaybackSnapshot {
    state.audio.snapshot()
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    let rt = Arc::new(
        tokio::runtime::Builder::new_multi_thread()
            .enable_all()
            .build()
            .expect("tokio runtime builds"),
    );
    let ytm = Arc::new(YtmClient::default());
    let audio = Arc::new(AudioEngine::new().expect("audio engine initializes"));
    let auth = Arc::new(StdMutex::new(AuthState::default()));
    let persisted = Arc::new(StdMutex::new(None));

    if let Ok(Some(record)) = load_persisted_session_from(&session_file_path()) {
        if let Ok(cookies) = decrypt_cookie_string(&record.encrypted_cookies_b64) {
            let initial_auth = AuthState {
                signed_in: true,
                account_id: record.account_id.clone(),
                name: record.name.clone(),
                handle: record.handle.clone(),
                photo: record.photo.clone(),
                auth_user: record.auth_user,
                page_id: record.page_id.clone(),
                is_premium: record.is_premium,
                channels: Vec::new(),
            };
            if let Ok(mut g) = auth.lock() {
                *g = initial_auth;
            }
            if let Ok(mut g) = persisted.lock() {
                *g = Some(record.clone());
            }
            let session = make_session(
                &ytm,
                &persisted,
                &cookies,
                record.auth_user,
                record.page_id.clone(),
            );
            rt.block_on(ytm.set_auth(Some(session)));
        }
    }

    let state = AppState {
        rt: Arc::clone(&rt),
        ytm: Arc::clone(&ytm),
        audio: Arc::clone(&audio),
        auth: Arc::clone(&auth),
        persisted: Arc::clone(&persisted),
    };

    tauri::Builder::default()
        .manage(state)
        .setup(move |app| {
            let handle = app.handle().clone();
            let audio_ref = Arc::clone(&audio);
            std::thread::Builder::new()
                .name("ytms-ui-sync".into())
                .spawn(move || loop {
                    std::thread::sleep(Duration::from_millis(100));
                    if handle.get_webview_window("main").is_none() {
                        break;
                    }
                    let snap = audio_ref.snapshot();
                    let _ = handle.emit("player-state", &snap);
                })
                .ok();

            let handle_auth = app.handle().clone();
            let ytm_auth = Arc::clone(&ytm);
            let auth_lock = Arc::clone(&auth);
            let persisted_lock = Arc::clone(&persisted);
            rt.spawn(async move {
                if ytm_auth.is_signed_in().await {
                    let _ = refresh_account_metadata(
                        &ytm_auth,
                        &auth_lock,
                        &persisted_lock,
                        Some(&handle_auth),
                    )
                    .await;
                }
                let mut ticker = tokio::time::interval(ROTATION_INTERVAL);
                ticker.tick().await;
                loop {
                    ticker.tick().await;
                    if let Some(sess) = ytm_auth.current_auth().await {
                        if matches!(sess.rotate_cookies().await, Err(YtmError::SignedOut)) {
                            apply_signed_out(
                                &ytm_auth,
                                &auth_lock,
                                &persisted_lock,
                                Some(&handle_auth),
                            )
                            .await;
                        }
                    }
                }
            });

            Ok(())
        })
        .invoke_handler(tauri::generate_handler![
            app_info,
            auth_state,
            open_sign_in_window,
            sign_out,
            switch_brand_channel,
            refresh_auth,
            home,
            home_continuation,
            browse,
            collection,
            collection_continuation,
            artist,
            liked_songs,
            library,
            library_continuation,
            user_playlists,
            history,
            remove_from_history,
            rate_song,
            subscribe_channel,
            watch_next,
            ytm_lyrics,
            related_page,
            comments_page,
            resolve_youtube_link,
            toggle_fullscreen,
            fetch_thumbnail_data_url,
            search,
            search_suggestions,
            search_continuation,
            play_track,
            toggle_play,
            pause_playback,
            resume_playback,
            seek_playback,
            set_volume,
            player_state,
        ])
        .run(tauri::generate_context!())
        .expect("error while running tauri application");
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn app_info_matches_core() {
        let info = app_info();
        assert_eq!(info.name, "ytms");
        assert_eq!(info.backend, "ytm_core");
    }
}
