use std::collections::HashMap;
use std::sync::Arc;
use std::time::{Duration, SystemTime, UNIX_EPOCH};

use base64::engine::general_purpose::STANDARD;
use base64::Engine;
use reqwest::Client;
use serde_json::{json, Map, Value};
use tokio::sync::Mutex;

use crate::challenge::ChallengeSolver;
use crate::error::YtmError;
use crate::models::{
    AccountInfo, AccountList, ArtistPage, BrowsePage, ClientProfile, CollectionPage, CommentsPage,
    HistorySection, HomePage, LibraryPage, LibrarySection, LibrarySort, Lyrics, MoodChip,
    PlaylistCard, Rating, RelatedPage, RequestContext, SearchFilter, SearchResults,
    SearchSuggestions, Track, WatchNext, WebConfig, YouTubeLinkTarget,
};
use crate::pages;
use crate::session::YouTubeSession;

pub const WEB_CONFIG_TTL_SECS: i64 = 24 * 3600;
pub const WEB_CONFIG_RETRY_SECS: i64 = 60;

#[derive(Debug, Clone, PartialEq)]
pub struct InnerTubeRequestSpec {
    pub url: String,
    pub headers: Vec<(String, String)>,
    pub body: Value,
}

#[derive(Debug)]
struct InnerState {
    web: Option<WebConfig>,
    anonymous_web: Option<WebConfig>,
    cut_off: HashMap<String, bool>,
    renewed_visitor: bool,
    is_premium: Option<bool>,
}

/// InnerTube client supporting anonymous and DPAPI-persisted signed-in sessions.
pub struct YtmClient {
    pub(crate) http: Client,
    pub context: RequestContext,
    pub solver: Arc<ChallengeSolver>,
    auth: Mutex<Option<Arc<YouTubeSession>>>,
    state: Mutex<InnerState>,
}

impl Default for YtmClient {
    fn default() -> Self {
        Self::new(RequestContext::default())
    }
}

#[cfg(not(target_os = "android"))]
fn build_http_client() -> Client {
    Client::builder()
        .timeout(Duration::from_secs(20))
        .build()
        .expect("reqwest client builds")
}

#[cfg(target_os = "android")]
fn build_http_client() -> Client {
    let root_store = rustls::RootCertStore::from_iter(
        webpki_roots::TLS_SERVER_ROOTS.iter().cloned(),
    );
    let tls_config = rustls::ClientConfig::builder_with_provider(Arc::new(
        rustls::crypto::ring::default_provider(),
    ))
    .with_safe_default_protocol_versions()
    .expect("rustls protocol versions")
    .with_root_certificates(root_store)
    .with_no_client_auth();

    Client::builder()
        .use_preconfigured_tls(tls_config)
        .timeout(Duration::from_secs(20))
        .build()
        .expect("reqwest android client builds")
}

impl YtmClient {
    pub fn new(context: RequestContext) -> Self {
        let http = build_http_client();
        let solver = Arc::new(ChallengeSolver::new(http.clone()));
        Self {
            http,
            context,
            solver,
            auth: Mutex::new(None),
            state: Mutex::new(InnerState {
                web: None,
                anonymous_web: None,
                cut_off: HashMap::new(),
                renewed_visitor: false,
                is_premium: None,
            }),
        }
    }

    pub async fn set_auth(&self, session: Option<Arc<YouTubeSession>>) {
        *self.auth.lock().await = session;
        let mut guard = self.state.lock().await;
        guard.web = None;
        guard.anonymous_web = None;
        guard.is_premium = None;
        guard.cut_off.remove(ClientProfile::web_remix().name);
    }

    pub async fn current_auth(&self) -> Option<Arc<YouTubeSession>> {
        self.auth.lock().await.clone()
    }

    pub async fn is_signed_in(&self) -> bool {
        self.auth.lock().await.is_some()
    }

    pub async fn cached_is_premium(&self) -> Option<bool> {
        self.state.lock().await.is_premium
    }

    pub fn http(&self) -> &Client {
        &self.http
    }

