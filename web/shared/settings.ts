/**
 * The app's settings (Settings' pages), by name, with their kind and the value each has as Homefield comes. Kept by the
 * server in settings.json beside prefs.json (GET/PUT /api/settings), backed up with them, and some synced with the
 * family's TVs and phones under the names every Homefield knows (SYNCED, phone/tvhome-phone/SYNC.md "setting").
 *
 * Imported by both sides: the server checks every value against SPEC before keeping it (clean), the UI reads them with
 * their defaults filled in. To add a setting, add a line to SPEC (and a row to a page in app/src/screens/settings.ts).
 */

export type SettingValue = string | number | boolean;

export interface SettingSpec {
  /** "b" a switch, "s" a choice or text, "n" a number. */
  t: "b" | "s" | "n";
  d: SettingValue;
  /** A choice's allowed values (any string when absent). */
  choices?: readonly string[];
  /** Kept on this computer only: not put in a backup (where the window was, the version seen). */
  local?: boolean;
}

export const START_ON = ["home", "resume", "channel", "guide"] as const;
export const TIMES = ["auto", "24", "12"] as const;
export const MOTION = ["full", "light"] as const;
export const POSTERS = ["portrait", "landscape"] as const;
export const INFO_STAYS = ["3", "5", "8", "12"] as const;

/** The remote's actions a keyboard key can be given (Settings › Remote control). */
export const REMOTE_ACTIONS = [
  "ok", "back", "chup", "chdown", "info", "last", "fav", "menu", "board", "guide", "search", "pip", "mute",
] as const;
export type RemoteAction = (typeof REMOTE_ACTIONS)[number];

export const SPEC: Record<string, SettingSpec> = {
  // General
  "general.startOn": { t: "s", d: "resume", choices: START_ON },
  "general.buttonSounds": { t: "b", d: true },
  // Appearance
  "look.times": { t: "s", d: "auto", choices: TIMES },
  "look.clock": { t: "b", d: true },
  "look.progress": { t: "b", d: true },
  "look.motion": { t: "s", d: "full", choices: MOTION },
  "look.posters": { t: "s", d: "portrait", choices: POSTERS },
  "look.whatsNew": { t: "b", d: true },
  // Appearance › Home (trailers are played by the film pages: TrailerPrefs)
  "home.trailers": { t: "b", d: true },
  "home.trailerSound": { t: "b", d: true },
  "home.trailerBlur": { t: "b", d: true },
  // Playback
  "play.infoStays": { t: "s", d: "5", choices: INFO_STAYS },
  // Remote control: Channel up and down reversed, and each action's own keys ("" for the keys it comes with)
  "remote.reverse": { t: "b", d: false },
  ...Object.fromEntries(REMOTE_ACTIONS.map((a) => [`remote.key.${a}`, { t: "s", d: "" } as SettingSpec])),
  // The shell, kept on this computer only: the page and channel it was last on, the version whose notes were seen
  "shell.lastRoute": { t: "s", d: "", local: true },
  "shell.lastChannel": { t: "s", d: "", local: true },
  "shell.seenVersion": { t: "s", d: "", local: true },
};

export type Settings = Record<string, SettingValue>;

/** Every setting at the value it has as Homefield comes. */
export function defaults(): Settings {
  const out: Settings = {};
  for (const [k, s] of Object.entries(SPEC)) out[k] = s.d;
  return out;
}

/** One value checked against its spec: the value, or undefined when it isn't one this setting can have. */
export function cleanValue(key: string, v: unknown): SettingValue | undefined {
  const s = SPEC[key];
  if (!s) return undefined;
  if (s.t === "b") return typeof v === "boolean" ? v : undefined;
  if (s.t === "n") return typeof v === "number" && Number.isFinite(v) ? v : undefined;
  if (typeof v !== "string" || v.length > 2000) return undefined;
  if (s.choices && !s.choices.includes(v)) return undefined;
  return v;
}

/** Settings as given (a file, a request) laid over base: unknown names and wrong values left out. */
export function clean(input: unknown, base: Settings = defaults()): Settings {
  const out: Settings = { ...defaults(), ...base };
  if (!input || typeof input !== "object") return out;
  for (const [k, v] of Object.entries(input as Record<string, unknown>)) {
    const c = cleanValue(k, v);
    if (c !== undefined) out[k] = c;
  }
  return out;
}

/** The settings a backup carries (none kept on this computer only). */
export function forBackup(s: Settings): Settings {
  const out: Settings = {};
  for (const [k, v] of Object.entries(s)) if (SPEC[k] && !SPEC[k].local) out[k] = v;
  return out;
}

/**
 * The settings shared with the family's other devices: the sync's name, this app's setting, and how its value is
 * written there (a switch, "b"). SYNC.md: posters.landscape, times.24h, look.progress.
 */
export const SYNCED: Array<{ name: string; key: string; to(v: SettingValue): boolean; from(b: boolean, now: SettingValue): SettingValue }> = [
  { name: "posters.landscape", key: "look.posters", to: (v) => v === "landscape", from: (b) => (b ? "landscape" : "portrait") },
  // Programme times: 24-hour or 12-hour; "auto" (the computer's own) is sent as what it shows.
  {
    name: "times.24h",
    key: "look.times",
    to: (v) => (v === "auto" ? uses24h() : v === "24"),
    from: (b, now) => (now === "auto" && b === uses24h() ? "auto" : b ? "24" : "12"),
  },
  { name: "look.progress", key: "look.progress", to: (v) => v === true, from: (b) => b },
];

/** Whether this computer's own clock is 24-hour. */
export function uses24h(): boolean {
  try {
    const h = new Intl.DateTimeFormat(undefined, { hour: "numeric" }).resolvedOptions().hourCycle;
    return h === "h23" || h === "h24";
  } catch {
    return true;
  }
}
