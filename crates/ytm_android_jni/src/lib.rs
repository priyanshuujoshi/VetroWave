//! Native JNI bridge exposing `ytm_core` to the Android Kotlin shell (`me.kasvith.ytms.android`).
//!
//! Security boundary: cookies, tokens, and user session details must never be logged here.

use std::future::Future;
use std::path::PathBuf;
use std::sync::{Arc, Mutex as StdMutex, OnceLock};

use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jdouble, jint, jstring, JNI_TRUE};
use jni::JNIEnv;
use serde::Serialize;
use serde_json::json;
use tokio::runtime::Runtime;
use ytm_core::error::YtmError;
use ytm_core::innertube::YtmClient;
use ytm_core::models::{
    LibrarySection, LibrarySort, MoodChip, PlaybackTracking, Rating, RequestContext, SearchFilter,
};
use ytm_core::session::YouTubeSession;
use ytm_core::vault::set_app_data_dir_override;

static RUNTIME: OnceLock<Runtime> = OnceLock::new();
static CLIENT: OnceLock<Arc<YtmClient>> = OnceLock::new();
static ROTATED_COOKIES: OnceLock<StdMutex<Option<String>>> = OnceLock::new();

fn runtime() -> &'static Runtime {
    RUNTIME.get_or_init(|| {
        tokio::runtime::Builder::new_multi_thread()
            .enable_all()
            .build()
            .expect("tokio runtime builds")
    })
}

fn client() -> &'static Arc<YtmClient> {
    CLIENT.get_or_init(|| Arc::new(YtmClient::new(RequestContext::default())))
}

fn rotated_cookies_slot() -> &'static StdMutex<Option<String>> {
    ROTATED_COOKIES.get_or_init(|| StdMutex::new(None))
}

