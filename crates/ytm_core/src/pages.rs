use serde_json::Value;

use crate::models::{
    AccountInfo, AccountList, AlbumCard, ArtistCard, ArtistPage, BrandChannel, BrowseButton,
    BrowseLink, BrowsePage, CollectionPage, CommentItem, CommentsPage, HistoryItem, HistorySection,
    HomePage, LibraryPage, LibrarySort, Lyrics, LyricsLine, MoodChip, PlaylistCard, RelatedPage,
    SearchResults, SearchSuggestions, SeeAll, Shelf, ShelfItem, Thumbnail, Track, WatchNext,
};

fn as_array(v: &Value) -> &[Value] {
    v.as_array().map(Vec::as_slice).unwrap_or(&[])
}

/// InnerTube renderers -> typed models. Every reader is defensive: unknown or incomplete
/// renderers are skipped so a page returns partial results rather than failing.
pub fn home(v: &Value) -> HomePage {
    let tab = &v["contents"]["singleColumnBrowseResultsRenderer"]["tabs"][0]["tabRenderer"];
    let list = &tab["content"]["sectionListRenderer"];
    let chips = as_array(&list["header"]["chipCloudRenderer"]["chips"])
        .iter()
        .filter_map(|chip| {
            let r = &chip["chipCloudChipRenderer"];
            let title = text(&r["text"])?;
            let params = r["navigationEndpoint"]["browseEndpoint"]["params"]
                .as_str()?
                .to_string();
            Some(MoodChip { title, params })
        })
        .collect();
    HomePage {
        chips,
        shelves: shelves(&list["contents"]),
        continuation: next_token(list),
    }
}

pub fn home_continuation(v: &Value) -> HomePage {
    let list = &v["continuationContents"]["sectionListContinuation"];
    HomePage {
        chips: vec![],
        shelves: shelves(&list["contents"]),
        continuation: next_token(list),
    }
}

pub fn is_gone(v: &Value) -> bool {
    v["contents"].is_null()
        && v["header"].is_null()
        && v["microformat"]["microformatDataRenderer"]["noindex"].as_bool() == Some(true)
}

pub fn browse(v: &Value) -> BrowsePage {
    let tab = &v["contents"]["singleColumnBrowseResultsRenderer"]["tabs"][0]["tabRenderer"];
    BrowsePage {
        title: text(&v["header"]["musicHeaderRenderer"]["title"]),
        shelves: shelves(&tab["content"]["sectionListRenderer"]["contents"]),
    }
}

pub fn collection(v: &Value, browse_id: &str) -> Option<CollectionPage> {
    let tab = &v["contents"]["twoColumnBrowseResultsRenderer"]["tabs"][0]["tabRenderer"];
    let head = &tab["content"]["sectionListRenderer"]["contents"][0];
    let editable = &head["musicEditablePlaylistDetailHeaderRenderer"]["header"]
        ["musicResponsiveHeaderRenderer"];
    let h = if editable.is_null() {
        &head["musicResponsiveHeaderRenderer"]
    } else {
        editable
    };
    let title = text(&h["title"])?;
    let thumbs = thumbnail_list(&h["thumbnail"]["musicThumbnailRenderer"]["thumbnail"]["thumbnails"]);
    let artists = artist_links(as_array(&h["straplineTextOne"]["runs"]));
    let is_album = browse_id.starts_with("MPRE");
    let (mut tracks, token) = playlist(v);
    if is_album {
        tracks = tracks
            .into_iter()
            .map(|mut t| {
                if t.artists.is_empty() {
                    t.artists = artists.clone();
                }
                if t.album.is_none() {
                    t.album = Some(BrowseLink {
                        name: title.clone(),
                        browse_id: Some(browse_id.to_string()),
                    });
                }
                if t.thumbnails.is_empty() {
                    t.thumbnails = thumbs.clone();
                }
                t
            })
            .collect();
    } else if browse_id.starts_with("MPSP") {
        tracks = tracks
            .into_iter()
            .map(|mut ep| {
                if ep.artists.is_empty() {
                    ep.artists = artists.clone();
                }
                ep
            })
            .collect();
    }
    let description = text(&h["description"]["musicDescriptionShelfRenderer"]["description"]);
    Some(CollectionPage {
        title,
        subtitle: text(&h["subtitle"]).unwrap_or_default(),
        artists,
        summary: text(&h["secondSubtitle"]),
        thumbnails: thumbs,
        is_album,
        tracks,
        continuation: token,
        description,
    })
}

pub fn artist(v: &Value) -> Option<ArtistPage> {
    let immersive = &v["header"]["musicImmersiveHeaderRenderer"];
    let h = if immersive.is_null() {
        &v["header"]["musicVisualHeaderRenderer"]
    } else {
        immersive
    };
    let name = text(&h["title"])?;
    let tab = &v["contents"]["singleColumnBrowseResultsRenderer"]["tabs"][0]["tabRenderer"];
    let contents = &tab["content"]["sectionListRenderer"]["contents"];
    let square = thumbnail_list(&v["microformat"]["microformatDataRenderer"]["thumbnail"]["thumbnails"]);
    let songs_playlist = as_array(contents).iter().find_map(|c| {
        c["musicShelfRenderer"]["bottomEndpoint"]["browseEndpoint"]["browseId"]
            .as_str()
            .map(str::to_string)
    });
    let subscribe = &h["subscriptionButton"]["subscribeButtonRenderer"];
    let about = as_array(contents)
        .iter()
        .map(|c| &c["musicDescriptionShelfRenderer"])
        .find(|c| !c.is_null());
    let channel_id = subscribe["channelId"].as_str().map(str::to_string);
    let own = vec![BrowseLink {
        name: name.clone(),
        browse_id: channel_id.clone(),
    }];
    let parsed_shelves = shelves(contents)
        .into_iter()
        .map(|mut s| {
            s.items = s
                .items
                .into_iter()
                .map(|item| match item {
                    ShelfItem::Track(mut t) if t.artists.is_empty() => {
                        t.artists = own.clone();
                        ShelfItem::Track(t)
                    }
                    other => other,
                })
                .collect();
            s
        })
        .collect();
    let portrait = if square.is_empty() {
        thumbnails(&h["foregroundThumbnail"])
    } else {
        square
    };
    Some(ArtistPage {
        name,
        banner: thumbnails(&h["thumbnail"]),
        portrait,
        shelves: parsed_shelves,
        songs_playlist,
        audience: text(&h["monthlyListenerCount"]),
        channel_id,
        subscribers: text(&subscribe["subscriberCountText"]),
        bio: text(&h["description"]).or_else(|| about.and_then(|a| text(&a["description"]))),
        views: about.and_then(|a| text(&a["subheader"])),
        is_channel: immersive.is_null(),
    })
}

pub fn search(v: &Value, filtered: bool) -> SearchResults {
    let tab = &v["contents"]["tabbedSearchResultsRenderer"]["tabs"][0]["tabRenderer"];
    let contents = as_array(&tab["content"]["sectionListRenderer"]["contents"]);
    let labelled = !filtered;
    let mut top: Option<ShelfItem> = None;
    let mut sections: Vec<Shelf> = Vec::new();
    let mut flat: Vec<ShelfItem> = Vec::new();
    let mut token: Option<String> = None;

    for section in contents {
        if !section["musicCardShelfRenderer"].is_null() {
            if top.is_none() {
                top = top_result(&section["musicCardShelfRenderer"]);
            }
        } else if !section["itemSectionRenderer"].is_null() {
            flat.extend(
                as_array(&section["itemSectionRenderer"]["contents"])
                    .iter()
                    .filter_map(|row| item(row, labelled)),
            );
        } else if let Some(s) = shelf(section, labelled) {
            sections.push(s);
            if token.is_none() {
                token = next_token(&section["musicShelfRenderer"]);
            }
        }
    }

    if !flat.is_empty() {
        sections.push(Shelf {
            title: None,
            items: flat,
            see_all: None,
        });
    }

    SearchResults {
        top_result: top,
        sections,
        continuation: token,
    }
}

pub fn search_suggestions(v: &Value) -> SearchSuggestions {
    let rows: Vec<&Value> = as_array(&v["contents"])
        .iter()
        .flat_map(|s| as_array(&s["searchSuggestionsSectionRenderer"]["contents"]))
        .collect();

    let queries = rows
        .iter()
        .filter_map(|row| {
            text(&row["searchSuggestionRenderer"]["suggestion"])
                .or_else(|| text(&row["historySuggestionRenderer"]["suggestion"]))
        })
        .collect();

    let hits = rows.iter().filter_map(|row| item(row, true)).collect();
    SearchSuggestions { queries, hits }
}

