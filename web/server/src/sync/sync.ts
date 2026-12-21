/**
 * Sync with the family's TVs and phones, as tvapp sync/TvSync.java and TvLiveSync.java do it and
 * phone/tvhome-phone/SYNC.md describes it: there is no cloud; each device keeps its own copy of the shared items and
 * swaps changes with the TV launcher's link (DeliveryLink, port 47820) on the home network.
 *
 * Homefield TV gets its token from the launcher on its own TV through an Android provider, which a computer can't
 * reach. So this server does what the phone app does instead: it pairs with a TV (POST /pair makes the TV show a
 * four-digit code, POST /pair/confirm with that code gives a token), keeps the token in the data folder (mode 600),
 * and then POSTs /sync with it. A browser page could never do that itself (another origin, plain http, no CORS on the
 * TV): the page only asks this server, and the token, the items and any login never reach the page or a log.
 *
 * What syncs (each a switch, all on to begin with): Playlists (this computer's provider, its login included, and the
 * family's, which Settings › Sync offers to sign in with), Favourites & recents (livefav / liverecent: {pl, ch}),
 * Continue watching (resume items kept as they come, for the films and shows pages) and Settings (SYNCED in
 * shared/settings.ts). The first time a kind syncs, the family's are taken in first and this computer's kept after
 * them (SYNC.md, "A device's first sync"). Merge is last writer wins per type and key.
 */

import dns from "node:dns";
import http from "node:http";
import net from "node:net";
import type { DataDir } from "../config";
import type { Library } from "../library";
import { redact } from "../redact";
import { clean as cleanSettings, SYNCED } from "../../../shared/settings";
import type { SyncKind, SyncPlaylist, SyncStatus } from "../../../shared/types";
import { fingerprint, playlistKey } from "./keys";

export const PORT = 47820;
/** How this computer names itself in the items it changes ("from"): never the computer's own name. */
export const DEVICE = "Homefield web";
export const KINDS: SyncKind[] = ["playlists", "picks", "resume", "settings"];
const TYPES_OF: Record<SyncKind, string[]> = {
  playlists: ["playlist"],
  picks: ["livefav", "liverecent"],
  resume: ["resume"],
  settings: ["setting"],
};
export const FAVS_MAX = 500, RECENT_MAX = 12;
/** The favourites and recents swapped with the TV: the first profile's, whichever profile is in use here (live/state.ts). */
const FAMILY_PREFS = "prefs.json";
const TOMBSTONE_MS = 60 * 86_400_000;
const AFTER_CHANGE_MS = 10_000, EVERY_MS = 10 * 60_000, FIRST_MS = 3_000;

export interface SyncItem {
  type: string;
  key: string;
  data: Record<string, unknown>;
  updated: number;
  deleted: boolean;
  from: string;
}

interface State {
  tv: { host: string; port: number; name: string; token: string } | null;
  pairing: { host: string; port: number; name: string; at: number } | null;
  since: number;
  pushed: number;
  synced: number;
  error: string;
  kinds: Record<SyncKind, boolean>;
  /** Kinds taken in from the family at least once (before that, none of this computer's goes out). */
  taken: Record<SyncKind, boolean>;
  offByRemove: boolean;
}

interface Stored {
  items: SyncItem[];
  /** When each item last changed here (an item made or changed on this computer), by "type|key". */
  changed: Record<string, number>;
}

const id = (type: string, key: string) => type + "|" + key;

function freshState(): State {
  return {
    tv: null,
    pairing: null,
    since: 0,
    pushed: 0,
    synced: 0,
    error: "",
    kinds: { playlists: true, picks: true, resume: true, settings: true },
    taken: { playlists: false, picks: false, resume: false, settings: false },
    offByRemove: false,
  };
}

/** Whether an item from elsewhere wins over the one kept: later, or on a tie the greater "from". */
export function wins(incoming: SyncItem, kept: SyncItem | undefined): boolean {
  if (!kept) return true;
  if (incoming.updated !== kept.updated) return incoming.updated > kept.updated;
  return (incoming.from ?? "") > (kept.from ?? "");
}

