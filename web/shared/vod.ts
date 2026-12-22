/**
 * Movies and TV Shows: the shapes the server (server/src/vod/) and the UI (app/src/vod/, screens/browse.ts, title.ts,
 * mylist.ts, vodplayer.ts) exchange over /api/vod. Kept apart from types.ts so the features stay apart.
 *
 * Nothing here ever carries a stream address or a key: a film plays through /api/vod/stream?key=…&copy=…, and the
 * server makes the address (with the playlist's login, or TorBox's link) only then. Keys entered in Settings go one way,
 * to the server: the UI is told only whether each one is set.
 */

/** A film or series as a poster shows it. */
export interface VodCard {
  /** "m:123" or "s:45" (the playlist's film or series), "t:m:…" / "t:s:…" (one only the family's TorBox has). */
  key: string;
  series: boolean;
  name: string;
  year: string;
  /** The poster's own address (the UI loads it through /proxy at the size it shows), or "". */
  poster: string;
  backdrop: string;
  /** Out of ten ("7.4"), or "". */
  rating: string;
  /** Its category's name. */
  category: string;
  /** When the provider added it (ms), 0 when not known. */
  added: number;
  /** "4K", "1080p", "720p", "SD" as its name says, or "". */
  picture: string;
  /** Only in the family's TorBox. */
  torbox: boolean;
  /** How far through (0..1) for Continue watching, else absent. */
  progress?: number;
  /** A card's second line where it isn't the year ("S2 E3 · Pilot", "45 min left"). */
  sub?: string;
  /** Continue watching: the episode it opens on. */
  episode?: string;
}

export interface VodCategory {
  id: string;
  name: string;
  count: number;
}

/** GET /api/vod/browse?series=0|1: the catalogue's state and its lists (the pills). */
export interface VodBrowse {
  series: boolean;
  /** The catalogue has been read (from the provider or the disk). */
  ready: boolean;
  loading: boolean;
  error: string | null;
  total: number;
  categories: VodCategory[];
  /** TMDB's key is set (posters, cast and trailers for every title; Trending rows). */
  tmdb: boolean;
  torbox: boolean;
}

export type VodSort = "playlist" | "name" | "newest" | "rating";

/** GET /api/vod/list?series&list&sort&from&n: one list (a category, "all", "recent", "torbox"), a page of it. */
export interface VodList {
  id: string;
  name: string;
  total: number;
  from: number;
  items: VodCard[];
}

/** A row of the Movies or TV Shows page beyond the lists: Continue watching, My List, Trending, Top 10. */
export interface VodRow {
  id: string;
  title: string;
  kind: "posters" | "top10" | "continue";
  items: VodCard[];
}

export interface VodEpisode {
  id: string;
  season: number;
  number: number;
  title: string;
  plot: string;
  still: string;
  minutes: number;
  aired: string;
  /** Only in the family's TorBox. */
  torbox: boolean;
  /** How far it was watched (0..1), absent when not started. */
  progress?: number;
}

export interface VodSeason {
  number: number;
  name: string;
  episodes: VodEpisode[];
}

/** What a title's page shows beyond the card: the provider's page (and TMDB's words where the provider has none). */
export interface VodDetails {
  plot: string;
  genre: string;
  cast: string;
  director: string;
  released: string;
  backdrop: string;
  poster: string;
  /** A YouTube video id for the trailer (the official embed plays it), or "". */
  trailer: string;
  rating: string;
  age: string;
  minutes: number;
  seasons: VodSeason[];
  tmdb: number;
  imdb: string;
}

/** Where a film or an episode was left (and on which copy). */
export interface VodResume {
  key: string;
  /** The episode's id, "" for a film. */
  episode: string;
  name: string;
  /** "S2 E3 · Pilot" for an episode. */
  subtitle: string;
  picture: string;
  /** ms */
  position: number;
  duration: number;
  at: number;
  /** The copy it was started on (a source's id), or "". */
  copy: string;
}