    /// Fetches a small HTTPS thumbnail as a base64 data URL so the frontend canvas
    /// can sample dominant album-art colors without CORS tainting.
    pub async fn fetch_image_data_url(&self, raw_url: &str) -> Result<String, YtmError> {
        let parsed = url::Url::parse(raw_url)
            .map_err(|_| YtmError::BadResponse("invalid thumbnail URL".into()))?;
        if parsed.scheme() != "https" {
            return Err(YtmError::BadResponse("thumbnail URL must be https".into()));
        }
        let resp = self
            .http
            .get(parsed)
            .header("User-Agent", ClientProfile::SAFARI_UA)
            .send()
            .await
            .map_err(|e| YtmError::Transport(e.to_string()))?;
        if !resp.status().is_success() {
            return Err(YtmError::Http {
                status: resp.status().as_u16(),
                message: String::new(),
            });
        }
        let mime = resp
            .headers()
            .get(reqwest::header::CONTENT_TYPE)
            .and_then(|v| v.to_str().ok())
            .and_then(|s| s.split(';').next())
            .filter(|s| s.starts_with("image/"))
            .unwrap_or("image/jpeg")
            .to_string();
        let bytes = resp
            .bytes()
            .await
            .map_err(|e| YtmError::Transport(e.to_string()))?;
        if bytes.len() > 2 * 1024 * 1024 {
            return Err(YtmError::BadResponse("thumbnail too large".into()));
        }
        Ok(format!("data:{mime};base64,{}", STANDARD.encode(&bytes)))
    }

    pub async fn home(&self, chip: Option<&MoodChip>) -> Result<HomePage, YtmError> {
        let mut body = Map::new();
        body.insert("browseId".into(), Value::String("FEmusic_home".into()));
        if let Some(c) = chip {
            body.insert("params".into(), Value::String(c.params.clone()));
        }
        let resp = self.call("browse", body, &ClientProfile::web_remix()).await?;
        Ok(pages::home(&resp))
    }

    pub async fn home_continuation(&self, token: &str) -> Result<HomePage, YtmError> {
        let mut body = Map::new();
        body.insert("continuation".into(), Value::String(token.to_string()));
        let resp = self.call("browse", body, &ClientProfile::web_remix()).await?;
        Ok(pages::home_continuation(&resp))
    }

    pub async fn browse(
        &self,
        browse_id: &str,
        params: Option<&str>,
    ) -> Result<BrowsePage, YtmError> {
        let mut body = Map::new();
        body.insert("browseId".into(), Value::String(browse_id.to_string()));
        if let Some(p) = params {
            body.insert("params".into(), Value::String(p.to_string()));
        }
        let resp = self.call("browse", body, &ClientProfile::web_remix()).await?;
        Ok(pages::browse(&resp))
    }

    pub async fn collection(&self, browse_id: &str) -> Result<CollectionPage, YtmError> {
        let mut body = Map::new();
        body.insert("browseId".into(), Value::String(browse_id.to_string()));
        let resp = self.call("browse", body, &ClientProfile::web_remix()).await?;
        if pages::is_gone(&resp) {
            return Err(YtmError::Gone(browse_id.to_string()));
        }
        pages::collection(&resp, browse_id)
            .ok_or_else(|| YtmError::BadResponse(format!("no album or playlist at {browse_id}")))
    }

    pub async fn collection_continuation(
        &self,
        token: &str,
    ) -> Result<(Vec<Track>, Option<String>), YtmError> {
        let mut body = Map::new();
        body.insert("continuation".into(), Value::String(token.to_string()));
        let resp = self.call("browse", body, &ClientProfile::web_remix()).await?;
        Ok(pages::playlist(&resp))
    }

    pub async fn artist(&self, browse_id: &str) -> Result<ArtistPage, YtmError> {
        let mut body = Map::new();
        body.insert("browseId".into(), Value::String(browse_id.to_string()));
        let resp = self.call("browse", body, &ClientProfile::web_remix()).await?;
        if pages::is_gone(&resp) {
            return Err(YtmError::Gone(browse_id.to_string()));
        }
        pages::artist(&resp)
            .ok_or_else(|| YtmError::BadResponse(format!("no artist at {browse_id}")))
    }

    pub async fn search(
        &self,
        query: &str,
        filter: Option<SearchFilter>,
    ) -> Result<SearchResults, YtmError> {
        let mut body = Map::new();
        body.insert("query".into(), Value::String(query.to_string()));
        if let Some(f) = filter {
            body.insert("params".into(), Value::String(f.params().to_string()));
        }
        let resp = self.call("search", body, &ClientProfile::web_remix()).await?;
        Ok(pages::search(&resp, filter.is_some()))
    }

    pub async fn search_suggestions(&self, input: &str) -> Result<SearchSuggestions, YtmError> {
        let mut body = Map::new();
        body.insert("input".into(), Value::String(input.to_string()));
        let resp = self
            .call(
                "music/get_search_suggestions",
                body,
                &ClientProfile::web_remix(),
            )
            .await?;
        Ok(pages::search_suggestions(&resp))
    }

