use base64::engine::general_purpose::URL_SAFE_NO_PAD;
use base64::Engine;
use serde_json::{json, Map, Value};
use url::Url;

use crate::error::YtmError;
use crate::innertube::{InnerTubeRequestSpec, YtmClient};
use crate::models::{ClientProfile, ResolvedStream};
use crate::pages;

/// googlevideo refuses visionOS file bytes past 1 MiB on networks in the PO-token experiment.
pub const CUT_OFF_OFFSET: i64 = 1 << 20;

impl YtmClient {
    /// Resolves a playable anonymous stream (visionOS -> iOS Producer for Made for Kids).
    /// Prefers Opus (itag 251) when `opus` is true, falling back to AAC (itag 140) and HLS.
    pub async fn resolve_anonymous_stream(
        &self,
        video_id: &str,
        opus: bool,
    ) -> Result<ResolvedStream, YtmError> {
        let visitor_data = self.anonymous_visitor_data().await;
        match self
            .player(video_id, &ClientProfile::vision_os(), &visitor_data)
            .await
        {
            Ok(player) => {
                self.stream_from_player(&player, &ClientProfile::vision_os(), opus)
                    .await
            }
            Err(YtmError::Unplayable(reason)) => {
                let ios = ClientProfile::ios_producer();
                if let Ok(player) = self.player(video_id, &ios, &visitor_data).await {
                    if let Ok(stream) = self.stream_from_player(&player, &ios, opus).await {
                        return Ok(stream);
                    }
                }
                Err(YtmError::Unplayable(reason))
            }
            Err(e) => Err(e),
        }
    }

    pub async fn player(
        &self,
        video_id: &str,
        profile: &ClientProfile,
        visitor_data: &str,
    ) -> Result<Value, YtmError> {
        let mut client = Map::new();
        for (k, v) in &profile.device {
            client.insert((*k).to_string(), v.clone());
        }
        client.insert("clientName".into(), Value::String(profile.name.into()));
        client.insert("clientVersion".into(), Value::String(profile.version.into()));
        client.insert("userAgent".into(), Value::String(profile.user_agent.into()));
        client.insert("hl".into(), Value::String("en".into()));
        client.insert("gl".into(), Value::String(self.context.gl.clone()));
        if !visitor_data.is_empty() {
            client.insert("visitorData".into(), Value::String(visitor_data.into()));
        }

        let body = json!({
            "context": { "client": Value::Object(client) },
            "videoId": video_id,
            "contentCheckOk": true,
            "racyCheckOk": true,
        });

        let mut headers = vec![
            ("Content-Type".into(), "application/json".into()),
            ("User-Agent".into(), profile.user_agent.into()),
            ("X-YouTube-Client-Name".into(), profile.id.to_string()),
            ("X-YouTube-Client-Version".into(), profile.version.into()),
            ("Origin".into(), ClientProfile::YOUTUBE_ORIGIN.into()),
        ];
        if !visitor_data.is_empty() {
            headers.push(("X-Goog-Visitor-Id".into(), visitor_data.into()));
        }

        let spec = InnerTubeRequestSpec {
            url: "https://www.youtube.com/youtubei/v1/player?prettyPrint=false".into(),
            headers,
            body,
        };
        let response = self.send_json(spec).await?;
        if let Some(err) = Self::playability_error(&response["playabilityStatus"]) {
            return Err(err);
        }
        Ok(response)
    }

    pub async fn stream_from_player(
        &self,
        player: &Value,
        client: &ClientProfile,
        opus: bool,
    ) -> Result<ResolvedStream, YtmError> {
        let hls = Self::hls_stream(player, client);
        if Self::is_live(player) {
            let mut stream = hls.ok_or(YtmError::NoAudioStream)?;
            stream.is_live = true;
            return Ok(stream);
        }

        // Try Opus (itag 251) first when requested; if cut off, try AAC (itag 140), else HLS.
        let opus_candidate = if opus {
            Self::file_stream_itag(player, 251, client)
        } else {
            None
        };
        let aac_candidate = Self::file_stream(player, client);

        if let Some(opus_stream) = opus_candidate {
            if !self.is_cut_off(&opus_stream, client, CUT_OFF_OFFSET).await {
                return Ok(opus_stream);
            }
            if let Some(aac_stream) = aac_candidate {
                if !self.is_cut_off(&aac_stream, client, CUT_OFF_OFFSET).await {
                    return Ok(aac_stream);
                }
            }
            return hls.ok_or(YtmError::NoAudioStream);
        }

        let Some(file) = aac_candidate else {
            return hls.ok_or(YtmError::NoAudioStream);
        };
        if let Some(hls_stream) = hls {
            if self.is_cut_off(&file, client, CUT_OFF_OFFSET).await {
                return Ok(hls_stream);
            }
        }
        Ok(file)
    }

