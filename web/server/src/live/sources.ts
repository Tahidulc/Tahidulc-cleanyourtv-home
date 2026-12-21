/**
 * The family's playlists, one or several (the TV app's engine/Sources.java): the one signed in with (config.json, "p0",
 * its channels' keys as they always were) and any added after (sources.json, mode 600: "p1", "p2"…, their channels'
 * keys starting "p1:"). Live TV uses all of them together, or just the one chosen. A channel in more than one playlist
 * is listed once, from the first that has it, the others' copies kept as its backups (their streams stand in when its
 * own drops). A playlist switched off (Show in Homefield) is kept but not read. Logins never leave the server.
 */

import { cleanSource, DataDir, StoredSource } from "../config";
import { hostOf, redact, setSecrets } from "../redact";
import type { Channel } from "../sources/m3u";
import type { PlaylistInfo, PlaylistInput, PlaylistsResponse } from "../../../shared/live";
import { key as versionKey, level } from "./versions";

export interface PlaylistEntry {
  id: string;
  name: string;
  source: StoredSource;
}

interface SourcesFile {
  /** The playlists added after the first. */
  list: PlaylistEntry[];
  /** The first playlist's own name ("" for its host). */
  firstName: string;
  active: string;
  hidden: string[];
}

export interface LoadedAll {
  channels: Channel[];
  guideUrl: string;
  guideUrls: string[];
}

type LoadOne = (s: StoredSource) => Promise<{ channels: Channel[]; guideUrl: string }>;

export function describe(s: StoredSource): string {
  const host = hostOf(s.type === "m3u" ? s.m3uUrl : s.server);
  return (s.type === "m3u" ? "M3U playlist" : "Xtream Codes") + (host ? " · " + host : "");
}

/** What makes two playlists' copies of a channel one: its guide id, else its name's key; and its picture's level. */
function ident(c: Channel): string {
  const l = level(c.name);
  const id = c.tvgId.trim().toLowerCase();
  return id ? `i:${id}|${l}` : `n:${versionKey(c.name)}|${l}`;
}

export class Playlists {
  private file: SourcesFile;
  /** What the last load found of each playlist. */
  readonly status = new Map<string, { channels: number; error: string | null }>();

  constructor(readonly data: DataDir) {
    const f = data.readJson<Partial<SourcesFile>>("sources.json") ?? {};
    const list: PlaylistEntry[] = [];
    for (const e of Array.isArray(f.list) ? f.list : []) {
      try {
        if (e && /^p[1-9]\d*$/.test(String(e.id))) list.push({ id: String(e.id), name: String(e.name ?? ""), source: cleanSource(e.source as any) });
      } catch {
        // an entry that no longer reads: left out
      }
    }
    this.file = {
      list,
      firstName: String(f.firstName ?? ""),
      active: typeof f.active === "string" ? f.active : "",
      hidden: Array.isArray(f.hidden) ? f.hidden.map(String) : [],
    };
  }

  private save(): void {
    this.data.writeJson("sources.json", this.file);
  }

  /** Every playlist, the first (primary) included when signed in. */
  entries(primary: StoredSource | null): PlaylistEntry[] {
    const out: PlaylistEntry[] = [];
    if (primary) out.push({ id: "p0", name: this.file.firstName, source: primary });
    return out.concat(this.file.list);
  }

  /** The playlists read: the one chosen, or all of them, less those switched off (never all of them). */
  inUse(primary: StoredSource | null): PlaylistEntry[] {
    const all = this.entries(primary);
    const a = this.file.active;
    const chosen = a ? all.filter((e) => e.id === a) : [];
    const pool = chosen.length ? chosen : all;
    const shown = pool.filter((e) => !this.file.hidden.includes(e.id));
    return shown.length ? shown : pool;
  }

  info(primary: StoredSource | null): PlaylistsResponse {
    const list: PlaylistInfo[] = this.entries(primary).map((e) => {
      const st = this.status.get(e.id);
      return {
        id: e.id,
        name: e.name || hostOf(e.source.type === "m3u" ? e.source.m3uUrl : e.source.server) || e.id,
        describe: describe(e.source),
        shown: !this.file.hidden.includes(e.id),
        channels: st?.channels ?? 0,
        error: st?.error ?? null,
      };
    });
    return { list, active: list.some((p) => p.id === this.file.active) ? this.file.active : "" };
  }