/** An item as it came over the wire, checked (null when it isn't one). */
export function cleanItem(x: unknown): SyncItem | null {
  if (!x || typeof x !== "object") return null;
  const o = x as Record<string, unknown>;
  if (typeof o.type !== "string" || typeof o.key !== "string" || !o.type || o.key.length > 400) return null;
  const data = o.data && typeof o.data === "object" && !Array.isArray(o.data) ? (o.data as Record<string, unknown>) : {};
  if (JSON.stringify(data).length > 64_000) return null;
  return {
    type: o.type,
    key: o.key,
    data,
    updated: Number(o.updated) || 0,
    deleted: o.deleted === true,
    from: typeof o.from === "string" ? o.from.slice(0, 200) : "",
  };
}

/**
 * Pure: a device's own channels put into the family's list (SYNC.md, livefav): its channels go into the places its
 * playlist's had, in its own order; the other playlists' channels stay where they are; any more of its own at the end.
 */
export function placeOwn(family: Array<{ pl: string; ch: string }>, pl: string, own: string[], max: number): Array<{ pl: string; ch: string }> {
  const out: Array<{ pl: string; ch: string }> = [];
  let i = 0;
  for (const e of family) {
    if (e.pl !== pl) out.push(e);
    else if (i < own.length) out.push({ pl, ch: own[i++] });
  }
  while (i < own.length) out.push({ pl, ch: own[i++] });
  return out.slice(0, max);
}

/** Pure: the address is on the home network, the tailnet or this computer (where a TV's link answers). */
export function homeAddress(ip: string): boolean {
  if (net.isIPv4(ip)) {
    const [a, b] = ip.split(".").map(Number);
    return a === 10 || a === 127 || (a === 172 && b >= 16 && b < 32) || (a === 192 && b === 168) || (a === 169 && b === 254)
      || (a === 100 && b >= 64 && b < 128);
  }
  if (net.isIPv6(ip)) {
    const s = ip.toLowerCase();
    if (s === "::1") return true;
    if (s.startsWith("::ffff:")) return homeAddress(s.slice(7));
    return /^f[cd]/.test(s) || /^fe[89ab]/.test(s);
  }
  return false;
}

/** "192.168.1.50", "tv.local:47820", "[fd7a::1]" → its address (resolved, checked to be at home) and port. */
export async function resolveTv(input: string): Promise<{ host: string; port: number }> {
  let s = String(input ?? "").trim().replace(/^https?:\/\//i, "").replace(/\/.*$/, "");
  if (!s) throw new Error("Type the TV's address (Settings › Network on the TV shows it)");
  let port = PORT;
  const v6 = /^\[([^\]]+)\](?::(\d+))?$/.exec(s);
  if (v6) {
    s = v6[1];
    if (v6[2]) port = Number(v6[2]);
  } else if (/^[^:]+:\d+$/.test(s)) {
    port = Number(s.slice(s.lastIndexOf(":") + 1));
    s = s.slice(0, s.lastIndexOf(":"));
  }
  if (!(port > 0 && port < 65536)) throw new Error("That port isn't one");
  let ip = s;
  if (!net.isIP(s)) {
    try {
      ip = (await dns.promises.lookup(s)).address;
    } catch {
      throw new Error("No TV by that name on this network");
    }
  }
  if (!homeAddress(ip)) throw new Error("Only a TV on your home network (or your tailnet) can be paired");
  return { host: ip, port };
}