    pub async fn is_cut_off(
        &self,
        file: &ResolvedStream,
        client: &ClientProfile,
        offset: i64,
    ) -> bool {
        let Some(length) = file.content_length else {
            return false;
        };
        if length <= CUT_OFF_OFFSET {
            return false;
        }
        if let Some(known) = self.get_cut_off(client.name).await {
            return known;
        }
        let range = format!("bytes={offset}-{}", offset + 1023);
        let resp = self
            .http
            .get(&file.url)
            .header("User-Agent", client.user_agent)
            .header("Range", range)
            .send()
            .await;

        let Ok(r) = resp else {
            return false;
        };
        let status = r.status().as_u16();
        if status == 403 {
            self.set_cut_off(client.name, true).await;
            true
        } else if (200..300).contains(&status) {
            self.set_cut_off(client.name, false).await;
            false
        } else {
            false
        }
    }

    pub fn file_stream(player: &Value, client: &ClientProfile) -> Option<ResolvedStream> {
        Self::file_stream_itag(player, 140, client)
    }

    pub fn file_stream_itag(
        player: &Value,
        itag: i64,
        client: &ClientProfile,
    ) -> Option<ResolvedStream> {
        let f = Self::audio_format(player, itag)?;
        let url = f["url"].as_str().filter(|s| !s.is_empty())?;
        Some(Self::build_file_stream(f, url, player, client))
    }

    pub fn audio_format(player: &Value, itag: i64) -> Option<&Value> {
        let formats: Vec<&Value> = player["streamingData"]["adaptiveFormats"]
            .as_array()?
            .iter()
            .filter(|f| f["itag"].as_i64() == Some(itag))
            .collect();

        formats
            .iter()
            .copied()
            .find(|f| Self::is_original_track(f))
            .or_else(|| {
                formats
                    .iter()
                    .copied()
                    .find(|f| f["audioTrack"]["audioIsDefault"].as_bool() == Some(true))
            })
            .or_else(|| formats.first().copied())
    }

    fn build_file_stream(
        f: &Value,
        url: &str,
        player: &Value,
        client: &ClientProfile,
    ) -> ResolvedStream {
        let content_length = f["contentLength"].as_str().and_then(|s| s.parse().ok());
        let duration = f["approxDurationMs"]
            .as_str()
            .and_then(|s| s.parse::<f64>().ok())
            .or_else(|| f["approxDurationMs"].as_f64())
            .map(|ms| ms / 1000.0)
            .or_else(|| {
                player["videoDetails"]["lengthSeconds"]
                    .as_str()
                    .and_then(|s| s.parse::<f64>().ok())
            })
            .or_else(|| player["videoDetails"]["lengthSeconds"].as_f64());

        ResolvedStream {
            url: url.to_string(),
            is_live: false,
            is_hls: false,
            mime_type: f["mimeType"].as_str().unwrap_or("audio/mp4").to_string(),
            bitrate: f["averageBitrate"]
                .as_i64()
                .or_else(|| f["bitrate"].as_i64()),
            content_length,
            duration,
            loudness_db: f["loudnessDb"]
                .as_f64()
                .or_else(|| Self::track_loudness(player)),
            expires_at: Self::expiry(url),
            hls_url: Self::hls_url(player),
            user_agent: client.user_agent.to_string(),
        }
    }