    pub async fn search_continuation(&self, token: &str) -> Result<SearchResults, YtmError> {
        let mut body = Map::new();
        body.insert("continuation".into(), Value::String(token.to_string()));
        let resp = self.call("search", body, &ClientProfile::web_remix()).await?;
        Ok(pages::search_continuation(&resp))
    }

    pub async fn call(
        &self,
        endpoint: &str,
        body: Map<String, Value>,
        profile: &ClientProfile,
    ) -> Result<Value, YtmError> {
        let web = self.web_config().await;
        let mut spec = Self::inner_tube_request(endpoint, body, profile, &web, &self.context);
        let auth = self.current_auth().await;
        if let Some(ref session) = auth {
            let signed_headers = session.headers(profile.origin).await?;
            for (k, v) in signed_headers {
                if let Some(existing) = spec.headers.iter_mut().find(|(ek, _)| ek.eq_ignore_ascii_case(&k)) {
                    existing.1 = v;
                } else {
                    spec.headers.push((k, v));
                }
            }
        }
        let resp = self.send_json_with_auth(spec, auth.as_ref()).await?;
        if auth.is_some() && pages::is_logged_out(&resp) {
            return Err(YtmError::SignedOut);
        }
        Ok(resp)
    }

    pub async fn send_json(&self, spec: InnerTubeRequestSpec) -> Result<Value, YtmError> {
        self.send_json_with_auth(spec, None).await
    }

    pub async fn send_json_with_auth(
        &self,
        spec: InnerTubeRequestSpec,
        auth: Option<&Arc<YouTubeSession>>,
    ) -> Result<Value, YtmError> {
        let mut req = self.http.post(&spec.url).json(&spec.body);
        for (k, v) in &spec.headers {
            req = req.header(k.as_str(), v.as_str());
        }
        let resp = req
            .send()
            .await
            .map_err(|e| YtmError::Transport(e.to_string()))?;
        let status = resp.status().as_u16();
        if let Some(session) = auth {
            session.received_headers(resp.headers()).await;
            if status == 401 {
                return Err(YtmError::SignedOut);
            }
        }
        let bytes = resp
            .bytes()
            .await
            .map_err(|e| YtmError::Transport(e.to_string()))?;
        if !(200..300).contains(&status) {
            let message = serde_json::from_slice::<Value>(&bytes)
                .ok()
                .and_then(|v| v["error"]["message"].as_str().map(str::to_string))
                .unwrap_or_default();
            return Err(YtmError::Http { status, message });
        }
        serde_json::from_slice(&bytes).map_err(|_| YtmError::BadResponse("not JSON".into()))
    }

    pub async fn account_list(&self) -> Result<AccountList, YtmError> {
        if !self.is_signed_in().await {
            return Err(YtmError::SignedOut);
        }
        let resp = self
            .call("account/accounts_list", Map::new(), &ClientProfile::web_remix())
            .await?;
        Ok(pages::account_list(&resp))
    }

    pub async fn account(&self) -> Result<AccountInfo, YtmError> {
        if !self.is_signed_in().await {
            return Err(YtmError::SignedOut);
        }
        let web_remix = ClientProfile::web_remix();
        let (menu_res, premium) = tokio::join!(
            self.call("account/account_menu", Map::new(), &web_remix),
            self.premium_status()
        );
        let menu = menu_res?;
        let info = pages::account_info(&menu, premium)
            .ok_or_else(|| YtmError::BadResponse("no account header".into()))?;
        self.state.lock().await.is_premium = info.is_premium;
        Ok(info)
    }

    pub async fn premium_status(&self) -> Option<bool> {
        let mut body = Map::new();
        body.insert("browseId".into(), Value::String("FEwhat_to_watch".into()));
        let resp = self.call("browse", body, &ClientProfile::web()).await.ok()?;
        pages::has_premium_logo(&resp)
    }

    pub async fn liked_songs(&self) -> Result<Vec<Track>, YtmError> {
        if !self.is_signed_in().await {
            return Err(YtmError::SignedOut);
        }
        let mut body = Map::new();
        body.insert("browseId".into(), Value::String("VLLM".into()));
        let (mut tracks, mut continuation) =
            pages::playlist(&self.call("browse", body, &ClientProfile::web_remix()).await?);
        for _ in 1..50 {
            let Some(token) = continuation else { break };
            let mut next_body = Map::new();
            next_body.insert("continuation".into(), Value::String(token));
            let (more, next_token) =
                pages::playlist(&self.call("browse", next_body, &ClientProfile::web_remix()).await?);
            tracks.extend(more);
            continuation = next_token;
        }
        Ok(tracks)
    }

