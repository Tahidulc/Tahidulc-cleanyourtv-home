/**
 * The shapes of Live TV's own API (/api/live/*, server/src/live/): playlists, channel edits and categories, parental
 * control, profiles and Kids, reminders, recordings, programme pictures and catch-up. Imported by the server and the
 * UI, as shared/types.ts is. Nothing here carries a login or a provider's stream address.
 */

import type { Programme, SourceInput } from "./types";

// ---- playlists ------------------------------------------------------------------------------------------------------

export interface PlaylistInfo {
  /** "p0" is the one signed in with; "p1"… those added after. */
  id: string;
  name: string;
  /** "Xtream Codes · example.invalid": its kind and host, never the login. */
  describe: string;
  /** Out of the lists (Settings › Playlists › Show in Homefield off), still kept. */
  shown: boolean;
  channels: number;
  error: string | null;
}

export interface PlaylistsResponse {
  list: PlaylistInfo[];
  /** "" every playlist together, else one playlist's id. */
  active: string;
}

export interface PlaylistInput extends SourceInput {
  name?: string;
}

// ---- channels as the family edits them -----------------------------------------------------------------------------

export type SortKind = "playlist" | "name" | "number" | "manual";
export type QualityPick = "best" | "uhd" | "fhd" | "hd" | "sd";

export interface LiveSettings {
  /** One row per channel: its HD/FHD/UHD versions one channel (on as it comes). */
  mergeVersions: boolean;
  /** Which version plays when the family hasn't chosen one for the channel. */
  quality: QualityPick;
  sort: SortKind;
  /** Settings › Guide › time shift, in minutes (−720..720): the guide's times moved to the real ones. */
  guideShiftMin: number;
  /** Programme pictures looked up by title (TVMaze) when the guide has none. */
  pictureLookup: boolean;
  /** Minutes recorded before a programme starts and after it ends. */
  recordBefore: number;
  recordAfter: number;
}

/** One channel as the editor shows it: every channel, hidden ones too. */
export interface EditableChannel {
  key: string;
  /** The name shown (the family's own, or the playlist's). */
  name: string;
  /** The playlist's name. */
  original: string;
  group: string;
  logo: string;
  number: number;
  hidden: boolean;
  locked: boolean;
  /** Merged by hand into this channel's key, or "". */
  mergedInto: string;
  /** "HD", "FHD"… when it is one of a channel's versions, or "". */
  quality: string;
  /** The row its versions show as (its own key when it is the row, or it has no versions). */
  row: string;
  playlist: string;
}

export interface GroupInfo {
  /** The playlist's name for it (what edits are kept by). */
  name: string;
  /** Its name as shown (the family's own, or the playlist's). */
  shown: string;
  hidden: boolean;
  locked: boolean;
  channels: number;
  /** Manual order set for its channels. */
  ordered: boolean;
}

export interface EditsResponse {
  channels: EditableChannel[];
  groups: GroupInfo[];
  settings: LiveSettings;
  /** The rows' keys in the order the lists show them (hidden ones aren't there). */
  listed: string[];
}

/** One change (POST /api/live/edit). */
export type EditOp =
  | { op: "channel"; key: string; hidden?: boolean; name?: string; logo?: string }
  | { op: "move"; key: string; dir: -1 | 1 }
  | { op: "group"; name: string; hidden?: boolean; shown?: string; dir?: -1 | 1; resetOrder?: boolean }
  | { op: "merge"; key: string; into: string | null }
  | { op: "quality"; row: string; key: string }
  | { op: "settings"; settings: Partial<LiveSettings> };

// ---- parental control -----------------------------------------------------------------------------------------------

export interface ParentalState {
  hasPin: boolean;
  /** The PIN entered: everything locked is open until this time (ms), else 0. */
  openUntil: number;
  /** Locked channels left out of the lists until the PIN is entered (else they ask for it). */
  hide: boolean;
  settingsLocked: boolean;
  channels: string[];
  groups: string[];
  /** Too many wrong tries: the next is taken after this time (ms), else 0. */
  waitUntil: number;
}

export interface ParentalChange {
  /** The PIN now (needed once a PIN is set, unless it is open). */
  pin?: string;
  /** A new PIN ("" takes the PIN away, and with it every lock). */
  newPin?: string;
  hide?: boolean;
  settingsLocked?: boolean;
  lockChannel?: { key: string; on: boolean };
  lockGroup?: { name: string; on: boolean };
}

