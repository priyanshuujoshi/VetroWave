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

export interface SeeAll {
  browseId: string;
  params: string | null;
}

export interface Shelf {
  title: string | null;
  items: ShelfItem[];
  seeAll: SeeAll | null;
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

export interface BrowsePage {
  title: string | null;
  shelves: Shelf[];
}

export interface CollectionPage {
  title: string;
  subtitle: string;
  artists: BrowseLink[];
  summary: string | null;
  thumbnails: Thumbnail[];
  isAlbum: boolean;
  tracks: Track[];
  continuation: string | null;
  description: string | null;
}

export interface ArtistPage {
  name: string;
  banner: Thumbnail[];
  portrait: Thumbnail[];
  shelves: Shelf[];
  songsPlaylist: string | null;
  audience: string | null;
  channelId: string | null;
  subscribers: string | null;
  bio: string | null;
  views: string | null;
  isChannel: boolean;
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

export type Rating = "like" | "dislike" | "indifferent";

export interface BrandChannel {
  pageId: string;
  name: string;
  handle: string | null;
  photo: string | null;
}

export interface AuthState {
  signedIn: boolean;
  accountId: string | null;
  name: string | null;
  handle: string | null;
  photo: string | null;
  authUser: number;
  pageId: string | null;
  isPremium: boolean | null;
  channels: BrandChannel[];
}

export type LibrarySection = "albums" | "artists" | "playlists";

export interface LibrarySort {
  title: string;
  token: string;
}

export interface LibraryPage {
  items: ShelfItem[];
  sorts: LibrarySort[];
  sort: LibrarySort | null;
  continuation: string | null;
}

export interface HistoryItem {
  track: Track;
  feedbackToken: string | null;
}

export interface HistorySection {
  title: string;
  items: HistoryItem[];
}

export interface WatchNext {
  lyricsId: string | null;
  relatedId: string | null;
  commentsToken: string | null;
  queue: Track[];
}

export interface LyricsLine {
  text: string;
  start: number | null;
}

export interface Lyrics {
  lines: LyricsLine[];
  source: string | null;
  isSynced: boolean;
}

export interface RelatedPage {
  shelves: Shelf[];
  about: string | null;
}

export interface CommentItem {
  id: string;
  author: string;
  authorPhoto: string | null;
  text: string;
  published: string | null;
  likes: string | null;
  replyCount: string | null;
  isHearted: boolean;
}

export interface CommentsPage {
  count: string | null;
  comments: CommentItem[];
  continuation: string | null;
}

export interface ResolvedLink {
  track: Track | null;
  listId: string | null;
  startSecs: number | null;
}