  /** A playlist added (tried first: kept only once its channels load). */
  async add(input: PlaylistInput, load: LoadOne): Promise<PlaylistEntry> {
    const s = cleanSource(input);
    const loaded = await load(s);
    const n = Math.max(0, ...this.file.list.map((e) => Number(e.id.slice(1)))) + 1;
    const e: PlaylistEntry = { id: "p" + n, name: String(input.name ?? "").trim().slice(0, 40), source: s };
    this.file.list.push(e);
    this.status.set(e.id, { channels: loaded.channels.length, error: null });
    this.save();
    return e;
  }

  rename(id: string, name: string): void {
    const n = String(name ?? "").trim().slice(0, 40);
    if (id === "p0") this.file.firstName = n;
    else {
      const e = this.file.list.find((x) => x.id === id);
      if (!e) throw new Error("No such playlist");
      e.name = n;
    }
    this.save();
  }

  remove(id: string): void {
    if (id === "p0") throw new Error("Sign out to remove the first playlist");
    this.file.list = this.file.list.filter((x) => x.id !== id);
    this.file.hidden = this.file.hidden.filter((x) => x !== id);
    if (this.file.active === id) this.file.active = "";
    this.status.delete(id);
    this.save();
  }

  setActive(id: string): void {
    this.file.active = id && (id === "p0" || this.file.list.some((x) => x.id === id)) ? id : "";
    this.save();
  }

  setShown(primary: StoredSource | null, id: string, on: boolean): void {
    const h = new Set(this.file.hidden);
    if (on) h.delete(id);
    else {
      const left = this.entries(primary).filter((e) => e.id !== id && !h.has(e.id));
      if (!left.length) throw new Error("One playlist at least stays shown");
      h.add(id);
    }
    this.file.hidden = [...h];
    this.save();
  }

  /** Signed out: the playlists added after the first go too. */
  clear(): void {
    this.file = { list: [], firstName: "", active: "", hidden: [] };
    this.status.clear();
    this.data.remove("sources.json");
  }

  /**
   * Every playlist in use read and put together: the first's channels as they are, each other's keys prefixed with
   * its id, and a channel that an earlier playlist lists already kept as that one's backup. A playlist that fails to
   * load is left out (its error kept for Settings); the first playlist failing fails the whole load.
   */
  async loadAll(primary: StoredSource, load: LoadOne, primaryLoaded?: { channels: Channel[]; guideUrl: string }): Promise<LoadedAll> {
    const used = this.inUse(primary);
    setSecrets(this.entries(primary).flatMap((e) => [e.source.username, e.source.password]));
    const results = await Promise.all(
      used.map(async (e) => {
        try {
          const l = e.id === "p0" && primaryLoaded ? primaryLoaded : await load(e.source);
          this.status.set(e.id, { channels: l.channels.length, error: null });
          return { e, l };
        } catch (err) {
          this.status.set(e.id, { channels: 0, error: redact((err as Error).message) });
          if (used.length === 1 || e.id === "p0") throw err;
          return { e, l: null };
        }
      }),
    );
    const channels: Channel[] = [];
    const guideUrls: string[] = [];
    const seen = new Map<string, string>();
    for (const { e, l } of results) {
      if (!l) continue;
      if (l.guideUrl && !guideUrls.includes(l.guideUrl)) guideUrls.push(l.guideUrl);
      const prefix = e.id === "p0" ? "" : e.id + ":";
      const mine = new Map<string, string>();
      for (const c0 of l.channels) {
        const c: Channel = { ...c0, key: prefix + c0.key, playlist: e.id };
        const id = ident(c);
        const earlier = seen.get(id);
        if (earlier) c.backupOf = earlier;
        else if (!mine.has(id)) mine.set(id, c.key);
        channels.push(c);
      }
      for (const [k, v] of mine) seen.set(k, v);
    }
    if (!channels.length) throw new Error("No channels in your playlists");
    return { channels, guideUrl: guideUrls[0] ?? "", guideUrls };
  }
}

const byDir = new WeakMap<DataDir, Playlists>();

export function playlists(data: DataDir): Playlists {
  let p = byDir.get(data);
  if (!p) byDir.set(data, (p = new Playlists(data)));
  return p;
}