    pub async fn rate(&self, video_id: &str, rating: Rating) -> Result<(), YtmError> {
        if !self.is_signed_in().await {
            return Err(YtmError::SignedOut);
        }
        let mut body = Map::new();
        body.insert("target".into(), json!({ "videoId": video_id }));
        let endpoint = format!("like/{}", rating.endpoint_suffix());
        self.call(&endpoint, body, &ClientProfile::web_remix())
            .await?;
        Ok(())
    }

    pub async fn subscribe(&self, channel_id: &str, subscribed: bool) -> Result<(), YtmError> {
        if !self.is_signed_in().await {
            return Err(YtmError::SignedOut);
        }
        let mut body = Map::new();
        body.insert("channelIds".into(), json!([channel_id]));
        let endpoint = if subscribed {
            "subscription/subscribe"
        } else {
            "subscription/unsubscribe"
        };
        self.call(endpoint, body, &ClientProfile::web_remix())
            .await?;
        Ok(())
    }

    pub async fn library(
        &self,
        section: LibrarySection,
        sort: Option<&LibrarySort>,
    ) -> Result<LibraryPage, YtmError> {
        if !self.is_signed_in().await {
            return Err(YtmError::SignedOut);
        }
        let mut body = Map::new();
        if let Some(s) = sort {
            body.insert("continuation".into(), Value::String(s.token.clone()));
        } else {
            body.insert("browseId".into(), Value::String(section.browse_id().into()));
        }
        let resp = self.call("browse", body, &ClientProfile::web_remix()).await?;
        Ok(pages::library(&resp))
    }

    pub async fn library_continuation(&self, token: &str) -> Result<LibraryPage, YtmError> {
        if !self.is_signed_in().await {
            return Err(YtmError::SignedOut);
        }
        let mut body = Map::new();
        body.insert("continuation".into(), Value::String(token.to_string()));
        let resp = self.call("browse", body, &ClientProfile::web_remix()).await?;
        Ok(pages::library(&resp))
    }

    pub async fn playlists(&self) -> Result<Vec<PlaylistCard>, YtmError> {
        let mut page = self.library(LibrarySection::Playlists, None).await?;
        let mut items = page.items;
        for _ in 1..50 {
            let Some(token) = page.continuation else { break };
            page = self.library_continuation(&token).await?;
            items.extend(page.items);
        }
        Ok(items
            .into_iter()
            .filter_map(|item| match item {
                crate::models::ShelfItem::Playlist(p) => Some(p),
                _ => None,
            })
            .collect())
    }

    pub async fn history(&self) -> Result<Vec<HistorySection>, YtmError> {
        if !self.is_signed_in().await {
            return Err(YtmError::SignedOut);
        }
        let mut body = Map::new();
        body.insert("browseId".into(), Value::String("FEmusic_history".into()));
        let resp = self.call("browse", body, &ClientProfile::web_remix()).await?;
        Ok(pages::history(&resp))
    }

    pub async fn remove_from_history(&self, feedback_token: &str) -> Result<(), YtmError> {
        if !self.is_signed_in().await {
            return Err(YtmError::SignedOut);
        }
        let mut body = Map::new();
        body.insert("feedbackTokens".into(), json!([feedback_token]));
        let resp = self
            .call("feedback", body, &ClientProfile::web_remix())
            .await?;
        if resp["feedbackResponses"]
            .as_array()
            .map(|a| a.iter().any(|r| r["isProcessed"].as_bool() == Some(false)))
            .unwrap_or(false)
        {
            return Err(YtmError::BadResponse(
                "History didn't take the song out".into(),
            ));
        }
        Ok(())
    }

    pub async fn watch_next(&self, video_id: &str) -> Result<WatchNext, YtmError> {
        let mut body = Map::new();
        body.insert("videoId".into(), Value::String(video_id.to_string()));
        body.insert("isAudioOnly".into(), Value::Bool(true));
        let resp = self
            .call("next", body, &ClientProfile::web_remix())
            .await?;
        Ok(pages::watch_next(&resp))
    }

    pub async fn ytm_lyrics(&self, browse_id: &str) -> Result<Option<Lyrics>, YtmError> {
        let mut body = Map::new();
        body.insert("browseId".into(), Value::String(browse_id.to_string()));
        let web = self.web_config().await;
        let req = Self::inner_tube_request(
            "browse",
            body.clone(),
            &ClientProfile::android_music(),
            &web,
            &self.context,
        );
        if let Ok(android_resp) = self.send_json(req).await {
            if let Some(timed) = pages::timed_lyrics(&android_resp) {
                return Ok(Some(timed));
            }
        }
        let web_resp = self.call("browse", body, &ClientProfile::web_remix()).await?;
        Ok(pages::lyrics(&web_resp))
    }

