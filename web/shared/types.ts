/**
 * The shapes the server and the UI exchange over /api. Imported by both (server/src and app/src), so a change here is
 * checked on both sides by `npm run typecheck`.
 *
 * Nothing here ever carries a password or a stream address with a login in it: the UI plays a channel through
 * /api/stream/<key>, and the server adds the provider's address.
 */

/** How the family's playlist is given: an M3U address (with its guide's, if any), or an Xtream Codes login. */
export type SourceType = "m3u" | "xtream";

/** What the sign-in screen sends (POST /api/source). */
export interface SourceInput {
  type: SourceType;
  m3uUrl?: string;
  guideUrl?: string;
  server?: string;
  username?: string;
  password?: string;
}

/** What the UI may know about the source: its kind and host, never the login (GET /api/status). */
export interface SourceSummary {
  type: SourceType;
  /** "Xtream Codes · example.invalid" or "M3U playlist · example.invalid". */
  describe: string;
  /** Whether a guide address is known (given, from the playlist header, or Xtream's xmltv.php). */
  hasGuide: boolean;
}

export interface Status {
  configured: boolean;
  source: SourceSummary | null;
  /** Channels loaded, or 0 while loading / on error. */
  channels: number;
  /** The last load's problem, in plain words, with any login taken out. */
  error: string | null;
  guide: { programmes: number; fetchedAt: number; loading: boolean; error: string | null };
}

/** How a channel's stream is played in the browser. */
export type StreamKind = "ts" | "hls" | "file";

/** One live channel as the UI sees it. */
export interface ChannelInfo {
  key: string;
  name: string;
  group: string;
  /** The logo's own address (the UI loads it through /proxy), or "". */
  logo: string;
  number: number;
  tvgId: string;
  kind: StreamKind;
  /** Whether /api/stream/<key>?alt=1 offers another format of the same stream (Xtream: HLS for a TS channel). */
  hasAlt: boolean;
  /** Catch-up days the provider keeps (0: none). */
  archiveDays: number;
  /** Live TV's own (server/src/live/lineup.ts): the parental PIN is needed before it plays. */
  locked?: boolean;
  /** Its quality versions, best first ({key, label: "FHD"}), when it comes in more than one. */
  versions?: Array<{ key: string; label: string }>;
  /** The key to stream (its preferred version), when not its own. */
  stream?: string;
  /** Other channels whose streams stand in when its own drops (another playlist's copy, one merged into it). */
  backups?: Array<{ key: string; kind: StreamKind }>;
  /** The playlist it comes from ("p0" the first). */
  playlist?: string;
}

export interface ChannelsResponse {
  channels: ChannelInfo[];
  /** The groups in the provider's order. */
  groups: string[];
}

/** One programme of the guide (times in ms since 1970, UTC). */
export interface Programme {
  start: number;
  stop: number;
  title: string;
  desc: string;
  /** The programme's own picture (XMLTV icon), or "". */
  icon: string;
  /** XMLTV categories joined by " | ", or "". */
  category: string;
}

/** POST /api/epg: the programmes of these channels between from and to. */
export interface EpgRequest {
  keys: string[];
  from: number;
  to: number;
}

export interface EpgResponse {
  programmes: Record<string, Programme[]>;
}

/** GET /api/nownext: what is on now and next on every channel with a guide. */
export interface NowNextResponse {
  at: number;
  /** key → [now or null, next or null]. */
  items: Record<string, [Programme | null, Programme | null]>;
}

/** The family's own choices, kept by the server beside the config (GET/PUT /api/prefs). */
export interface Prefs {
  favourites: string[];
  /** The channels watched, latest first (at most 20). */
  recent: string[];
  /** Live player: which engine to try first for a TS channel. */
  preferHls: boolean;
}

// ---- Settings, backups and sync (Home and the shell) ------------------------------------------------------------

/** What syncs with the family's TVs and phones (each a switch in Settings › General › Sync). */
export type SyncKind = "playlists" | "picks" | "resume" | "settings";

/** One of the family's playlists as the page may see it: never its login. */
export interface SyncPlaylist {
  key: string;
  name: string;
  kind: SourceType;
  host: string;
  /** The one this computer is signed in to. */
  inUse: boolean;
}

/** GET /api/sync: the TV paired (its name only: never its address or token), when it last synced, the switches. */
export interface SyncStatus {
  paired: boolean;
  tv: string;
  /** Waiting for the code shown on this TV ("" when not pairing). */
  pairing: string;
  busy: boolean;
  synced: number;
  error: string;
  kinds: Record<SyncKind, boolean>;
  /** Playlists sync was switched off by Remove everything. */
  offByRemove: boolean;
  playlists: SyncPlaylist[];
  /** Raised when a sync changed favourites, recents or settings here (the page reads them again). */
  rev: number;
}

/** GET /api/about: the version and where the data is kept (the home folder shown as ~). */
export interface AboutInfo {
  version: string;
  dataDir: string;
  /** Bytes kept in the data folder, by file. */
  files: Record<string, number>;
}

/** POST /api/backup's answer: what was put back. */
export interface RestoreResult {
  made: number;
  version: string;
  favourites: number;
  settings: number;
}