fn to_jstring(env: &JNIEnv, value: &str) -> jstring {
    match env.new_string(value) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

fn get_string(env: &mut JNIEnv, input: &JString) -> Result<String, String> {
    if input.is_null() {
        return Ok(String::new());
    }
    env.get_string(input)
        .map(|s| s.into())
        .map_err(|e| format!("Invalid JNI string: {e}"))
}

fn ok_envelope<T: Serialize>(data: &T) -> String {
    json!({
        "ok": true,
        "data": data,
    })
    .to_string()
}

fn err_envelope(msg: &str) -> String {
    json!({
        "ok": false,
        "error": msg,
    })
    .to_string()
}

fn run_async_json<T, Fut>(env: &JNIEnv, fut: Fut) -> jstring
where
    T: Serialize,
    Fut: Future<Output = Result<T, YtmError>>,
{
    let payload = match runtime().block_on(fut) {
        Ok(val) => ok_envelope(&val),
        Err(err) => err_envelope(&err.to_string()),
    };
    to_jstring(env, &payload)
}

fn non_empty(s: &str) -> Option<&str> {
    let trimmed = s.trim();
    if trimmed.is_empty() {
        None
    } else {
        Some(trimmed)
    }
}

fn parse_search_filter(raw: &str) -> Option<SearchFilter> {
    match raw.trim().to_ascii_lowercase().as_str() {
        "songs" => Some(SearchFilter::Songs),
        "videos" => Some(SearchFilter::Videos),
        "albums" => Some(SearchFilter::Albums),
        "artists" => Some(SearchFilter::Artists),
        "playlists" => Some(SearchFilter::Playlists),
        "podcasts" => Some(SearchFilter::Podcasts),
        _ => None,
    }
}

fn parse_library_section(raw: &str) -> LibrarySection {
    match raw.trim().to_ascii_lowercase().as_str() {
        "albums" => LibrarySection::Albums,
        "artists" => LibrarySection::Artists,
        _ => LibrarySection::Playlists,
    }
}

fn parse_rating(raw: &str) -> Rating {
    match raw.trim().to_ascii_lowercase().as_str() {
        "like" => Rating::Like,
        "dislike" => Rating::Dislike,
        _ => Rating::Indifferent,
    }
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_init(
    mut env: JNIEnv,
    _class: JClass,
    app_data_dir: JString,
) -> jstring {
    match get_string(&mut env, &app_data_dir) {
        Ok(dir) => {
            set_app_data_dir_override(PathBuf::from(&dir));
            let _ = runtime();
            let _ = client();
            let payload = ok_envelope(&json!({
                "initialized": true,
                "appDataDir": dir,
                "arch": std::env::consts::ARCH
            }));
            to_jstring(&env, &payload)
        }
        Err(err) => to_jstring(&env, &err_envelope(&err)),
    }
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_coreInfo(
    env: JNIEnv,
    _class: JClass,
) -> jstring {
    let info = ytm_core::core_info();
    let payload = ok_envelope(&json!({
        "crateName": info.crate_name,
        "version": info.version,
        "arch": std::env::consts::ARCH,
        "os": std::env::consts::OS,
    }));
    to_jstring(&env, &payload)
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_takeRotatedCookies(
    env: JNIEnv,
    _class: JClass,
) -> jstring {
    let rotated = rotated_cookies_slot()
        .lock()
        .ok()
        .and_then(|mut g| g.take());
    to_jstring(&env, &ok_envelope(&rotated))
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_setSession(
    mut env: JNIEnv,
    _class: JClass,
    cookies: JString,
    auth_user: jint,
    page_id: JString,
) -> jstring {
    let cookie_str = match get_string(&mut env, &cookies) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let page = match get_string(&mut env, &page_id) {
        Ok(v) => non_empty(&v).map(str::to_string),
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    if cookie_str.trim().is_empty() {
        return to_jstring(&env, &err_envelope("No session cookies found"));
    }

    let c = Arc::clone(client());
    let auth_u = auth_user.max(0) as u32;
    let session = Arc::new(YouTubeSession::new(
        &cookie_str,
        auth_u,
        page,
        c.http().clone(),
        Arc::new(|updated| {
            if let Ok(mut guard) = rotated_cookies_slot().lock() {
                *guard = Some(updated.to_string());
            }
        }),
    ));

    run_async_json(&env, async move {
        c.set_auth(Some(session)).await;
        match tokio::try_join!(c.account(), c.account_list()) {
            Ok((info, accounts)) => Ok(json!({
                "info": info,
                "accounts": accounts,
            })),
            Err(err) => {
                c.set_auth(None).await;
                Err(err)
            }
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_signOut(
    env: JNIEnv,
    _class: JClass,
) -> jstring {
    if let Ok(mut guard) = rotated_cookies_slot().lock() {
        *guard = None;
    }
    let c = Arc::clone(client());
    runtime().block_on(async move {
        c.set_auth(None).await;
    });
    to_jstring(&env, &ok_envelope(&json!({ "signedOut": true })))
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_accountInfo(
    env: JNIEnv,
    _class: JClass,
) -> jstring {
    let c = Arc::clone(client());
    run_async_json(&env, async move {
        let (info, accounts) = tokio::try_join!(c.account(), c.account_list())?;
        Ok(json!({
            "info": info,
            "accounts": accounts,
        }))
    })
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_likedSongs(
    env: JNIEnv,
    _class: JClass,
) -> jstring {
    let c = Arc::clone(client());
    run_async_json(&env, async move { c.liked_songs().await })
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_library(
    mut env: JNIEnv,
    _class: JClass,
    section: JString,
    sort_title: JString,
    sort_token: JString,
    continuation: JString,
) -> jstring {
    let sec_str = match get_string(&mut env, &section) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let s_title = match get_string(&mut env, &sort_title) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let s_token = match get_string(&mut env, &sort_token) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let cont = match get_string(&mut env, &continuation) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };

    let c = Arc::clone(client());
    run_async_json(&env, async move {
        if let Some(token) = non_empty(&cont) {
            c.library_continuation(token).await
        } else if let Some(tok) = non_empty(&s_token) {
            let sort = LibrarySort {
                title: s_title,
                token: tok.to_string(),
            };
            c.library(parse_library_section(&sec_str), Some(&sort)).await
        } else {
            c.library(parse_library_section(&sec_str), None).await
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_playlists(
    env: JNIEnv,
    _class: JClass,
) -> jstring {
    let c = Arc::clone(client());
    run_async_json(&env, async move { c.playlists().await })
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_history(
    env: JNIEnv,
    _class: JClass,
) -> jstring {
    let c = Arc::clone(client());
    run_async_json(&env, async move { c.history().await })
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_removeFromHistory(
    mut env: JNIEnv,
    _class: JClass,
    feedback_token: JString,
) -> jstring {
    let token = match get_string(&mut env, &feedback_token) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let c = Arc::clone(client());
    run_async_json(&env, async move {
        c.remove_from_history(token.trim()).await?;
        Ok(json!({ "removed": true }))
    })
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_rateTrack(
    mut env: JNIEnv,
    _class: JClass,
    video_id: JString,
    rating: JString,
) -> jstring {
    let id = match get_string(&mut env, &video_id) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let r = match get_string(&mut env, &rating) {
        Ok(v) => parse_rating(&v),
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let c = Arc::clone(client());
    run_async_json(&env, async move {
        c.rate(id.trim(), r).await?;
        Ok(json!({ "rated": true }))
    })
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_subscribeChannel(
    mut env: JNIEnv,
    _class: JClass,
    channel_id: JString,
    subscribed: jboolean,
) -> jstring {
    let id = match get_string(&mut env, &channel_id) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let sub = subscribed == JNI_TRUE;
    let c = Arc::clone(client());
    run_async_json(&env, async move {
        c.subscribe(id.trim(), sub).await?;
        Ok(json!({ "subscribed": sub }))
    })
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_reportPlayback(
    mut env: JNIEnv,
    _class: JClass,
    playback_url: JString,
    watchtime_url: JString,
    played_secs: jdouble,
) -> jstring {
    let pb = match get_string(&mut env, &playback_url) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let wt = match get_string(&mut env, &watchtime_url) {
        Ok(v) => non_empty(&v).map(str::to_string),
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    if pb.trim().is_empty() {
        return to_jstring(&env, &ok_envelope(&json!({ "reported": false })));
    }
    let tracking = PlaybackTracking {
        playback_url: pb,
        watchtime_url: wt,
    };
    let c = Arc::clone(client());
    run_async_json(&env, async move {
        c.report_playback(&tracking, played_secs.max(0.0)).await?;
        Ok(json!({ "reported": true }))
    })
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_home(
    mut env: JNIEnv,
    _class: JClass,
    chip_title: JString,
    chip_params: JString,
    continuation: JString,
) -> jstring {
    let title = match get_string(&mut env, &chip_title) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let params = match get_string(&mut env, &chip_params) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let cont = match get_string(&mut env, &continuation) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };

    let c = Arc::clone(client());
    run_async_json(&env, async move {
        if let Some(token) = non_empty(&cont) {
            c.home_continuation(token).await
        } else if let Some(p) = non_empty(&params) {
            let chip = MoodChip {
                title,
                params: p.to_string(),
            };
            c.home(Some(&chip)).await
        } else {
            c.home(None).await
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_browse(
    mut env: JNIEnv,
    _class: JClass,
    browse_id: JString,
    params: JString,
) -> jstring {
    let id = match get_string(&mut env, &browse_id) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let p = match get_string(&mut env, &params) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let c = Arc::clone(client());
    run_async_json(&env, async move {
        c.browse(id.trim(), non_empty(&p)).await
    })
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_collection(
    mut env: JNIEnv,
    _class: JClass,
    browse_id: JString,
    continuation: JString,
) -> jstring {
    let id = match get_string(&mut env, &browse_id) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let cont = match get_string(&mut env, &continuation) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let c = Arc::clone(client());
    if let Some(token) = non_empty(&cont) {
        let token = token.to_string();
        run_async_json(&env, async move {
            let (tracks, next) = c.collection_continuation(&token).await?;
            Ok(json!({
                "tracks": tracks,
                "continuation": next,
            }))
        })
    } else {
        run_async_json(&env, async move { c.collection(id.trim()).await })
    }
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_artist(
    mut env: JNIEnv,
    _class: JClass,
    browse_id: JString,
) -> jstring {
    let id = match get_string(&mut env, &browse_id) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let c = Arc::clone(client());
    run_async_json(&env, async move { c.artist(id.trim()).await })
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_search(
    mut env: JNIEnv,
    _class: JClass,
    query: JString,
    filter: JString,
    continuation: JString,
) -> jstring {
    let q = match get_string(&mut env, &query) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let f = match get_string(&mut env, &filter) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let cont = match get_string(&mut env, &continuation) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let c = Arc::clone(client());
    run_async_json(&env, async move {
        if let Some(token) = non_empty(&cont) {
            c.search_continuation(token).await
        } else {
            c.search(q.trim(), parse_search_filter(&f)).await
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_searchSuggestions(
    mut env: JNIEnv,
    _class: JClass,
    query: JString,
) -> jstring {
    let q = match get_string(&mut env, &query) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let c = Arc::clone(client());
    run_async_json(&env, async move { c.search_suggestions(q.trim()).await })
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_parseYouTubeUrl(
    mut env: JNIEnv,
    _class: JClass,
    raw_url: JString,
) -> jstring {
    let raw = match get_string(&mut env, &raw_url) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let parsed = YtmClient::parse_youtube_url(&raw);
    to_jstring(&env, &ok_envelope(&parsed))
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_resolveLinkTrack(
    mut env: JNIEnv,
    _class: JClass,
    video_id: JString,
) -> jstring {
    let id = match get_string(&mut env, &video_id) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let c = Arc::clone(client());
    run_async_json(&env, async move { c.resolve_link_track(id.trim()).await })
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_resolveStream(
    mut env: JNIEnv,
    _class: JClass,
    video_id: JString,
    prefer_opus: jboolean,
) -> jstring {
    let id = match get_string(&mut env, &video_id) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let opus = prefer_opus == JNI_TRUE;
    let c = Arc::clone(client());
    run_async_json(&env, async move {
        let stream = c.resolve_stream(id.trim(), opus).await?;
        let codec_label = stream.codec_label().to_string();
        Ok(json!({
            "url": stream.url,
            "hlsUrl": stream.hls_url,
            "isLive": stream.is_live,
            "isHls": stream.is_hls,
            "mimeType": stream.mime_type,
            "codecLabel": codec_label,
            "bitrate": stream.bitrate,
            "contentLength": stream.content_length,
            "duration": stream.duration,
            "loudnessDb": stream.loudness_db,
            "expiresAt": stream.expires_at,
            "userAgent": stream.user_agent,
            "tracking": stream.tracking,
        }))
    })
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_resolveVideoStream(
    mut env: JNIEnv,
    _class: JClass,
    video_id: JString,
) -> jstring {
    let id = match get_string(&mut env, &video_id) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let c = Arc::clone(client());
    run_async_json(&env, async move {
        let stream = c.resolve_video_stream(id.trim()).await?;
        let codec_label = if stream.is_hls { "Video HLS" } else { "Video MP4" }.to_string();
        Ok(json!({
            "url": stream.url,
            "hlsUrl": stream.hls_url,
            "isLive": stream.is_live,
            "isHls": stream.is_hls,
            "mimeType": stream.mime_type,
            "codecLabel": codec_label,
            "bitrate": stream.bitrate,
            "contentLength": stream.content_length,
            "duration": stream.duration,
            "loudnessDb": stream.loudness_db,
            "expiresAt": stream.expires_at,
            "userAgent": stream.user_agent,
            "tracking": stream.tracking,
        }))
    })
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_watchNext(
    mut env: JNIEnv,
    _class: JClass,
    video_id: JString,
) -> jstring {
    let id = match get_string(&mut env, &video_id) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let c = Arc::clone(client());
    run_async_json(&env, async move { c.watch_next(id.trim()).await })
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_lyrics(
    mut env: JNIEnv,
    _class: JClass,
    browse_id: JString,
    title: JString,
    artist: JString,
    album: JString,
    duration_secs: jdouble,
    source: JString,
) -> jstring {
    let bid = match get_string(&mut env, &browse_id) {
        Ok(v) => non_empty(&v).map(str::to_string),
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let t = match get_string(&mut env, &title) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let a = match get_string(&mut env, &artist) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let al = match get_string(&mut env, &album) {
        Ok(v) => non_empty(&v).map(str::to_string),
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let src = match get_string(&mut env, &source) {
        Ok(v) => v.trim().to_ascii_lowercase(),
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let dur = if duration_secs > 0.0 {
        Some(duration_secs)
    } else {
        None
    };

    let c = Arc::clone(client());
    run_async_json(&env, async move {
        match src.as_str() {
            "lrclib" => c.lrclib_lyrics(t.trim(), a.trim(), al.as_deref(), dur).await,
            "ytm" => {
                if let Some(id) = bid.as_deref() {
                    c.ytm_lyrics(id).await
                } else {
                    Ok(None)
                }
            }
            _ => {
                c.best_lyrics(bid.as_deref(), t.trim(), a.trim(), al.as_deref(), dur)
                    .await
            }
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_related(
    mut env: JNIEnv,
    _class: JClass,
    browse_id: JString,
) -> jstring {
    let id = match get_string(&mut env, &browse_id) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let c = Arc::clone(client());
    run_async_json(&env, async move { c.related(id.trim()).await })
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_comments(
    mut env: JNIEnv,
    _class: JClass,
    token: JString,
) -> jstring {
    let tok = match get_string(&mut env, &token) {
        Ok(v) => v,
        Err(e) => return to_jstring(&env, &err_envelope(&e)),
    };
    let c = Arc::clone(client());
    run_async_json(&env, async move { c.comments(tok.trim()).await })
}