    pub async fn lrclib_lyrics(
        &self,
        title: &str,
        artist: &str,
        album: Option<&str>,
        duration: Option<f64>,
    ) -> Result<Option<Lyrics>, YtmError> {
        let ua = "ytms-desktop/0.1 (https://github.com/kasvith/ytms)";
        let query_get = |with_album: bool| {
            let mut url = url::Url::parse("https://lrclib.net/api/get").unwrap();
            {
                let mut pairs = url.query_pairs_mut();
                pairs.append_pair("track_name", title);
                pairs.append_pair("artist_name", artist);
                if with_album {
                    if let Some(al) = album.filter(|s| !s.is_empty()) {
                        pairs.append_pair("album_name", al);
                    }
                }
                if let Some(d) = duration.filter(|d| *d > 0.0) {
                    pairs.append_pair("duration", &format!("{}", d.round() as i64));
                }
            }
            url
        };

        for url in [query_get(true), query_get(false)] {
            if let Ok(resp) = self.http.get(url).header("User-Agent", ua).send().await {
                if resp.status().is_success() {
                    if let Ok(json) = resp.json::<Value>().await {
                        if let Some(parsed) = pages::lrclib(&json) {
                            if parsed.is_synced {
                                return Ok(Some(parsed));
                            }
                        }
                    }
                }
            }
        }

        // Fallback search endpoint when exact track/duration match misses slightly
        let mut search_url = url::Url::parse("https://lrclib.net/api/search").unwrap();
        {
            let mut pairs = search_url.query_pairs_mut();
            pairs.append_pair("track_name", title);
            if !artist.is_empty() {
                pairs.append_pair("artist_name", artist);
            }
        }
        if let Ok(resp) = self.http.get(search_url).header("User-Agent", ua).send().await {
            if resp.status().is_success() {
                if let Ok(Value::Array(arr)) = resp.json::<Value>().await {
                    let target_dur = duration.unwrap_or(0.0);
                    let mut best: Option<(f64, Lyrics)> = None;
                    for item in arr {
                        let Some(parsed) = pages::lrclib(&item) else {
                            continue;
                        };
                        let rec_dur = item["duration"].as_f64().unwrap_or(target_dur);
                        let diff = if target_dur > 0.0 {
                            (rec_dur - target_dur).abs()
                        } else {
                            0.0
                        };
                        if target_dur > 0.0 && diff > 10.0 {
                            continue;
                        }
                        if parsed.is_synced {
                            let replace = best
                                .as_ref()
                                .map(|(bd, bl)| !bl.is_synced || diff < *bd)
                                .unwrap_or(true);
                            if replace {
                                best = Some((diff, parsed));
                            }
                        } else if best.is_none() {
                            best = Some((diff, parsed));
                        }
                    }
                    if let Some((_, lyrics)) = best {
                        return Ok(Some(lyrics));
                    }
                }
            }
        }
        Ok(None)
    }

    /// Best available lyrics: timed YouTube Music -> synced LRCLib -> plain YTM -> plain LRCLib.
    pub async fn best_lyrics(
        &self,
        browse_id: Option<&str>,
        title: &str,
        artist: &str,
        album: Option<&str>,
        duration: Option<f64>,
    ) -> Result<Option<Lyrics>, YtmError> {
        let mut ytm_plain: Option<Lyrics> = None;
        if let Some(id) = browse_id {
            if let Ok(Some(found)) = self.ytm_lyrics(id).await {
                if found.is_synced {
                    return Ok(Some(found));
                }
                ytm_plain = Some(found);
            }
        }
        if let Ok(Some(lrc_found)) = self.lrclib_lyrics(title, artist, album, duration).await {
            if lrc_found.is_synced {
                return Ok(Some(lrc_found));
            }
            if ytm_plain.is_none() {
                return Ok(Some(lrc_found));
            }
        }
        Ok(ytm_plain)
    }

    pub async fn related(&self, browse_id: &str) -> Result<RelatedPage, YtmError> {
        let mut body = Map::new();
        body.insert("browseId".into(), Value::String(browse_id.to_string()));
        let resp = self
            .call("browse", body, &ClientProfile::web_remix())
            .await?;
        Ok(pages::related(&resp))
    }

