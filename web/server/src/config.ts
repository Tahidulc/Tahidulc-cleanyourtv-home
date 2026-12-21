/**
 * The server's own data folder (default ~/.homefield-web, or HOMEFIELD_DATA): config.json with the family's playlist
 * login, prefs.json with their favourites and recent channels, and caches. Files are written with mode 600 and the
 * folder with 700. Nothing here is ever logged, and none of it lives in the repository.
 */

import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import type { Prefs, SourceInput } from "../../shared/types";
import { clean as cleanSettings, Settings } from "../../shared/settings";

export interface StoredSource {
  type: "m3u" | "xtream";
  m3uUrl: string;
  guideUrl: string;
  server: string;
  username: string;
  password: string;
}

export function defaultDataDir(): string {
  return process.env.HOMEFIELD_DATA || path.join(os.homedir(), ".homefield-web");
}

export class DataDir {
  /** The favourites and recent channels of the profile in use (live/state.ts: prefs.p<id>.json for the others). */
  prefsFile = "prefs.json";

  constructor(readonly dir: string) {}

  ensure(): void {
    fs.mkdirSync(this.dir, { recursive: true, mode: 0o700 });
    try {
      fs.chmodSync(this.dir, 0o700);
    } catch {
      // A folder we don't own (a shared test dir): leave its mode.
    }
  }

  file(name: string): string {
    return path.join(this.dir, name);
  }

  readJson<T>(name: string): T | null {
    try {
      return JSON.parse(fs.readFileSync(this.file(name), "utf8")) as T;
    } catch {
      return null;
    }
  }

  /** Written to a temporary file and renamed, mode 600. */
  writeJson(name: string, value: unknown): void {
    this.ensure();
    const target = this.file(name);
    const tmp = target + ".tmp";
    fs.writeFileSync(tmp, JSON.stringify(value), { mode: 0o600 });
    fs.chmodSync(tmp, 0o600);
    fs.renameSync(tmp, target);
  }

  remove(name: string): void {
    try {
      fs.unlinkSync(this.file(name));
    } catch {
      // not there
    }
  }

  loadSource(): StoredSource | null {
    const s = this.readJson<StoredSource>("config.json");
    return s && (s.type === "m3u" || s.type === "xtream") ? s : null;
  }

  saveSource(s: StoredSource): void {
    this.writeJson("config.json", s);
  }

  loadPrefs(): Prefs {
    return this.loadPrefsOf(this.prefsFile);
  }

  savePrefs(p: Prefs): void {
    this.savePrefsOf(p, this.prefsFile);
  }

  /** One profile's favourites and recent channels by its file (prefs.json: the first profile's, which Sync swaps). */
  loadPrefsOf(file: string): Prefs {
    const p = this.readJson<Partial<Prefs>>(file) ?? {};
    return {
      favourites: Array.isArray(p.favourites) ? p.favourites.map(String) : [],
      recent: Array.isArray(p.recent) ? p.recent.map(String).slice(0, 20) : [],
      preferHls: !!p.preferHls,
    };
  }

  savePrefsOf(p: Prefs, file: string): void {
    this.writeJson(file, p);
  }

  /** Every profile's prefs file there is (prefs.json, prefs.p<id>.json). */
  prefsFiles(): string[] {
    try {
      return fs.readdirSync(this.dir).filter((f) => /^prefs(\.p\d+)?\.json$/.test(f));
    } catch {
      return [];
    }
  }

  /** Settings' values (shared/settings.ts), each checked against its spec, the rest as Homefield comes. */
  loadSettings(): Settings {
    return cleanSettings(this.readJson<unknown>("settings.json"));
  }

  saveSettings(s: Settings): void {
    this.writeJson("settings.json", cleanSettings(s));
  }
}

/** What the sign-in screen sent, checked and tidied; an Error in plain words when something is missing. */
export function cleanSource(input: SourceInput): StoredSource {
  const t = (s: unknown) => (typeof s === "string" ? s.trim() : "");
  const isHttp = (u: string) => /^https?:\/\//i.test(u);
  if (input?.type === "m3u") {
    const m3uUrl = t(input.m3uUrl);
    const guideUrl = t(input.guideUrl);
    if (!isHttp(m3uUrl)) throw new Error("Add the playlist's address (http:// or https://)");
    if (guideUrl && !isHttp(guideUrl)) throw new Error("The guide's address should start with http:// or https://");
    return { type: "m3u", m3uUrl, guideUrl, server: "", username: "", password: "" };
  }
  if (input?.type === "xtream") {
    const server = t(input.server);
    const username = t(input.username);
    const password = typeof input.password === "string" ? input.password : "";
    const guideUrl = t(input.guideUrl);
    if (!server) throw new Error("Add the server's address");
    if (!username || !password) throw new Error("Add the username and password");
    if (guideUrl && !isHttp(guideUrl)) throw new Error("The guide's address should start with http:// or https://");
    return { type: "xtream", m3uUrl: "", guideUrl, server, username, password };
  }
  throw new Error("Choose Xtream Codes or M3U playlist");
}