/** One POST to a TV's link: its JSON answer, or an Error with the status. */
export function post(host: string, port: number, path: string, body: unknown, token: string | null, timeoutMs = 8000): Promise<Record<string, unknown>> {
  const out = Buffer.from(JSON.stringify(body ?? {}), "utf8");
  return new Promise((resolve, reject) => {
    const req = http.request(
      {
        host,
        port,
        path,
        method: "POST",
        headers: { "content-type": "application/json; charset=utf-8", "content-length": out.length, ...(token ? { "x-token": token } : {}) },
        timeout: timeoutMs,
      },
      (res) => {
        const chunks: Buffer[] = [];
        let n = 0;
        res.on("data", (c: Buffer) => {
          n += c.length;
          if (n > 8 << 20) req.destroy(new Error("The TV's answer was too long"));
          else chunks.push(c);
        });
        res.on("end", () => {
          if (res.statusCode !== 200) {
            const e = new Error(`HTTP ${res.statusCode}`) as Error & { status?: number };
            e.status = res.statusCode;
            return reject(e);
          }
          try {
            const text = Buffer.concat(chunks).toString("utf8");
            resolve(text ? (JSON.parse(text) as Record<string, unknown>) : {});
          } catch {
            reject(new Error("The TV didn't answer in JSON"));
          }
        });
        res.on("error", reject);
      },
    );
    req.on("timeout", () => req.destroy(new Error("The TV didn't answer")));
    req.on("error", reject);
    req.end(out);
  });
}

export class Sync {
  private state: State;
  private stored: Stored;
  private busy = false;
  private soon: NodeJS.Timeout | null = null;
  private tick: NodeJS.Timeout | null = null;
  /** Tells the UI's store that favourites, recents or settings changed in a sync (bumped each time). */
  rev = 0;

  constructor(private data: DataDir, private lib: Library, private opts: { now?: () => number; timers?: boolean } = {}) {
    const st = data.readJson<Partial<State>>("sync.json");
    this.state = { ...freshState(), ...(st ?? {}) } as State;
    this.state.kinds = { ...freshState().kinds, ...(st?.kinds ?? {}) };
    this.state.taken = { ...freshState().taken, ...(st?.taken ?? {}) };
    const it = data.readJson<Stored>("sync-items.json");
    this.stored = { items: [], changed: {} };
    const cut = this.now() - TOMBSTONE_MS;
    for (const x of it?.items ?? []) {
      const c = cleanItem(x);
      if (c && !(c.deleted && c.updated < cut)) this.stored.items.push(c);
    }
    this.stored.changed = it?.changed ?? {};
  }

  private now(): number {
    return this.opts.now ? this.opts.now() : Date.now();
  }

  /** Started with the server: a sync a moment after (when paired), then every ten minutes. */
  start(): void {
    if (this.opts.timers === false) return;
    this.stop();
    this.tick = setInterval(() => this.run().catch(() => undefined), EVERY_MS);
    this.tick.unref?.();
    if (this.state.tv) this.later(FIRST_MS);
  }

  stop(): void {
    if (this.tick) clearInterval(this.tick);
    if (this.soon) clearTimeout(this.soon);
    this.tick = this.soon = null;
  }

  private later(ms: number): void {
    if (this.opts.timers === false || !this.state.tv) return;
    if (this.soon) clearTimeout(this.soon);
    this.soon = setTimeout(() => this.run().catch(() => undefined), ms);
    this.soon.unref?.();
  }

  /** Something shared changed here (favourites, recents, a setting): a sync ten seconds later. */
  changed(): void {
    this.later(AFTER_CHANGE_MS);
  }

  private save(): void {
    this.data.writeJson("sync.json", this.state);
    this.data.writeJson("sync-items.json", this.stored);
  }

  item(type: string, key: string): SyncItem | undefined {
    return this.stored.items.find((x) => x.type === type && x.key === key);
  }

  items(type: string): SyncItem[] {
    return this.stored.items.filter((x) => x.type === type && !x.deleted);
  }

  status(): SyncStatus {
    const s = this.state;
    return {
      paired: !!s.tv,
      tv: s.tv?.name ?? "",
      pairing: s.pairing ? s.pairing.name || "your TV" : "",
      busy: this.busy,
      synced: s.synced,
      error: s.error,
      kinds: { ...s.kinds },
      offByRemove: s.offByRemove,
      playlists: this.familyPlaylists(),
      rev: this.rev,
    };
  }

