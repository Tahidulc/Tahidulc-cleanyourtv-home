/**
 * The family's live TV, held by the server: the source (from config.json), its channels (loaded from the M3U or the
 * Xtream account), and the guide (XMLTV, loaded after the channels, matched to them, cached to disk). The TV app's
 * engine/Library.java and Guide.java do the same with far more (several playlists, versions of a channel, catch-up,
 * films and series); those plug in here as later work (see web/README.md).
 */

import crypto from "node:crypto";
import type { ChannelInfo, Programme, SourceInput, SourceSummary, Status } from "../../shared/types";
import { cleanSource, DataDir, StoredSource } from "./config";
import { hostOf, redact, setSecrets } from "./redact";
import { Channel, parseM3u, streamKind } from "./sources/m3u";
import { nameKey } from "./sources/names";
import { nowNext, parseXmltv } from "./sources/xmltv";
import * as xtream from "./sources/xtream";
import * as up from "./upstream";

/** The guide's window around now, and how often it is read again. */
export const GUIDE_BEHIND_MS = 3 * 3600_000;
export const GUIDE_AHEAD_MS = 36 * 3600_000;
export const GUIDE_REFRESH_MS = 6 * 3600_000;

interface GuideCache {
  fingerprint: string;
  fetchedAt: number;
  byKey: Record<string, Programme[]>;
}

export class Library {
  source: StoredSource | null = null;
  channels: Channel[] = [];
  byKey = new Map<string, Channel>();
  groups: string[] = [];
  guideUrl = "";
  error: string | null = null;
  loading: Promise<void> | null = null;

  guide = new Map<string, Programme[]>();
  guideFetchedAt = 0;
  guideCount = 0;
  guideError: string | null = null;
  guideLoading: Promise<void> | null = null;
  private refreshTimer: NodeJS.Timeout | null = null;

  constructor(readonly data: DataDir, readonly opts: { now?: () => number } = {}) {}

  now(): number {
    return this.opts.now ? this.opts.now() : Date.now();
  }

  /** Reads config.json and, when a source is set up, loads its channels (and then, in the background, its guide). */
  async start(): Promise<void> {
    this.source = this.data.loadSource();
    if (!this.source) return;
    setSecrets([this.source.username, this.source.password]);
    await this.reload().catch(() => undefined);
  }

  stop(): void {
    if (this.refreshTimer) clearInterval(this.refreshTimer);
    this.refreshTimer = null;
  }

  /** Tries the new source; kept (config.json) only once its channels load. */
  async setSource(input: SourceInput): Promise<void> {
    const s = cleanSource(input);
    setSecrets([s.username, s.password]);
    const loaded = await loadChannels(s);
    this.data.saveSource(s);
    this.source = s;
    this.apply(loaded);
    this.guide = new Map();
    this.guideFetchedAt = 0;
    this.guideCount = 0;
    this.data.remove("guide-cache.json");
    this.loadGuide(true);
  }

  signOut(): void {
    this.data.remove("config.json");
    this.data.remove("guide-cache.json");
    this.source = null;
    this.channels = [];
    this.byKey = new Map();
    this.groups = [];
    this.guideUrl = "";
    this.guide = new Map();
    this.guideCount = 0;
    this.guideFetchedAt = 0;
    this.error = null;
    setSecrets([]);
  }

  reload(): Promise<void> {
    if (!this.source) return Promise.resolve();
    if (this.loading) return this.loading;
    const s = this.source;
    this.loading = loadChannels(s)
      .then((l) => {
        this.apply(l);
        this.error = null;
        this.loadGuide(false);
        if (!this.refreshTimer) {
          this.refreshTimer = setInterval(() => this.loadGuide(true), GUIDE_REFRESH_MS);
          this.refreshTimer.unref();
        }
      })
      .catch((e: Error) => {
        this.error = redact(e.message);
        throw e;
      })
      .finally(() => {
        this.loading = null;
      });
    return this.loading;
  }

  private apply(l: Loaded): void {
    this.channels = l.channels;
    this.byKey = new Map(l.channels.map((c) => [c.key, c]));
    const seen = new Set<string>();
    this.groups = [];
    for (const c of l.channels) {
      if (!seen.has(c.group)) {
        seen.add(c.group);
        this.groups.push(c.group);
      }
    }
    this.guideUrl = l.guideUrl;
  }

  summary(): SourceSummary | null {
    const s = this.source;
    if (!s) return null;
    const host = hostOf(s.type === "m3u" ? s.m3uUrl : s.server);
    return {
      type: s.type,
      describe: (s.type === "m3u" ? "M3U playlist" : "Xtream Codes") + (host ? " · " + host : ""),
      hasGuide: !!this.guideUrl,
    };
  }

  status(): Status {
    return {
      configured: !!this.source,
      source: this.summary(),
      channels: this.channels.length,
      error: this.error,
      guide: {
        programmes: this.guideCount,
        fetchedAt: this.guideFetchedAt,
        loading: !!this.guideLoading,
        error: this.guideError,
      },
    };
  }

  channelInfo(c: Channel, index: number): ChannelInfo {
    return {
      key: c.key,
      name: c.name,
      group: c.group,
      logo: c.logo,
      number: c.number > 0 ? c.number : index + 1,
      tvgId: c.tvgId,
      kind: streamKind(c.url),
      hasAlt: !!c.altUrl,
      archiveDays: c.archiveDays,
    };
  }

  fingerprint(): string {
    const s = this.source;
    if (!s) return "";
    return crypto
      .createHash("sha256")
      .update([s.type, s.m3uUrl, s.guideUrl, s.server, s.username, s.password, this.guideUrl].join("\n"))
      .digest("hex")
      .slice(0, 16);
  }