    pub async fn comments(&self, token: &str) -> Result<CommentsPage, YtmError> {
        let mut body = Map::new();
        body.insert("continuation".into(), Value::String(token.to_string()));
        let resp = self
            .call("next", body, &ClientProfile::web_remix())
            .await?;
        Ok(pages::comments(&resp))
    }

    pub async fn resolve_link_track(&self, video_id: &str) -> Result<Track, YtmError> {
        let mut body = Map::new();
        body.insert("videoId".into(), Value::String(video_id.to_string()));
        let web = self.web_config().await;
        let req = Self::inner_tube_request(
            "player",
            body,
            &ClientProfile::vision_os(),
            &web,
            &self.context,
        );
        let resp = self.send_json(req).await?;
        let details = &resp["videoDetails"];
        let title = details["title"]
            .as_str()
            .filter(|s| !s.is_empty())
            .ok_or_else(|| YtmError::Unplayable("Track metadata unavailable".into()))?
            .to_string();
        let author = details["author"]
            .as_str()
            .filter(|s| !s.is_empty())
            .map(|name| {
                vec![crate::models::BrowseLink {
                    name: name.to_string(),
                    browse_id: details["channelId"].as_str().map(str::to_string),
                }]
            })
            .unwrap_or_default();
        let duration = details["lengthSeconds"]
            .as_str()
            .and_then(|s| s.parse::<f64>().ok());
        let thumbnails = pages::thumbnail_list(&details["thumbnail"]["thumbnails"]);
        Ok(Track {
            video_id: video_id.to_string(),
            title,
            artists: author,
            album: None,
            duration,
            thumbnails,
            is_explicit: false,
            is_video: false,
            set_video_id: None,
            note: None,
            plays: None,
        })
    }

    pub fn parse_youtube_url(input: &str) -> Option<YouTubeLinkTarget> {
        let parsed = url::Url::parse(input.trim()).ok()?;
        let host = parsed.host_str()?.to_lowercase();
        let is_yt = host == "youtu.be"
            || host == "youtube.com"
            || host.ends_with(".youtube.com");
        if !is_yt {
            return None;
        }
        let mut video_id: Option<String> = None;
        let mut list_id: Option<String> = None;
        let mut start_secs: Option<f64> = None;

        if host == "youtu.be" {
            if let Some(seg) = parsed.path_segments().and_then(|mut s| s.next()) {
                if !seg.is_empty() {
                    video_id = Some(seg.to_string());
                }
            }
        } else if let Some(path_v) = parsed.path().strip_prefix("/shorts/") {
            let seg = path_v.split('/').next().unwrap_or("");
            if !seg.is_empty() {
                video_id = Some(seg.to_string());
            }
        }

        for (k, v) in parsed.query_pairs() {
            if k == "v" && !v.is_empty() && video_id.is_none() {
                video_id = Some(v.into_owned());
            } else if k == "list" && !v.is_empty() {
                list_id = Some(v.into_owned());
            } else if (k == "t" || k == "start") && start_secs.is_none() {
                let raw = v.trim_end_matches('s');
                if let Ok(sec) = raw.parse::<f64>() {
                    start_secs = Some(sec);
                }
            }
        }
        if video_id.is_none() && list_id.is_none() {
            return None;
        }
        Some(YouTubeLinkTarget {
            video_id,
            list_id,
            start_secs,
        })
    }

    pub fn inner_tube_request(
        endpoint: &str,
        mut body: Map<String, Value>,
        profile: &ClientProfile,
        web: &WebConfig,
        context: &RequestContext,
    ) -> InnerTubeRequestSpec {
        let version = if profile.name == ClientProfile::web_remix().name {
            web.version.as_str()
        } else {
            profile.version
        };

        let mut client = Map::new();
        for (k, v) in &profile.device {
            client.insert((*k).to_string(), v.clone());
        }
        client.insert("clientName".into(), Value::String(profile.name.into()));
        client.insert("clientVersion".into(), Value::String(version.into()));
        client.insert("hl".into(), Value::String(context.hl.clone()));
        client.insert("gl".into(), Value::String(context.gl.clone()));
        client.insert("timeZone".into(), Value::String(context.time_zone.clone()));
        client.insert(
            "utcOffsetMinutes".into(),
            Value::Number(context.utc_offset_minutes.into()),
        );
        client.insert("platform".into(), Value::String("DESKTOP".into()));
        if !web.visitor_data.is_empty() {
            client.insert("visitorData".into(), Value::String(web.visitor_data.clone()));
        }

        let ctx_val = if context.restricted {
            json!({
                "client": Value::Object(client),
                "user": { "enableSafetyMode": true }
            })
        } else {
            json!({ "client": Value::Object(client) })
        };
        body.insert("context".into(), ctx_val);

        let origin = profile.origin;
        let url = format!("{origin}/youtubei/v1/{endpoint}?prettyPrint=false");
        let mut headers = vec![
            ("Content-Type".into(), "application/json".into()),
            ("User-Agent".into(), profile.user_agent.into()),
            ("X-YouTube-Client-Name".into(), profile.id.to_string()),
            ("X-YouTube-Client-Version".into(), version.into()),
            ("Origin".into(), origin.into()),
            ("X-Origin".into(), origin.into()),
            ("Referer".into(), format!("{origin}/")),
            ("Cookie".into(), ClientProfile::CONSENT_COOKIE.into()),
        ];
        if !web.visitor_data.is_empty() {
            headers.push(("X-Goog-Visitor-Id".into(), web.visitor_data.clone()));
        }

        InnerTubeRequestSpec {
            url,
            headers,
            body: Value::Object(body),
        }
    }

