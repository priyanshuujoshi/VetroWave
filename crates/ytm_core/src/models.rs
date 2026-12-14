use serde::{Deserialize, Serialize};
use serde_json::Value;

#[derive(Debug, Clone, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Thumbnail {
    pub url: String,
    pub width: u32,
    pub height: u32,
}

/// A name that opens a page: an artist, an album, a channel.
#[derive(Debug, Clone, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BrowseLink {
    pub name: String,
    pub browse_id: Option<String>,
}

/// Anything that plays: a song, a music video, a podcast episode.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Track {
    pub video_id: String,
    pub title: String,
    pub artists: Vec<BrowseLink>,
    pub album: Option<BrowseLink>,
    /// Seconds; None when the list omits duration.
    pub duration: Option<f64>,
    /// Smallest first, as YouTube lists them.
    pub thumbnails: Vec<Thumbnail>,
    pub is_explicit: bool,
    /// Music video or upload (16:9); songs have square art.
    pub is_video: bool,
    pub set_video_id: Option<String>,
    pub note: Option<String>,
    pub plays: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AlbumCard {
    pub browse_id: String,
    pub title: String,
    pub subtitle: String,
    pub artists: Vec<BrowseLink>,
    pub thumbnails: Vec<Thumbnail>,
    pub is_explicit: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PlaylistCard {
    pub browse_id: String,
    pub title: String,
    pub subtitle: String,
    pub thumbnails: Vec<Thumbnail>,
    pub is_editable: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ArtistCard {
    pub browse_id: String,
    pub name: String,
    pub subtitle: String,
    pub thumbnails: Vec<Thumbnail>,
}

#[derive(Debug, Clone, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BrowseButton {
    pub title: String,
    pub browse_id: String,
    pub params: Option<String>,
    pub color: Option<u32>,
    pub icon: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(tag = "kind", content = "value", rename_all = "camelCase")]
pub enum ShelfItem {
    Track(Track),
    Album(AlbumCard),
    Playlist(PlaylistCard),
    Artist(ArtistCard),
    Button(BrowseButton),
}

#[derive(Debug, Clone, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SeeAll {
    pub browse_id: String,
    pub params: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Shelf {
    pub title: Option<String>,
    pub items: Vec<ShelfItem>,
    pub see_all: Option<SeeAll>,
}

#[derive(Debug, Clone, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MoodChip {
    pub title: String,
    pub params: String,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct HomePage {
    pub chips: Vec<MoodChip>,
    pub shelves: Vec<Shelf>,
    pub continuation: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BrowsePage {
    pub title: Option<String>,
    pub shelves: Vec<Shelf>,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CollectionPage {
    pub title: String,
    pub subtitle: String,
    pub artists: Vec<BrowseLink>,
    pub summary: Option<String>,
    pub thumbnails: Vec<Thumbnail>,
    pub is_album: bool,
    pub tracks: Vec<Track>,
    pub continuation: Option<String>,
    pub description: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ArtistPage {
    pub name: String,
    pub banner: Vec<Thumbnail>,
    pub portrait: Vec<Thumbnail>,
    pub shelves: Vec<Shelf>,
    pub songs_playlist: Option<String>,
    pub audience: Option<String>,
    pub channel_id: Option<String>,
    pub subscribers: Option<String>,
    pub bio: Option<String>,
    pub views: Option<String>,
    pub is_channel: bool,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub enum SearchFilter {
    Songs,
    Videos,
    Albums,
    Artists,
    Playlists,
    Podcasts,
}

impl SearchFilter {
    pub fn params(self) -> &'static str {
        match self {
            SearchFilter::Songs => "EgWKAQIIAWoQEAMQBBAJEAoQBRAREBAQFQ%3D%3D",
            SearchFilter::Videos => "EgWKAQIQAWoQEAMQBBAJEAoQBRAREBAQFQ%3D%3D",
            SearchFilter::Albums => "EgWKAQIYAWoQEAMQBBAJEAoQBRAREBAQFQ%3D%3D",
            SearchFilter::Artists => "EgWKAQIgAWoQEAMQBBAJEAoQBRAREBAQFQ%3D%3D",
            SearchFilter::Playlists => "EgeKAQQoAEABahIQAxAEEAkQDhAKEAUQERAQEBU%3D",
            SearchFilter::Podcasts => "EgWKAQJQAWoQEAMQBBAJEAoQBRAREBAQFQ%3D%3D",
        }
    }
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SearchResults {
    pub top_result: Option<ShelfItem>,
    pub sections: Vec<Shelf>,
    pub continuation: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SearchSuggestions {
    pub queries: Vec<String>,
    pub hits: Vec<ShelfItem>,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ResolvedStream {
    pub url: String,
    pub is_live: bool,
    pub is_hls: bool,
    pub mime_type: String,
    pub bitrate: Option<i64>,
    pub content_length: Option<i64>,
    pub duration: Option<f64>,
    pub loudness_db: Option<f64>,
    /// Unix timestamp in seconds when the signed URL expires.
    pub expires_at: Option<i64>,
    pub hls_url: Option<String>,
    pub user_agent: String,
    pub tracking: Option<PlaybackTracking>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PlaybackTracking {
    pub playback_url: String,
    pub watchtime_url: Option<String>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub enum Rating {
    Like,
    Dislike,
    Indifferent,
}

impl Rating {
    pub fn endpoint_suffix(self) -> &'static str {
        match self {
            Rating::Like => "like",
            Rating::Dislike => "dislike",
            Rating::Indifferent => "removelike",
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AccountInfo {
    pub name: String,
    pub handle: Option<String>,
    pub photo: Option<String>,
    pub is_premium: Option<bool>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BrandChannel {
    pub page_id: String,
    pub name: String,
    pub handle: Option<String>,
    pub photo: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AccountList {
    pub account_id: Option<String>,
    pub channels: Vec<BrandChannel>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub enum LibrarySection {
    Albums,
    Artists,
    Playlists,
}

impl LibrarySection {
    pub fn browse_id(self) -> &'static str {
        match self {
            LibrarySection::Albums => "FEmusic_liked_albums",
            LibrarySection::Artists => "FEmusic_library_corpus_track_artists",
            LibrarySection::Playlists => "FEmusic_liked_playlists",
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LibrarySort {
    pub title: String,
    pub token: String,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LibraryPage {
    pub items: Vec<ShelfItem>,
    pub sorts: Vec<LibrarySort>,
    pub sort: Option<LibrarySort>,
    pub continuation: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct HistoryItem {
    pub track: Track,
    pub feedback_token: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct HistorySection {
    pub title: String,
    pub items: Vec<HistoryItem>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum PlaylistPrivacy {
    Public,
    Unlisted,
    Private,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct WatchNext {
    pub lyrics_id: Option<String>,
    pub related_id: Option<String>,
    pub comments_token: Option<String>,
    pub queue: Vec<Track>,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LyricsLine {
    pub text: String,
    pub start: Option<f64>,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Lyrics {
    pub lines: Vec<LyricsLine>,
    pub source: Option<String>,
    pub is_synced: bool,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RelatedPage {
    pub shelves: Vec<Shelf>,
    pub about: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CommentItem {
    pub id: String,
    pub author: String,
    pub author_photo: Option<String>,
    pub text: String,
    pub published: Option<String>,
    pub likes: Option<String>,
    pub reply_count: Option<String>,
    pub is_hearted: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CommentsPage {
    pub count: Option<String>,
    pub comments: Vec<CommentItem>,
    pub continuation: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct YouTubeLinkTarget {
    pub video_id: Option<String>,
    pub list_id: Option<String>,
    pub start_secs: Option<f64>,
}

impl ResolvedStream {
    pub fn codec_label(&self) -> &'static str {
        if self.is_hls {
            "HLS"
        } else if self.mime_type.contains("opus") || self.mime_type.contains("webm") {
            "Opus"
        } else {
            "AAC"
        }
    }
}

/// InnerTube client profile matching yt-dlp / ytms protocol facts.
#[derive(Debug, Clone)]
pub struct ClientProfile {
    pub name: &'static str,
    pub id: u32,
    pub version: &'static str,
    pub user_agent: &'static str,
    pub device: Vec<(&'static str, Value)>,
    pub origin: &'static str,
}

impl ClientProfile {
    pub const MUSIC_ORIGIN: &'static str = "https://music.youtube.com";
    pub const YOUTUBE_ORIGIN: &'static str = "https://www.youtube.com";
    pub const SAFARI_UA: &'static str =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15";
    pub const CONSENT_COOKIE: &'static str = "SOCS=CAISAiAD";

    pub fn web_remix() -> Self {
        Self {
            name: "WEB_REMIX",
            id: 67,
            version: "1.20261130.07.00",
            user_agent: Self::SAFARI_UA,
            device: vec![],
            origin: Self::MUSIC_ORIGIN,
        }
    }

    pub fn web() -> Self {
        Self {
            name: "WEB",
            id: 1,
            version: "2.20260708.00.00",
            user_agent: Self::SAFARI_UA,
            device: vec![],
            origin: Self::YOUTUBE_ORIGIN,
        }
    }

    pub fn vision_os() -> Self {
        Self {
            name: "VISIONOS",
            id: 101,
            version: "1.02",
            user_agent: "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15",
            device: vec![
                ("deviceMake", Value::String("Apple".into())),
                ("deviceModel", Value::String("RealityDevice17,1".into())),
                ("osName", Value::String("visionOS".into())),
                ("osVersion", Value::String("26.5.23O471".into())),
            ],
            origin: Self::YOUTUBE_ORIGIN,
        }
    }

    pub fn ios_producer() -> Self {
        Self {
            name: "IOS_PRODUCER",
            id: 92,
            version: "0.147.945",
            user_agent: "com.google.ios.youtubeproducer/0.147.945 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
            device: vec![
                ("deviceMake", Value::String("Apple".into())),
                ("deviceModel", Value::String("iPhone16,2".into())),
                ("osName", Value::String("iPhone".into())),
                ("osVersion", Value::String("18.3.2.22D82".into())),
            ],
            origin: Self::YOUTUBE_ORIGIN,
        }
    }

    pub fn android_music() -> Self {
        Self {
            name: "ANDROID_MUSIC",
            id: 21,
            version: "7.27.52",
            user_agent: "com.google.android.apps.youtube.music/7.27.52 (Linux; U; Android 11) gzip",
            device: vec![
                ("androidSdkVersion", Value::Number(30.into())),
                ("osName", Value::String("Android".into())),
                ("osVersion", Value::String("11".into())),
            ],
            origin: Self::MUSIC_ORIGIN,
        }
    }
}

#[derive(Debug, Clone)]
pub struct RequestContext {
    pub hl: String,
    pub gl: String,
    pub time_zone: String,
    pub utc_offset_minutes: i32,
    pub restricted: bool,
}

impl Default for RequestContext {
    fn default() -> Self {
        let offset_secs = chrono::Local::now().offset().local_minus_utc();
        Self {
            hl: "en".to_string(),
            gl: "US".to_string(),
            time_zone: "UTC".to_string(),
            utc_offset_minutes: offset_secs / 60,
            restricted: false,
        }
    }
}

#[derive(Debug, Clone)]
pub struct WebConfig {
    pub version: String,
    pub visitor_data: String,
    pub fetched_at_unix: i64,
}
