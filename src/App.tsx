import { useCallback, useEffect, useRef, useState } from "react";
import { invoke } from "@tauri-apps/api/core";
import { listen } from "@tauri-apps/api/event";
import type {
  HomePage,
  PlaybackSnapshot,
  SearchFilter,
  SearchResults,
  SearchSuggestions,
  ShelfItem,
  Thumbnail,
  Track,
} from "./types";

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

function artistLine(track: Track): string {
  if (track.artists.length > 0) {
    return track.artists.map((a) => a.name).join(", ");
  }
  return track.note ?? "Unknown artist";
}

export default function App() {
  const [view, setView] = useState<"home" | "search">("home");
  const [homePage, setHomePage] = useState<HomePage | null>(null);
  const [homeLoading, setHomeLoading] = useState(false);
  const [homeError, setHomeError] = useState<string | null>(null);
  const [activeChip, setActiveChip] = useState<string | null>(null);

  const [query, setQuery] = useState("");
  const [filter, setFilter] = useState<SearchFilter | null>(null);
  const [suggestions, setSuggestions] = useState<SearchSuggestions | null>(null);
  const [showSuggestions, setShowSuggestions] = useState(false);
  const [results, setResults] = useState<SearchResults | null>(null);
  const [searchLoading, setSearchLoading] = useState(false);
  const [searchError, setSearchError] = useState<string | null>(null);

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
  const searchBoxRef = useRef<HTMLDivElement | null>(null);

  const loadHome = useCallback(async (chipParams: string | null = null) => {
    setHomeLoading(true);
    setHomeError(null);
    setActiveChip(chipParams);
    try {
      const data = await invoke<HomePage>("home", { chipParams });
      setHomePage(data);
    } catch (err) {
      setHomeError(String(err));
    } finally {
      setHomeLoading(false);
    }
  }, []);

  useEffect(() => {
    loadHome(null);
    invoke<PlaybackSnapshot>("player_state")
      .then(setPlayer)
      .catch(() => {});

    const unlistenPromise = listen<PlaybackSnapshot>("player-state", (event) => {
      setPlayer(event.payload);
    });
    return () => {
      unlistenPromise.then((unlisten) => unlisten());
    };
  }, [loadHome]);

  useEffect(() => {
    const onDocClick = (e: MouseEvent) => {
      if (searchBoxRef.current && !searchBoxRef.current.contains(e.target as Node)) {
        setShowSuggestions(false);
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

  const runSearch = useCallback(async (q: string, f: SearchFilter | null) => {
    const trimmed = q.trim();
    if (!trimmed) return;
    setView("search");
    setShowSuggestions(false);
    setSearchLoading(true);
    setSearchError(null);
    try {
      const res = await invoke<SearchResults>("search", { query: trimmed, filter: f });
      setResults(res);
    } catch (err) {
      setSearchError(String(err));
    } finally {
      setSearchLoading(false);
    }
  }, []);

  const loadMoreSearch = async () => {
    if (!results?.continuation) return;
    setSearchLoading(true);
    try {
      const more = await invoke<SearchResults>("search_continuation", {
        token: results.continuation,
      });
      setResults((prev) => {
        if (!prev) return more;
        const extra = more.sections.flatMap((s) => s.items);
        const sections = [...prev.sections];
        if (sections.length > 0 && extra.length > 0) {
          sections[sections.length - 1] = {
            ...sections[sections.length - 1],
            items: [...sections[sections.length - 1].items, ...extra],
          };
        }
        return {
          ...prev,
          sections,
          continuation: more.continuation,
        };
      });
    } catch (err) {
      setSearchError(String(err));
    } finally {
      setSearchLoading(false);
    }
  };

  const playTrack = async (track: Track) => {
    try {
      const snap = await invoke<PlaybackSnapshot>("play_track", { track });
      setPlayer(snap);
    } catch (err) {
      setPlayer((p) => ({ ...p, error: String(err) }));
    }
  };

  const togglePlay = useCallback(async () => {
    if (!player.currentTrack) return;
    const snap = await invoke<PlaybackSnapshot>("toggle_play");
    setPlayer(snap);
  }, [player.currentTrack]);

  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.code !== "Space") return;
      const tag = (e.target as HTMLElement | null)?.tagName;
      if (tag === "INPUT" || tag === "TEXTAREA") return;
      e.preventDefault();
      togglePlay();
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [togglePlay]);

  const commitSeek = async (seconds: number) => {
    setScrubbingSecs(null);
    const snap = await invoke<PlaybackSnapshot>("seek_playback", { seconds });
    setPlayer(snap);
  };

  const changeVolume = async (vol: number) => {
    if (vol > 0) lastVolumeRef.current = vol;
    const snap = await invoke<PlaybackSnapshot>("set_volume", { volume: vol });
    setPlayer(snap);
  };

  const renderItemRow = (item: ShelfItem, idx: number) => {
    if (item.kind === "track") {
      const t = item.value;
      const active = player.currentTrack?.videoId === t.videoId;
      return (
        <button
          key={`${t.videoId}-${idx}`}
          className={`track-row ${active ? "active" : ""}`}
          onClick={() => playTrack(t)}
          type="button"
        >
          <div className="thumb-wrap">
            {bestThumb(t.thumbnails) ? (
              <img src={bestThumb(t.thumbnails)} alt="" loading="lazy" />
            ) : (
              <div className="thumb-placeholder" />
            )}
          </div>
          <div className="track-meta">
            <div className="track-title">
              <span>{t.title}</span>
              {t.isExplicit && <span className="badge">E</span>}
              {t.isVideo && <span className="badge muted">Video</span>}
            </div>
            <div className="track-sub">
              {artistLine(t)}
              {t.album ? ` • ${t.album.name}` : ""}
              {t.plays ? ` • ${t.plays}` : ""}
            </div>
          </div>
          <div className="track-duration">
            {t.duration != null ? formatTime(t.duration) : ""}
          </div>
        </button>
      );
    }

    if (item.kind === "album") {
      const a = item.value;
      return (
        <div key={`${a.browseId}-${idx}`} className="info-row">
          <div className="thumb-wrap">
            {bestThumb(a.thumbnails) && <img src={bestThumb(a.thumbnails)} alt="" loading="lazy" />}
          </div>
          <div className="track-meta">
            <div className="track-title">{a.title}</div>
            <div className="track-sub">{a.subtitle || "Album"}</div>
          </div>
          <span className="badge muted">Album</span>
        </div>
      );
    }

    if (item.kind === "artist") {
      const a = item.value;
      return (
        <div key={`${a.browseId}-${idx}`} className="info-row">
          <div className="thumb-wrap round">
            {bestThumb(a.thumbnails) && <img src={bestThumb(a.thumbnails)} alt="" loading="lazy" />}
          </div>
          <div className="track-meta">
            <div className="track-title">{a.name}</div>
            <div className="track-sub">{a.subtitle || "Artist"}</div>
          </div>
          <span className="badge muted">Artist</span>
        </div>
      );
    }

    if (item.kind === "playlist") {
      const p = item.value;
      return (
        <div key={`${p.browseId}-${idx}`} className="info-row">
          <div className="thumb-wrap">
            {bestThumb(p.thumbnails) && <img src={bestThumb(p.thumbnails)} alt="" loading="lazy" />}
          </div>
          <div className="track-meta">
            <div className="track-title">{p.title}</div>
            <div className="track-sub">{p.subtitle || "Playlist"}</div>
          </div>
          <span className="badge muted">Playlist</span>
        </div>
      );
    }

    return null;
  };

  const displayPosition = scrubbingSecs ?? player.positionSecs;
  const maxDuration = Math.max(player.durationSecs, 1);

  return (
    <div className="app-layout">
      <aside className="sidebar">
        <div className="brand">
          <span className="brand-dot" />
          <span>ytms</span>
        </div>
        <nav className="nav-list">
          <button
            type="button"
            className={`nav-btn ${view === "home" ? "active" : ""}`}
            onClick={() => setView("home")}
          >
            Home
          </button>
          <button
            type="button"
            className={`nav-btn ${view === "search" ? "active" : ""}`}
            onClick={() => setView("search")}
          >
            Search
          </button>
        </nav>
        <div className="sidebar-foot">
          <div className="pill-note">Anonymous mode</div>
          <p className="hint-text">Milestone 2: Search &amp; Audio</p>
        </div>
      </aside>

      <div className="workspace">
        <header className="topbar">
          <div className="search-box" ref={searchBoxRef}>
            <form
              onSubmit={(e) => {
                e.preventDefault();
                runSearch(query, filter);
              }}
            >
              <input
                type="search"
                placeholder="Search songs, artists, albums..."
                value={query}
                onFocus={() => setShowSuggestions(true)}
                onChange={(e) => {
                  setQuery(e.target.value);
                  setShowSuggestions(true);
                }}
              />
              <button type="submit" className="primary-btn">
                Search
              </button>
            </form>

            {showSuggestions &&
              suggestions &&
              (suggestions.queries.length > 0 || suggestions.hits.length > 0) && (
                <div className="suggestions-menu">
                  {suggestions.queries.map((q) => (
                    <button
                      key={q}
                      type="button"
                      className="suggestion-query"
                      onClick={() => {
                        setQuery(q);
                        runSearch(q, filter);
                      }}
                    >
                      {q}
                    </button>
                  ))}
                  {suggestions.hits.map((hit, idx) => renderItemRow(hit, idx))}
                </div>
              )}
          </div>
        </header>

        <main className="content">
          {view === "search" ? (
            <section className="page">
              <div className="chip-row">
                {SEARCH_FILTERS.map((f) => (
                  <button
                    key={f.label}
                    type="button"
                    className={`chip ${filter === f.value ? "active" : ""}`}
                    onClick={() => {
                      setFilter(f.value);
                      if (query.trim()) runSearch(query, f.value);
                    }}
                  >
                    {f.label}
                  </button>
                ))}
              </div>

              {searchLoading && <div className="status">Searching YouTube Music...</div>}
              {searchError && <div className="error-banner">{searchError}</div>}

              {!searchLoading && !results && !searchError && (
                <div className="empty-state">Type a query above to search YouTube Music.</div>
              )}

              {results?.topResult && (
                <div className="shelf">
                  <h2>Top result</h2>
                  <div className="list">{renderItemRow(results.topResult, 0)}</div>
                </div>
              )}

              {results?.sections.map((section, idx) => (
                <div key={idx} className="shelf">
                  {section.title && <h2>{section.title}</h2>}
                  <div className="list">
                    {section.items.map((item, i) => renderItemRow(item, i))}
                  </div>
                </div>
              ))}

              {results?.continuation && (
                <div className="load-more">
                  <button
                    type="button"
                    className="secondary-btn"
                    onClick={loadMoreSearch}
                    disabled={searchLoading}
                  >
                    {searchLoading ? "Loading..." : "Load more"}
                  </button>
                </div>
              )}
            </section>
          ) : (
            <section className="page">
              <div className="page-head">
                <h1>Home</h1>
                <button
                  type="button"
                  className="secondary-btn"
                  onClick={() => loadHome(activeChip)}
                  disabled={homeLoading}
                >
                  Refresh
                </button>
              </div>

              {homePage && homePage.chips.length > 0 && (
                <div className="chip-row">
                  <button
                    type="button"
                    className={`chip ${activeChip === null ? "active" : ""}`}
                    onClick={() => loadHome(null)}
                  >
                    All
                  </button>
                  {homePage.chips.map((c) => (
                    <button
                      key={c.params}
                      type="button"
                      className={`chip ${activeChip === c.params ? "active" : ""}`}
                      onClick={() => loadHome(c.params)}
                    >
                      {c.title}
                    </button>
                  ))}
                </div>
              )}

              {homeLoading && <div className="status">Loading Home feed...</div>}
              {homeError && <div className="error-banner">{homeError}</div>}

              {homePage?.shelves.map((shelf, idx) => (
                <div key={idx} className="shelf">
                  {shelf.title && <h2>{shelf.title}</h2>}
                  <div className="list">
                    {shelf.items.map((item, i) => renderItemRow(item, i))}
                  </div>
                </div>
              ))}
            </section>
          )}
        </main>
      </div>

      <footer className="player-bar">
        <div className="player-now">
          {player.currentTrack ? (
            <>
              <div className="player-art">
                {bestThumb(player.currentTrack.thumbnails) && (
                  <img src={bestThumb(player.currentTrack.thumbnails)} alt="" />
                )}
              </div>
              <div className="player-meta">
                <div className="player-title">{player.currentTrack.title}</div>
                <div className="player-sub">
                  {artistLine(player.currentTrack)}
                  {player.codec ? ` • ${player.codec}` : ""}
                </div>
              </div>
            </>
          ) : (
            <div className="player-empty">Nothing playing</div>
          )}
        </div>

        <div className="player-center">
          <div className="transport">
            <button
              type="button"
              className="play-btn"
              disabled={!player.currentTrack}
              onClick={togglePlay}
            >
              {player.isLoading ? "..." : player.isPlaying ? "Pause" : "Play"}
            </button>
          </div>
          <div className="seek-row">
            <span className="time-label">{formatTime(displayPosition)}</span>
            <input
              type="range"
              className="seek-slider"
              min={0}
              max={maxDuration}
              step={0.25}
              disabled={!player.currentTrack || player.durationSecs <= 0}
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
            <span className="time-label">{formatTime(player.durationSecs)}</span>
          </div>
          {player.error && <div className="player-error">{player.error}</div>}
        </div>

        <div className="player-volume">
          <button
            type="button"
            className="mute-btn"
            onClick={() => changeVolume(player.volume > 0 ? 0 : lastVolumeRef.current || 0.85)}
          >
            {player.volume === 0 ? "Muted" : "Vol"}
          </button>
          <input
            type="range"
            min={0}
            max={1}
            step={0.01}
            value={player.volume}
            onChange={(e) => changeVolume(Number(e.target.value))}
          />
          <span className="vol-pct">{Math.round(player.volume * 100)}%</span>
        </div>
      </footer>
    </div>
  );
}