    pub async fn web_config(&self) -> WebConfig {
        let now = unix_now();
        {
            let guard = self.state.lock().await;
            if let Some(ref web) = guard.web {
                if now - web.fetched_at_unix < WEB_CONFIG_TTL_SECS {
                    return web.clone();
                }
            }
        }
        let auth = self.current_auth().await;
        let cookie = match auth {
            Some(ref s) => Some(s.cookie_header().await),
            None => None,
        };
        let fresh = Self::scrape_web_config(&self.http, cookie.as_deref(), auth.as_ref()).await;
        let mut guard = self.state.lock().await;
        guard.web = Some(fresh.clone());
        fresh
    }

    pub async fn anonymous_visitor_data(&self) -> String {
        if !self.is_signed_in().await {
            return self.web_config().await.visitor_data;
        }
        let now = unix_now();
        {
            let guard = self.state.lock().await;
            if let Some(ref anon) = guard.anonymous_web {
                if now - anon.fetched_at_unix < WEB_CONFIG_TTL_SECS {
                    return anon.visitor_data.clone();
                }
            }
        }
        let fresh = Self::scrape_web_config(&self.http, None, None).await;
        let visitor = fresh.visitor_data.clone();
        self.state.lock().await.anonymous_web = Some(fresh);
        visitor
    }

    pub(crate) async fn get_cut_off(&self, client_name: &str) -> Option<bool> {
        self.state.lock().await.cut_off.get(client_name).copied()
    }

    pub(crate) async fn set_cut_off(&self, client_name: &str, value: bool) {
        self.state
            .lock()
            .await
            .cut_off
            .insert(client_name.to_string(), value);
    }

    pub async fn file_refused(&self) {
        let mut guard = self.state.lock().await;
        if guard.renewed_visitor {
            guard
                .cut_off
                .insert(ClientProfile::vision_os().name.into(), true);
            guard
                .cut_off
                .insert(ClientProfile::ios_producer().name.into(), true);
        } else {
            guard.renewed_visitor = true;
            guard.anonymous_web = None;
            guard.web = None;
            guard.cut_off.remove(ClientProfile::vision_os().name);
            guard.cut_off.remove(ClientProfile::ios_producer().name);
        }
    }

    pub async fn scrape_web_config(
        http: &Client,
        cookie: Option<&str>,
        auth: Option<&Arc<YouTubeSession>>,
    ) -> WebConfig {
        let res = http
            .get(ClientProfile::MUSIC_ORIGIN)
            .header("User-Agent", ClientProfile::SAFARI_UA)
            .header("Cookie", cookie.unwrap_or(ClientProfile::CONSENT_COOKIE))
            .send()
            .await;

        if let Ok(resp) = res {
            if let Some(session) = auth {
                session.received_headers(resp.headers()).await;
            }
            if resp.status().as_u16() == 200 {
                if let Ok(html) = resp.text().await {
                    if let Some(web) = Self::parse_web_config(&html) {
                        return web;
                    }
                }
            }
        }

        let retry_at = unix_now() + WEB_CONFIG_RETRY_SECS - WEB_CONFIG_TTL_SECS;
        WebConfig {
            version: ClientProfile::web_remix().version.to_string(),
            visitor_data: String::new(),
            fetched_at_unix: retry_at,
        }
    }