    pub fn hls_stream(player: &Value, client: &ClientProfile) -> Option<ResolvedStream> {
        let url = Self::hls_url(player)?;
        let duration = player["videoDetails"]["lengthSeconds"]
            .as_str()
            .and_then(|s| s.parse::<f64>().ok())
            .or_else(|| player["videoDetails"]["lengthSeconds"].as_f64());
        Some(ResolvedStream {
            url: url.clone(),
            is_live: false,
            is_hls: true,
            mime_type: "application/vnd.apple.mpegurl".into(),
            bitrate: None,
            content_length: None,
            duration,
            loudness_db: Self::track_loudness(player),
            expires_at: Self::expiry(&url),
            hls_url: Some(url),
            user_agent: client.user_agent.to_string(),
        })
    }

    pub fn is_live(player: &Value) -> bool {
        player["videoDetails"]["isLive"].as_bool() == Some(true)
    }

    pub fn hls_url(player: &Value) -> Option<String> {
        player["streamingData"]["hlsManifestUrl"]
            .as_str()
            .filter(|s| !s.is_empty())
            .map(str::to_string)
    }

    pub fn is_original_track(format: &Value) -> bool {
        let Some(raw) = format["xtags"].as_str() else {
            return false;
        };
        let b64 = raw.trim_end_matches('=');
        let Ok(bytes) = URL_SAFE_NO_PAD.decode(b64) else {
            return false;
        };
        bytes.windows(b"original".len()).any(|w| w == b"original")
    }

    pub fn track_loudness(player: &Value) -> Option<f64> {
        let config = &player["playerConfig"]["audioConfig"];
        if let Some(db) = config["loudnessDb"].as_f64() {
            return Some(db);
        }
        let track = config["trackAbsoluteLoudnessLkfs"]
            .as_f64()
            .or_else(|| config["perceptualLoudnessDb"].as_f64())?;
        let target = config["loudnessTargetLkfs"].as_f64().unwrap_or(-14.0);
        Some(track - target)
    }

    pub fn expiry(raw_url: &str) -> Option<i64> {
        let url = Url::parse(raw_url).ok()?;
        if let Some((_, val)) = url.query_pairs().find(|(k, _)| k == "expire") {
            if let Ok(ts) = val.parse::<i64>() {
                return Some(ts);
            }
        }
        let mut segments = url.path_segments()?;
        while let Some(seg) = segments.next() {
            if seg == "expire" {
                if let Some(next) = segments.next() {
                    if let Ok(ts) = next.parse::<i64>() {
                        return Some(ts);
                    }
                }
            }
        }
        None
    }

