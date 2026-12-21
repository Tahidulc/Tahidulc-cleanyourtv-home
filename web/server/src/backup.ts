/**
 * Settings › General › Back up data and Restore data, as tvapp backups/Backup.java: everything the family set here as
 * one JSON file (their favourite and recent channels, the player's choices and every setting), and that file put back.
 * Not the channels, the guide or the pictures: those are read again from the provider.
 *
 * Unlike the TV's, the file never carries the provider's login: it is made for the page to save, and the login never
 * reaches the page (README, "Privacy and safety"). On a new computer, sign in once, then restore (or let Sync bring
 * the family's playlists).
 */

import type { Prefs, RestoreResult } from "../../shared/types";
import { clean as cleanSettings, forBackup, Settings } from "../../shared/settings";
import type { DataDir } from "./config";

export const APP = "homefield-web", KIND = "backup", VERSION = 1;
export const MAX_BYTES = 4 << 20;

export interface BackupFile {
  app: string;
  kind: string;
  v: number;
  made: number;
  version: string;
  prefs: Prefs;
  settings: Settings;
}

export function make(data: DataDir, appVersion: string, now = Date.now()): BackupFile {
  return { app: APP, kind: KIND, v: VERSION, made: now, version: appVersion, prefs: data.loadPrefs(), settings: forBackup(data.loadSettings()) };
}

/** A backup's text read back; an Error in plain words when it isn't one of Homefield's. */
export function read(text: unknown): BackupFile {
  const o = (typeof text === "string" ? safeParse(text) : text) as Partial<BackupFile> | null;
  if (!o || typeof o !== "object") throw new Error("That file isn't a Homefield backup");
  if (o.app === "homefieldtv") throw new Error("That is a backup from Homefield TV: restore it on the TV");
  if (o.app !== APP || o.kind !== KIND) throw new Error("That file isn't a Homefield backup");
  const v = Number(o.v);
  if (!(v >= 1 && v <= VERSION)) throw new Error("That backup is from a newer Homefield: update this one first");
  const p = (o.prefs ?? {}) as Partial<Prefs>;
  const strings = (a: unknown, max: number) => (Array.isArray(a) ? a.filter((x) => typeof x === "string").slice(0, max) : []);
  return {
    app: APP,
    kind: KIND,
    v,
    made: Number(o.made) || 0,
    version: typeof o.version === "string" ? o.version.slice(0, 40) : "",
    prefs: { ...(p as Prefs), favourites: strings(p.favourites, 5000), recent: strings(p.recent, 20), preferHls: !!p.preferHls },
    settings: forBackup(cleanSettings(o.settings)),
  };
}

/** A backup put back: the favourites, recents and player choices, and the settings it has (this computer's own kept). */
export function restore(data: DataDir, b: BackupFile): RestoreResult {
  data.savePrefs({ ...data.loadPrefs(), ...b.prefs });
  const now = data.loadSettings();
  const keepLocal: Settings = {};
  for (const [k, v] of Object.entries(now)) if (!(k in b.settings)) keepLocal[k] = v;
  data.saveSettings({ ...b.settings, ...keepLocal });
  return { made: b.made, version: b.version, favourites: b.prefs.favourites.length, settings: Object.keys(b.settings).length };
}

function safeParse(s: string): unknown {
  try {
    return JSON.parse(s);
  } catch {
    return null;
  }
}
