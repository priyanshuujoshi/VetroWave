use std::sync::Arc;
use std::time::Duration;

use serde::Serialize;
use tauri::{Emitter, Manager, State};
use ytm_core::audio::{AudioEngine, PlaybackSnapshot};
use ytm_core::innertube::YtmClient;
use ytm_core::models::{
    ArtistPage, BrowsePage, CollectionPage, HomePage, MoodChip, SearchFilter, SearchResults,
    SearchSuggestions, Track,
};

#[derive(Serialize)]
struct AppInfo {
    name: &'static str,
    version: &'static str,
    backend: &'static str,
}

struct AppState {
    rt: Arc<tokio::runtime::Runtime>,
    ytm: Arc<YtmClient>,
    audio: Arc<AudioEngine>,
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

    let state = AppState {
        rt: Arc::clone(&rt),
        ytm,
        audio: Arc::clone(&audio),
    };

    tauri::Builder::default()
        .manage(state)
        .setup(move |app| {
            let handle = app.handle().clone();
            let audio_ref = Arc::clone(&audio);
            std::thread::Builder::new()
                .name("ytms-ui-sync".into())
                .spawn(move || loop {
                    std::thread::sleep(Duration::from_millis(200));
                    if handle.get_webview_window("main").is_none() {
                        break;
                    }
                    let snap = audio_ref.snapshot();
                    let _ = handle.emit("player-state", &snap);
                })
                .ok();
            Ok(())
        })
        .invoke_handler(tauri::generate_handler![
            app_info,
            home,
            home_continuation,
            browse,
            collection,
            collection_continuation,
            artist,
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