/** GET /api/vod/title?key=: the card, the provider's details, My List and where it was left. */
export interface VodTitle {
  card: VodCard;
  details: VodDetails | null;
  error: string | null;
  inList: boolean;
  /** A film's point, or a series' latest episode's. */
  resume: VodResume | null;
  /** A series: the episode to carry on with (the one after an episode watched to the end), or "". */
  upNext: string;
}

export interface VodPerson {
  name: string;
  part: string;
  photo: string;
}

export interface VodVideo {
  key: string;
  name: string;
  type: string;
}

/** GET /api/vod/extras?key=: what TMDB adds (null fields when it has nothing or no key is set). */
export interface VodExtras {
  tmdb: number;
  imdb: string;
  logo: string;
  backdrop: string;
  poster: string;
  plot: string;
  genre: string;
  cast: VodPerson[];
  years: string;
  age: string;
  rating: string;
  minutes: number;
  trailer: string;
  videos: VodVideo[];
  /** Its recommendations that the playlist has (each one plays). */
  more: VodCard[];
  /** A series' episodes' names, stories and stills by "season:number" (where the provider has none). */
  episodes: Record<string, { title: string; plot: string; still: string; aired: string; minutes: number }>;
}

/** One place a film or episode can play from. */
export interface VodSource {
  /** Opaque to the UI: a playlist copy's title key, or "torbox:kind:download:file" (never with a key or a login). */
  id: string;
  torbox: boolean;
  /** "TorBox", or the playlist's description ("Xtream Codes · host"). */
  label: string;
  /** The copy's own name (a TorBox file's, a playlist entry's). */
  name: string;
  size: number;
  picture: string;
  hdr: string;
  sound: string;
  kind: string;
}

/** GET /api/vod/sources?key&ep: newline-delimited JSON, a line as each kind of source answers. */
export interface VodSourcesChunk {
  /** Which kind answered ("end": the last line, nothing more to come). */
  from: "playlist" | "torbox" | "end";
  sources: VodSource[];
  error?: string;
}

/** GET /api/vod/play?key&ep&copy: what the player needs. */
export interface VodPlay {
  url: string;
  /** How the browser plays it: a file (MP4, MKV, WebM), HLS, or MPEG-TS. */
  kind: "file" | "hls" | "ts";
  title: string;
  subtitle: string;
  poster: string;
  backdrop: string;
  /** ms to start at (where it was left on this copy), 0 for the start. */
  resumeAt: number;
  /** The source playing. */
  copy: string;
  /** The other sources known now (for the player's Sources menu). */
  sources: VodSource[];
  /** A series: the next episode's id and label, else null. */
  next: { episode: string; label: string } | null;
  /** For subtitles: the title's ids, an episode's season and number, its name and year. */
  imdb: string;
  tmdb: number;
  season: number;
  number: number;
  name: string;
  year: string;
  picture: string;
}

/** GET /api/vod/keys: which keys are set (never their values). */
export interface VodKeysStatus {
  tmdb: boolean;
  torbox: boolean;
  torboxFirst: boolean;
  opensubtitles: boolean;
  opensubtitlesAccount: boolean;
  /** The subtitles' languages, the family's first ("en", "fr"). */
  subLanguages: string[];
}

/** PUT /api/vod/keys: a key given sets it, "" removes it, absent leaves it. */
export interface VodKeysInput {
  tmdb?: string;
  torbox?: string;
  torboxFirst?: boolean;
  opensubtitles?: string;
  opensubtitlesUser?: string;
  opensubtitlesPassword?: string;
  subLanguages?: string[];
}

/** One subtitle file OpenSubtitles has. */
export interface VodSubtitle {
  id: string;
  lang: string;
  /** "English · Hearing impaired · 12.3k downloads". */
  words: string;
  release: string;
}

/** POST /api/vod/resume */
export interface VodResumeInput {
  key: string;
  episode: string;
  position: number;
  duration: number;
  copy: string;
}