pub fn search_continuation(v: &Value) -> SearchResults {
    let shelf_val = &v["continuationContents"]["musicShelfContinuation"];
    let rows = if shelf_val.is_null() {
        as_array(&v["onResponseReceivedActions"][0]["appendContinuationItemsAction"]["continuationItems"])
    } else {
        as_array(&shelf_val["contents"])
    };
    let items: Vec<ShelfItem> = rows.iter().filter_map(|row| item(row, false)).collect();
    let token = next_token(shelf_val).or_else(|| item_token(rows));
    SearchResults {
        top_result: None,
        sections: vec![Shelf {
            title: None,
            items,
            see_all: None,
        }],
        continuation: token,
    }
}

pub fn playlist(v: &Value) -> (Vec<Track>, Option<String>) {
    let section = &v["contents"]["twoColumnBrowseResultsRenderer"]["secondaryContents"]["sectionListRenderer"];
    let first = &section["contents"][0];
    let continued = &v["continuationContents"];
    let candidates = [
        &first["musicPlaylistShelfRenderer"],
        &first["musicShelfRenderer"],
        &continued["musicPlaylistShelfContinuation"],
        &continued["musicShelfContinuation"],
    ];
    let shelf_val = candidates.into_iter().find(|c| !c.is_null());
    let rows = shelf_val
        .map(|s| as_array(&s["contents"]))
        .unwrap_or_else(|| {
            as_array(&v["onResponseReceivedActions"][0]["appendContinuationItemsAction"]["continuationItems"])
        });
    let tracks = rows
        .iter()
        .filter_map(|row| match item(row, false) {
            Some(ShelfItem::Track(t)) => Some(t),
            _ => None,
        })
        .collect();
    let token = shelf_val
        .and_then(next_token)
        .or_else(|| item_token(rows));
    (tracks, token)
}

pub fn shelves(contents: &Value) -> Vec<Shelf> {
    as_array(contents)
        .iter()
        .filter_map(|s| shelf(s, false))
        .collect()
}

pub fn shelf(section: &Value, labelled: bool) -> Option<Shelf> {
    let carousel = &section["musicCarouselShelfRenderer"];
    let list = &section["musicShelfRenderer"];
    let grid = &section["gridRenderer"];

    let (title, contents) = if !carousel.is_null() {
        (
            text(&carousel["header"]["musicCarouselShelfBasicHeaderRenderer"]["title"]),
            &carousel["contents"],
        )
    } else if !grid.is_null() {
        (
            text(&grid["header"]["gridHeaderRenderer"]["title"]),
            &grid["items"],
        )
    } else {
        (text(&list["title"]), &list["contents"])
    };

    let items: Vec<ShelfItem> = as_array(contents)
        .iter()
        .filter_map(|c| item(c, labelled))
        .collect();
    if items.is_empty() {
        return None;
    }

    let header = &carousel["header"]["musicCarouselShelfBasicHeaderRenderer"];
    let more_candidates = [
        &header["moreContentButton"]["buttonRenderer"]["navigationEndpoint"],
        &header["title"]["runs"][0]["navigationEndpoint"],
        &list["bottomEndpoint"],
        &list["title"]["runs"][0]["navigationEndpoint"],
    ];
    let see_all = more_candidates
        .into_iter()
        .map(|nav| &nav["browseEndpoint"])
        .find_map(|ep| {
            let browse_id = ep["browseId"].as_str()?;
            Some(SeeAll {
                browse_id: browse_id.to_string(),
                params: ep["params"].as_str().map(str::to_string),
            })
        });

    Some(Shelf {
        title,
        items,
        see_all,
    })
}

pub fn item(v: &Value, labelled: bool) -> Option<ShelfItem> {
    if !v["musicResponsiveListItemRenderer"].is_null() {
        return list_item(&v["musicResponsiveListItemRenderer"], labelled);
    }
    if !v["musicTwoRowItemRenderer"].is_null() {
        return two_row_item(&v["musicTwoRowItemRenderer"]);
    }
    if !v["musicNavigationButtonRenderer"].is_null() {
        return button(&v["musicNavigationButtonRenderer"]);
    }
    if !v["musicMultiRowListItemRenderer"].is_null() {
        return episode(&v["musicMultiRowListItemRenderer"]);
    }
    None
}

pub fn button(r: &Value) -> Option<ShelfItem> {
    let browse = &r["clickCommand"]["browseEndpoint"];
    let title = text(&r["buttonText"])?;
    let browse_id = browse["browseId"].as_str()?.to_string();
    let color = r["solid"]["leftStripeColor"]
        .as_i64()
        .map(|c| c as u32);
    Some(ShelfItem::Button(BrowseButton {
        title,
        browse_id,
        params: browse["params"].as_str().map(str::to_string),
        color,
        icon: r["iconStyle"]["icon"]["iconType"]
            .as_str()
            .map(str::to_string),
    }))
}

pub fn list_item(r: &Value, labelled: bool) -> Option<ShelfItem> {
    let columns: Vec<&Value> = as_array(&r["flexColumns"])
        .iter()
        .map(|c| &c["musicResponsiveListItemFlexColumnRenderer"]["text"])
        .collect();
    let title_runs = *columns.first()?;
    let title = text(title_runs)?;
    let detail: Vec<Value> = columns
        .iter()
        .skip(1)
        .flat_map(|c| as_array(&c["runs"]).iter().cloned())
        .collect();
    let thumbs = thumbnails(&r["thumbnail"]);
    let explicit = is_explicit(&r["badges"]);

    let first_detail = columns.get(1).copied().unwrap_or(&Value::Null);
    if let Some(c) = card(
        &r["navigationEndpoint"],
        &title,
        first_detail,
        &thumbs,
        explicit,
    ) {
        return Some(c);
    }

    let play_button = &r["overlay"]["musicItemThumbnailOverlayRenderer"]["content"]["musicPlayButtonRenderer"];
    let video_id = r["playlistItemData"]["videoId"]
        .as_str()
        .or_else(|| title_runs["runs"][0]["navigationEndpoint"]["watchEndpoint"]["videoId"].as_str())
        .or_else(|| play_button["playNavigationEndpoint"]["watchEndpoint"]["videoId"].as_str())?;

    let fixed = as_array(&r["fixedColumns"][0]["musicResponsiveListItemFixedColumnRenderer"]["text"]["runs"]);
    let mut all_detail = detail;
    all_detail.extend(fixed.iter().cloned());

    let watch = &title_runs["runs"][0]["navigationEndpoint"]["watchEndpoint"];
    let watch_ref = if watch.is_null() {
        &play_button["playNavigationEndpoint"]["watchEndpoint"]
    } else {
        watch
    };
    let byline = columns.get(1).map(|c| as_array(&c["runs"]));

    let mut song = track(
        video_id,
        title,
        &all_detail,
        byline,
        labelled,
        thumbs,
        explicit,
        watch_ref,
    );
    song.set_video_id = r["playlistItemData"]["playlistSetVideoId"]
        .as_str()
        .map(str::to_string);
    Some(ShelfItem::Track(song))
}

pub fn two_row_item(r: &Value) -> Option<ShelfItem> {
    let title = text(&r["title"])?;
    let nav = &r["navigationEndpoint"];
    let thumbs = thumbnails(&r["thumbnailRenderer"]);
    let explicit = is_explicit(&r["subtitleBadges"]);
    if let Some(video_id) = nav["watchEndpoint"]["videoId"].as_str() {
        return Some(ShelfItem::Track(track(
            video_id,
            title,
            as_array(&r["subtitle"]["runs"]),
            None,
            false,
            thumbs,
            explicit,
            &nav["watchEndpoint"],
        )));
    }
    card(nav, &title, &r["subtitle"], &thumbs, explicit)
}

pub fn top_result(r: &Value) -> Option<ShelfItem> {
    let title = text(&r["title"])?;
    let title_nav = &r["title"]["runs"][0]["navigationEndpoint"];
    let nav = if title_nav.is_null() {
        &r["onTap"]
    } else {
        title_nav
    };
    let thumbs = thumbnails(&r["thumbnail"]);
    let explicit = is_explicit(&r["subtitleBadges"]);
    if let Some(video_id) = nav["watchEndpoint"]["videoId"].as_str() {
        return Some(ShelfItem::Track(track(
            video_id,
            title,
            as_array(&r["subtitle"]["runs"]),
            None,
            true,
            thumbs,
            explicit,
            &nav["watchEndpoint"],
        )));
    }
    card(nav, &title, &r["subtitle"], &thumbs, explicit)
}

