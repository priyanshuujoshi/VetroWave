import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { invoke } from "@tauri-apps/api/core";
import { listen } from "@tauri-apps/api/event";
import {
  ChevronDownIcon,
  ChevronLeftIcon,
  ChevronRightIcon,
  ChevronUpIcon,
  DiscIcon,
  ExpandIcon,
  ExploreIcon,
  HeartIcon,
  HistoryIcon,
  HomeIcon,
  LyricsIcon,
  MusicNoteIcon,
  NextIcon,
  PaletteIcon,
  PauseIcon,
  PlayIcon,
  PlaylistIcon,
  PrevIcon,
  RepeatIcon,
  SearchIcon,
  ShuffleIcon,
  SidebarIcon,
  ThumbDownIcon,
  ThumbUpIcon,
  TrashIcon,
  UserIcon,
  UsersIcon,
  VolumeIcon,
} from "./icons";
import {
  DEFAULT_THEME_SETTINGS,
  extractPaletteFromDataUrl,
  hexToRgb,
  loadThemeSettings,
  saveThemeSettings,
  THEME_PRESETS,
  type GlassMode,
  type ThemePalette,
  type ThemePresetId,
  type ThemeSettings,
} from "./theme";
import type {
  ArtistPage,
  AuthState,
  BrowsePage,
  CollectionPage,
  CommentsPage,
  HistorySection,
  HomePage,
  LibraryPage,
  LibrarySection,
  LibrarySort,
  Lyrics,
  PlaybackSnapshot,
  PlaylistCard,
  Rating,
  RelatedPage,
  ResolvedLink,
  SearchFilter,
  SearchResults,
  SearchSuggestions,
  Shelf,
  ShelfItem,
  Thumbnail,
  Track,
  WatchNext,
} from "./types";

type Route =
  | { kind: "home" }
  | { kind: "explore" }
  | { kind: "search"; query: string; filter: SearchFilter | null }
  | { kind: "browse"; browseId: string; params: string | null; title?: string }
  | { kind: "collection"; browseId: string }
  | { kind: "artist"; browseId: string }
  | { kind: "liked" }
  | { kind: "library"; section: LibrarySection }
  | { kind: "history" };

const DEFAULT_AUTH: AuthState = {
  signedIn: false,
  accountId: null,
  name: null,
  handle: null,
  photo: null,
  authUser: 0,
  pageId: null,
  isPremium: null,
  channels: [],
};

const SEARCH_FILTERS: { label: string; value: SearchFilter | null }[] = [
  { label: "All", value: null },
  { label: "Songs", value: "songs" },
  { label: "Videos", value: "videos" },
  { label: "Albums", value: "albums" },
  { label: "Artists", value: "artists" },
  { label: "Playlists", value: "playlists" },
];

function bestThumb(thumbs: Thumbnail[]): string | undefined {
  if (thumbs.length === 0) return undefined;
  return thumbs[thumbs.length - 1]?.url ?? thumbs[0]?.url;
}

function formatTime(secs: number): string {
  if (!Number.isFinite(secs) || secs < 0) return "0:00";
  const total = Math.floor(secs);
  const h = Math.floor(total / 3600);
  const m = Math.floor((total % 3600) / 60);
  const s = total % 60;
  if (h > 0) {
    return `${h}:${String(m).padStart(2, "0")}:${String(s).padStart(2, "0")}`;
  }
  return `${m}:${String(s).padStart(2, "0")}`;
}

function formatRemaining(position: number, duration: number): string {
  if (!Number.isFinite(duration) || duration <= 0) return "-0:00";
  return `-${formatTime(Math.max(0, duration - position))}`;
}

function artistLine(track: Track): string {
  if (track.artists.length > 0) {
    return track.artists.map((a) => a.name).join(", ");
  }
  return track.note ?? "YouTube Music";
}

function ExploreButtonIcon({ icon }: { icon: string | null }) {
  const name = icon?.toUpperCase() ?? "";
  if (name.includes("TREND") || name.includes("CHART")) {
    return (
      <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
        <polyline points="22 7 13.5 15.5 8.5 10.5 2 17" />
        <polyline points="16 7 22 7 22 13" />
      </svg>
    );
  }
  if (name.includes("MOOD") || name.includes("TAG") || name.includes("GENRE")) {
    return (
      <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
        <circle cx="12" cy="12" r="9" />
        <path d="M8 14s1.5 2 4 2 4-2 4-2" />
        <line x1="9" y1="9" x2="9.01" y2="9" />
        <line x1="15" y1="9" x2="15.01" y2="9" />
      </svg>
    );
  }
  return (
    <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
      <path d="M12 3l1.9 4.6L18.5 9.5l-4.6 1.9L12 16l-1.9-4.6L5.5 9.5l4.6-1.9L12 3z" />
    </svg>
  );
}

function tracksFromShelf(shelf: Shelf): Track[] {
  return shelf.items
    .filter((i): i is { kind: "track"; value: Track } => i.kind === "track")
    .map((i) => i.value);
}