  /** Loads the guide in the background (from the disk cache when it is fresh and force is false). */
  loadGuide(force: boolean): Promise<void> {
    if (this.guideLoading) return this.guideLoading;
    if (!this.guideUrl) return Promise.resolve();
    const fp = this.fingerprint();
    if (!force && this.guideFetchedAt === 0) {
      const cache = this.data.readJson<GuideCache>("guide-cache.json");
      if (cache && cache.fingerprint === fp && this.now() - cache.fetchedAt < GUIDE_REFRESH_MS) {
        this.setGuide(new Map(Object.entries(cache.byKey)), cache.fetchedAt);
        return Promise.resolve();
      }
    }
    if (!force && this.now() - this.guideFetchedAt < GUIDE_REFRESH_MS) return Promise.resolve();
    const url = this.guideUrl;
    this.guideLoading = this.readGuide(url)
      .then((byKey) => {
        const at = this.now();
        this.setGuide(byKey, at);
        this.guideError = null;
        this.data.writeJson("guide-cache.json", { fingerprint: fp, fetchedAt: at, byKey: Object.fromEntries(byKey) } satisfies GuideCache);
      })
      .catch((e: Error) => {
        this.guideError = redact(e.message);
      })
      .finally(() => {
        this.guideLoading = null;
      });
    return this.guideLoading;
  }

  private setGuide(byKey: Map<string, Programme[]>, at: number): void {
    this.guide = byKey;
    this.guideFetchedAt = at;
    let n = 0;
    for (const l of byKey.values()) n += l.length;
    this.guideCount = n;
  }

  /** The guide read and matched to the channels: by tvg-id (any case), else by name. */
  async readGuide(url: string): Promise<Map<string, Programme[]>> {
    const byId = new Map<string, string[]>();
    const byName = new Map<string, string[]>();
    for (const c of this.channels) {
      if (c.tvgId) push(byId, c.tvgId.toLowerCase(), c.key);
      else push(byName, nameKey(c.name), c.key);
    }
    const keysOf = new Map<string, string[]>();
    const now = this.now();
    const r = await up.get(url, { timeoutMs: 120_000 });
    if (!r.ok) throw new Error(redact(`The guide at ${url} answered ${r.status}`));
    const parsed = await parseXmltv(up.bodyStream(r), {
      from: now - GUIDE_BEHIND_MS,
      to: now + GUIDE_AHEAD_MS,
      keep: (lid, names) => {
        const keys = [...(byId.get(lid) ?? [])];
        for (const n of names) for (const k of byName.get(nameKey(n)) ?? []) if (!keys.includes(k)) keys.push(k);
        if (keys.length) keysOf.set(lid, keys);
        return keys.length > 0;
      },
    });
    const out = new Map<string, Programme[]>();
    for (const [lid, list] of parsed.programmes) {
      for (const k of keysOf.get(lid) ?? []) if (!out.has(k)) out.set(k, list);
    }
    return out;
  }

  epg(keys: string[], from: number, to: number): Record<string, Programme[]> {
    const out: Record<string, Programme[]> = {};
    for (const k of keys) {
      const list = this.guide.get(k);
      if (list) out[k] = list.filter((p) => p.stop > from && p.start < to);
    }
    return out;
  }

  nowNext(t: number): Record<string, [Programme | null, Programme | null]> {
    const out: Record<string, [Programme | null, Programme | null]> = {};
    for (const [k, list] of this.guide) {
      const nn = nowNext(list, t);
      if (nn[0] || nn[1]) out[k] = nn;
    }
    return out;
  }
}

function push(m: Map<string, string[]>, k: string, v: string): void {
  const l = m.get(k);
  if (l) l.push(v);
  else m.set(k, [v]);
}

export interface Loaded {
  channels: Channel[];
  guideUrl: string;
}

/** A source's channels and guide address, read from the provider. */
export async function loadChannels(s: StoredSource): Promise<Loaded> {
  if (s.type === "m3u") {
    const body = await up.text(s.m3uUrl, { timeoutMs: 90_000 });
    const r = parseM3u(body);
    if (r.channels.length === 0) {
      throw new Error(r.skipped > 0 ? "That playlist has films and series but no live channels" : "No channels in that playlist");
    }
    let guideUrl = s.guideUrl || r.guideUrl;
    // An Xtream server's get.php: its xmltv.php is the guide when nothing else names one.
    const x = xtream.fromM3uUrl(s.m3uUrl);
    if (!guideUrl && x) guideUrl = xtream.xmltv(x.base, x.user, x.pass);
    return { channels: r.channels, guideUrl };
  }
  const b = xtream.base(s.server);
  if (!b) throw new Error("Add the server's address");
  const login = { base: b, user: s.username, pass: s.password };
  const [acctJson, catsJson, liveJson] = await Promise.all([
    up.json(xtream.api(b, s.username, s.password), { timeoutMs: 30_000 }),
    up.json(xtream.api(b, s.username, s.password, "get_live_categories"), { timeoutMs: 60_000 }).catch(() => []),
    up.json(xtream.api(b, s.username, s.password, "get_live_streams"), { timeoutMs: 120_000 }),
  ]);
  const acct = xtream.account(acctJson);
  const channels = xtream.channels(xtream.liveRows(liveJson), xtream.categories(catsJson), login, xtream.pickFormat(acct.formats));
  if (channels.length === 0) throw new Error("No live channels in that account");
  return { channels, guideUrl: s.guideUrl || xtream.xmltv(b, s.username, s.password) };
}
