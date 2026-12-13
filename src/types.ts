export interface Thumbnail {
  url: string;
  width: number;
  height: number;
}

export interface BrowseLink {
  name: string;
  browseId: string | null;
}

export interface Track {
  videoId: string;
  title: string;
  artists: BrowseLink[];
  album: BrowseLink | null;
  duration: number | null;
  thumbnails: Thumbnail[];
  isExplicit: boolean;
  isVideo: boolean;
  setVideoId: string | null;
  note: string | null;
  plays: string | null;
}

export interface AlbumCard {
  browseId: string;
  title: string;
  subtitle: string;
  artists: BrowseLink[];
  thumbnails: Thumbnail[];
  isExplicit: boolean;
}

export interface PlaylistCard {
  browseId: string;
  title: string;
  subtitle: string;
  thumbnails: Thumbnail[];
  isEditable: boolean;
}

export interface ArtistCard {
  browseId: string;
  name: string;
  subtitle: string;
  thumbnails: Thumbnail[];
}

export interface BrowseButton {
  title: string;
  browseId: string;
  params: string | null;
  color: number | null;
  icon: string | null;
}

export type ShelfItem =
  | { kind: "track"; value: Track }
  | { kind: "album"; value: AlbumCard }
  | { kind: "playlist"; value: PlaylistCard }
  | { kind: "artist"; value: ArtistCard }
  | { kind: "button"; value: BrowseButton };

export interface Shelf {
  title: string | null;
  items: ShelfItem[];
}

export interface MoodChip {
  title: string;
  params: string;
}

export interface HomePage {
  chips: MoodChip[];
  shelves: Shelf[];
  continuation: string | null;
}

export type SearchFilter = "songs" | "videos" | "albums" | "artists" | "playlists" | "podcasts";

export interface SearchResults {
  topResult: ShelfItem | null;
  sections: Shelf[];
  continuation: string | null;
}

export interface SearchSuggestions {
  queries: string[];
  hits: ShelfItem[];
}

export interface PlaybackSnapshot {
  isPlaying: boolean;
  isLoading: boolean;
  positionSecs: number;
  durationSecs: number;
  volume: number;
  codec: string | null;
  currentTrack: Track | null;
  error: string | null;
}