pub fn card(
    nav: &Value,
    title: &str,
    detail: &Value,
    thumbs: &[Thumbnail],
    explicit: bool,
) -> Option<ShelfItem> {
    let subtitle = text(detail).unwrap_or_default();
    if let Some(playlist_id) = nav["watchPlaylistEndpoint"]["playlistId"].as_str() {
        return Some(ShelfItem::Playlist(PlaylistCard {
            browse_id: format!("VL{playlist_id}"),
            title: title.to_string(),
            subtitle,
            thumbnails: thumbs.to_vec(),
            is_editable: false,
        }));
    }
    let id = nav["browseEndpoint"]["browseId"].as_str()?;
    match page_type(nav)? {
        "MUSIC_PAGE_TYPE_ALBUM" | "MUSIC_PAGE_TYPE_AUDIOBOOK" => {
            Some(ShelfItem::Album(AlbumCard {
                browse_id: id.to_string(),
                title: title.to_string(),
                subtitle,
                artists: artist_links(as_array(&detail["runs"])),
                thumbnails: thumbs.to_vec(),
                is_explicit: explicit,
            }))
        }
        "MUSIC_PAGE_TYPE_ARTIST"
        | "MUSIC_PAGE_TYPE_USER_CHANNEL"
        | "MUSIC_PAGE_TYPE_LIBRARY_ARTIST" => {
            let trimmed = id.strip_prefix("MPLA").unwrap_or(id);
            Some(ShelfItem::Artist(ArtistCard {
                browse_id: trimmed.to_string(),
                name: title.to_string(),
                subtitle,
                thumbnails: thumbs.to_vec(),
            }))
        }
        "MUSIC_PAGE_TYPE_PLAYLIST" | "MUSIC_PAGE_TYPE_PODCAST_SHOW_DETAIL_PAGE" => {
            Some(ShelfItem::Playlist(PlaylistCard {
                browse_id: id.to_string(),
                title: title.to_string(),
                subtitle,
                thumbnails: thumbs.to_vec(),
                is_editable: false,
            }))
        }
        _ => None,
    }
}

#[allow(clippy::too_many_arguments)]
pub fn track(
    video_id: &str,
    title: String,
    detail: &[Value],
    byline: Option<&[Value]>,
    labelled: bool,
    thumbnails: Vec<Thumbnail>,
    is_explicit: bool,
    watch: &Value,
) -> Track {
    let mut artists = artist_links(detail);
    if artists.is_empty() {
        let source = byline.unwrap_or(detail);
        let mut segments = source.split(|r| {
            r["text"]
                .as_str()
                .map(|s| s.trim() == "•")
                .unwrap_or(false)
        });
        if labelled {
            segments.next();
        }
        if let Some(names) = segments.next() {
            artists = names
                .iter()
                .filter_map(|r| r["text"].as_str())
                .filter(|s| s.chars().any(|c| c.is_alphanumeric()))
                .map(|s| BrowseLink {
                    name: s.to_string(),
                    browse_id: None,
                })
                .collect();
        }
    }

    let album = detail.iter().find_map(|run| {
        if page_type(&run["navigationEndpoint"]) == Some("MUSIC_PAGE_TYPE_ALBUM") {
            let name = run["text"].as_str()?.to_string();
            Some(BrowseLink {
                name,
                browse_id: browse_id(run),
            })
        } else {
            None
        }
    });

    let duration = detail
        .iter()
        .find_map(|r| r["text"].as_str().and_then(parse_duration));
    let plays = detail
        .iter()
        .filter_map(|r| r["text"].as_str())
        .find(|s| s.ends_with(" plays") || s.ends_with(" play"))
        .map(str::to_string);

    let video_type = watch["watchEndpointMusicSupportedConfigs"]["watchEndpointMusicConfig"]
        ["musicVideoType"]
        .as_str();
    let is_video = matches!(
        video_type,
        Some("MUSIC_VIDEO_TYPE_OMV") | Some("MUSIC_VIDEO_TYPE_UGC")
    );

    Track {
        video_id: video_id.to_string(),
        title,
        artists,
        album,
        duration,
        thumbnails,
        is_explicit,
        is_video,
        set_video_id: None,
        note: None,
        plays,
    }
}

pub fn text(v: &Value) -> Option<String> {
    if let Some(s) = v["simpleText"].as_str() {
        return if s.is_empty() {
            None
        } else {
            Some(s.to_string())
        };
    }
    let joined: String = as_array(&v["runs"])
        .iter()
        .filter_map(|r| r["text"].as_str())
        .collect();
    if joined.is_empty() {
        None
    } else {
        Some(joined)
    }
}

pub fn thumbnails(v: &Value) -> Vec<Thumbnail> {
    thumbnail_list(&v["musicThumbnailRenderer"]["thumbnail"]["thumbnails"])
}

pub fn thumbnail_list(v: &Value) -> Vec<Thumbnail> {
    as_array(v)
        .iter()
        .filter_map(|t| {
            let raw = t["url"].as_str()?;
            let url = if raw.starts_with("//") {
                format!("https:{raw}")
            } else {
                raw.to_string()
            };
            Some(Thumbnail {
                url,
                width: t["width"].as_u64().unwrap_or(0) as u32,
                height: t["height"].as_u64().unwrap_or(0) as u32,
            })
        })
        .collect()
}

pub fn page_type(nav: &Value) -> Option<&str> {
    nav["browseEndpoint"]["browseEndpointContextSupportedConfigs"]["browseEndpointContextMusicConfig"]
        ["pageType"]
        .as_str()
}

pub fn browse_id(run: &Value) -> Option<String> {
    run["navigationEndpoint"]["browseEndpoint"]["browseId"]
        .as_str()
        .map(str::to_string)
}

pub fn artist_links(runs: &[Value]) -> Vec<BrowseLink> {
    runs.iter()
        .filter_map(|run| {
            let ptype = page_type(&run["navigationEndpoint"])?;
            if matches!(
                ptype,
                "MUSIC_PAGE_TYPE_ARTIST"
                    | "MUSIC_PAGE_TYPE_USER_CHANNEL"
                    | "MUSIC_PAGE_TYPE_PODCAST_SHOW_DETAIL_PAGE"
            ) {
                let name = run["text"].as_str()?.to_string();
                Some(BrowseLink {
                    name,
                    browse_id: browse_id(run),
                })
            } else {
                None
            }
        })
        .collect()
}

pub fn is_explicit(badges: &Value) -> bool {
    as_array(badges).iter().any(|b| {
        b["musicInlineBadgeRenderer"]["icon"]["iconType"].as_str() == Some("MUSIC_EXPLICIT_BADGE")
    })
}

/// "5:55" or "1:02:03" -> seconds; None for anything else.
pub fn parse_duration(s: &str) -> Option<f64> {
    let parts: Vec<&str> = s.split(':').collect();
    if !(2..=3).contains(&parts.len()) {
        return None;
    }
    let mut total: u64 = 0;
    for part in parts {
        let n: u64 = part.parse().ok()?;
        total = total * 60 + n;
    }
    Some(total as f64)
}

pub fn next_token(r: &Value) -> Option<String> {
    r["continuations"][0]["nextContinuationData"]["continuation"]
        .as_str()
        .map(str::to_string)
        .or_else(|| item_token(as_array(&r["contents"])))
}

pub fn item_token(items: &[Value]) -> Option<String> {
    items.iter().find_map(|item| {
        item["continuationItemRenderer"]["continuationEndpoint"]["continuationCommand"]["token"]
            .as_str()
            .map(str::to_string)
    })
}

pub fn episode(r: &Value) -> Option<ShelfItem> {
    let video_id = r["onTap"]["watchEndpoint"]["videoId"].as_str()?;
    let title = text(&r["title"])?;
    let thumbs = thumbnails(&r["thumbnail"]);
    let length = text(&r["playbackProgress"]["musicPlaybackProgressRenderer"]["durationText"]);
    let is_video = thumbs.last().map(|t| t.width > t.height).unwrap_or(false);
    Some(ShelfItem::Track(Track {
        video_id: video_id.to_string(),
        title,
        artists: vec![],
        album: None,
        duration: length.as_deref().and_then(parse_spoken_duration),
        thumbnails: thumbs,
        is_explicit: false,
        is_video,
        set_video_id: None,
        note: text(&r["subtitle"]),
        plays: None,
    }))
}