  /** The family's playlists as the UI may see them: their names, kinds and hosts, never a login. */
  familyPlaylists(): SyncPlaylist[] {
    const mine = this.myPlaylistKey();
    return this.items("playlist").map((x) => {
      const d = x.data as Record<string, string>;
      const where = d.kind === "xtream" ? d.server : d.m3u;
      let host = "";
      try {
        host = new URL(/^https?:/i.test(where ?? "") ? where : "http://" + (where ?? "")).hostname;
      } catch {
        host = "";
      }
      return { key: x.key, name: String(d.name || host || "Playlist"), kind: d.kind === "xtream" ? "xtream" : "m3u", host, inUse: x.key === mine };
    });
  }

  private myPlaylistKey(): string {
    const s = this.lib.source;
    return s ? playlistKey(s.type, s.m3uUrl, s.server, s.username) : "";
  }

  // ---- pairing -----------------------------------------------------------------------------------------------------

  /** Asks the TV for a code (it shows four digits on screen): the TV's name. */
  async pair(address: string): Promise<SyncStatus> {
    const { host, port } = await resolveTv(address);
    let name = "";
    try {
      name = String((await post(host, port, "/hello", {}, null, 3000)).tv ?? "");
    } catch {
      throw new Error("No TV answered there. Is the TV launcher running on it, and the TV on?");
    }
    try {
      await post(host, port, "/pair", { phone: DEVICE }, null, 6000);
    } catch (e) {
      throw new Error("The TV wouldn't pair: " + redact((e as Error).message));
    }
    this.state.pairing = { host, port, name, at: this.now() };
    this.save();
    return this.status();
  }

  /** The code the TV showed: paired, and a sync straight after. */
  async confirm(code: string): Promise<SyncStatus> {
    const p = this.state.pairing;
    if (!p) throw new Error("Start pairing first");
    const c = String(code ?? "").trim();
    if (!/^\d{4}$/.test(c)) throw new Error("Type the four digits the TV shows");
    let r: Record<string, unknown>;
    try {
      r = await post(p.host, p.port, "/pair/confirm", { code: c }, null, 6000);
    } catch (e) {
      const st = (e as { status?: number }).status;
      throw new Error(st === 403 ? "That isn't the code on the TV (or it ran out: start again)" : "The TV didn't answer");
    }
    const token = typeof r.token === "string" ? r.token : "";
    if (!/^[0-9a-f]{16,128}$/i.test(token)) throw new Error("The TV's answer had no token");
    this.state.tv = { host: p.host, port: p.port, name: String(r.tv ?? p.name ?? ""), token };
    this.state.pairing = null;
    this.state.since = 0;
    this.state.pushed = 0;
    this.state.error = "";
    this.save();
    this.run().catch(() => undefined);
    return this.status();
  }

  /** Forget the TV (its token); the items kept stay, so pairing again carries on. */
  unpair(): SyncStatus {
    this.state.tv = null;
    this.state.pairing = null;
    this.state.error = "";
    this.save();
    return this.status();
  }

  setKind(kind: SyncKind, on: boolean): SyncStatus {
    if (!KINDS.includes(kind)) throw new Error("No such kind");
    this.state.kinds[kind] = on;
    // Switched on again: taken in afresh first, as on a new device.
    if (on) this.state.taken[kind] = false;
    if (kind === "playlists" && on) this.state.offByRemove = false;
    this.save();
    if (on) this.changed();
    return this.status();
  }

  /** Remove everything on this computer: Playlists sync off, so the family's don't flow straight back (SYNC.md). */
  removedEverything(): void {
    this.state.kinds.playlists = false;
    this.state.offByRemove = true;
    // What was sent is forgotten, so nothing this computer had can later go out as a removal.
    this.stored.changed = {};
    this.save();
  }

  /** The login of one of the family's playlists, for signing in with it (never sent to the page). */
  playlistInput(key: string): import("../../../shared/types").SourceInput {
    const x = this.item("playlist", key);
    if (!x || x.deleted) throw new Error("No such playlist");
    const d = x.data as Record<string, string>;
    return d.kind === "xtream"
      ? { type: "xtream", server: d.server ?? "", username: d.user ?? "", password: d.pass ?? "", guideUrl: d.guide ?? "" }
      : { type: "m3u", m3uUrl: d.m3u ?? "", guideUrl: d.guide ?? "" };
  }

