/**
 * Settings' values in the page (shared/settings.ts names them): read from the server at start, kept in this browser
 * too so the next start draws with them at once, and saved back to the server as they change. What a setting does to
 * the whole page (the clock, progress bars, Performance, programme times, the keys) is applied here (apply), so every
 * screen follows it.
 */

import { defaults, SettingValue, Settings, REMOTE_ACTIONS, clean } from "../../../shared/settings";
import type { SyncStatus } from "../../../shared/types";
import { call } from "./api";
import { setKeyMap } from "../ui/keys";
import { setTimes } from "../ui/time";

const KEPT = "homefield.settings";

type Listener = (key: string | null) => void;

class SettingsStore {
  values: Settings = defaults();
  loaded = false;
  private listeners = new Set<Listener>();
  private saving: Promise<unknown> = Promise.resolve();

  constructor() {
    try {
      const kept = localStorage.getItem(KEPT);
      if (kept) this.values = clean(JSON.parse(kept));
    } catch {
      // a private window, or storage turned off: the defaults until the server answers
    }
  }

  on(fn: Listener): () => void {
    this.listeners.add(fn);
    return () => this.listeners.delete(fn);
  }

  private emit(key: string | null): void {
    apply(this.values);
    for (const fn of this.listeners) fn(key);
  }

  private keep(): void {
    try {
      localStorage.setItem(KEPT, JSON.stringify(this.values));
    } catch {
      // nothing kept: the server still has them
    }
  }

  get(key: string): SettingValue {
    return this.values[key] ?? defaults()[key];
  }

  bool(key: string): boolean {
    return this.get(key) === true;
  }

  str(key: string): string {
    return String(this.get(key) ?? "");
  }

  /** The server's values (at start, after a restore or a sync). */
  async load(): Promise<Settings> {
    this.values = clean(await call<Settings>("GET", "/api/settings"));
    this.loaded = true;
    this.keep();
    this.emit(null);
    return this.values;
  }

  /** One value changed: at once here, then on the server (in order). */
  set(key: string, value: SettingValue): Promise<void> {
    if (this.values[key] === value) return Promise.resolve();
    this.values = { ...this.values, [key]: value };
    this.keep();
    this.emit(key);
    const send = { [key]: value };
    this.saving = this.saving.then(() => call<Settings>("PUT", "/api/settings", send).catch(() => undefined));
    return this.saving.then(() => undefined);
  }

  /** Applied at start from what this browser kept (before the server answers). */
  applyNow(): void {
    apply(this.values);
  }
}

export const settings = new SettingsStore();

/** What the settings do to the whole page. */
function apply(s: Settings): void {
  const b = document.body;
  b.classList.toggle("no-clock", s["look.clock"] === false);
  b.classList.toggle("no-progress", s["look.progress"] === false);
  b.classList.toggle("light", s["look.motion"] === "light");
  setTimes(String(s["look.times"] ?? "auto") as "auto" | "24" | "12");
  const map: Record<string, string[]> = {};
  for (const a of REMOTE_ACTIONS) {
    const v = String(s[`remote.key.${a}`] ?? "");
    if (v) map[a] = v.split("\u0001").filter(Boolean);
  }
  setKeyMap(map, s["remote.reverse"] === true);
}

/** The keys an action has been given, kept as one string (they can be any key, a comma included). */
export function joinKeys(keys: string[]): string {
  return keys.join("\u0001");
}

// ---- the server's other calls for Settings, backups and sync ------------------------------------------------------

export const shellApi = {
  about: () => call<import("../../../shared/types").AboutInfo>("GET", "/api/about"),
  restore: (file: unknown) => call<import("../../../shared/types").RestoreResult>("POST", "/api/backup", file),
  clearGuide: () => call<import("../../../shared/types").Status>("POST", "/api/cache/guide"),
  removeEverything: () => call<import("../../../shared/types").Status>("POST", "/api/everything/remove"),
  sync: () => call<SyncStatus>("GET", "/api/sync"),
  pair: (address: string) => call<SyncStatus>("POST", "/api/sync/pair", { address }),
  confirm: (code: string) => call<SyncStatus>("POST", "/api/sync/confirm", { code }),
  syncNow: () => call<SyncStatus>("POST", "/api/sync/now"),
  unpair: () => call<SyncStatus>("DELETE", "/api/sync"),
  setKind: (kind: string, on: boolean) => call<SyncStatus>("PUT", "/api/sync/kinds", { kind, on }),
  usePlaylist: (key: string) => call<import("../../../shared/types").Status>("POST", "/api/sync/use", { key }),
};