pub fn parse_spoken_duration(s: &str) -> Option<f64> {
    let words: Vec<&str> = s.split(' ').collect();
    let mut sum = 0.0;
    let mut found = false;
    for pair in words.windows(2) {
        if let Ok(n) = pair[0].parse::<f64>() {
            let unit = pair[1];
            let mult = if unit.starts_with("hr") || unit.starts_with("hour") {
                3600.0
            } else if unit.starts_with("min") {
                60.0
            } else if unit.starts_with("sec") {
                1.0
            } else {
                continue;
            };
            sum += n * mult;
            found = true;
        }
    }
    if found {
        Some(sum)
    } else {
        None
    }
}

pub fn first_key<'a>(v: &'a Value, target: &str) -> Option<&'a Value> {
    match v {
        Value::Object(map) => {
            if let Some(val) = map.get(target) {
                return Some(val);
            }
            for val in map.values() {
                if let Some(found) = first_key(val, target) {
                    return Some(found);
                }
            }
            None
        }
        Value::Array(arr) => arr.iter().find_map(|item| first_key(item, target)),
        _ => None,
    }
}

pub fn library(v: &Value) -> LibraryPage {
    let more = &v["continuationContents"];
    let tab = &v["contents"]["singleColumnBrowseResultsRenderer"]["tabs"][0]["tabRenderer"];
    let sorted = &more["sectionListContinuation"];
    let list = if sorted.is_null() {
        &tab["content"]["sectionListRenderer"]
    } else {
        sorted
    };
    let section = &list["contents"][0];
    let shelf_candidates = [
        &section["gridRenderer"],
        &section["musicShelfRenderer"],
        &more["gridContinuation"],
        &more["musicShelfContinuation"],
    ];
    let shelf = shelf_candidates
        .into_iter()
        .find(|s| !s.is_null())
        .unwrap_or(&Value::Null);
    let items: Vec<ShelfItem> = as_array(&shelf["items"])
        .iter()
        .chain(as_array(&shelf["contents"]).iter())
        .filter_map(library_item)
        .collect();
    let button =
        &list["header"]["musicSideAlignedItemRenderer"]["endItems"][0]["musicSortFilterButtonRenderer"];
    let sorts: Vec<LibrarySort> = as_array(&button["menu"]["musicMultiSelectMenuRenderer"]["options"])
        .iter()
        .filter_map(sort_option)
        .collect();
    let current = text(&button["title"]);
    let sort = current
        .as_deref()
        .and_then(|cur| sorts.iter().find(|s| s.title == cur).cloned());
    LibraryPage {
        items,
        sorts,
        sort,
        continuation: next_token(shelf),
    }
}

pub fn library_item(v: &Value) -> Option<ShelfItem> {
    let card_item = item(v, false)?;
    match card_item {
        ShelfItem::Playlist(mut pl) => {
            pl.is_editable =
                first_key(&v["musicTwoRowItemRenderer"]["menu"], "playlistEditorEndpoint").is_some();
            Some(ShelfItem::Playlist(pl))
        }
        other => Some(library_album(other)),
    }
}

pub fn sort_option(option: &Value) -> Option<LibrarySort> {
    let r = &option["musicMultiSelectMenuItemRenderer"];
    let commands = as_array(&r["selectedCommand"]["commandExecutorCommand"]["commands"]);
    let token = commands.iter().find_map(|c| {
        c["browseSectionListReloadEndpoint"]["continuation"]["reloadContinuationData"]
            ["continuation"]
            .as_str()
            .map(str::to_string)
    })?;
    let title = text(&r["title"])?;
    Some(LibrarySort { title, token })
}

pub fn library_album(item: ShelfItem) -> ShelfItem {
    match item {
        ShelfItem::Album(a) => {
            let subtitle = a
                .subtitle
                .split(" • ")
                .skip(1)
                .collect::<Vec<_>>()
                .join(" · ");
            ShelfItem::Album(AlbumCard {
                browse_id: a.browse_id,
                title: a.title,
                subtitle,
                artists: a.artists,
                thumbnails: a.thumbnails,
                is_explicit: a.is_explicit,
            })
        }
        other => other,
    }
}

pub fn history(v: &Value) -> Vec<HistorySection> {
    let tab = &v["contents"]["singleColumnBrowseResultsRenderer"]["tabs"][0]["tabRenderer"];
    as_array(&tab["content"]["sectionListRenderer"]["contents"])
        .iter()
        .filter_map(|section| {
            let shelf = &section["musicShelfRenderer"];
            let items: Vec<HistoryItem> = as_array(&shelf["contents"])
                .iter()
                .filter_map(|row| {
                    let Some(ShelfItem::Track(t)) = item(row, false) else {
                        return None;
                    };
                    Some(HistoryItem {
                        track: t,
                        feedback_token: removal_token(&row["musicResponsiveListItemRenderer"]),
                    })
                })
                .collect();
            if items.is_empty() {
                None
            } else {
                Some(HistorySection {
                    title: text(&shelf["title"]).unwrap_or_default(),
                    items,
                })
            }
        })
        .collect()
}

pub fn removal_token(row: &Value) -> Option<String> {
    as_array(&row["menu"]["menuRenderer"]["items"])
        .iter()
        .map(|i| &i["menuServiceItemRenderer"])
        .find(|m| m["icon"]["iconType"].as_str() == Some("REMOVE_FROM_HISTORY"))
        .and_then(|m| {
            m["serviceEndpoint"]["feedbackEndpoint"]["feedbackToken"]
                .as_str()
                .map(str::to_string)
        })
}

pub fn is_logged_out(response: &Value) -> bool {
    as_array(&response["responseContext"]["serviceTrackingParams"])
        .iter()
        .any(|service| {
            as_array(&service["params"])
                .iter()
                .any(|p| p["key"].as_str() == Some("logged_in") && p["value"].as_str() == Some("0"))
        })
}

pub fn account_list(list: &Value) -> AccountList {
    fn collect<'a>(v: &'a Value, out: &mut Vec<&'a Value>) {
        match v {
            Value::Object(map) => {
                for (k, child) in map {
                    if k == "accountItem" {
                        out.push(child);
                    } else {
                        collect(child, out);
                    }
                }
            }
            Value::Array(arr) => {
                for child in arr {
                    collect(child, out);
                }
            }
            _ => {}
        }
    }

    let mut items = Vec::new();
    collect(list, &mut items);
    let mut account_id: Option<String> = None;
    let mut channels: Vec<BrandChannel> = Vec::new();

    for item in items {
        let tokens = as_array(&item["serviceEndpoint"]["selectActiveIdentityEndpoint"]["supportedTokens"]);
        let page_id = tokens
            .iter()
            .find_map(|t| t["pageIdToken"]["pageId"].as_str().map(str::to_string));
        let Some(page_id) = page_id else {
            if account_id.is_none() {
                account_id = tokens.iter().find_map(|t| {
                    t["accountStateToken"]["obfuscatedGaiaId"]
                        .as_str()
                        .map(str::to_string)
                });
            }
            continue;
        };
        let Some(name) = text(&item["accountName"]) else {
            continue;
        };
        if channels.iter().any(|c| c.page_id == page_id) {
            continue;
        }
        let photo = as_array(&item["accountPhoto"]["thumbnails"])
            .last()
            .and_then(|t| t["url"].as_str())
            .map(str::to_string);
        channels.push(BrandChannel {
            page_id,
            name,
            handle: text(&item["channelHandle"]),
            photo,
        });
    }

    AccountList {
        account_id,
        channels,
    }
}

pub fn account_info(menu: &Value, is_premium: Option<bool>) -> Option<AccountInfo> {
    let header = first_key(menu, "activeAccountHeaderRenderer")?;
    let name = text(&header["accountName"])?;
    let photo = as_array(&header["accountPhoto"]["thumbnails"])
        .last()
        .and_then(|t| t["url"].as_str())
        .map(str::to_string);
    Some(AccountInfo {
        name,
        handle: text(&header["channelHandle"]),
        photo,
        is_premium,
    })
}

pub fn has_premium_logo(browse: &Value) -> Option<bool> {
    let logo = &browse["topbar"]["desktopTopbarRenderer"]["logo"]["topbarLogoRenderer"];
    let icon = logo["iconImage"]["iconType"].as_str()?;
    let tooltip = text(&logo["tooltipText"])
        .map(|s| s.to_lowercase())
        .unwrap_or_default();
    Some(icon == "YOUTUBE_PREMIUM_LOGO" || tooltip.contains("premium"))
}