// ---- profiles and Kids ----------------------------------------------------------------------------------------------

export interface Profile {
  id: number;
  name: string;
  /** Its colour's place in PROFILE_COLOURS. */
  colour: number;
  /** "" its name's first letter, else one of PROFILE_ICONS. */
  icon: string;
  kids: boolean;
  /** Kids: the categories and channels the parents allowed, and those they took away. */
  allowGroups?: string[];
  denyGroups?: string[];
  allowChannels?: string[];
  denyChannels?: string[];
}

export interface ProfilesResponse {
  list: Profile[];
  active: number;
  /** Ask Who's watching? at the start. */
  ask: boolean;
}

export const PROFILE_MAX = 5;
export const PROFILE_COLOURS: Array<[string, string]> = [
  ["#ffc266", "#ff8f3d"],
  ["#46b0a8", "#2f6f9a"],
  ["#8c6ce0", "#6233c4"],
  ["#5cc08a", "#2a9db0"],
  ["#f0647e", "#c13a7a"],
  ["#5a9bf5", "#3155c9"],
];
export const PROFILE_ICONS = ["", "kite", "star", "heart", "rocket"];

/** Words that make a category a children's one, and those that keep it out whatever else it says (prefs/Kids.java). */
const KIDS =
  /(^|[^\p{L}])(kids?|kiddies|children'?s?|childrens|child|cartoons?|junior|jr|family|families|toddlers?|pre-?school|preschoolers|nursery|bab(y|ies)|tweens?|kinder|kinderen|enfants?|jeunesse|infantil|infantiles|ni[nñ]os|bambini|ragazzi|dzieci|lapset)([^\p{L}]|$)/iu;
const ADULT = /(xxx|18\s*\+|adults?|porn|erotic|for\s+grown)/iu;

export function kidsName(name: string): boolean {
  return !!name && !ADULT.test(name) && KIDS.test(name);
}

/** Whether a Kids profile may watch a channel: allowed by the parents, or in a children's category not taken away. */
export function kidsAllows(p: Profile, key: string, group: string): boolean {
  if (p.denyChannels?.includes(key)) return false;
  if (p.allowChannels?.includes(key)) return true;
  if (p.allowGroups?.includes(group)) return true;
  return !p.denyGroups?.includes(group) && kidsName(group);
}

// ---- reminders ------------------------------------------------------------------------------------------------------

export interface Reminder {
  /** Its channel and its start: "<key>@<start>". */
  id: string;
  key: string;
  channel: string;
  logo: string;
  title: string;
  start: number;
  end: number;
  /** Remind again: when its card comes again (0: a minute before the start). */
  again: number;
}

/** A card comes this long before the start, and is still shown this long after it. */
export const REMIND_AHEAD_MS = 60_000;
export const REMIND_LATE_MS = 3 * 60_000;
export const REMIND_AGAIN_MS = 5 * 60_000;

// ---- recordings -----------------------------------------------------------------------------------------------------

export type RecordingState = "scheduled" | "recording" | "ready" | "failed";

export interface Recording {
  id: string;
  key: string;
  channel: string;
  logo: string;
  title: string;
  desc: string;
  /** The programme's times; the recording runs from start − before to end + after. */
  start: number;
  end: number;
  added: number;
  state: RecordingState;
  /** Seconds of picture kept so far, and its size in bytes. */
  seconds: number;
  bytes: number;
  error: string;
}

export interface RecordInput {
  key: string;
  start: number;
  end: number;
  title?: string;
  desc?: string;
}

// ---- programme pictures and catch-up --------------------------------------------------------------------------------

export type PictureSource = "chosen" | "show" | "guide" | "tvmaze" | "";

export interface PictureAnswer {
  url: string;
  source: PictureSource;
}

export interface PictureCandidate {
  url: string;
  source: string;
}

export interface PictureChoice {
  key: string;
  start: number;
  /** "airing" this showing only, "show" every time a programme of this title is on, "reset" back to automatic. */
  scope: "airing" | "show" | "reset";
  url?: string;
}

/** POST /api/live/catchup: where the UI plays a programme from the archive. */
export interface CatchupAnswer {
  url: string;
  kind: "ts" | "hls" | "file";
  /** The start actually asked of the archive (an Xtream server's to the minute). */
  start: number;
  end: number;
}

/** GET /api/live/shortepg/<key>: the server's own short guide (Xtream's get_short_epg), where the guide has none. */
export interface ShortEpgResponse {
  programmes: Programme[];
}