    pub fn playability_error(status: &Value) -> Option<YtmError> {
        let code = status["status"].as_str().unwrap_or("UNPLAYABLE");
        if code == "OK" {
            return None;
        }
        let reason = status["reason"]
            .as_str()
            .map(str::to_string)
            .or_else(|| pages::text(&status["errorScreen"]["playerErrorMessageRenderer"]["reason"]))
            .unwrap_or_else(|| code.to_string());
        let lower = reason.to_lowercase();
        if code.starts_with("AGE_")
            || ["your age", "age-restricted", "inappropriate"]
                .iter()
                .any(|p| lower.contains(p))
        {
            return Some(YtmError::AgeRestricted(reason));
        }
        if lower.contains("premium") {
            return Some(YtmError::PremiumOnly(reason));
        }
        if code == "LOGIN_REQUIRED" {
            return Some(YtmError::LoginRequired(reason));
        }
        Some(YtmError::Unplayable(reason))
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::path::PathBuf;

    fn fixture(name: &str) -> Value {
        let mut path = PathBuf::from(env!("CARGO_MANIFEST_DIR"));
        path.push("../../reference/Tests/YTMKitTests/Fixtures");
        path.push(format!("{name}.json"));
        let raw = std::fs::read_to_string(&path).expect("read fixture");
        serde_json::from_str(&raw).expect("parse fixture")
    }

    #[test]
    fn vision_os_file_from_fixture() {
        let player = fixture("player_visionos");
        let file = YtmClient::file_stream(&player, &ClientProfile::vision_os()).expect("itag 140");
        assert!(!file.is_hls);
        let parsed = Url::parse(&file.url).unwrap();
        let itag = parsed
            .query_pairs()
            .find(|(k, _)| k == "itag")
            .map(|(_, v)| v.to_string());
        assert_eq!(itag.as_deref(), Some("140"));
        assert!(file.mime_type.starts_with("audio/mp4"));
        assert_eq!(file.bitrate, Some(129_532));
        assert_eq!(file.content_length, Some(5_736_965));
        assert_eq!(file.duration, Some(354.319));
        assert_eq!(file.loudness_db, Some(2.12));
        assert_eq!(file.expires_at, Some(1_796_591_652));
        assert!(file.hls_url.is_some());
    }

    #[test]
    fn hls_fallback_from_fixture() {
        let player = fixture("player_visionos");
        let hls = YtmClient::hls_stream(&player, &ClientProfile::vision_os()).expect("hls");
        assert!(hls.is_hls);
        assert_eq!(hls.duration, Some(354.0));
        assert_eq!(hls.expires_at, Some(1_796_591_652));
        assert!((hls.loudness_db.unwrap_or(0.0) - 2.12).abs() < 0.001);
    }

    #[tokio::test]
    async fn live_streams_play_over_hls() {
        let player = json!({
            "videoDetails": { "isLive": true },
            "streamingData": {
                "adaptiveFormats": [{ "itag": 140, "url": "https://example.com/140", "mimeType": "audio/mp4" }],
                "hlsManifestUrl": "https://example.com/live.m3u8",
            }
        });
        assert!(YtmClient::is_live(&player));
        let client = YtmClient::default();
        let stream = client
            .stream_from_player(&player, &ClientProfile::vision_os(), false)
            .await
            .expect("live hls");
        assert!(stream.is_hls);
        assert!(stream.url.ends_with("live.m3u8"));
    }

    #[tokio::test]
    async fn refused_files_fall_back_to_hls() {
        let player = json!({
            "streamingData": {
                "adaptiveFormats": [{
                    "itag": 140,
                    "url": "https://example.com/140",
                    "mimeType": "audio/mp4",
                    "contentLength": "5000000"
                }],
                "hlsManifestUrl": "https://example.com/song.m3u8",
            }
        });
        let client = YtmClient::default();
        client.file_refused().await;
        assert!(client
            .get_cut_off(ClientProfile::vision_os().name)
            .await
            .is_none());
        client.file_refused().await;
        let stream = client
            .stream_from_player(&player, &ClientProfile::vision_os(), true)
            .await
            .expect("hls fallback");
        assert!(stream.is_hls);
        assert!(stream.url.ends_with("song.m3u8"));
    }

    #[test]
    fn playability_refusals() {
        let err = |status: &str, reason: &str| {
            YtmClient::playability_error(&json!({ "status": status, "reason": reason }))
        };
        assert_eq!(YtmClient::playability_error(&json!({ "status": "OK" })), None);
        assert_eq!(
            err("LOGIN_REQUIRED", "Sign in to confirm your age"),
            Some(YtmError::AgeRestricted("Sign in to confirm your age".into()))
        );
        assert_eq!(
            err("AGE_VERIFICATION_REQUIRED", "x"),
            Some(YtmError::AgeRestricted("x".into()))
        );
        let bot = "Sign in to confirm you’re not a bot";
        assert_eq!(
            err("LOGIN_REQUIRED", bot),
            Some(YtmError::LoginRequired(bot.into()))
        );
        assert_eq!(
            err("UNPLAYABLE", "Music Premium members only"),
            Some(YtmError::PremiumOnly("Music Premium members only".into()))
        );
        assert_eq!(
            err("ERROR", "This video is unavailable"),
            Some(YtmError::Unplayable("This video is unavailable".into()))
        );
    }

    #[test]
    fn original_audio_track_detection() {
        assert!(!YtmClient::is_original_track(
            &json!({ "xtags": "Cg8KBWFjb250EgZkdWJiZWQKCgoEbGFuZxICYXI" })
        ));
        assert!(YtmClient::is_original_track(
            &json!({ "xtags": "ChEKBWFjb250EghvcmlnaW5hbAoNCgRsYW5nEgVlbi1VUw" })
        ));
    }
}