    pub fn parse_web_config(html: &str) -> Option<WebConfig> {
        fn extract(html: &str, key: &str) -> Option<String> {
            let needle = format!("\"{key}\":\"");
            let idx = html.find(&needle)?;
            let rest = &html[idx + needle.len()..];
            let end = rest.find('"')?;
            let val = &rest[..end];
            if val.is_empty() {
                None
            } else {
                Some(val.to_string())
            }
        }
        let visitor = extract(html, "VISITOR_DATA")?;
        let version = extract(html, "INNERTUBE_CLIENT_VERSION")
            .or_else(|| extract(html, "INNERTUBE_CONTEXT_CLIENT_VERSION"))
            .unwrap_or_else(|| ClientProfile::web_remix().version.to_string());
        Some(WebConfig {
            version,
            visitor_data: visitor,
            fetched_at_unix: unix_now(),
        })
    }
}

pub(crate) fn unix_now() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs() as i64)
        .unwrap_or(0)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn ytcfg_parses_visitor_and_version() {
        let html = r#"<script>ytcfg.set({"INNERTUBE_CLIENT_VERSION":"1.20261130.07.00","VISITOR_DATA":"Cgt4eXo%3D"});"#;
        let web = YtmClient::parse_web_config(html).expect("parses ytcfg");
        assert_eq!(web.version, "1.20261130.07.00");
        assert_eq!(web.visitor_data, "Cgt4eXo%3D");
        assert!(YtmClient::parse_web_config("<html>consent page</html>").is_none());
    }

    #[test]
    fn inner_tube_request_builds_expected_headers_and_body() {
        let web = WebConfig {
            version: "1.2".into(),
            visitor_data: "VD".into(),
            fetched_at_unix: 0,
        };
        let ctx = RequestContext {
            hl: "en".into(),
            gl: "US".into(),
            time_zone: "GMT".into(),
            utc_offset_minutes: 0,
            restricted: false,
        };
        let mut body = Map::new();
        body.insert("query".into(), Value::String("q".into()));
        let req = YtmClient::inner_tube_request(
            "search",
            body,
            &ClientProfile::web_remix(),
            &web,
            &ctx,
        );
        assert_eq!(
            req.url,
            "https://music.youtube.com/youtubei/v1/search?prettyPrint=false"
        );
        let header = |name: &str| {
            req.headers
                .iter()
                .find(|(k, _)| k == name)
                .map(|(_, v)| v.as_str())
        };
        assert_eq!(header("Cookie"), Some("SOCS=CAISAiAD"));
        assert_eq!(header("X-YouTube-Client-Name"), Some("67"));
        assert_eq!(header("X-YouTube-Client-Version"), Some("1.2"));
        assert_eq!(header("X-Goog-Visitor-Id"), Some("VD"));
        assert_eq!(header("X-Origin"), Some("https://music.youtube.com"));

        assert_eq!(req.body["query"], "q");
        let client = &req.body["context"]["client"];
        assert_eq!(client["clientName"], "WEB_REMIX");
        assert_eq!(client["hl"], "en");
        assert_eq!(client["gl"], "US");
        assert_eq!(client["timeZone"], "GMT");
        assert_eq!(client["utcOffsetMinutes"], 0);
    }

    #[tokio::test]
    async fn signed_out_client_rejects_account_calls() {
        let client = YtmClient::default();
        assert_eq!(client.account().await, Err(YtmError::SignedOut));
        assert_eq!(client.liked_songs().await, Err(YtmError::SignedOut));
        assert_eq!(
            client.library(LibrarySection::Albums, None).await,
            Err(YtmError::SignedOut)
        );
    }

    #[tokio::test]
    async fn fetch_image_data_url_rejects_non_https() {
        let client = YtmClient::default();
        assert!(client.fetch_image_data_url("http://example.com/a.jpg").await.is_err());
        assert!(client.fetch_image_data_url("not-a-url").await.is_err());
    }

    #[test]
    fn parses_youtube_urls_and_timestamps() {
        let short = YtmClient::parse_youtube_url("https://youtu.be/dQw4w9WgXcQ?t=47s")
            .expect("youtu.be");
        assert_eq!(short.video_id.as_deref(), Some("dQw4w9WgXcQ"));
        assert_eq!(short.start_secs, Some(47.0));

        let music = YtmClient::parse_youtube_url("https://music.youtube.com/watch?v=abc123&list=PLxyz")
            .expect("music link");
        assert_eq!(music.video_id.as_deref(), Some("abc123"));
        assert_eq!(music.list_id.as_deref(), Some("PLxyz"));

        assert!(YtmClient::parse_youtube_url("not a link").is_none());
    }
}