  // ---- one sync ----------------------------------------------------------------------------------------------------

  /** One sync with the paired TV (Sync now, or timed); the status after it. */
  async run(): Promise<SyncStatus> {
    if (!this.state.tv) throw new Error("Pair with a TV first");
    if (this.busy) return this.status();
    this.busy = true;
    try {
      this.exportOwn();
      if ((await this.round()) && this.apply()) {
        // A kind taken in for the first time: this computer's own go out straight after (SYNC.md).
        this.exportOwn();
        await this.round();
      }
    } finally {
      this.busy = false;
      this.save();
    }
    return this.status();
  }

  private async round(): Promise<boolean> {
    const tv = this.state.tv!;
    const started = this.now();
    const out = this.stored.items.filter((x) => (this.stored.changed[id(x.type, x.key)] ?? 0) > this.state.pushed && this.sends(x.type));
    try {
      const r = await post(tv.host, tv.port, "/sync", { since: this.state.since, device: DEVICE, items: out }, tv.token, 20_000);
      this.merge(Array.isArray(r.items) ? r.items : []);
      this.state.pushed = started;
      this.state.since = Number(r.now) || this.state.since;
      this.state.synced = this.now();
      this.state.error = "";
      return true;
    } catch (e) {
      const st = (e as { status?: number }).status;
      this.state.error = st === 401 ? "The TV no longer knows this computer: pair again" : st ? `The TV refused (${st})` : "Couldn't reach the TV";
      return false;
    }
  }

  /** A kind's items go out only while it is on and once the family's have been taken in. */
  private sends(type: string): boolean {
    for (const k of KINDS) if (TYPES_OF[k].includes(type)) return this.state.kinds[k] && this.state.taken[k];
    // Kinds this computer doesn't know: kept and passed on as they came, never sent from here.
    return false;
  }

  private takes(type: string): boolean {
    for (const k of KINDS) if (TYPES_OF[k].includes(type)) return this.state.kinds[k];
    return true;
  }

  /** The TV's items merged in, last writer wins (never marked as changed here: they aren't sent back). */
  merge(raw: unknown[]): void {
    for (const r of raw) {
      const x = cleanItem(r);
      if (!x || !this.takes(x.type)) continue;
      const i = this.stored.items.findIndex((y) => y.type === x.type && y.key === x.key);
      const kept = i >= 0 ? this.stored.items[i] : undefined;
      if (!wins(x, kept)) continue;
      if (i >= 0) this.stored.items[i] = x;
      else this.stored.items.push(x);
    }
  }

  /** One of this computer's items set, when its data is new (marked to go out at the next sync). */
  private put(type: string, key: string, data: Record<string, unknown>, deleted = false): void {
    const kept = this.item(type, key);
    if (kept && kept.deleted === deleted && fingerprint(kept.data) === fingerprint(data)) return;
    const x: SyncItem = { type, key, data, updated: Math.max(this.now(), (kept?.updated ?? 0) + 1), deleted, from: DEVICE };
    const i = this.stored.items.findIndex((y) => y.type === type && y.key === key);
    if (i >= 0) this.stored.items[i] = x;
    else this.stored.items.push(x);
    this.stored.changed[id(type, key)] = this.now();
  }

  /** This computer's own into its copy of the items, for the kinds that are on and taken in. */
  exportOwn(): void {
    const s = this.state;
    const pl = this.myPlaylistKey();
    const src = this.lib.source;
    if (s.kinds.playlists && s.taken.playlists && src && pl) {
      const kept = this.item("playlist", pl);
      const name = String((kept?.data as { name?: string })?.name || hostName(src.type === "xtream" ? src.server : src.m3uUrl) || "Playlist");
      this.put("playlist", pl, {
        name,
        kind: src.type,
        m3u: src.m3uUrl,
        guide: src.guideUrl,
        server: src.server,
        user: src.username,
        pass: src.password,
      });
    }
    if (s.kinds.picks && s.taken.picks && pl) {
      const p = this.data.loadPrefsOf(FAMILY_PREFS);
      for (const [type, own, max] of [
        ["livefav", p.favourites, FAVS_MAX],
        ["liverecent", p.recent.slice(0, RECENT_MAX), RECENT_MAX],
      ] as const) {
        const family = channelsOf(this.item(type, "list"));
        const placed = placeOwn(family, pl, [...own], max);
        if (fingerprint(placed) !== fingerprint(family) || !this.item(type, "list")) this.put(type, "list", { channels: placed });
      }
    }
    if (s.kinds.settings && s.taken.settings) {
      const st = this.data.loadSettings();
      for (const m of SYNCED) this.put("setting", m.name, { v: m.to(st[m.key]), t: "b" });
    }
  }