pub fn watch_next(v: &Value) -> WatchNext {
    let tabbed = &v["contents"]["singleColumnMusicWatchNextResultsRenderer"]["tabbedRenderer"];
    let tabs = as_array(&tabbed["watchNextTabbedResultsRenderer"]["tabs"]);

    let find_id = |prefix: &str| -> Option<String> {
        tabs.iter()
            .map(|t| &t["tabRenderer"])
            .filter(|t| t["unselectable"].as_bool() != Some(true))
            .filter_map(|t| t["endpoint"]["browseEndpoint"]["browseId"].as_str())
            .find(|id| id.starts_with(prefix))
            .map(str::to_string)
    };

    let comments_token = tabs
        .iter()
        .map(|t| &t["tabRenderer"])
        .filter(|t| t["unselectable"].as_bool() != Some(true))
        .find_map(|t| {
            t["content"]["sectionListRenderer"]["continuations"][0]["reloadContinuationData"]
                ["continuation"]
                .as_str()
                .map(str::to_string)
        });

    let queue_items = tabs
        .iter()
        .map(|t| &t["tabRenderer"])
        .find_map(|t| {
            let contents = &t["content"]["musicQueueRenderer"]["content"]["playlistPanelRenderer"]
                ["contents"];
            if contents.is_array() {
                Some(as_array(contents))
            } else {
                None
            }
        })
        .unwrap_or(&[]);

    let queue = queue_items
        .iter()
        .filter_map(|item| {
            let r = &item["playlistPanelVideoRenderer"];
            let video_id = r["videoId"].as_str()?.to_string();
            let title = text(&r["title"])?;
            let length = text(&r["lengthText"]);
            let runs = as_array(&r["longBylineText"]["runs"]);
            let artists = artist_links(runs);
            let artists = if artists.is_empty() {
                runs.first()
                    .and_then(|run| run["text"].as_str())
                    .filter(|s| !s.is_empty())
                    .map(|name| {
                        vec![BrowseLink {
                            name: name.to_string(),
                            browse_id: browse_id(&runs[0]),
                        }]
                    })
                    .unwrap_or_default()
            } else {
                artists
            };
            let album = runs.iter().find_map(|run| {
                let ptype = page_type(&run["navigationEndpoint"])?;
                if ptype == "MUSIC_PAGE_TYPE_ALBUM" || ptype == "MUSIC_PAGE_TYPE_AUDIOBOOK" {
                    Some(BrowseLink {
                        name: run["text"].as_str()?.to_string(),
                        browse_id: browse_id(run),
                    })
                } else {
                    None
                }
            });
            Some(Track {
                video_id,
                title,
                artists,
                album,
                duration: length.as_deref().and_then(parse_duration),
                thumbnails: thumbnail_list(&r["thumbnail"]["thumbnails"]),
                is_explicit: is_explicit(&r["badges"]),
                is_video: false,
                set_video_id: r["playlistSetVideoId"].as_str().map(str::to_string),
                note: None,
                plays: None,
            })
        })
        .collect();

    WatchNext {
        lyrics_id: find_id("MPLY"),
        related_id: find_id("MPTR"),
        comments_token,
        queue,
    }
}

pub fn lyrics(v: &Value) -> Option<Lyrics> {
    let shelf = &v["contents"]["sectionListRenderer"]["contents"][0]["musicDescriptionShelfRenderer"];
    let raw = text(&shelf["description"])?;
    let lines = raw
        .lines()
        .map(|line| LyricsLine {
            text: line.to_string(),
            start: None,
        })
        .collect();
    Some(Lyrics {
        lines,
        source: text(&shelf["footer"]),
        is_synced: false,
    })
}

pub fn timed_lyrics(v: &Value) -> Option<Lyrics> {
    let data = &v["contents"]["elementRenderer"]["newElement"]["type"]["componentType"]["model"]
        ["timedLyricsModel"]["lyricsData"];
    let raw_lines = as_array(&data["timedLyricsData"]);
    if raw_lines.is_empty() {
        return None;
    }
    let lines: Vec<LyricsLine> = raw_lines
        .iter()
        .filter_map(|line| {
            let text = line["lyricLine"].as_str()?.to_string();
            let ms = line["cueRange"]["startTimeMilliseconds"].as_f64()?;
            Some(LyricsLine {
                text,
                start: Some(ms / 1000.0),
            })
        })
        .collect();
    if lines.len() != raw_lines.len() {
        return None;
    }
    Some(Lyrics {
        lines,
        source: data["sourceMessage"].as_str().map(str::to_string),
        is_synced: true,
    })
}

/// Parses an LRCLib record (`syncedLyrics` LRC or `plainLyrics`).
pub fn lrclib(v: &Value) -> Option<Lyrics> {
    if v["instrumental"].as_bool() == Some(true) {
        return None;
    }
    if let Some(synced) = v["syncedLyrics"].as_str() {
        let lines = lrc(synced);
        if !lines.is_empty() {
            return Some(Lyrics {
                lines,
                source: Some("LRCLib".into()),
                is_synced: true,
            });
        }
    }
    let plain = v["plainLyrics"].as_str()?.trim();
    if plain.is_empty() {
        return None;
    }
    let lines = plain
        .lines()
        .map(|l| LyricsLine {
            text: l.to_string(),
            start: None,
        })
        .collect();
    Some(Lyrics {
        lines,
        source: Some("LRCLib".into()),
        is_synced: false,
    })
}

/// Parses LRC lines like `[mm:ss.xx]Words` (including multiple timestamps per line).
pub fn lrc(raw: &str) -> Vec<LyricsLine> {
    let mut lines = Vec::new();
    for row in raw.lines() {
        let mut rest = row.trim_start();
        let mut starts = Vec::new();
        while let Some(after_open) = rest.strip_prefix('[') {
            let Some(close) = after_open.find(']') else {
                break;
            };
            let tag = &after_open[..close];
            let Some(sec) = lrc_time(tag) else {
                break;
            };
            starts.push(sec);
            rest = &after_open[close + 1..];
        }
        if starts.is_empty() {
            continue;
        }
        let words = rest.trim().to_string();
        for start in starts {
            lines.push(LyricsLine {
                text: words.clone(),
                start: Some(start),
            });
        }
    }
    lines.sort_by(|a, b| {
        a.start
            .unwrap_or(0.0)
            .partial_cmp(&b.start.unwrap_or(0.0))
            .unwrap_or(std::cmp::Ordering::Equal)
    });
    lines
}

fn lrc_time(tag: &str) -> Option<f64> {
    let (mins, secs) = tag.split_once(':')?;
    let m: f64 = mins.trim().parse().ok()?;
    let s: f64 = secs.trim().parse().ok()?;
    if m.is_finite() && s.is_finite() && m >= 0.0 && s >= 0.0 {
        Some(m * 60.0 + s)
    } else {
        None
    }
}

pub fn related(v: &Value) -> RelatedPage {
    let contents = &v["contents"]["sectionListRenderer"]["contents"];
    let about = as_array(contents)
        .iter()
        .find_map(|c| text(&c["musicDescriptionShelfRenderer"]["description"]));
    RelatedPage {
        shelves: shelves(contents),
        about,
    }
}