export default function App() {
  const [history, setHistory] = useState<Route[]>([{ kind: "home" }]);
  const [historyIdx, setHistoryIdx] = useState(0);
  const route = history[historyIdx] ?? { kind: "home" };

  const [sidebarOpen, setSidebarOpen] = useState(() => window.innerWidth >= 860);
  const [nowPlayingOpen, setNowPlayingOpen] = useState(false);
  const [nowPlayingTab, setNowPlayingTab] = useState<
    "upNext" | "lyrics" | "comments" | "related"
  >("upNext");
  const [isFullscreen, setIsFullscreen] = useState(false);
  const [volumePopoverOpen, setVolumePopoverOpen] = useState(false);
  const [themePopoverOpen, setThemePopoverOpen] = useState(false);

  const [themeSettings, setThemeSettings] = useState<ThemeSettings>(loadThemeSettings);
  const [albumPalette, setAlbumPalette] = useState<ThemePalette | null>(null);
  const [scrollY, setScrollY] = useState(0);

  const [watchNext, setWatchNext] = useState<WatchNext | null>(null);
  const [watchNextLoadedFor, setWatchNextLoadedFor] = useState<string | null>(null);
  const [lyricsData, setLyricsData] = useState<Lyrics | null>(null);
  const [lyricsLoading, setLyricsLoading] = useState(false);
  const [lyricsForVideo, setLyricsForVideo] = useState<string | null>(null);
  const [lyricsFollowPaused, setLyricsFollowPaused] = useState(false);
  const [commentsData, setCommentsData] = useState<CommentsPage | null>(null);
  const [commentsLoading, setCommentsLoading] = useState(false);
  const [relatedData, setRelatedData] = useState<RelatedPage | null>(null);
  const [relatedLoading, setRelatedLoading] = useState(false);

  const [homePage, setHomePage] = useState<HomePage | null>(null);
  const [activeChip, setActiveChip] = useState<string | null>(null);
  const [explorePage, setExplorePage] = useState<BrowsePage | null>(null);
  const [browsePage, setBrowsePage] = useState<BrowsePage | null>(null);
  const [collectionPage, setCollectionPage] = useState<CollectionPage | null>(null);
  const [artistPage, setArtistPage] = useState<ArtistPage | null>(null);

  const [auth, setAuth] = useState<AuthState>(DEFAULT_AUTH);
  const [authPopoverOpen, setAuthPopoverOpen] = useState(false);
  const [authBusy, setAuthBusy] = useState(false);
  const [likedTracks, setLikedTracks] = useState<Track[] | null>(null);
  const [libraryPage, setLibraryPage] = useState<LibraryPage | null>(null);
  const [historySections, setHistorySections] = useState<HistorySection[] | null>(null);
  const [userPlaylists, setUserPlaylists] = useState<PlaylistCard[]>([]);
  const [ratings, setRatings] = useState<Record<string, Rating>>({});
  const [subscribedChannels, setSubscribedChannels] = useState<Record<string, boolean>>({});

  const [pageLoading, setPageLoading] = useState(false);
  const [pageError, setPageError] = useState<string | null>(null);

  const [query, setQuery] = useState("");
  const [filter, setFilter] = useState<SearchFilter | null>(null);
  const [suggestions, setSuggestions] = useState<SearchSuggestions | null>(null);
  const [showSuggestions, setShowSuggestions] = useState(false);
  const [searchResults, setSearchResults] = useState<SearchResults | null>(null);

  const [contextTracks, setContextTracks] = useState<Track[]>([]);
  const [contextLabel, setContextLabel] = useState<string>("Current list");

  const [player, setPlayer] = useState<PlaybackSnapshot>({
    isPlaying: false,
    isLoading: false,
    positionSecs: 0,
    durationSecs: 0,
    volume: 0.85,
    codec: null,
    currentTrack: null,
    error: null,
  });
  const [scrubbingSecs, setScrubbingSecs] = useState<number | null>(null);

  const lastVolumeRef = useRef(0.85);
  const searchInputRef = useRef<HTMLInputElement | null>(null);
  const searchBoxRef = useRef<HTMLDivElement | null>(null);
  const volBoxRef = useRef<HTMLDivElement | null>(null);
  const themeBoxRef = useRef<HTMLDivElement | null>(null);
  const authBoxRef = useRef<HTMLDivElement | null>(null);
  const scrollViewRef = useRef<HTMLElement | null>(null);
  const lyricsListRef = useRef<HTMLDivElement | null>(null);
  const activeLyricRef = useRef<HTMLButtonElement | null>(null);
  const lyricsPauseTimerRef = useRef<number | null>(null);

  const navigate = useCallback(
    (next: Route) => {
      setHistory((prev) => [...prev.slice(0, historyIdx + 1), next]);
      setHistoryIdx((i) => i + 1);
      setNowPlayingOpen(false);
      setShowSuggestions(false);
      setScrollY(0);
      if (scrollViewRef.current) {
        scrollViewRef.current.scrollTop = 0;
      }
    },
    [historyIdx]
  );

  const canGoBack = historyIdx > 0;
  const canGoForward = historyIdx < history.length - 1;

  const goBack = useCallback(() => {
    if (canGoBack) setHistoryIdx((i) => i - 1);
  }, [canGoBack]);

  const goForward = useCallback(() => {
    if (canGoForward) setHistoryIdx((i) => i + 1);
  }, [canGoForward]);

  const loadHome = useCallback(async (chipParams: string | null = null) => {
    setPageLoading(true);
    setPageError(null);
    setActiveChip(chipParams);
    try {
      const data = await invoke<HomePage>("home", { chipParams });
      setHomePage(data);
    } catch (err) {
      setPageError(String(err));
    } finally {
      setPageLoading(false);
    }
  }, []);

  const loadMoreHome = async () => {
    if (!homePage?.continuation) return;
    setPageLoading(true);
    try {
      const more = await invoke<HomePage>("home_continuation", {
        token: homePage.continuation,
      });
      setHomePage((prev) =>
        prev
          ? {
              ...prev,
              shelves: [...prev.shelves, ...more.shelves],
              continuation: more.continuation,
            }
          : more
      );
    } catch (err) {
      setPageError(String(err));
    } finally {
      setPageLoading(false);
    }
  };

  useEffect(() => {
    let cancelled = false;
    const loadRoute = async () => {
      setPageError(null);
      if (route.kind === "home") {
        if (!homePage) {
          await loadHome(activeChip);
        }
        return;
      }
      setPageLoading(true);
      try {
        if (route.kind === "explore") {
          const data = await invoke<BrowsePage>("browse", {
            browseId: "FEmusic_explore",
            params: null,
          });
          if (!cancelled) setExplorePage(data);
        } else if (route.kind === "browse") {
          const data = await invoke<BrowsePage>("browse", {
            browseId: route.browseId,
            params: route.params,
          });
          if (!cancelled) setBrowsePage(data);
        } else if (route.kind === "collection") {
          const data = await invoke<CollectionPage>("collection", {
            browseId: route.browseId,
          });
          if (!cancelled) setCollectionPage(data);
        } else if (route.kind === "artist") {
          const data = await invoke<ArtistPage>("artist", {
            browseId: route.browseId,
          });
          if (!cancelled) setArtistPage(data);
        } else if (route.kind === "search") {
          const data = await invoke<SearchResults>("search", {
            query: route.query,
            filter: route.filter,
          });
          if (!cancelled) setSearchResults(data);
        } else if (route.kind === "liked") {
          const data = await invoke<Track[]>("liked_songs");
          if (!cancelled) {
            setLikedTracks(data);
            setRatings((prev) => {
              const next = { ...prev };
              for (const t of data) next[t.videoId] = "like";
              return next;
            });
          }
        } else if (route.kind === "library") {
          const data = await invoke<LibraryPage>("library", {
            section: route.section,
            sort: null,
          });
          if (!cancelled) setLibraryPage(data);
        } else if (route.kind === "history") {
          const data = await invoke<HistorySection[]>("history");
          if (!cancelled) setHistorySections(data);
        }
      } catch (err) {
        if (!cancelled) setPageError(String(err));
      } finally {
        if (!cancelled) setPageLoading(false);
      }
    };
    loadRoute();
    return () => {
      cancelled = true;
    };
  }, [route, homePage, activeChip, loadHome]);

  useEffect(() => {
    invoke<AuthState>("auth_state")
      .then(setAuth)
      .catch(() => {});
    const unlistenAuthPromise = listen<AuthState>("auth-changed", (event) => {
      setAuth(event.payload);
      setAuthBusy(false);
      setHomePage(null);
      setLikedTracks(null);
      setLibraryPage(null);
      setHistorySections(null);
      if (!event.payload.signedIn) {
        setUserPlaylists([]);
      }
    });
    invoke<PlaybackSnapshot>("player_state")
      .then(setPlayer)
      .catch(() => {});
    const unlistenPromise = listen<PlaybackSnapshot>("player-state", (event) => {
      setPlayer(event.payload);
    });
    return () => {
      unlistenAuthPromise.then((unlisten) => unlisten());
      unlistenPromise.then((unlisten) => unlisten());
    };
  }, []);

  useEffect(() => {
    if (!auth.signedIn) {
      setUserPlaylists([]);
      return;
    }
    let cancelled = false;
    invoke<PlaylistCard[]>("user_playlists")
      .then((list) => {
        if (!cancelled) setUserPlaylists(list);
      })
      .catch(() => {});
    return () => {
      cancelled = true;
    };
  }, [auth.signedIn, auth.pageId]);

  useEffect(() => {
    const onDocClick = (e: MouseEvent) => {
      const target = e.target as Node;
      if (searchBoxRef.current && !searchBoxRef.current.contains(target)) {
        setShowSuggestions(false);
      }
      if (volBoxRef.current && !volBoxRef.current.contains(target)) {
        setVolumePopoverOpen(false);
      }
      if (themeBoxRef.current && !themeBoxRef.current.contains(target)) {
        setThemePopoverOpen(false);
      }
      if (authBoxRef.current && !authBoxRef.current.contains(target)) {
        setAuthPopoverOpen(false);
      }
    };
    document.addEventListener("mousedown", onDocClick);
    return () => document.removeEventListener("mousedown", onDocClick);
  }, []);

  useEffect(() => {
    const trimmed = query.trim();
    if (!trimmed) {
      setSuggestions(null);
      return;
    }
    const timer = window.setTimeout(async () => {
      try {
        const s = await invoke<SearchSuggestions>("search_suggestions", { input: trimmed });
        setSuggestions(s);
      } catch {
        setSuggestions(null);
      }
    }, 220);
    return () => window.clearTimeout(timer);
  }, [query]);

  const playTrack = useCallback(
    async (track: Track, list?: Track[], label?: string) => {
      if (list && list.length > 0) {
        setContextTracks(list);
        if (label) setContextLabel(label);
      }
      try {
        const snap = await invoke<PlaybackSnapshot>("play_track", { track });
        setPlayer(snap);
      } catch (err) {
        setPlayer((p) => ({ ...p, error: String(err) }));
      }
    },
    []
  );

  const togglePlay = useCallback(async () => {
    if (!player.currentTrack) return;
    const snap = await invoke<PlaybackSnapshot>("toggle_play");
    setPlayer(snap);
  }, [player.currentTrack]);

  const commitSeek = useCallback(async (seconds: number) => {
    setScrubbingSecs(null);
    const snap = await invoke<PlaybackSnapshot>("seek_playback", { seconds });
    setPlayer(snap);
  }, []);

  const stepTrack = useCallback(
    (delta: -1 | 1) => {
      if (!player.currentTrack) return;
      if (delta === -1 && player.positionSecs > 3) {
        commitSeek(0);
        return;
      }
      const idx = contextTracks.findIndex(
        (t) => t.videoId === player.currentTrack?.videoId
      );
      if (idx === -1) return;
      const next = contextTracks[idx + delta];
      if (next) {
        playTrack(next);
      }
    },
    [player.currentTrack, player.positionSecs, contextTracks, commitSeek, playTrack]
  );

  const toggleFullscreen = useCallback(async () => {
    try {
      const next = await invoke<boolean>("toggle_fullscreen");
      setIsFullscreen(next);
    } catch {
      // ignore if unsupported
    }
  }, []);

  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      const tag = (e.target as HTMLElement | null)?.tagName;
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "f") {
        e.preventDefault();
        setSidebarOpen(true);
        setTimeout(() => searchInputRef.current?.focus(), 30);
        return;
      }
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "s") {
        e.preventDefault();
        setSidebarOpen((v) => !v);
        return;
      }
      if (e.key === "F11") {
        e.preventDefault();
        toggleFullscreen();
        return;
      }
      if (e.key === "Escape" && nowPlayingOpen) {
        setNowPlayingOpen(false);
        return;
      }
      if (e.code === "Space" && tag !== "INPUT" && tag !== "TEXTAREA") {
        e.preventDefault();
        togglePlay();
      }
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [togglePlay, toggleFullscreen, nowPlayingOpen]);

  const changeVolume = async (vol: number) => {
    if (vol > 0) lastVolumeRef.current = vol;
    const snap = await invoke<PlaybackSnapshot>("set_volume", { volume: vol });
    setPlayer(snap);
  };

  const openItem = (item: ShelfItem, shelfTracks?: Track[], shelfTitle?: string) => {
    if (item.kind === "track") {
      playTrack(item.value, shelfTracks, shelfTitle);
    } else if (item.kind === "album" || item.kind === "playlist") {
      navigate({ kind: "collection", browseId: item.value.browseId });
    } else if (item.kind === "artist") {
      navigate({ kind: "artist", browseId: item.value.browseId });
    } else if (item.kind === "button") {
      navigate({
        kind: "browse",
        browseId: item.value.browseId,
        params: item.value.params,
        title: item.value.title,
      });
    }
  };

  const loadMoreSearch = async () => {
    if (!searchResults?.continuation) return;
    setPageLoading(true);
    try {
      const more = await invoke<SearchResults>("search_continuation", {
        token: searchResults.continuation,
      });
      setSearchResults((prev) => {
        if (!prev) return more;
        const extra = more.sections.flatMap((s) => s.items);
        const sections = [...prev.sections];
        if (sections.length > 0 && extra.length > 0) {
          sections[sections.length - 1] = {
            ...sections[sections.length - 1],
            items: [...sections[sections.length - 1].items, ...extra],
          };
        }
        return { ...prev, sections, continuation: more.continuation };
      });
    } catch (err) {
      setPageError(String(err));
    } finally {
      setPageLoading(false);
    }
  };

  const loadMoreCollection = async () => {
    if (!collectionPage?.continuation) return;
    setPageLoading(true);
    try {
      const [moreTracks, nextToken] = await invoke<[Track[], string | null]>(
        "collection_continuation",
        { token: collectionPage.continuation }
      );
      setCollectionPage((prev) =>
        prev
          ? {
              ...prev,
              tracks: [...prev.tracks, ...moreTracks],
              continuation: nextToken,
            }
          : prev
      );
    } catch (err) {
      setPageError(String(err));
    } finally {
      setPageLoading(false);
    }
  };

  const openSignIn = async () => {
    setPageError(null);
    setAuthBusy(true);
    try {
      await invoke("open_sign_in_window");
    } catch (err) {
      setPageError(String(err));
    } finally {
      setAuthBusy(false);
    }
  };

  const handleSignOut = async () => {
    setAuthPopoverOpen(false);
    setAuthBusy(true);
    try {
      const next = await invoke<AuthState>("sign_out");
      setAuth(next);
    } catch (err) {
      setPageError(String(err));
    } finally {
      setAuthBusy(false);
    }
  };

  const handleSwitchChannel = async (pageId: string | null) => {
    setAuthBusy(true);
    setAuthPopoverOpen(false);
    try {
      const next = await invoke<AuthState>("switch_brand_channel", { pageId });
      setAuth(next);
    } catch (err) {
      setPageError(String(err));
    } finally {
      setAuthBusy(false);
    }
  };

  const handleSortLibrary = async (section: LibrarySection, sort: LibrarySort) => {
    setPageLoading(true);
    setPageError(null);
    try {
      const page = await invoke<LibraryPage>("library", { section, sort });
      setLibraryPage(page);
    } catch (err) {
      setPageError(String(err));
    } finally {
      setPageLoading(false);
    }
  };

  const loadMoreLibrary = async () => {
    if (!libraryPage?.continuation) return;
    setPageLoading(true);
    try {
      const more = await invoke<LibraryPage>("library_continuation", {
        token: libraryPage.continuation,
      });
      setLibraryPage((prev) =>
        prev
          ? {
              ...prev,
              items: [...prev.items, ...more.items],
              continuation: more.continuation,
            }
          : more
      );
    } catch (err) {
      setPageError(String(err));
    } finally {
      setPageLoading(false);
    }
  };

  const handleRemoveHistory = async (feedbackToken: string) => {
    try {
      await invoke("remove_from_history", { feedbackToken });
      setHistorySections((prev) =>
        prev
          ? prev
              .map((sec) => ({
                ...sec,
                items: sec.items.filter((i) => i.feedbackToken !== feedbackToken),
              }))
              .filter((sec) => sec.items.length > 0)
          : prev
      );
    } catch (err) {
      setPageError(String(err));
    }
  };

  const handleRate = async (videoId: string, desired: "like" | "dislike") => {
    if (!auth.signedIn) {
      await openSignIn();
      return;
    }
    const current = ratings[videoId] ?? "indifferent";
    const next: Rating = current === desired ? "indifferent" : desired;
    setRatings((prev) => ({ ...prev, [videoId]: next }));
    try {
      await invoke("rate_song", { videoId, rating: next });
    } catch (err) {
      setRatings((prev) => ({ ...prev, [videoId]: current }));
      setPageError(String(err));
    }
  };

  const handleSubscribe = async (channelId: string) => {
    if (!auth.signedIn) {
      await openSignIn();
      return;
    }
    const currently = subscribedChannels[channelId] ?? false;
    const next = !currently;
    setSubscribedChannels((prev) => ({ ...prev, [channelId]: next }));
    try {
      await invoke("subscribe_channel", { channelId, subscribed: next });
    } catch (err) {
      setSubscribedChannels((prev) => ({ ...prev, [channelId]: currently }));
      setPageError(String(err));
    }
  };

  const activeArtwork = useMemo(
    () => (player.currentTrack ? bestThumb(player.currentTrack.thumbnails) : undefined),
    [player.currentTrack]
  );

  const smallestArtwork = useMemo(
    () =>
      player.currentTrack
        ? player.currentTrack.thumbnails[0]?.url ?? activeArtwork
        : undefined,
    [player.currentTrack, activeArtwork]
  );

  // Save theme settings whenever changed
  useEffect(() => {
    saveThemeSettings(themeSettings);
  }, [themeSettings]);

  // Extract dynamic palette from the current track's cover when dynamic mode is active
  useEffect(() => {
    const wantsAlbumArt =
      themeSettings.followAlbumArt || themeSettings.presetId === "album-art";
    if (!wantsAlbumArt || !smallestArtwork) {
      if (!smallestArtwork) setAlbumPalette(null);
      return;
    }
    let cancelled = false;
    invoke<string>("fetch_thumbnail_data_url", { url: smallestArtwork })
      .then((dataUrl) => extractPaletteFromDataUrl(dataUrl))
      .then((palette) => {
        if (!cancelled) setAlbumPalette(palette);
      })
      .catch(() => {
        // fallback cleanly to current preset if thumbnail fetch fails
      });
    return () => {
      cancelled = true;
    };
  }, [smallestArtwork, themeSettings.followAlbumArt, themeSettings.presetId]);

  const effectivePalette: ThemePalette = useMemo(() => {
    const dynamicActive =
      (themeSettings.followAlbumArt || themeSettings.presetId === "album-art") &&
      albumPalette !== null;
    if (dynamicActive && albumPalette) {
      return albumPalette;
    }
    if (themeSettings.presetId === "custom") {
      return {
        primary: themeSettings.customPrimary,
        secondary: themeSettings.customSecondary,
        deep: themeSettings.customDeep,
        mode: themeSettings.customMode ?? "dark",
      };
    }
    return (
      THEME_PRESETS.find((p) => p.id === themeSettings.presetId)?.palette ??
      THEME_PRESETS[0].palette
    );
  }, [themeSettings, albumPalette]);

  // Load WatchNext tabs (Up Next, Lyrics ID, Comments token, Related ID) when current track changes
  useEffect(() => {
    const vid = player.currentTrack?.videoId;
    setWatchNext(null);
    setWatchNextLoadedFor(null);
    setLyricsData(null);
    setLyricsForVideo(null);
    setLyricsFollowPaused(false);
    setCommentsData(null);
    setRelatedData(null);
    if (!vid) return;
    let cancelled = false;
    invoke<WatchNext>("watch_next", { videoId: vid })
      .then((wn) => {
        if (!cancelled) {
          setWatchNext(wn);
          setWatchNextLoadedFor(vid);
        }
      })
      .catch(() => {
        if (!cancelled) setWatchNextLoadedFor(vid);
      });
    return () => {
      cancelled = true;
    };
  }, [player.currentTrack?.videoId]);

  useEffect(() => {
    const track = player.currentTrack;
    if (!track) return;
    if (lyricsForVideo === track.videoId) return;
    if (watchNextLoadedFor !== track.videoId) return;
    if (!nowPlayingOpen && nowPlayingTab !== "lyrics") return;

    let cancelled = false;
    setLyricsLoading(true);
    invoke<Lyrics | null>("ytm_lyrics", {
      browseId: watchNext?.lyricsId ?? null,
      title: track.title,
      artist: artistLine(track),
      album: track.album?.name ?? null,
      duration: player.durationSecs > 0 ? player.durationSecs : track.duration,
    })
      .then((res) => {
        if (!cancelled) {
          setLyricsData(res);
          setLyricsForVideo(track.videoId);
        }
      })
      .catch(() => {
        if (!cancelled) setLyricsForVideo(track.videoId);
      })
      .finally(() => {
        if (!cancelled) setLyricsLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [
    player.currentTrack,
    player.durationSecs,
    watchNext,
    watchNextLoadedFor,
    lyricsForVideo,
    nowPlayingOpen,
    nowPlayingTab,
  ]);

  useEffect(() => {
    if (
      !nowPlayingOpen ||
      nowPlayingTab !== "comments" ||
      !watchNext?.commentsToken ||
      commentsData
    ) {
      return;
    }
    let cancelled = false;
    setCommentsLoading(true);
    invoke<CommentsPage>("comments_page", { token: watchNext.commentsToken })
      .then((res) => {
        if (!cancelled) setCommentsData(res);
      })
      .catch(() => {})
      .finally(() => {
        if (!cancelled) setCommentsLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [nowPlayingOpen, nowPlayingTab, watchNext?.commentsToken, commentsData]);

  useEffect(() => {
    if (!nowPlayingOpen || nowPlayingTab !== "related" || !watchNext?.relatedId || relatedData) {
      return;
    }
    let cancelled = false;
    setRelatedLoading(true);
    invoke<RelatedPage>("related_page", { browseId: watchNext.relatedId })
      .then((res) => {
        if (!cancelled) setRelatedData(res);
      })
      .catch(() => {})
      .finally(() => {
        if (!cancelled) setRelatedLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [nowPlayingOpen, nowPlayingTab, watchNext?.relatedId, relatedData]);

  const rootThemeStyle = useMemo(() => {
    const p = hexToRgb(effectivePalette.primary);
    const s = hexToRgb(effectivePalette.secondary);
    const d = hexToRgb(effectivePalette.deep);
    const isLight = effectivePalette.mode === "light";
    const glassMode: GlassMode =
      themeSettings.liquidGlass === false
        ? "off"
        : themeSettings.glassMode ?? "frosted";
    const clarity = themeSettings.glassClarity / 100;
    const opacity = (themeSettings.glassOpacity ?? 28) / 100;
    const blurPx =
      glassMode === "off"
        ? 0
        : glassMode === "clear"
        ? Math.max(8, Math.round(16 - clarity * 6))
        : Math.round(36 - clarity * 8);
    const tintAlpha =
      glassMode === "clear"
        ? (isLight ? 0.14 + opacity * 0.28 : opacity * 0.16).toFixed(3)
        : (isLight ? 0.34 + opacity * 0.42 : 0.18 + opacity * 0.32).toFixed(3);
    return {
      "--theme-primary": effectivePalette.primary,
      "--theme-secondary": effectivePalette.secondary,
      "--theme-deep": effectivePalette.deep,
      "--theme-primary-rgb": `${p.r}, ${p.g}, ${p.b}`,
      "--theme-secondary-rgb": `${s.r}, ${s.g}, ${s.b}`,
      "--theme-deep-rgb": `${d.r}, ${d.g}, ${d.b}`,
      "--glass-blur": `${blurPx}px`,
      "--glass-tint-alpha": tintAlpha,
    } as React.CSSProperties;
  }, [
    effectivePalette,
    themeSettings.glassClarity,
    themeSettings.glassOpacity,
    themeSettings.glassMode,
    themeSettings.liquidGlass,
  ]);

  const activePlayerStyle: "toolbar" | "floating" | "sidebar" = useMemo(() => {
    const pref = themeSettings.playerStyle ?? "auto";
    if (pref !== "auto") return pref;
    if (scrollY >= 260) {
      return sidebarOpen ? "sidebar" : "floating";
    }
    if (scrollY >= 80) {
      return "floating";
    }
    return "toolbar";
  }, [themeSettings.playerStyle, scrollY, sidebarOpen]);

  const activeLyricsIdx = useMemo(() => {
    if (!lyricsData?.isSynced) return -1;
    const pos = (scrubbingSecs ?? player.positionSecs) + 0.15;
    let found = -1;
    for (let i = 0; i < lyricsData.lines.length; i++) {
      const start = lyricsData.lines[i].start;
      if (start != null && start <= pos) {
        found = i;
      }
    }
    return found;
  }, [lyricsData, scrubbingSecs, player.positionSecs]);

  const scrollLyricsToActive = useCallback(() => {
    const container = lyricsListRef.current;
    const el = activeLyricRef.current;
    if (!container || !el) return;
    const targetTop = el.offsetTop - container.clientHeight * 0.42 + el.clientHeight * 0.5;
    container.scrollTo({ top: Math.max(0, targetTop), behavior: "smooth" });
  }, []);

  useEffect(() => {
    if (!nowPlayingOpen || nowPlayingTab !== "lyrics") return;
    if (lyricsFollowPaused || activeLyricsIdx < 0) return;
    scrollLyricsToActive();
  }, [activeLyricsIdx, nowPlayingOpen, nowPlayingTab, lyricsFollowPaused, scrollLyricsToActive]);

  const pauseLyricsAutoScroll = () => {
    setLyricsFollowPaused(true);
    if (lyricsPauseTimerRef.current != null) {
      window.clearTimeout(lyricsPauseTimerRef.current);
    }
    lyricsPauseTimerRef.current = window.setTimeout(() => {
      setLyricsFollowPaused(false);
    }, 4500);
  };

  const playFromLyric = async (secs: number) => {
    setLyricsFollowPaused(false);
    if (lyricsPauseTimerRef.current != null) {
      window.clearTimeout(lyricsPauseTimerRef.current);
      lyricsPauseTimerRef.current = null;
    }
    setScrubbingSecs(null);
    try {
      const snap = await invoke<PlaybackSnapshot>("seek_playback", { seconds: secs });
      setPlayer(snap);
      if (!snap.isPlaying) {
        const resumed = await invoke<PlaybackSnapshot>("resume_playback");
        setPlayer(resumed);
      }
    } catch {
      // ignore transient errors
    }
  };

  const selectPreset = (id: ThemePresetId) => {
    const preset = THEME_PRESETS.find((p) => p.id === id);
    setThemeSettings((prev) => ({
      ...prev,
      presetId: id,
      followAlbumArt: id === "album-art" ? true : prev.followAlbumArt && id !== "custom" ? false : prev.followAlbumArt,
      ...(preset
        ? {
            customPrimary: preset.palette.primary,
            customSecondary: preset.palette.secondary,
            customDeep: preset.palette.deep,
            customMode: preset.palette.mode,
          }
        : {}),
    }));
  };

  const displayPosition = scrubbingSecs ?? player.positionSecs;
  const maxDuration = Math.max(player.durationSecs, 1);
  const progressPct =
    player.durationSecs > 0
      ? Math.min(100, Math.max(0, (displayPosition / player.durationSecs) * 100))
      : 0;

  const renderTrackTile = (
    t: Track,
    list: Track[],
    listLabel: string,
    indexBadge?: number
  ) => {
    const active = player.currentTrack?.videoId === t.videoId;
    return (
      <button
        key={`${t.videoId}-${indexBadge ?? ""}-${t.title}`}
        type="button"
        className={`track-tile ${active ? "active" : ""}`}
        onClick={() => playTrack(t, list, listLabel)}
      >
        {indexBadge != null && <span className="tile-rank">{indexBadge}</span>}
        <div className="tile-thumb">
          {bestThumb(t.thumbnails) ? (
            <img src={bestThumb(t.thumbnails)} alt="" loading="lazy" />
          ) : (
            <div className="thumb-placeholder" />
          )}
        </div>
        <div className="tile-meta">
          <div className="tile-title">
            <span>{t.title}</span>
            {t.isExplicit && <span className="badge">E</span>}
          </div>
          <div className="tile-sub">
            {artistLine(t)}
            {t.album ? ` • ${t.album.name}` : ""}
          </div>
        </div>
        {t.duration != null && (
          <span className="tile-dur">{formatTime(t.duration)}</span>
        )}
      </button>
    );
  };

  const renderCard = (item: ShelfItem, idx: number, shelfTracks: Track[], title?: string) => {
    if (item.kind === "track") {
      const t = item.value;
      const active = player.currentTrack?.videoId === t.videoId;
      return (
        <button
          key={`${t.videoId}-${idx}`}
          type="button"
          className={`media-card ${active ? "active" : ""}`}
          onClick={() => playTrack(t, shelfTracks, title)}
        >
          <div className={`media-art ${t.isVideo ? "wide" : ""}`}>
            {bestThumb(t.thumbnails) && (
              <img src={bestThumb(t.thumbnails)} alt="" loading="lazy" />
            )}
          </div>
          <div className="media-title">{t.title}</div>
          <div className="media-sub">{artistLine(t)}</div>
        </button>
      );
    }
    if (item.kind === "album") {
      const a = item.value;
      return (
        <button
          key={`${a.browseId}-${idx}`}
          type="button"
          className="media-card"
          onClick={() => openItem(item)}
        >
          <div className="media-art">
            {bestThumb(a.thumbnails) && (
              <img src={bestThumb(a.thumbnails)} alt="" loading="lazy" />
            )}
          </div>
          <div className="media-title">{a.title}</div>
          <div className="media-sub">{a.subtitle || "Album"}</div>
        </button>
      );
    }
    if (item.kind === "playlist") {
      const p = item.value;
      return (
        <button
          key={`${p.browseId}-${idx}`}
          type="button"
          className="media-card"
          onClick={() => openItem(item)}
        >
          <div className="media-art">
            {bestThumb(p.thumbnails) && (
              <img src={bestThumb(p.thumbnails)} alt="" loading="lazy" />
            )}
          </div>
          <div className="media-title">{p.title}</div>
          <div className="media-sub">{p.subtitle || "Playlist"}</div>
        </button>
      );
    }
    if (item.kind === "artist") {
      const a = item.value;
      return (
        <button
          key={`${a.browseId}-${idx}`}
          type="button"
          className="media-card"
          onClick={() => openItem(item)}
        >
          <div className="media-art round">
            {bestThumb(a.thumbnails) && (
              <img src={bestThumb(a.thumbnails)} alt="" loading="lazy" />
            )}
          </div>
          <div className="media-title">{a.name}</div>
          <div className="media-sub">{a.subtitle || "Artist"}</div>
        </button>
      );
    }
    return null;
  };

  const renderShelf = (shelf: Shelf, idx: number, numbered = false) => {
    const allButtons = shelf.items.every((i) => i.kind === "button");
    if (allButtons) {
      return (
        <div key={idx} className="shelf">
          {shelf.title && <h2>{shelf.title}</h2>}
          <div className="explore-buttons">
            {shelf.items.map((item, i) => {
              if (item.kind !== "button") return null;
              const b = item.value;
              return (
                <button
                  key={`${b.browseId}-${i}`}
                  type="button"
                  className="explore-tile"
                  onClick={() => openItem(item)}
                >
                  <span className="explore-tile-icon">
                    <ExploreButtonIcon icon={b.icon} />
                  </span>
                  <span>{b.title}</span>
                </button>
              );
            })}
          </div>
        </div>
      );
    }

    const tracks = tracksFromShelf(shelf);
    const mostlyTracks =
      tracks.length > 0 && tracks.length >= Math.ceil(shelf.items.length * 0.6);
    const shelfLabel = shelf.title ?? "YouTube Music";

    if (mostlyTracks) {
      return (
        <div key={idx} className="shelf">
          <div className="shelf-head">
            {shelf.title && <h2>{shelf.title}</h2>}
            <div className="shelf-actions">
              {tracks.length > 1 && (
                <button
                  type="button"
                  className="coral-pill"
                  onClick={() => playTrack(tracks[0], tracks, shelfLabel)}
                >
                  <PlayIcon size={12} />
                  <span>Play all</span>
                </button>
              )}
              {shelf.seeAll && (
                <button
                  type="button"
                  className="glass-pill-sm"
                  onClick={() =>
                    navigate({
                      kind: "browse",
                      browseId: shelf.seeAll!.browseId,
                      params: shelf.seeAll!.params,
                      title: shelf.title ?? undefined,
                    })
                  }
                >
                  See all
                </button>
              )}
            </div>
          </div>
          <div className={numbered ? "track-grid-2" : "track-grid-3"}>
            {shelf.items.map((item, i) =>
              item.kind === "track"
                ? renderTrackTile(
                    item.value,
                    tracks,
                    shelfLabel,
                    numbered ? i + 1 : undefined
                  )
                : null
            )}
          </div>
        </div>
      );
    }

    return (
      <div key={idx} className="shelf">
        <div className="shelf-head">
          {shelf.title && <h2>{shelf.title}</h2>}
          {shelf.seeAll && (
            <button
              type="button"
              className="glass-pill-sm"
              onClick={() =>
                navigate({
                  kind: "browse",
                  browseId: shelf.seeAll!.browseId,
                  params: shelf.seeAll!.params,
                  title: shelf.title ?? undefined,
                })
              }
            >
              See all
            </button>
          )}
        </div>
        <div className="carousel">
          {shelf.items.map((item, i) => renderCard(item, i, tracks, shelfLabel))}
        </div>
      </div>
    );
  };

  const activeGlassMode: GlassMode =
    themeSettings.liquidGlass === false ? "off" : themeSettings.glassMode ?? "frosted";

  return (
    <div
      className="app-root"
      data-theme-mode={effectivePalette.mode}
      data-glass={activeGlassMode}
      style={rootThemeStyle}
    >
      <div className="wallpaper-rays" />
      <div className="top-wash" />
      {/* Dynamic / Theme Ambient Backdrop */}
      {activeArtwork && (themeSettings.followAlbumArt || themeSettings.presetId === "album-art") && (
        <div
          className="ambient-backdrop"
          style={{ backgroundImage: `url(${activeArtwork})` }}
        />
      )}
      <div className="ambient-scrim" />

      <div className={`shell-frame ${sidebarOpen ? "with-sidebar" : "no-sidebar"}`}>
        {/* Smooth Collapsible Liquid Glass Sidebar */}
        <aside className={`glass-sidebar ${sidebarOpen ? "open" : "collapsed"}`}>
            <div className="search-wrap" ref={searchBoxRef}>
              <form
                className="sidebar-search"
                onSubmit={async (e) => {
                  e.preventDefault();
                  const trimmed = query.trim();
                  if (!trimmed) return;
                  if (trimmed.includes("youtube.com") || trimmed.includes("youtu.be")) {
                    try {
                      const link = await invoke<ResolvedLink | null>("resolve_youtube_link", {
                        input: trimmed,
                      });
                      if (link?.track) {
                        await playTrack(link.track, [link.track], "YouTube link");
                        if (link.startSecs && link.startSecs > 0) {
                          window.setTimeout(() => commitSeek(link.startSecs!), 600);
                        }
                        setShowSuggestions(false);
                        return;
                      }
                      if (link?.listId) {
                        navigate({ kind: "collection", browseId: link.listId });
                        return;
                      }
                    } catch {
                      // fall through to search
                    }
                  }
                  navigate({ kind: "search", query: trimmed, filter });
                }}
              >
                <SearchIcon />
                <input
                  ref={searchInputRef}
                  type="search"
                  placeholder="Songs, albums, artists"
                  value={query}
                  onFocus={() => setShowSuggestions(true)}
                  onChange={(e) => {
                    setQuery(e.target.value);
                    setShowSuggestions(true);
                  }}
                />
                <kbd className="kbd-hint">Ctrl+F</kbd>
              </form>

              {showSuggestions &&
                suggestions &&
                (suggestions.queries.length > 0 || suggestions.hits.length > 0) && (
                  <div className="suggestions-popover glass-panel">
                    {suggestions.queries.map((q) => (
                      <button
                        key={q}
                        type="button"
                        className="suggestion-query"
                        onClick={() => {
                          setQuery(q);
                          navigate({ kind: "search", query: q, filter });
                        }}
                      >
                        <SearchIcon />
                        <span>{q}</span>
                      </button>
                    ))}
                    {suggestions.hits.map((hit, idx) => {
                      if (hit.kind === "track") {
                        const t = hit.value;
                        return renderTrackTile(t, [t], "Search suggestions");
                      }
                      if (hit.kind === "artist") {
                        const a = hit.value;
                        return (
                          <button
                            key={`${a.browseId}-${idx}`}
                            type="button"
                            className="track-tile"
                            onClick={() => openItem(hit)}
                          >
                            <div className="tile-thumb round">
                              {bestThumb(a.thumbnails) && (
                                <img src={bestThumb(a.thumbnails)} alt="" />
                              )}
                            </div>
                            <div className="tile-meta">
                              <div className="tile-title">{a.name}</div>
                              <div className="tile-sub">Artist</div>
                            </div>
                          </button>
                        );
                      }
                      if (hit.kind === "album" || hit.kind === "playlist") {
                        const item = hit.value;
                        return (
                          <button
                            key={`${item.browseId}-${idx}`}
                            type="button"
                            className="track-tile"
                            onClick={() => openItem(hit)}
                          >
                            <div className="tile-thumb">
                              {bestThumb(item.thumbnails) && (
                                <img src={bestThumb(item.thumbnails)} alt="" />
                              )}
                            </div>
                            <div className="tile-meta">
                              <div className="tile-title">{item.title}</div>
                              <div className="tile-sub">{item.subtitle}</div>
                            </div>
                          </button>
                        );
                      }
                      return null;
                    })}
                  </div>
                )}
            </div>

            <nav className="sidebar-nav">
              <button
                type="button"
                className={`sidebar-item ${route.kind === "home" ? "active" : ""}`}
                onClick={() => navigate({ kind: "home" })}
              >
                <HomeIcon />
                <span>Home</span>
              </button>
              <button
                type="button"
                className={`sidebar-item ${route.kind === "explore" ? "active" : ""}`}
                onClick={() => navigate({ kind: "explore" })}
              >
                <ExploreIcon />
                <span>Explore</span>
              </button>
            </nav>

            <div className="sidebar-section-label">Library</div>
            <nav className="sidebar-nav">
              <button
                type="button"
                className={`sidebar-item ${route.kind === "liked" ? "active" : ""}`}
                onClick={() => navigate({ kind: "liked" })}
              >
                <HeartIcon />
                <span>Liked songs</span>
              </button>
              <button
                type="button"
                className={`sidebar-item ${
                  route.kind === "library" && route.section === "albums" ? "active" : ""
                }`}
                onClick={() => navigate({ kind: "library", section: "albums" })}
              >
                <DiscIcon />
                <span>Albums</span>
              </button>
              <button
                type="button"
                className={`sidebar-item ${
                  route.kind === "library" && route.section === "artists" ? "active" : ""
                }`}
                onClick={() => navigate({ kind: "library", section: "artists" })}
              >
                <UsersIcon />
                <span>Artists</span>
              </button>
              <button
                type="button"
                className={`sidebar-item ${route.kind === "history" ? "active" : ""}`}
                onClick={() => navigate({ kind: "history" })}
              >
                <HistoryIcon />
                <span>History</span>
              </button>
            </nav>

            {auth.signedIn ? (
              <>
                <div className="sidebar-section-label">Playlists</div>
                <div className="sidebar-playlists">
                  {userPlaylists.map((pl) => (
                    <button
                      key={pl.browseId}
                      type="button"
                      className={`sidebar-item sidebar-playlist-item ${
                        route.kind === "collection" && route.browseId === pl.browseId ? "active" : ""
                      }`}
                      onClick={() => navigate({ kind: "collection", browseId: pl.browseId })}
                      title={pl.title}
                    >
                      <PlaylistIcon />
                      <span className="sidebar-pl-title">{pl.title}</span>
                    </button>
                  ))}
                  {userPlaylists.length === 0 && (
                    <div className="sidebar-note">No saved playlists yet.</div>
                  )}
                </div>
              </>
            ) : (
              <div className="sidebar-signin-card">
                <div className="sidebar-note">
                  Sign in with Google to load your library, liked songs, playlists, and history.
                </div>
                <button
                  type="button"
                  className="coral-pill sidebar-signin-btn"
                  disabled={authBusy}
                  onClick={openSignIn}
                >
                  <UserIcon />
                  <span>{authBusy ? "Opening..." : "Sign in"}</span>
                </button>
              </div>
            )}

            <div className={`card-player p-side ${activePlayerStyle === "sidebar" ? "is-visible" : ""}`}>
                <div className="card-player-top">
                  <button
                    type="button"
                    className="card-player-meta-btn"
                    onClick={() => player.currentTrack && setNowPlayingOpen(true)}
                  >
                    {activeArtwork ? (
                      <img className="card-player-art" src={activeArtwork} alt="" />
                    ) : (
                      <div className="card-player-art placeholder">
                        <MusicNoteIcon />
                      </div>
                    )}
                    <div className="card-player-text">
                      <div className="capsule-title">
                        {player.currentTrack ? player.currentTrack.title : "Not Playing"}
                      </div>
                      <div className="capsule-sub">
                        {player.currentTrack ? artistLine(player.currentTrack) : "Pick a song"}
                      </div>
                    </div>
                  </button>
                  {player.currentTrack && (
                    <button
                      type="button"
                      className={`icon-btn cluster-like-btn ${
                        ratings[player.currentTrack.videoId] === "like" ? "liked-active" : ""
                      }`}
                      onClick={() => handleRate(player.currentTrack!.videoId, "like")}
                      title="Like song"
                    >
                      <ThumbUpIcon
                        filled={ratings[player.currentTrack.videoId] === "like"}
                        size={14}
                      />
                    </button>
                  )}
                </div>
                <div className="card-player-progress">
                  <span>{formatTime(displayPosition)}</span>
                  <div className="card-progress-bar">
                    <div
                      className="card-progress-fill"
                      style={{ width: `${progressPct}%` }}
                    />
                  </div>
                  <span>{formatRemaining(displayPosition, player.durationSecs)}</span>
                </div>
                <div className="card-player-ctrls">
                  <button
                    type="button"
                    className="icon-btn"
                    disabled={!player.currentTrack}
                    onClick={() => stepTrack(-1)}
                    title="Previous"
                  >
                    <PrevIcon size={14} />
                  </button>
                  <button
                    type="button"
                    className="card-play-btn"
                    disabled={!player.currentTrack}
                    onClick={togglePlay}
                    title="Play / Pause"
                  >
                    {player.isPlaying ? <PauseIcon size={15} /> : <PlayIcon size={15} />}
                  </button>
                  <button
                    type="button"
                    className="icon-btn"
                    disabled={!player.currentTrack}
                    onClick={() => stepTrack(1)}
                    title="Next"
                  >
                    <NextIcon size={14} />
                  </button>
                </div>
                <div className="card-player-utils">
                  <button
                    type="button"
                    className="icon-btn"
                    disabled={!player.currentTrack}
                    onClick={() => {
                      setNowPlayingTab("lyrics");
                      setNowPlayingOpen(true);
                    }}
                    title="Lyrics"
                  >
                    <LyricsIcon />
                  </button>
                  <button
                    type="button"
                    className="icon-btn"
                    disabled={!player.currentTrack}
                    onClick={() => {
                      setNowPlayingTab("upNext");
                      setNowPlayingOpen(true);
                    }}
                    title="Up Next"
                  >
                    <PlaylistIcon />
                  </button>
                  <button
                    type="button"
                    className="icon-btn"
                    onClick={() =>
                      changeVolume(player.volume > 0 ? 0 : lastVolumeRef.current || 0.85)
                    }
                    title="Mute / Unmute"
                  >
                    <VolumeIcon muted={player.volume === 0} />
                  </button>
                  <button
                    type="button"
                    className="icon-btn"
                    disabled={!player.currentTrack}
                    onClick={() => setNowPlayingOpen(true)}
                    title="Open Now Playing"
                  >
                    <ExpandIcon />
                  </button>
                </div>
              </div>

            <div className="sidebar-footer">
              <span className="status-pill">
                {auth.signedIn
                  ? `${auth.name ?? "Signed in"}${auth.isPremium ? " • Premium" : ""}`
                  : "Anonymous"}
                {" • "}
                {player.codec ?? "Ready"}
              </span>
            </div>
          </aside>

        {/* Main Content Area with Floating Glass Top Bar */}
        <div className={`main-column player-mode-${activePlayerStyle}`}>
          <div className="topblur" />
          <header className="floating-topbar">
            <div className="toolbar-left">
              <button
                type="button"
                className="glass-circle"
                title="Toggle sidebar (Ctrl+S)"
                onClick={() => setSidebarOpen((v) => !v)}
              >
                <SidebarIcon />
              </button>
              <div className="glass-group nav-arrows">
                <button
                  type="button"
                  className="icon-btn"
                  disabled={!canGoBack}
                  onClick={goBack}
                  title="Back"
                >
                  <ChevronLeftIcon />
                </button>
                <button
                  type="button"
                  className="icon-btn"
                  disabled={!canGoForward}
                  onClick={goForward}
                  title="Forward"
                >
                  <ChevronRightIcon />
                </button>
              </div>
            </div>

            {/* Apple-style Clear / Frosted Liquid Glass Clustered Player Bar */}
            <div className={`player-cluster p-toolbar ${activePlayerStyle === "toolbar" ? "is-visible" : "docked-away"}`}>
              <div className="glass-capsule cluster-transport">
                <button
                  type="button"
                  className="icon-btn"
                  disabled={!player.currentTrack}
                  onClick={() => stepTrack(-1)}
                  title="Previous"
                >
                  <PrevIcon size={14} />
                </button>
                <button
                  type="button"
                  className="icon-btn play-inline"
                  disabled={!player.currentTrack}
                  onClick={togglePlay}
                  title="Play / Pause (Space)"
                >
                  {player.isPlaying ? <PauseIcon size={15} /> : <PlayIcon size={15} />}
                </button>
                <button
                  type="button"
                  className="icon-btn"
                  disabled={!player.currentTrack}
                  onClick={() => stepTrack(1)}
                  title="Next"
                >
                  <NextIcon size={14} />
                </button>
              </div>

              <div className="glass-capsule cluster-now">
                {activeArtwork && (
                  <span
                    className="capsule-art-glow"
                    style={{ backgroundImage: `url(${activeArtwork})` }}
                  />
                )}
                <button
                  type="button"
                  className="cluster-now-main"
                  onClick={() => player.currentTrack && setNowPlayingOpen(true)}
                  title={player.currentTrack ? "Open Now Playing" : undefined}
                >
                  {activeArtwork ? (
                    <img className="capsule-art" src={activeArtwork} alt="" />
                  ) : (
                    <div className="capsule-art placeholder">
                      <MusicNoteIcon />
                    </div>
                  )}
                  <div className="capsule-text">
                    <div className="capsule-title">
                      {player.currentTrack ? player.currentTrack.title : "Not Playing"}
                    </div>
                    <div className="capsule-sub">
                      {player.error
                        ? player.error
                        : player.isLoading
                        ? "Loading stream..."
                        : player.currentTrack
                        ? `${artistLine(player.currentTrack)}${
                            player.currentTrack.album
                              ? ` — ${player.currentTrack.album.name}`
                              : ""
                          }`
                        : "Pick a song to play"}
                    </div>
                  </div>
                </button>
                {player.currentTrack ? (
                  <button
                    type="button"
                    className={`icon-btn cluster-like-btn ${
                      ratings[player.currentTrack.videoId] === "like" ? "liked-active" : ""
                    }`}
                    onClick={() => handleRate(player.currentTrack!.videoId, "like")}
                    title={
                      ratings[player.currentTrack.videoId] === "like"
                        ? "Remove like"
                        : "Like song"
                    }
                  >
                    <ThumbUpIcon
                      filled={ratings[player.currentTrack.videoId] === "like"}
                      size={14}
                    />
                  </button>
                ) : (
                  <span className="capsule-spacer" />
                )}
                {player.currentTrack && (
                  <div className="capsule-progress-track">
                    <div
                      className="capsule-progress-fill"
                      style={{ width: `${progressPct}%` }}
                    />
                  </div>
                )}
              </div>

              <div className="glass-capsule cluster-actions" ref={volBoxRef}>
                <button
                  type="button"
                  className="icon-btn"
                  disabled={!player.currentTrack}
                  onClick={() => {
                    setNowPlayingTab("lyrics");
                    setNowPlayingOpen(true);
                  }}
                  title="Lyrics"
                >
                  <LyricsIcon />
                </button>
                <button
                  type="button"
                  className="icon-btn"
                  disabled={!player.currentTrack}
                  onClick={() => {
                    setNowPlayingTab("upNext");
                    setNowPlayingOpen(true);
                  }}
                  title="Up Next"
                >
                  <PlaylistIcon />
                </button>
                <button
                  type="button"
                  className="icon-btn"
                  onClick={() => setVolumePopoverOpen((v) => !v)}
                  title="Volume"
                >
                  <VolumeIcon muted={player.volume === 0} />
                </button>
                <button
                  type="button"
                  className="icon-btn"
                  disabled={!player.currentTrack}
                  onClick={() => setNowPlayingOpen(true)}
                  title="Open Now Playing"
                >
                  <ExpandIcon />
                </button>

                {volumePopoverOpen && (
                  <div className="volume-popover glass-panel">
                    <button
                      type="button"
                      className="icon-btn"
                      onClick={() =>
                        changeVolume(player.volume > 0 ? 0 : lastVolumeRef.current || 0.85)
                      }
                    >
                      <VolumeIcon muted={player.volume === 0} />
                    </button>
                    <input
                      type="range"
                      min={0}
                      max={1}
                      step={0.01}
                      value={player.volume}
                      onChange={(e) => changeVolume(Number(e.target.value))}
                    />
                    <span className="vol-label">{Math.round(player.volume * 100)}%</span>
                  </div>
                )}
              </div>
            </div>

            <div className="toolbar-right">
              <div className="theme-box" ref={themeBoxRef}>
                <button
                  type="button"
                  className="glass-circle"
                  onClick={() => setThemePopoverOpen((v) => !v)}
                  title="Theme & Colors"
                >
                  <PaletteIcon />
                </button>

                {themePopoverOpen && (
                  <div className="theme-popover glass-panel">
                    <div className="theme-pop-head">
                      <span>Appearance</span>
                      <button
                        type="button"
                        className="theme-reset-btn"
                        onClick={() => setThemeSettings(DEFAULT_THEME_SETTINGS)}
                      >
                        Reset
                      </button>
                    </div>

                    <div className="theme-section-label">Player Style</div>
                    <div className="player-style-pills player-style-4">
                      {(
                        [
                          { id: "auto", label: "Auto" },
                          { id: "toolbar", label: "Toolbar" },
                          { id: "floating", label: "Floating" },
                          { id: "sidebar", label: "Sidebar" },
                        ] as const
                      ).map((opt) => (
                        <button
                          key={opt.id}
                          type="button"
                          className={`theme-mode-pill ${
                            (themeSettings.playerStyle ?? "auto") === opt.id ? "active" : ""
                          }`}
                          onClick={() =>
                            setThemeSettings((prev) => ({ ...prev, playerStyle: opt.id }))
                          }
                        >
                          {opt.label}
                        </button>
                      ))}
                    </div>

                    <div className="theme-section-label">Glass Finish</div>
                    <div className="player-style-pills">
                      {(
                        [
                          { id: "clear", label: "Clear Glass" },
                          { id: "frosted", label: "Frosted" },
                          { id: "off", label: "Solid" },
                        ] as const
                      ).map((opt) => (
                        <button
                          key={opt.id}
                          type="button"
                          className={`theme-mode-pill ${activeGlassMode === opt.id ? "active" : ""}`}
                          onClick={() =>
                            setThemeSettings((prev) => ({
                              ...prev,
                              glassMode: opt.id,
                              liquidGlass: opt.id !== "off",
                            }))
                          }
                        >
                          {opt.label}
                        </button>
                      ))}
                    </div>

                    <div className="theme-toggle-row">
                      <div>
                        <div className="theme-toggle-title">Color from album art</div>
                        <div className="theme-toggle-sub">
                          Adapts background &amp; glow to current song
                        </div>
                      </div>
                      <button
                        type="button"
                        role="switch"
                        aria-checked={
                          themeSettings.followAlbumArt || themeSettings.presetId === "album-art"
                        }
                        className={`glass-switch ${
                          themeSettings.followAlbumArt || themeSettings.presetId === "album-art"
                            ? "on"
                            : ""
                        }`}
                        onClick={() =>
                          setThemeSettings((prev) => ({
                            ...prev,
                            followAlbumArt: !(
                              prev.followAlbumArt || prev.presetId === "album-art"
                            ),
                            presetId:
                              prev.presetId === "album-art" ? "golden-gate" : prev.presetId,
                          }))
                        }
                      >
                        <span className="glass-switch-knob" />
                      </button>
                    </div>

                    <div className="theme-section-label">Themes</div>
                    <div className="theme-preset-grid">
                      {THEME_PRESETS.map((preset) => {
                        const selected = themeSettings.presetId === preset.id;
                        return (
                          <button
                            key={preset.id}
                            type="button"
                            className={`theme-preset-card ${selected ? "active" : ""}`}
                            onClick={() => selectPreset(preset.id)}
                          >
                            <span
                              className="theme-swatch"
                              style={{
                                background: `linear-gradient(135deg, ${preset.palette.primary}, ${preset.palette.secondary}, ${preset.palette.deep})`,
                              }}
                            />
                            <span className="theme-preset-name">{preset.name}</span>
                          </button>
                        );
                      })}
                    </div>

                    <div className="theme-section-label">Custom Colors &amp; Surface</div>
                    <div className="theme-mode-pills">
                      <button
                        type="button"
                        className={`theme-mode-pill ${effectivePalette.mode === "dark" ? "active" : ""}`}
                        onClick={() =>
                          setThemeSettings((prev) => ({
                            ...prev,
                            presetId: "custom",
                            followAlbumArt: false,
                            customMode: "dark",
                          }))
                        }
                      >
                        Dark Glass
                      </button>
                      <button
                        type="button"
                        className={`theme-mode-pill ${effectivePalette.mode === "light" ? "active" : ""}`}
                        onClick={() =>
                          setThemeSettings((prev) => ({
                            ...prev,
                            presetId: "custom",
                            followAlbumArt: false,
                            customMode: "light",
                          }))
                        }
                      >
                        Light Glass
                      </button>
                    </div>
                    <div className="theme-color-pickers">
                      <label className="color-pick">
                        <span>Primary</span>
                        <input
                          type="color"
                          value={effectivePalette.primary}
                          onChange={(e) =>
                            setThemeSettings((prev) => ({
                              ...prev,
                              presetId: "custom",
                              followAlbumArt: false,
                              customPrimary: e.target.value,
                            }))
                          }
                        />
                      </label>
                      <label className="color-pick">
                        <span>Glow</span>
                        <input
                          type="color"
                          value={effectivePalette.secondary}
                          onChange={(e) =>
                            setThemeSettings((prev) => ({
                              ...prev,
                              presetId: "custom",
                              followAlbumArt: false,
                              customSecondary: e.target.value,
                            }))
                          }
                        />
                      </label>
                      <label className="color-pick">
                        <span>Base</span>
                        <input
                          type="color"
                          value={effectivePalette.deep}
                          onChange={(e) =>
                            setThemeSettings((prev) => ({
                              ...prev,
                              presetId: "custom",
                              followAlbumArt: false,
                              customDeep: e.target.value,
                            }))
                          }
                        />
                      </label>
                    </div>

                    <div className="theme-clarity-row">
                      <span>Liquid Glass Clarity</span>
                      <input
                        type="range"
                        min={10}
                        max={100}
                        value={themeSettings.glassClarity}
                        onChange={(e) =>
                          setThemeSettings((prev) => ({
                            ...prev,
                            glassClarity: Number(e.target.value),
                          }))
                        }
                      />
                    </div>

                    <div className="theme-clarity-row">
                      <span>Liquid Glass Opacity ({themeSettings.glassOpacity ?? 25}%)</span>
                      <input
                        type="range"
                        min={0}
                        max={100}
                        value={themeSettings.glassOpacity ?? 25}
                        onChange={(e) =>
                          setThemeSettings((prev) => ({
                            ...prev,
                            glassOpacity: Number(e.target.value),
                          }))
                        }
                      />
                    </div>
                  </div>
                )}
              </div>

              <button
                type="button"
                className="glass-circle"
                onClick={toggleFullscreen}
                title="Toggle Fullscreen (F11)"
              >
                <ExpandIcon />
              </button>

              <div className="auth-box" ref={authBoxRef}>
                {auth.signedIn ? (
                  <button
                    type="button"
                    className="glass-circle avatar-btn"
                    onClick={() => setAuthPopoverOpen((v) => !v)}
                    title={auth.name ?? "Account"}
                  >
                    {auth.photo ? (
                      <img src={auth.photo} alt="" className="avatar-img" />
                    ) : (
                      <span className="avatar-initial">
                        {(auth.name?.[0] ?? "Y").toUpperCase()}
                      </span>
                    )}
                  </button>
                ) : (
                  <button
                    type="button"
                    className="glass-pill-sm signin-pill"
                    disabled={authBusy}
                    onClick={openSignIn}
                    title="Sign in with Google"
                  >
                    <UserIcon />
                    <span>Sign in</span>
                  </button>
                )}

                {auth.signedIn && authPopoverOpen && (
                  <div className="account-popover glass-panel">
                    <div className="account-head">
                      <div className="account-avatar-lg">
                        {auth.photo ? (
                          <img src={auth.photo} alt="" />
                        ) : (
                          <span>{(auth.name?.[0] ?? "Y").toUpperCase()}</span>
                        )}
                      </div>
                      <div className="account-meta">
                        <div className="account-name">{auth.name ?? "YouTube Music"}</div>
                        {auth.handle && <div className="account-handle">{auth.handle}</div>}
                        {auth.isPremium && <span className="premium-badge">YouTube Premium</span>}
                      </div>
                    </div>

                    {auth.channels.length > 0 && (
                      <div className="account-channels">
                        <div className="theme-section-label">Brand Channels</div>
                        <button
                          type="button"
                          className={`account-channel-row ${auth.pageId === null ? "active" : ""}`}
                          onClick={() => handleSwitchChannel(null)}
                        >
                          <span>Primary Account</span>
                          {auth.pageId === null && <span className="channel-dot" />}
                        </button>
                        {auth.channels.map((ch) => (
                          <button
                            key={ch.pageId}
                            type="button"
                            className={`account-channel-row ${
                              auth.pageId === ch.pageId ? "active" : ""
                            }`}
                            onClick={() => handleSwitchChannel(ch.pageId)}
                          >
                            <span>{ch.name}</span>
                            {auth.pageId === ch.pageId && <span className="channel-dot" />}
                          </button>
                        ))}
                      </div>
                    )}

                    <div className="account-actions">
                      <button
                        type="button"
                        className="glass-pill-sm"
                        onClick={async () => {
                          setAuthBusy(true);
                          try {
                            const next = await invoke<AuthState>("refresh_auth");
                            setAuth(next);
                          } catch (err) {
                            setPageError(String(err));
                          } finally {
                            setAuthBusy(false);
                          }
                        }}
                      >
                        Refresh
                      </button>
                      <button
                        type="button"
                        className="glass-pill-sm danger-pill"
                        onClick={handleSignOut}
                      >
                        Sign out
                      </button>
                    </div>
                  </div>
                )}
              </div>
            </div>
          </header>

          <main
            ref={scrollViewRef}
            className="scroll-view"
            onScroll={(e) => {
              setScrollY((e.currentTarget as HTMLElement).scrollTop);
            }}
          >
            {pageError && <div className="error-banner">{pageError}</div>}

            {route.kind === "home" && (
              <div className="page-body">
                {homePage && homePage.chips.length > 0 && (
                  <div className="chip-row">
                    <button
                      type="button"
                      className={`glass-chip ${activeChip === null ? "active" : ""}`}
                      onClick={() => loadHome(null)}
                    >
                      All
                    </button>
                    {homePage.chips.map((c) => (
                      <button
                        key={c.params}
                        type="button"
                        className={`glass-chip ${activeChip === c.params ? "active" : ""}`}
                        onClick={() => loadHome(c.params)}
                      >
                        {c.title}
                      </button>
                    ))}
                  </div>
                )}

                {pageLoading && !homePage && <div className="status-text">Loading Home...</div>}
                {homePage?.shelves.map((s, i) => renderShelf(s, i, false))}
                {homePage?.continuation && (
                  <div className="load-more-row">
                    <button
                      type="button"
                      className="glass-pill-sm"
                      disabled={pageLoading}
                      onClick={loadMoreHome}
                    >
                      {pageLoading ? "Loading..." : "Load more"}
                    </button>
                  </div>
                )}
              </div>
            )}

            {route.kind === "explore" && (
              <div className="page-body">
                <h1 className="page-title">Explore</h1>
                {pageLoading && !explorePage && (
                  <div className="status-text">Loading Explore...</div>
                )}
                {explorePage?.shelves.map((s, i) => renderShelf(s, i, true))}
              </div>
            )}

            {route.kind === "browse" && (
              <div className="page-body">
                <h1 className="page-title">
                  {browsePage?.title ?? route.title ?? "Browse"}
                </h1>
                {pageLoading && <div className="status-text">Loading...</div>}
                {browsePage?.shelves.map((s, i) => renderShelf(s, i, true))}
              </div>
            )}

            {route.kind === "search" && (
              <div className="page-body">
                <div className="page-head-row">
                  <h1 className="page-title">Search: {route.query}</h1>
                </div>
                <div className="chip-row">
                  {SEARCH_FILTERS.map((f) => (
                    <button
                      key={f.label}
                      type="button"
                      className={`glass-chip ${filter === f.value ? "active" : ""}`}
                      onClick={() => {
                        setFilter(f.value);
                        navigate({ kind: "search", query: route.query, filter: f.value });
                      }}
                    >
                      {f.label}
                    </button>
                  ))}
                </div>
                {pageLoading && <div className="status-text">Searching...</div>}
                {searchResults?.topResult && (
                  <div className="shelf">
                    <h2>Top result</h2>
                    <div className="track-grid-2">
                      {searchResults.topResult.kind === "track"
                        ? renderTrackTile(
                            searchResults.topResult.value,
                            [searchResults.topResult.value],
                            "Top result"
                          )
                        : renderCard(searchResults.topResult, 0, [], "Top result")}
                    </div>
                  </div>
                )}
                {searchResults?.sections.map((s, i) => (
                  <div key={i} className="shelf">
                    {s.title && <h2>{s.title}</h2>}
                    <div className="track-grid-2">
                      {s.items.map((item, idx) =>
                        item.kind === "track"
                          ? renderTrackTile(
                              item.value,
                              tracksFromShelf(s),
                              s.title ?? route.query
                            )
                          : renderCard(item, idx, tracksFromShelf(s), s.title ?? route.query)
                      )}
                    </div>
                  </div>
                ))}
                {searchResults?.continuation && (
                  <div className="load-more-row">
                    <button
                      type="button"
                      className="glass-pill-sm"
                      disabled={pageLoading}
                      onClick={loadMoreSearch}
                    >
                      {pageLoading ? "Loading..." : "Load more"}
                    </button>
                  </div>
                )}
              </div>
            )}

            {route.kind === "collection" && (
              <div className="page-body">
                {pageLoading && !collectionPage && (
                  <div className="status-text">Loading collection...</div>
                )}
                {collectionPage && (
                  <>
                    <div className="collection-hero">
                      <div className="hero-art">
                        {bestThumb(collectionPage.thumbnails) && (
                          <img src={bestThumb(collectionPage.thumbnails)} alt="" />
                        )}
                      </div>
                      <div className="hero-meta">
                        <div className="hero-sub">{collectionPage.subtitle}</div>
                        <h1 className="page-title">{collectionPage.title}</h1>
                        {collectionPage.artists.length > 0 && (
                          <div className="hero-artists">
                            {collectionPage.artists.map((a, i) => (
                              <button
                                key={`${a.name}-${i}`}
                                type="button"
                                className="link-btn"
                                disabled={!a.browseId}
                                onClick={() =>
                                  a.browseId &&
                                  navigate({ kind: "artist", browseId: a.browseId })
                                }
                              >
                                {a.name}
                              </button>
                            ))}
                          </div>
                        )}
                        {collectionPage.summary && (
                          <div className="hero-summary">{collectionPage.summary}</div>
                        )}
                        {collectionPage.tracks.length > 0 && (
                          <div className="hero-actions">
                            <button
                              type="button"
                              className="coral-pill"
                              onClick={() =>
                                playTrack(
                                  collectionPage.tracks[0],
                                  collectionPage.tracks,
                                  collectionPage.title
                                )
                              }
                            >
                              <PlayIcon size={13} />
                              <span>Play all</span>
                            </button>
                          </div>
                        )}
                      </div>
                    </div>

                    <div className="track-list-vertical">
                      {collectionPage.tracks.map((t, i) =>
                        renderTrackTile(t, collectionPage.tracks, collectionPage.title, i + 1)
                      )}
                    </div>

                    {collectionPage.continuation && (
                      <div className="load-more-row">
                        <button
                          type="button"
                          className="glass-pill-sm"
                          disabled={pageLoading}
                          onClick={loadMoreCollection}
                        >
                          {pageLoading ? "Loading..." : "Load more"}
                        </button>
                      </div>
                    )}
                  </>
                )}
              </div>
            )}

            {route.kind === "artist" && (
              <div className="page-body">
                {pageLoading && !artistPage && (
                  <div className="status-text">Loading artist...</div>
                )}
                {artistPage && (
                  <>
                    <div className="artist-banner-hero">
                      {bestThumb(artistPage.banner) && (
                        <div
                          className="artist-banner-img"
                          style={{ backgroundImage: `url(${bestThumb(artistPage.banner)})` }}
                        />
                      )}
                      <div className="artist-banner-scrim" />
                      <div className="artist-banner-inner">
                        <div className="hero-art hero-art-artist round">
                          {bestThumb(
                            artistPage.portrait.length > 0
                              ? artistPage.portrait
                              : artistPage.banner
                          ) && (
                            <img
                              src={bestThumb(
                                artistPage.portrait.length > 0
                                  ? artistPage.portrait
                                  : artistPage.banner
                              )}
                              alt=""
                            />
                          )}
                        </div>
                        <div className="hero-meta">
                          <div className="hero-sub">
                            {artistPage.isChannel ? "Channel" : "Artist"}
                          </div>
                          <h1 className="page-title">{artistPage.name}</h1>
                          {artistPage.audience && (
                            <div className="hero-summary">{artistPage.audience}</div>
                          )}
                          {(artistPage.songsPlaylist || artistPage.channelId) && (
                            <div className="hero-actions hero-actions-row">
                              {artistPage.songsPlaylist && (
                                <button
                                  type="button"
                                  className="coral-pill"
                                  onClick={() =>
                                    navigate({
                                      kind: "collection",
                                      browseId: artistPage.songsPlaylist!,
                                    })
                                  }
                                >
                                  <PlayIcon size={13} />
                                  <span>Play</span>
                                </button>
                              )}
                              {artistPage.channelId && (
                                <button
                                  type="button"
                                  className="glass-pill-sm"
                                  onClick={() => handleSubscribe(artistPage.channelId!)}
                                >
                                  {subscribedChannels[artistPage.channelId]
                                    ? "Subscribed"
                                    : "Subscribe"}
                                </button>
                              )}
                            </div>
                          )}
                        </div>
                      </div>
                    </div>
                    {artistPage.shelves.map((s, i) => renderShelf(s, i, false))}
                  </>
                )}
              </div>
            )}

            {route.kind === "liked" && (
              <div className="page-body">
                <div className="page-head-row">
                  <div>
                    <div className="hero-sub">Library</div>
                    <h1 className="page-title">Liked songs</h1>
                  </div>
                  {likedTracks && likedTracks.length > 0 && (
                    <button
                      type="button"
                      className="coral-pill"
                      onClick={() =>
                        playTrack(likedTracks[0], likedTracks, "Liked songs")
                      }
                    >
                      <PlayIcon size={13} />
                      <span>Play all</span>
                    </button>
                  )}
                </div>
                {!auth.signedIn ? (
                  <div className="library-empty glass-panel">
                    <p>Sign in with Google to view and play your Liked songs.</p>
                    <button type="button" className="coral-pill" onClick={openSignIn}>
                      Sign in
                    </button>
                  </div>
                ) : pageLoading && !likedTracks ? (
                  <div className="status-text">Loading Liked songs...</div>
                ) : likedTracks && likedTracks.length === 0 ? (
                  <div className="status-text">No liked songs found.</div>
                ) : (
                  <div className="track-list-vertical">
                    {likedTracks?.map((t, i) =>
                      renderTrackTile(t, likedTracks, "Liked songs", i + 1)
                    )}
                  </div>
                )}
              </div>
            )}

            {route.kind === "library" && (
              <div className="page-body">
                <div className="page-head-row">
                  <div>
                    <div className="hero-sub">Library</div>
                    <h1 className="page-title">
                      {route.section === "albums"
                        ? "Albums"
                        : route.section === "artists"
                        ? "Artists"
                        : "Playlists"}
                    </h1>
                  </div>
                </div>
                {!auth.signedIn ? (
                  <div className="library-empty glass-panel">
                    <p>Sign in with Google to browse your library {route.section}.</p>
                    <button type="button" className="coral-pill" onClick={openSignIn}>
                      Sign in
                    </button>
                  </div>
                ) : (
                  <>
                    {libraryPage && libraryPage.sorts.length > 0 && (
                      <div className="chip-row">
                        {libraryPage.sorts.map((s) => (
                          <button
                            key={s.token}
                            type="button"
                            className={`glass-chip ${
                              libraryPage.sort?.title === s.title ? "active" : ""
                            }`}
                            onClick={() => handleSortLibrary(route.section, s)}
                          >
                            {s.title}
                          </button>
                        ))}
                      </div>
                    )}
                    {pageLoading && !libraryPage && (
                      <div className="status-text">Loading library...</div>
                    )}
                    {libraryPage && libraryPage.items.length === 0 && !pageLoading && (
                      <div className="status-text">Nothing saved here yet.</div>
                    )}
                    {libraryPage && libraryPage.items.length > 0 && (
                      <div className="library-grid">
                        {libraryPage.items.map((item, i) =>
                          renderCard(item, i, [], route.section)
                        )}
                      </div>
                    )}
                    {libraryPage?.continuation && (
                      <div className="load-more-row">
                        <button
                          type="button"
                          className="glass-pill-sm"
                          disabled={pageLoading}
                          onClick={loadMoreLibrary}
                        >
                          {pageLoading ? "Loading..." : "Load more"}
                        </button>
                      </div>
                    )}
                  </>
                )}
              </div>
            )}

            {route.kind === "history" && (
              <div className="page-body">
                <div className="page-head-row">
                  <div>
                    <div className="hero-sub">Library</div>
                    <h1 className="page-title">History</h1>
                  </div>
                </div>
                {!auth.signedIn ? (
                  <div className="library-empty glass-panel">
                    <p>Sign in with Google to view your playback history.</p>
                    <button type="button" className="coral-pill" onClick={openSignIn}>
                      Sign in
                    </button>
                  </div>
                ) : pageLoading && !historySections ? (
                  <div className="status-text">Loading History...</div>
                ) : historySections && historySections.length === 0 ? (
                  <div className="status-text">No playback history yet.</div>
                ) : (
                  historySections?.map((section) => {
                    const secTracks = section.items.map((i) => i.track);
                    return (
                      <div key={section.title} className="shelf">
                        <h2>{section.title}</h2>
                        <div className="track-list-vertical">
                          {section.items.map((item) => (
                            <div
                              key={`${item.track.videoId}-${item.feedbackToken ?? item.track.title}`}
                              className="history-row"
                            >
                              {renderTrackTile(item.track, secTracks, section.title)}
                              {item.feedbackToken && (
                                <button
                                  type="button"
                                  className="glass-circle history-remove-btn"
                                  title="Remove from history"
                                  onClick={() => handleRemoveHistory(item.feedbackToken!)}
                                >
                                  <TrashIcon />
                                </button>
                              )}
                            </div>
                          ))}
                        </div>
                      </div>
                    );
                  })
                )}
              </div>
            )}
          </main>

          {/* Bottom Floating Bar Mode (morphs smoothly here first on scroll, or when pinned to Floating bar) */}
          <div className={`bottom-player-bar glass-capsule p-bar ${activePlayerStyle === "floating" ? "is-visible" : ""}`}>
            {activeArtwork && (
              <span
                className="capsule-art-glow"
                style={{ backgroundImage: `url(${activeArtwork})` }}
              />
            )}
            <div className="floating-bar-left">
              <button
                type="button"
                className="dock-main-btn"
                onClick={() => player.currentTrack && setNowPlayingOpen(true)}
              >
                {activeArtwork ? (
                  <img className="dock-art" src={activeArtwork} alt="" />
                ) : (
                  <div className="dock-art placeholder">
                    <MusicNoteIcon />
                  </div>
                )}
                <div className="dock-meta">
                  <div className="dock-title">
                    {player.currentTrack ? player.currentTrack.title : "Not Playing"}
                  </div>
                  <div className="dock-sub">
                    {player.currentTrack ? artistLine(player.currentTrack) : "Pick a song"}
                  </div>
                </div>
              </button>
              {player.currentTrack && (
                <button
                  type="button"
                  className={`icon-btn cluster-like-btn ${
                    ratings[player.currentTrack.videoId] === "like" ? "liked-active" : ""
                  }`}
                  onClick={() => handleRate(player.currentTrack!.videoId, "like")}
                  title="Like song"
                >
                  <ThumbUpIcon
                    filled={ratings[player.currentTrack.videoId] === "like"}
                    size={14}
                  />
                </button>
              )}
            </div>

            <div className="floating-bar-center">
              <div className="floating-bar-btns">
                <button
                  type="button"
                  className="icon-btn"
                  disabled={!player.currentTrack}
                  onClick={() => stepTrack(-1)}
                  title="Previous"
                >
                  <PrevIcon size={14} />
                </button>
                <button
                  type="button"
                  className="dock-play-btn"
                  disabled={!player.currentTrack}
                  onClick={togglePlay}
                  title="Play / Pause"
                >
                  {player.isPlaying ? <PauseIcon size={14} /> : <PlayIcon size={14} />}
                </button>
                <button
                  type="button"
                  className="icon-btn"
                  disabled={!player.currentTrack}
                  onClick={() => stepTrack(1)}
                  title="Next"
                >
                  <NextIcon size={14} />
                </button>
              </div>
              <div className="floating-bar-scrub">
                <span>{formatTime(displayPosition)}</span>
                <div className="np-seek-wrap">
                  <div className="np-seek-fill" style={{ width: `${progressPct}%` }} />
                  <input
                    type="range"
                    className="np-seek-slider"
                    min={0}
                    max={maxDuration}
                    step={0.25}
                    disabled={player.durationSecs <= 0}
                    value={Math.min(displayPosition, maxDuration)}
                    onChange={(e) => setScrubbingSecs(Number(e.target.value))}
                    onMouseUp={(e) => commitSeek(Number((e.target as HTMLInputElement).value))}
                  />
                </div>
                <span>{formatRemaining(displayPosition, player.durationSecs)}</span>
              </div>
            </div>

            <div className="floating-bar-right">
              <button
                type="button"
                className="icon-btn"
                disabled={!player.currentTrack}
                onClick={() => {
                  setNowPlayingTab("lyrics");
                  setNowPlayingOpen(true);
                }}
                title="Lyrics"
              >
                <LyricsIcon />
              </button>
              <button
                type="button"
                className="icon-btn"
                disabled={!player.currentTrack}
                onClick={() => {
                  setNowPlayingTab("upNext");
                  setNowPlayingOpen(true);
                }}
                title="Up Next"
              >
                <PlaylistIcon />
              </button>
              <button
                type="button"
                className="icon-btn"
                onClick={() =>
                  changeVolume(player.volume > 0 ? 0 : lastVolumeRef.current || 0.85)
                }
                title="Volume"
              >
                <VolumeIcon muted={player.volume === 0} />
              </button>
              <input
                type="range"
                className="floating-vol-slider"
                min={0}
                max={1}
                step={0.01}
                value={player.volume}
                onChange={(e) => changeVolume(Number(e.target.value))}
              />
              {scrollY >= 80 && (
                <button
                  type="button"
                  className="icon-btn"
                  onClick={() => scrollViewRef.current?.scrollTo({ top: 0, behavior: "smooth" })}
                  title="Back to top"
                >
                  <ChevronUpIcon />
                </button>
              )}
              <button
                type="button"
                className="icon-btn"
                disabled={!player.currentTrack}
                onClick={() => setNowPlayingOpen(true)}
                title="Open Now Playing"
              >
                <ExpandIcon />
              </button>
            </div>
          </div>
        </div>
      </div>

      {/* Full-Window / Fullscreen Now Playing Overlay (Image 1) */}
      {nowPlayingOpen && player.currentTrack && (
        <div className="now-playing-overlay">
          {activeArtwork &&
            (themeSettings.followAlbumArt || themeSettings.presetId === "album-art") && (
              <>
                <div
                  className="np-backdrop np-backdrop-a"
                  style={{ backgroundImage: `url(${activeArtwork})` }}
                />
                <div
                  className="np-backdrop np-backdrop-b"
                  style={{ backgroundImage: `url(${activeArtwork})` }}
                />
              </>
            )}
          <div className="np-scrim" />

          <div className="np-topbar">
            <button
              type="button"
              className="glass-circle"
              onClick={() => setNowPlayingOpen(false)}
              title="Close Now Playing (Esc)"
            >
              <ChevronDownIcon />
            </button>

            <div className="np-tabs glass-capsule">
              {(
                [
                  { id: "upNext", label: "Up Next" },
                  { id: "lyrics", label: "Lyrics" },
                  { id: "comments", label: "Comments" },
                  { id: "related", label: "Related" },
                ] as const
              ).map((tab) => (
                <button
                  key={tab.id}
                  type="button"
                  className={`np-tab ${nowPlayingTab === tab.id ? "active" : ""}`}
                  onClick={() => setNowPlayingTab(tab.id)}
                >
                  {tab.label}
                </button>
              ))}
            </div>

            <button
              type="button"
              className="glass-circle"
              onClick={toggleFullscreen}
              title={isFullscreen ? "Exit Fullscreen (F11)" : "Fullscreen (F11)"}
            >
              <ExpandIcon />
            </button>
          </div>

          <div className="np-stage">
            <div className="np-left">
              <div className="np-column-inner">
                <div className="np-artwork">
                  {activeArtwork ? (
                    <img src={activeArtwork} alt="" />
                  ) : (
                    <div className="thumb-placeholder" />
                  )}
                </div>

                <div className="np-song-row">
                  <div className="np-song-head">
                    <div className="np-title">{player.currentTrack.title}</div>
                    <div className="np-artist">{artistLine(player.currentTrack)}</div>
                  </div>
                  <div className="np-song-actions">
                    {player.codec && <span className="np-codec-pill">{player.codec}</span>}
                    <button
                      type="button"
                      className={`glass-circle np-mini-btn ${
                        ratings[player.currentTrack.videoId] === "like" ? "liked-active" : ""
                      }`}
                      onClick={() => handleRate(player.currentTrack!.videoId, "like")}
                      title="Like song"
                    >
                      <ThumbUpIcon
                        filled={ratings[player.currentTrack.videoId] === "like"}
                        size={14}
                      />
                    </button>
                    <button
                      type="button"
                      className={`glass-circle np-mini-btn ${
                        ratings[player.currentTrack.videoId] === "dislike" ? "liked-active" : ""
                      }`}
                      onClick={() => handleRate(player.currentTrack!.videoId, "dislike")}
                      title="Dislike song"
                    >
                      <ThumbDownIcon
                        filled={ratings[player.currentTrack.videoId] === "dislike"}
                        size={14}
                      />
                    </button>
                    <button
                      type="button"
                      className="glass-circle np-mini-btn"
                      onClick={() =>
                        setNowPlayingTab((t) => (t === "lyrics" ? "upNext" : "lyrics"))
                      }
                      title="Lyrics"
                    >
                      <LyricsIcon />
                    </button>
                  </div>
                </div>

                <div className="np-seek">
                  <div className="np-seek-wrap">
                    <div
                      className="np-seek-fill"
                      style={{ width: `${progressPct}%` }}
                    />
                    <input
                      type="range"
                      className="np-seek-slider"
                      min={0}
                      max={maxDuration}
                      step={0.25}
                      disabled={player.durationSecs <= 0}
                      value={Math.min(displayPosition, maxDuration)}
                      onChange={(e) => setScrubbingSecs(Number(e.target.value))}
                      onMouseUp={(e) => commitSeek(Number((e.target as HTMLInputElement).value))}
                      onTouchEnd={(e) => commitSeek(Number((e.target as HTMLInputElement).value))}
                      onKeyUp={(e) => {
                        if (e.key === "ArrowLeft" || e.key === "ArrowRight") {
                          commitSeek(Number((e.target as HTMLInputElement).value));
                        }
                      }}
                    />
                  </div>
                  <div className="np-times">
                    <span>{formatTime(displayPosition)}</span>
                    <span>{formatRemaining(displayPosition, player.durationSecs)}</span>
                  </div>
                </div>

                <div className="np-controls">
                  <button type="button" className="np-ctrl-btn np-ctrl-dim" title="Shuffle">
                    <ShuffleIcon size={16} />
                  </button>
                  <button
                    type="button"
                    className="np-ctrl-btn"
                    onClick={() => stepTrack(-1)}
                    title="Previous"
                  >
                    <PrevIcon size={22} />
                  </button>
                  <button
                    type="button"
                    className="np-play-circle glass-circle"
                    onClick={togglePlay}
                    title="Play / Pause"
                  >
                    {player.isPlaying ? <PauseIcon size={24} /> : <PlayIcon size={24} />}
                  </button>
                  <button
                    type="button"
                    className="np-ctrl-btn"
                    onClick={() => stepTrack(1)}
                    title="Next"
                  >
                    <NextIcon size={22} />
                  </button>
                  <button type="button" className="np-ctrl-btn np-ctrl-dim" title="Repeat">
                    <RepeatIcon size={16} />
                  </button>
                </div>

                <div className="np-volume">
                  <button
                    type="button"
                    className="np-vol-icon"
                    onClick={() =>
                      changeVolume(player.volume > 0 ? 0 : lastVolumeRef.current || 0.85)
                    }
                    title="Mute / Unmute"
                  >
                    <VolumeIcon muted={player.volume === 0} />
                  </button>
                  <div className="np-vol-wrap">
                    <div
                      className="np-vol-fill"
                      style={{ width: `${Math.round(player.volume * 100)}%` }}
                    />
                    <input
                      type="range"
                      min={0}
                      max={1}
                      step={0.01}
                      value={player.volume}
                      onChange={(e) => changeVolume(Number(e.target.value))}
                    />
                  </div>
                  <button
                    type="button"
                    className="np-vol-icon"
                    onClick={() => changeVolume(1)}
                    title="Max Volume"
                  >
                    <VolumeIcon muted={false} />
                  </button>
                </div>

                {player.error && <div className="error-banner">{player.error}</div>}
              </div>
            </div>

            <div className={`np-right ${nowPlayingTab === "lyrics" ? "lyrics-open" : ""}`}>
              {nowPlayingTab === "upNext" && (
                <>
                  <div className="np-panel-head">
                    <span className="np-panel-kicker">Playing from {contextLabel}</span>
                    <h3>Up Next</h3>
                  </div>
                  <div className="np-queue-list">
                    {(contextTracks.length > 0 ? contextTracks : watchNext?.queue ?? []).length === 0 ? (
                      <div className="status-text">
                        Play from a shelf, album, or search list to see upcoming tracks.
                      </div>
                    ) : (
                      (contextTracks.length > 1
                        ? contextTracks
                        : watchNext?.queue && watchNext.queue.length > 0
                        ? watchNext.queue
                        : contextTracks
                      ).map((t) => {
                        const list =
                          contextTracks.length > 1
                            ? contextTracks
                            : watchNext?.queue && watchNext.queue.length > 0
                            ? watchNext.queue
                            : contextTracks;
                        const active = player.currentTrack?.videoId === t.videoId;
                        return (
                          <button
                            key={t.videoId}
                            type="button"
                            className={`np-queue-row ${active ? "active" : ""}`}
                            onClick={() => playTrack(t, list, contextLabel)}
                          >
                            <div className="np-queue-thumb">
                              {bestThumb(t.thumbnails) ? (
                                <img src={bestThumb(t.thumbnails)} alt="" loading="lazy" />
                              ) : (
                                <div className="thumb-placeholder" />
                              )}
                            </div>
                            <div className="tile-meta">
                              <div className="tile-title">{t.title}</div>
                              <div className="tile-sub">{artistLine(t)}</div>
                            </div>
                            {active && player.isPlaying ? (
                              <span className="eq-bars">
                                <i />
                                <i />
                                <i />
                              </span>
                            ) : (
                              <span className="np-queue-grip">≡</span>
                            )}
                          </button>
                        );
                      })
                    )}
                  </div>
                </>
              )}

              {nowPlayingTab === "lyrics" && (
                <div className="np-lyrics-pane">
                  {lyricsLoading ? (
                    <div className="status-text np-lyrics-empty">Loading synced lyrics...</div>
                  ) : !lyricsData || lyricsData.lines.length === 0 ? (
                    <div className="status-text np-lyrics-empty">
                      No lyrics found for this track on YouTube Music or LRCLib.
                    </div>
                  ) : (
                    <>
                      <div
                        ref={lyricsListRef}
                        className="np-lyrics-list"
                        onWheel={pauseLyricsAutoScroll}
                        onTouchStart={pauseLyricsAutoScroll}
                      >
                        {lyricsData.lines.map((line, i) => {
                          const isActive = i === activeLyricsIdx;
                          const isPast = activeLyricsIdx >= 0 && i < activeLyricsIdx;
                          const clickable = line.start != null;
                          return (
                            <button
                              key={i}
                              ref={isActive ? activeLyricRef : undefined}
                              type="button"
                              disabled={!clickable}
                              className={`np-lyric-line ${isActive ? "active" : ""} ${
                                isPast ? "past" : ""
                              } ${clickable ? "seekable" : ""}`}
                              onClick={() => clickable && playFromLyric(line.start!)}
                              title={clickable ? `Jump to ${formatTime(line.start!)}` : undefined}
                            >
                              {line.text || "♪"}
                            </button>
                          );
                        })}
                        <div className="np-lyrics-footer">
                          {lyricsData.source ?? "YouTube Music"}
                          {lyricsData.isSynced ? " · synced to the song" : " · plain text"}
                        </div>
                      </div>
                      {lyricsData.isSynced && lyricsFollowPaused && (
                        <button
                          type="button"
                          className="glass-pill-sm np-resync-pill"
                          onClick={() => {
                            setLyricsFollowPaused(false);
                            scrollLyricsToActive();
                          }}
                        >
                          Sync to song
                        </button>
                      )}
                    </>
                  )}
                </div>
              )}

              {nowPlayingTab === "comments" && (
                <div className="np-comments-pane">
                  <div className="np-panel-head">
                    <span className="np-panel-kicker">
                      {commentsData?.count ?? "Track Discussion"}
                    </span>
                    <h3>Comments</h3>
                  </div>
                  {commentsLoading && !commentsData ? (
                    <div className="status-text">Loading comments...</div>
                  ) : !watchNext?.commentsToken ? (
                    <div className="status-text">Comments are unavailable for this track.</div>
                  ) : !commentsData || commentsData.comments.length === 0 ? (
                    <div className="status-text">No comments found.</div>
                  ) : (
                    <div className="np-comments-list">
                      {commentsData.comments.map((c) => (
                        <div key={c.id} className="np-comment-card">
                          <div className="np-comment-head">
                            {c.authorPhoto && (
                              <img className="np-comment-avatar" src={c.authorPhoto} alt="" />
                            )}
                            <span className="np-comment-author">{c.author}</span>
                            {c.published && (
                              <span className="np-comment-time">{c.published}</span>
                            )}
                          </div>
                          <div className="np-comment-body">{c.text}</div>
                          {(c.likes || c.replyCount || c.isHearted) && (
                            <div className="np-comment-meta">
                              {c.likes && <span>👍 {c.likes}</span>}
                              {c.isHearted && <span>❤️ Artist</span>}
                              {c.replyCount && <span>{c.replyCount}</span>}
                            </div>
                          )}
                        </div>
                      ))}
                      {commentsData.continuation && (
                        <button
                          type="button"
                          className="glass-pill-sm"
                          disabled={commentsLoading}
                          onClick={async () => {
                            if (!commentsData.continuation) return;
                            setCommentsLoading(true);
                            try {
                              const more = await invoke<CommentsPage>("comments_page", {
                                token: commentsData.continuation,
                              });
                              setCommentsData((prev) =>
                                prev
                                  ? {
                                      ...prev,
                                      comments: [...prev.comments, ...more.comments],
                                      continuation: more.continuation,
                                    }
                                  : more
                              );
                            } finally {
                              setCommentsLoading(false);
                            }
                          }}
                        >
                          {commentsLoading ? "Loading..." : "Load more comments"}
                        </button>
                      )}
                    </div>
                  )}
                </div>
              )}

              {nowPlayingTab === "related" && (
                <div className="np-related-pane">
                  <div className="np-panel-head">
                    <span className="np-panel-kicker">Similar tracks &amp; artists</span>
                    <h3>Related</h3>
                  </div>
                  {relatedLoading ? (
                    <div className="status-text">Loading related music...</div>
                  ) : !relatedData ? (
                    <div className="status-text">
                      No related recommendations available for this track.
                    </div>
                  ) : (
                    <div className="np-related-scroll">
                      {relatedData.shelves.map((s, idx) => (
                        <div key={idx} className="np-related-shelf">
                          {s.title && <h4>{s.title}</h4>}
                          <div className="track-list-vertical">
                            {s.items.slice(0, 6).map((item, i) =>
                              item.kind === "track"
                                ? renderTrackTile(
                                    item.value,
                                    tracksFromShelf(s),
                                    s.title ?? "Related"
                                  )
                                : renderCard(item, i, tracksFromShelf(s), s.title ?? "Related")
                            )}
                          </div>
                        </div>
                      ))}
                      {relatedData.about && (
                        <div className="np-about-card">
                          <h4>About the artist</h4>
                          <p>{relatedData.about}</p>
                        </div>
                      )}
                    </div>
                  )}
                </div>
              )}
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