  /**
   * The items written back into this computer's favourites, recents and settings; the first time for a kind, the
   * family's first and this computer's own kept after them. True when a kind was taken in for the first time.
   */
  apply(): boolean {
    const s = this.state;
    let first = false;
    let touched = false;
    const pl = this.myPlaylistKey();
    if (s.kinds.picks && pl) {
      const p = this.data.loadPrefsOf(FAMILY_PREFS);
      const fav = mineOf(this.item("livefav", "list"), pl);
      const rec = mineOf(this.item("liverecent", "list"), pl);
      let favourites = p.favourites;
      let recent = p.recent;
      if (!s.taken.picks) {
        favourites = unique([...(fav ?? []), ...p.favourites]).slice(0, FAVS_MAX);
        recent = unique([...(rec ?? []), ...p.recent]).slice(0, 20);
        s.taken.picks = true;
        first = true;
      } else {
        if (fav) favourites = fav;
        // The family's dozen, then this computer's older ones past them (it keeps 20).
        if (rec) recent = unique([...rec, ...p.recent.slice(RECENT_MAX)]).slice(0, 20);
      }
      if (fingerprint(favourites) !== fingerprint(p.favourites) || fingerprint(recent) !== fingerprint(p.recent)) {
        this.data.savePrefsOf({ ...p, favourites, recent }, FAMILY_PREFS);
        touched = true;
      }
    }
    if (s.kinds.settings) {
      const st = this.data.loadSettings();
      const next = { ...st };
      for (const m of SYNCED) {
        const x = this.item("setting", m.name);
        if (!x || x.deleted || x.from === DEVICE) continue;
        // First time: this computer's own were set before it synced; the family's are taken in (SYNC.md).
        const v = (x.data as { v?: unknown }).v;
        if (typeof v === "boolean") next[m.key] = m.from(v, st[m.key]);
      }
      if (!s.taken.settings) {
        s.taken.settings = true;
        first = true;
      }
      const cleaned = cleanSettings(next);
      if (fingerprint(cleaned) !== fingerprint(st)) {
        this.data.saveSettings(cleaned);
        touched = true;
      }
    }
    if (s.kinds.playlists && !s.taken.playlists) {
      s.taken.playlists = true;
      first = true;
    }
    if (s.kinds.resume && !s.taken.resume) {
      s.taken.resume = true;
      first = true;
    }
    if (touched) this.rev++;
    return first;
  }
}

function channelsOf(x: SyncItem | undefined): Array<{ pl: string; ch: string }> {
  if (!x || x.deleted) return [];
  const list = (x.data as { channels?: unknown }).channels;
  if (!Array.isArray(list)) return [];
  return list
    .filter((e): e is { pl: string; ch: string } => !!e && typeof e === "object" && typeof (e as { pl?: unknown }).pl === "string" && typeof (e as { ch?: unknown }).ch === "string")
    .map((e) => ({ pl: e.pl, ch: e.ch }));
}

/** This computer's channels in a list item (null when there is no item). */
function mineOf(x: SyncItem | undefined, pl: string): string[] | null {
  if (!x || x.deleted) return null;
  return channelsOf(x).filter((e) => e.pl === pl).map((e) => e.ch);
}

function unique(a: string[]): string[] {
  return [...new Set(a)];
}

function hostName(u: string): string {
  try {
    return new URL(/^https?:/i.test(u) ? u : "http://" + u).hostname;
  } catch {
    return "";
  }
}