pub fn comments(v: &Value) -> CommentsPage {
    let endpoints = as_array(&v["onResponseReceivedEndpoints"]);
    let items: Vec<&Value> = endpoints
        .iter()
        .flat_map(|ep| {
            let reload = &ep["reloadContinuationItemsCommand"]["continuationItems"];
            let append = &ep["appendContinuationItemsAction"]["continuationItems"];
            as_array(reload)
                .iter()
                .chain(as_array(append).iter())
                .collect::<Vec<_>>()
        })
        .collect();

    let count = items.iter().find_map(|item| {
        let header = &item["commentsHeaderRenderer"];
        if header.is_null() {
            None
        } else {
            text(&header["countText"])
        }
    });

    let continuation = items.iter().rev().find_map(|item| {
        item["continuationItemRenderer"]["continuationEndpoint"]["continuationCommand"]["token"]
            .as_str()
            .map(str::to_string)
    });

    let mutations = as_array(&v["frameworkUpdates"]["entityBatchUpdate"]["mutations"]);
    let mut comment_payloads = std::collections::HashMap::<String, &Value>::new();
    let mut toolbar_states = std::collections::HashMap::<String, &Value>::new();
    for m in mutations {
        let key = match m["entityKey"].as_str() {
            Some(k) => k.to_string(),
            None => continue,
        };
        if !m["payload"]["commentEntityPayload"].is_null() {
            comment_payloads.insert(key, &m["payload"]["commentEntityPayload"]);
        } else if !m["payload"]["engagementToolbarStateEntityPayload"].is_null() {
            toolbar_states.insert(key, &m["payload"]["engagementToolbarStateEntityPayload"]);
        }
    }

    let mut out = Vec::new();
    for item in items {
        let thread = &item["commentThreadRenderer"];
        if thread.is_null() {
            continue;
        }
        let cvm = if thread["commentViewModel"]["commentViewModel"].is_null() {
            &thread["commentViewModel"]
        } else {
            &thread["commentViewModel"]["commentViewModel"]
        };
        let comment_key = cvm["commentKey"].as_str().unwrap_or("");
        let payload = comment_payloads.get(comment_key).copied();
        let id = payload
            .and_then(|p| p["properties"]["commentId"].as_str())
            .or_else(|| cvm["commentId"].as_str())
            .unwrap_or("");
        let Some(content_text) = payload
            .and_then(|p| p["properties"]["content"]["content"].as_str())
            .filter(|s| !s.is_empty())
        else {
            continue;
        };
        let author = payload
            .and_then(|p| p["author"]["displayName"].as_str())
            .unwrap_or("YouTube Listener")
            .to_string();
        let author_photo = payload
            .and_then(|p| p["author"]["avatarThumbnailUrl"].as_str())
            .map(str::to_string);
        let published = payload
            .and_then(|p| p["properties"]["publishedTime"].as_str())
            .map(str::to_string);
        let likes = payload
            .and_then(|p| p["toolbar"]["likeCountLiked"].as_str().or_else(|| p["toolbar"]["likeCountNotliked"].as_str()))
            .filter(|s| !s.is_empty() && *s != "0")
            .map(str::to_string);
        let reply_count = text(&thread["replies"]["commentRepliesRenderer"]["moreText"])
            .or_else(|| {
                payload
                    .and_then(|p| p["toolbar"]["replyCount"].as_str())
                    .filter(|s| !s.is_empty() && *s != "0")
                    .map(|s| format!("{s} replies"))
            });
        let toolbar_key = cvm["toolbarStateKey"].as_str().unwrap_or("");
        let is_hearted = toolbar_states
            .get(toolbar_key)
            .and_then(|s| s["heartState"].as_str())
            == Some("TOOLBAR_HEART_STATE_HEARTED");

        out.push(CommentItem {
            id: id.to_string(),
            author,
            author_photo,
            text: content_text.to_string(),
            published,
            likes,
            reply_count,
            is_hearted,
        });
    }

    CommentsPage {
        count,
        comments: out,
        continuation,
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;
    use std::path::PathBuf;

    fn fixture(name: &str) -> Value {
        let mut path = PathBuf::from(env!("CARGO_MANIFEST_DIR"));
        path.push("../../reference/Tests/YTMKitTests/Fixtures");
        path.push(format!("{name}.json"));
        let raw = std::fs::read_to_string(&path)
            .unwrap_or_else(|e| panic!("failed to read fixture {}: {e}", path.display()));
        serde_json::from_str(&raw).expect("valid json fixture")
    }

    #[test]
    fn home_first_page() {
        let h = home(&fixture("home"));
        assert_eq!(h.chips.len(), 10);
        assert_eq!(h.chips[0].title, "Energize");
        assert!(h.chips.iter().all(|c| !c.params.is_empty()));
        let titles: Vec<_> = h.shelves.iter().filter_map(|s| s.title.as_deref()).collect();
        assert_eq!(titles, vec!["Song mixes"]);
        assert_eq!(h.continuation.as_deref(), Some("SCRUBBED_CONTINUATION_TOKEN"));

        let ShelfItem::Track(song) = &h.shelves[0].items[0] else {
            panic!("first item not a track");
        };
        assert_eq!(song.video_id, "fRyhqobl0sk");
        assert_eq!(song.title, "All I Want for Christmas Is You");
        assert_eq!(
            song.artists,
            vec![BrowseLink {
                name: "Mariah Carey".into(),
                browse_id: Some("UCKRnq8aBOCanYlffje7HyvA".into())
            }]
        );
        assert_eq!(
            song.album,
            Some(BrowseLink {
                name: "Merry Christmas".into(),
                browse_id: Some("MPREb_JCxqCCAndci".into())
            })
        );
        assert_eq!(song.duration, None);
        assert_eq!(song.thumbnails[0].width, 60);
    }

    #[test]
    fn home_continuation_page() {
        let h = home_continuation(&fixture("home_continuation"));
        assert!(h.chips.is_empty());
        let titles: Vec<_> = h.shelves.iter().filter_map(|s| s.title.as_deref()).collect();
        assert_eq!(titles, vec!["Trending songs for you", "Take it easy"]);
        let ShelfItem::Playlist(mix) = &h.shelves[1].items[0] else {
            panic!("not a playlist");
        };
        assert_eq!(
            mix.browse_id,
            "VLRDCLAK5uy_nDL8KeBrUagwyISwNmyEiSfYgz1gVCesg"
        );
        assert_eq!(mix.title, "Mellow Pop Classics");
        assert!(mix.subtitle.contains("Ed Sheeran"));
        assert!(!mix.thumbnails.is_empty());
    }

    #[test]
    fn search_unfiltered() {
        let results = search(&fixture("search"), false);
        let Some(ShelfItem::Artist(queen)) = results.top_result else {
            panic!("top result isn't an artist");
        };
        assert_eq!(queen.browse_id, "UCEPMVbUzImPl4p8k4LkGevA");
        assert_eq!(queen.name, "Queen");
        assert_eq!(results.continuation, None);

        assert_eq!(results.sections.len(), 1);
        assert_eq!(results.sections[0].title, None);
        let items = &results.sections[0].items;

        let ShelfItem::Album(album) = &items[0] else {
            panic!("first row isn't an album");
        };
        assert_eq!(album.browse_id, "MPREb_m2xZZHGzRl1");
        assert_eq!(album.subtitle, "Album • Queen • 2018");
        assert_eq!(
            album.artists.iter().map(|a| a.name.as_str()).collect::<Vec<_>>(),
            vec!["Queen"]
        );

        let ShelfItem::Track(song) = &items[1] else {
            panic!("second row isn't a track");
        };
        assert_eq!(song.video_id, "k_4DQcUrDnY");
        assert_eq!(
            song.artists.iter().map(|a| a.name.as_str()).collect::<Vec<_>>(),
            vec!["Glee Cast"]
        );
        assert!(!song.is_video);

        let tracks: Vec<&Track> = items
            .iter()
            .filter_map(|i| match i {
                ShelfItem::Track(t) => Some(t),
                _ => None,
            })
            .collect();
        let video_ids: Vec<_> = tracks
            .iter()
            .filter(|t| t.is_video)
            .map(|t| t.video_id.as_str())
            .collect();
        assert_eq!(video_ids, vec!["fJ9rUzIMcZQ", "ojhKHe8sDtg"]);
        let episode = tracks
            .iter()
            .find(|t| t.video_id == "vF9LbtE8ASw")
            .expect("podcast episode");
        assert!(episode.artists[0]
            .browse_id
            .as_deref()
            .unwrap()
            .starts_with("MPSP"));

        let playlists: Vec<_> = items
            .iter()
            .filter_map(|i| match i {
                ShelfItem::Playlist(p) => Some(p.browse_id.as_str()),
                _ => None,
            })
            .collect();
        assert!(playlists.contains(&"VLRDCLAK5uy_nZiG9ehz_MQoWQxY5yElsLHCcG0tv9PRg"));
        assert!(playlists.iter().any(|p| p.starts_with("MPSP")));

        let artists: Vec<_> = items
            .iter()
            .filter_map(|i| match i {
                ShelfItem::Artist(a) => Some(a.name.as_str()),
                _ => None,
            })
            .collect();
        assert_eq!(artists, vec!["Freddie Mercury", "Angelina Jordan"]);
    }

    #[test]
    fn search_filtered_songs() {
        let results = search(&fixture("search_songs"), true);
        assert_eq!(results.top_result, None);
        assert_eq!(
            results
                .sections
                .iter()
                .filter_map(|s| s.title.as_deref())
                .collect::<Vec<_>>(),
            vec!["Songs"]
        );
        assert_eq!(
            results.continuation.as_deref(),
            Some("SCRUBBED_CONTINUATION_TOKEN")
        );
        let ShelfItem::Track(song) = &results.sections[0].items[0] else {
            panic!("not a track");
        };
        assert_eq!(song.video_id, "BSTsnWoslP4");
        assert_eq!(song.title, "Bohemian Rhapsody");
        assert_eq!(
            song.artists,
            vec![BrowseLink {
                name: "Queen".into(),
                browse_id: Some("UCEPMVbUzImPl4p8k4LkGevA".into())
            }]
        );
        assert_eq!(
            song.album,
            Some(BrowseLink {
                name: "A Night At The Opera".into(),
                browse_id: Some("MPREb_eEpQf8QskKl".into())
            })
        );
        assert_eq!(song.duration, Some(355.0));
    }

    #[test]
    fn search_more_results() {
        let page = search_continuation(&fixture("search_continuation"));
        assert_eq!(page.sections[0].items.len(), 3);
        assert_eq!(
            page.continuation.as_deref(),
            Some("SCRUBBED_CONTINUATION_TOKEN")
        );
    }

    #[test]
    fn search_suggestions_fixture() {
        let found = search_suggestions(&fixture("search_suggestions"));
        assert_eq!(
            found.queries,
            vec![
                "marshmello",
                "marsh",
                "marshmallow",
                "marshmello alone",
                "marsh home",
                "marshmallow song"
            ]
        );
        assert_eq!(found.hits.len(), 4);
        let ShelfItem::Artist(marsh) = &found.hits[1] else {
            panic!("second hit isn't an artist");
        };
        assert_eq!(marsh.browse_id, "UCXH-97suh6oj6H0OwtOi9DA");
        assert_eq!(marsh.name, "Marsh");
        assert_eq!(
            marsh.thumbnails.iter().map(|t| t.width).collect::<Vec<_>>(),
            vec![60, 120]
        );
        let ShelfItem::Track(song) = &found.hits[2] else {
            panic!("third hit isn't a track");
        };
        assert_eq!(song.video_id, "OBs1Fb8adGQ");
        assert_eq!(song.title, "Alone");
        assert_eq!(
            song.artists,
            vec![BrowseLink {
                name: "Marshmello".into(),
                browse_id: Some("UCrxpwXq8wCTskOQq5d_KoqQ".into())
            }]
        );
        assert_eq!(
            song.album,
            Some(BrowseLink {
                name: "Alone".into(),
                browse_id: Some("MPREb_bC5zlIyg6gS".into())
            })
        );
        assert!(!song.is_video);

        let ShelfItem::Track(video) = &found.hits[3] else {
            panic!("fourth hit isn't a track");
        };
        assert_eq!(video.video_id, "5pJK0bmEn6Q");
        assert_eq!(
            video.artists.iter().map(|a| a.name.as_str()).collect::<Vec<_>>(),
            vec!["Nox Vahn", "Marsh"]
        );

        assert_eq!(
            search_suggestions(&Value::Null),
            SearchSuggestions {
                queries: vec![],
                hits: vec![]
            }
        );
    }

    #[test]
    fn garbage_is_empty_not_fatal() {
        let junk = json!({
            "contents": {
                "tabbedSearchResultsRenderer": {
                    "tabs": [{ "unknownRenderer": {} }]
                }
            }
        });
        assert_eq!(
            search(&junk, false),
            SearchResults {
                top_result: None,
                sections: vec![],
                continuation: None,
            }
        );
        assert!(home(&Value::Null).shelves.is_empty());
        assert_eq!(
            item(&json!({ "musicSomethingNewRenderer": { "title": "x" } }), false),
            None
        );
    }

    #[test]
    fn durations_parse() {
        assert_eq!(parse_duration("5:55"), Some(355.0));
        assert_eq!(parse_duration("1:02:03"), Some(3723.0));
        assert_eq!(parse_duration("2.7B plays"), None);
        assert_eq!(parse_duration("Nov 29, 2025"), None);
    }

    #[test]
    fn browse_explore_album_artist_and_gone_fixtures() {
        let ex = browse(&fixture("explore"));
        assert!(ex.title.is_none());
        assert!(!ex.shelves.is_empty());
        assert!(ex.shelves.iter().any(|s| s
            .items
            .iter()
            .any(|i| matches!(i, ShelfItem::Button(_)))));

        let alb = collection(&fixture("album"), "MPREb_test").expect("album");
        assert!(alb.is_album);
        assert!(!alb.tracks.is_empty());

        let art = artist(&fixture("artist")).expect("artist");
        assert!(!art.name.is_empty());
        assert!(!art.shelves.is_empty());

        assert!(is_gone(&fixture("gone")));
    }

    #[test]
    fn library_albums_artists_and_playlists_fixtures() {
        let albums = library(&fixture("library_albums"));
        assert_eq!(
            albums.sorts.iter().map(|s| s.title.as_str()).collect::<Vec<_>>(),
            vec!["Recently saved", "A to Z", "Z to A"]
        );
        assert_eq!(albums.sort.as_ref().map(|s| s.title.as_str()), Some("Recently saved"));
        assert_eq!(albums.items.len(), 3);
        let ShelfItem::Album(first_album) = &albums.items[0] else {
            panic!("not an album");
        };
        assert_eq!(first_album.browse_id, "MPREb_fixture1");
        assert_eq!(first_album.title, "Album One");
        assert_eq!(first_album.subtitle, "Artist One · 2001");

        let sorted = library(&fixture("library_albums_sorted"));
        assert_eq!(sorted.sort.as_ref().map(|s| s.title.as_str()), Some("A to Z"));
        assert_eq!(sorted.items.len(), 2);

        let artists = library(&fixture("library_artists"));
        assert_eq!(artists.sort.as_ref().map(|s| s.title.as_str()), Some("Most songs"));
        assert_eq!(artists.continuation.as_deref(), Some("SCRUBBED_CONTINUATION_TOKEN"));
        let ShelfItem::Artist(first_artist) = &artists.items[0] else {
            panic!("not an artist");
        };
        assert_eq!(first_artist.browse_id, "UCfixture1");
        assert_eq!(first_artist.name, "Artist One");
        assert_eq!(first_artist.subtitle, "10 songs");

        let artists_more = library(&fixture("library_artists_continuation"));
        assert_eq!(artists_more.items.len(), 2);
        assert!(artists_more.sorts.is_empty());

        let pls = library(&fixture("library_playlists"));
        let ids: Vec<_> = pls
            .items
            .iter()
            .filter_map(|i| match i {
                ShelfItem::Playlist(p) => Some(p.browse_id.as_str()),
                _ => None,
            })
            .collect();
        assert_eq!(ids, vec!["VLLM", "VLPLfixture1", "VLPLfixture2"]);
        let ShelfItem::Playlist(mine) = &pls.items[1] else {
            panic!("not a playlist");
        };
        assert_eq!(mine.title, "Playlist One");
        assert_eq!(mine.subtitle, "Owner One • 10 songs");
    }

    #[test]
    fn history_fixture_parsing() {
        let sections = history(&fixture("history"));
        assert_eq!(
            sections.iter().map(|s| s.title.as_str()).collect::<Vec<_>>(),
            vec!["Last week", "November 2026"]
        );
        assert_eq!(sections[0].items.len(), 2);
        assert_eq!(sections[1].items.len(), 3);
        let upload = &sections[0].items[0].track;
        assert_eq!(upload.video_id, "fakeVideo01");
        assert_eq!(upload.duration, Some(180.0));
        assert!(upload.is_video);
        let song = &sections[1].items[2].track;
        assert!(!song.is_video);
        assert_eq!(
            sections[0].items[0].feedback_token.as_deref(),
            Some("FAKE_FEEDBACK_TOKEN_1")
        );
        assert!(history(&json!({ "contents": "nope" })).is_empty());
    }

    #[test]
    fn account_list_menu_and_logged_out_parsing() {
        let list = account_list(&fixture("accounts_list"));
        assert_eq!(list.account_id.as_deref(), Some("100000000000000000000"));
        assert_eq!(list.channels.len(), 2);
        assert_eq!(list.channels[0].page_id, "100000000000000000001");
        assert_eq!(list.channels[0].name, "Ada Records");

        let menu = json!({
            "actions": [{
                "openPopupAction": {
                    "popup": {
                        "multiPageMenuRenderer": {
                            "header": {
                                "activeAccountHeaderRenderer": {
                                    "accountName": { "runs": [{ "text": "Ada Example" }] },
                                    "channelHandle": { "runs": [{ "text": "@ada" }] },
                                    "accountPhoto": { "thumbnails": [{ "url": "https://yt3.example/s88", "width": 88 }] }
                                }
                            }
                        }
                    }
                }
            }]
        });
        let info = account_info(&menu, Some(true)).expect("account info");
        assert_eq!(info.name, "Ada Example");
        assert_eq!(info.handle.as_deref(), Some("@ada"));
        assert_eq!(info.is_premium, Some(true));

        assert_eq!(
            has_premium_logo(&json!({
                "topbar": { "desktopTopbarRenderer": { "logo": { "topbarLogoRenderer": {
                    "iconImage": { "iconType": "YOUTUBE_PREMIUM_LOGO" },
                    "tooltipText": { "runs": [{ "text": "YouTube Premium Home" }] }
                }}}}
            })),
            Some(true)
        );
        assert!(is_logged_out(&json!({
            "responseContext": { "serviceTrackingParams": [{ "params": [{ "key": "logged_in", "value": "0" }] }] }
        })));
        assert!(!is_logged_out(&json!({ "contents": {} })));
    }

    #[test]
    fn playlist_channel_podcast_and_moods_fixtures() {
        let (pl_tracks, pl_cont) = playlist(&fixture("playlist"));
        assert_eq!(pl_tracks.len(), 4);
        assert_eq!(pl_tracks[0].video_id, "OMOGaugKpzs");
        assert_eq!(pl_cont.as_deref(), Some("SCRUBBED_CONTINUATION_TOKEN"));

        let pl_page = collection(&fixture("playlist_page"), "VLRDCLAK5uy_l9zGPtwEeIpwVXtBZ216yRhklsre5bbOM")
            .expect("playlist page");
        assert_eq!(pl_page.title, "The Hits: '70s");
        assert!(!pl_page.is_album);
        assert!(pl_page.tracks.iter().all(|t| t.set_video_id.is_some()));

        let pod = collection(&fixture("podcast"), "MPSPPLOftnzGIKwJB1h6ErEcFJTObuqqGNZPXI")
            .expect("podcast");
        assert_eq!(pod.title, "The Anjunadeep Edition");
        assert_eq!(pod.tracks.len(), 2);
        assert_eq!(pod.tracks[0].duration, Some(3720.0));

        let ch = artist(&fixture("channel")).expect("channel");
        assert!(ch.is_channel);
        assert_eq!(ch.name, "Anjunadeep");

        let moods = browse(&fixture("moods_and_genres"));
        assert_eq!(moods.title.as_deref(), Some("Moods & genres"));
        assert_eq!(moods.shelves.len(), 2);
    }

    #[test]
    fn watch_next_lyrics_related_and_comments_parsing() {
        let wn = watch_next(&json!({
            "contents": {
                "singleColumnMusicWatchNextResultsRenderer": {
                    "tabbedRenderer": {
                        "watchNextTabbedResultsRenderer": {
                            "tabs": [
                                {
                                    "tabRenderer": {
                                        "content": {
                                            "musicQueueRenderer": {
                                                "content": {
                                                    "playlistPanelRenderer": {
                                                        "contents": [
                                                            {
                                                                "playlistPanelVideoRenderer": {
                                                                    "videoId": "abc123",
                                                                    "title": { "runs": [{ "text": "Home" }] },
                                                                    "longBylineText": {
                                                                        "runs": [{
                                                                            "text": "Marsh",
                                                                            "navigationEndpoint": {
                                                                                "browseEndpoint": {
                                                                                    "browseId": "UC123",
                                                                                    "browseEndpointContextSupportedConfigs": {
                                                                                        "browseEndpointContextMusicConfig": { "pageType": "MUSIC_PAGE_TYPE_ARTIST" }
                                                                                    }
                                                                                }
                                                                            }
                                                                        }]
                                                                    },
                                                                    "lengthText": { "runs": [{ "text": "4:30" }] },
                                                                    "thumbnail": { "thumbnails": [{ "url": "https://i.ytimg.com/vi/abc/hqdefault.jpg", "width": 120, "height": 90 }] }
                                                                }
                                                            }
                                                        ]
                                                    }
                                                }
                                            }
                                        }
                                    }
                                },
                                {
                                    "tabRenderer": {
                                        "endpoint": { "browseEndpoint": { "browseId": "MPLYt_test" } }
                                    }
                                },
                                {
                                    "tabRenderer": {
                                        "content": {
                                            "sectionListRenderer": {
                                                "continuations": [{ "reloadContinuationData": { "continuation": "CMT_TOK" } }]
                                            }
                                        }
                                    }
                                },
                                {
                                    "tabRenderer": {
                                        "endpoint": { "browseEndpoint": { "browseId": "MPTRt_test" } }
                                    }
                                }
                            ]
                        }
                    }
                }
            }
        }));
        assert_eq!(wn.lyrics_id.as_deref(), Some("MPLYt_test"));
        assert_eq!(wn.related_id.as_deref(), Some("MPTRt_test"));
        assert_eq!(wn.comments_token.as_deref(), Some("CMT_TOK"));
        assert_eq!(wn.queue.len(), 1);
        assert_eq!(wn.queue[0].video_id, "abc123");
        assert_eq!(wn.queue[0].duration, Some(270.0));

        let lyr = lyrics(&json!({
            "contents": {
                "sectionListRenderer": {
                    "contents": [{
                        "musicDescriptionShelfRenderer": {
                            "description": { "runs": [{ "text": "Line 1\nLine 2" }] },
                            "footer": { "runs": [{ "text": "Source: LyricFind" }] }
                        }
                    }]
                }
            }
        }))
        .expect("plain lyrics");
        assert_eq!(lyr.lines.len(), 2);
        assert!(!lyr.is_synced);
        assert_eq!(lyr.source.as_deref(), Some("Source: LyricFind"));

        let timed = timed_lyrics(&json!({
            "contents": {
                "elementRenderer": {
                    "newElement": {
                        "type": {
                            "componentType": {
                                "model": {
                                    "timedLyricsModel": {
                                        "lyricsData": {
                                            "sourceMessage": "Musixmatch",
                                            "timedLyricsData": [
                                                { "lyricLine": "First", "cueRange": { "startTimeMilliseconds": 1500 } },
                                                { "lyricLine": "Second", "cueRange": { "startTimeMilliseconds": 4200 } }
                                            ]
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }))
        .expect("timed lyrics");
        assert!(timed.is_synced);
        assert_eq!(timed.lines[0].start, Some(1.5));

        let cmt = comments(&json!({
            "onResponseReceivedEndpoints": [{
                "reloadContinuationItemsCommand": {
                    "continuationItems": [
                        { "commentsHeaderRenderer": { "countText": { "runs": [{ "text": "42 Comments" }] } } },
                        { "commentThreadRenderer": { "commentViewModel": { "commentId": "c1", "commentKey": "ck1", "toolbarStateKey": "tk1" } } }
                    ]
                }
            }],
            "frameworkUpdates": {
                "entityBatchUpdate": {
                    "mutations": [
                        { "entityKey": "ck1", "payload": { "commentEntityPayload": { "properties": { "commentId": "c1", "content": { "content": "Love this track!" }, "publishedTime": "2 days ago" }, "author": { "displayName": "Alice" }, "toolbar": { "likeCountNotliked": "12" } } } },
                        { "entityKey": "tk1", "payload": { "engagementToolbarStateEntityPayload": { "heartState": "TOOLBAR_HEART_STATE_HEARTED" } } }
                    ]
                }
            }
        }));
        assert_eq!(cmt.count.as_deref(), Some("42 Comments"));
        assert_eq!(cmt.comments.len(), 1);
        assert_eq!(cmt.comments[0].author, "Alice");
        assert!(cmt.comments[0].is_hearted);

        let parsed_lrc = lrclib(&json!({
            "syncedLyrics": "[ar:Marsh]\n[00:12.50][01:02.00]Repeated chorus\n[00:05.25]First line\n"
        }))
        .expect("lrc lyrics");
        assert!(parsed_lrc.is_synced);
        assert_eq!(parsed_lrc.source.as_deref(), Some("LRCLib"));
        assert_eq!(parsed_lrc.lines.len(), 3);
        assert_eq!(parsed_lrc.lines[0].text, "First line");
        assert_eq!(parsed_lrc.lines[0].start, Some(5.25));
        assert_eq!(parsed_lrc.lines[1].start, Some(12.50));
        assert_eq!(parsed_lrc.lines[2].start, Some(62.0));
    }
}
