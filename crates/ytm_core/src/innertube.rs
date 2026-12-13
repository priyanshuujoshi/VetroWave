use std::collections::HashMap;
use std::time::{Duration, SystemTime, UNIX_EPOCH};

use base64::engine::general_purpose::STANDARD;
use base64::Engine;
use reqwest::Client;
use serde_json::{json, Map, Value};
use tokio::sync::Mutex;

use crate::error::YtmError;
use crate::models::{
    ArtistPage, BrowsePage, ClientProfile, CollectionPage, HomePage, MoodChip, RequestContext,
    SearchFilter, SearchResults, SearchSuggestions, Track, WebConfig,
};
use crate::pages;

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
}

/// Anonymous InnerTube client (Milestone 2). Cookie-less `reqwest::Client` so tracking
/// cookies never leak across requests.
pub struct YtmClient {
    pub(crate) http: Client,
    pub context: RequestContext,
    state: Mutex<InnerState>,
}

impl Default for YtmClient {
    fn default() -> Self {
        Self::new(RequestContext::default())
    }
}

impl YtmClient {
    pub fn new(context: RequestContext) -> Self {
        let http = Client::builder()
            .timeout(Duration::from_secs(20))
            .build()
            .expect("reqwest client builds");
        Self {
            http,
            context,
            state: Mutex::new(InnerState {
                web: None,
                anonymous_web: None,
                cut_off: HashMap::new(),
                renewed_visitor: false,
            }),
        }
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
        let spec = Self::inner_tube_request(endpoint, body, profile, &web, &self.context);
        self.send_json(spec).await
    }

    pub async fn send_json(&self, spec: InnerTubeRequestSpec) -> Result<Value, YtmError> {
        let mut req = self.http.post(&spec.url).json(&spec.body);
        for (k, v) in &spec.headers {
            req = req.header(k.as_str(), v.as_str());
        }
        let resp = req
            .send()
            .await
            .map_err(|e| YtmError::Transport(e.to_string()))?;
        let status = resp.status().as_u16();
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
        let fresh = Self::scrape_web_config(&self.http, None).await;
        let mut guard = self.state.lock().await;
        guard.web = Some(fresh.clone());
        fresh
    }

    pub async fn anonymous_visitor_data(&self) -> String {
        self.web_config().await.visitor_data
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

    pub async fn scrape_web_config(http: &Client, cookie: Option<&str>) -> WebConfig {
        let res = http
            .get(ClientProfile::MUSIC_ORIGIN)
            .header("User-Agent", ClientProfile::SAFARI_UA)
            .header("Cookie", cookie.unwrap_or(ClientProfile::CONSENT_COOKIE))
            .send()
            .await;

        if let Ok(resp) = res {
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
    async fn fetch_image_data_url_rejects_non_https() {
        let client = YtmClient::default();
        assert!(client.fetch_image_data_url("http://example.com/a.jpg").await.is_err());
        assert!(client.fetch_image_data_url("not-a-url").await.is_err());
    }
}
