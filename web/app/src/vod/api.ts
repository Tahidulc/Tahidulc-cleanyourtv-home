/**
 * Movies and TV Shows' side of the server (/api/vod: server/src/vod/routes.ts lists the routes), with what the pages
 * keep while the app is open so going back and forth is instant: the cards seen (a title's page draws its poster and
 * name at once), titles' pages for a short while (the profile in use's: its own Resume and My List), TMDB's extras and
 * pictures for the session.
 *
 * No key or address ever comes this way: a film plays through /api/vod/stream, and Settings are only told which keys
 * are set.
 */

import type {
  VodBrowse,
  VodCard,
  VodExtras,
  VodKeysInput,
  VodKeysStatus,
  VodList,
  VodPlay,
  VodResumeInput,
  VodRow,
  VodSort,
  VodSourcesChunk,
  VodSubtitle,
  VodTitle,
} from "../../../shared/vod";
import { liveData } from "../live/api";

async function call<T>(method: string, path: string, body?: unknown, signal?: AbortSignal): Promise<T> {
  const r = await fetch(path, {
    method,
    headers: body === undefined ? undefined : { "content-type": "application/json" },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal,
  });
  const data = await r.json().catch(() => ({}));
  if (!r.ok) throw new Error((data as { error?: string }).error || `The server answered ${r.status}`);
  return data as T;
}

const qs = (o: Record<string, string | number | boolean>) =>
  new URLSearchParams(Object.entries(o).map(([k, v]) => [k, typeof v === "boolean" ? (v ? "1" : "0") : String(v)])).toString();

/** Settles with null after ms (a row on Home doesn't wait for a catalogue still being read). */
export function within<T>(p: Promise<T>, ms: number): Promise<T | null> {
  return Promise.race([p, new Promise<null>((r) => window.setTimeout(() => r(null), ms))]);
}

// ---- what the pages keep -----------------------------------------------------------------------------------------

/** Every card seen, by key: a title's page shows its poster and name before its own answer comes. */
const cards = new Map<string, VodCard>();
const pages = new Map<string, { at: number; p: Promise<VodTitle> }>();
const extras = new Map<string, Promise<VodExtras | null>>();
const PAGE_MS = 60_000;
let keysNow: { at: number; p: Promise<VodKeysStatus> } | null = null;
/** Resume points on their way to the server, by title. */
const saving = new Map<string, Promise<void>>();
/** The profile the pages were kept for: another one's Resume, Up next and My List are its own (Live TV's profiles). */
let keptFor = -1;

export function remember(list: VodCard[]): VodCard[] {
  for (const c of list) {
    const had = cards.get(c.key);
    // A card from Continue watching carries progress; the plain one is kept.
    cards.set(c.key, had && !c.poster && had.poster ? { ...c, poster: had.poster } : c);
  }
  if (cards.size > 5000) for (const k of [...cards.keys()].slice(0, 1000)) cards.delete(k);
  return list;
}

export function knownCard(key: string): VodCard | undefined {
  return cards.get(key);
}

/** TMDB's key is set (posters looked up for cards without one, the hero's cast and logo). */
export let tmdbOn = false;

export const vodApi = {
  async browse(series: boolean): Promise<VodBrowse> {
    const b = await call<VodBrowse>("GET", "/api/vod/browse?" + qs({ series }));
    tmdbOn = b.tmdb;
    return b;
  },
  reload: (series: boolean) => call<VodBrowse>("POST", "/api/vod/reload?" + qs({ series })),
  async list(series: boolean, list: string, sort: VodSort, from: number, n: number): Promise<VodList> {
    const l = await call<VodList>("GET", "/api/vod/list?" + qs({ series, list, sort, from, n }));
    remember(l.items);
    return l;
  },
  async rows(series: boolean): Promise<VodRow[]> {
    const r = await call<{ rows: VodRow[] }>("GET", "/api/vod/rows?" + qs({ series }));
    for (const row of r.rows) remember(row.items);
    return r.rows;
  },
  async search(q: string): Promise<VodCard[]> {
    return remember((await call<{ items: VodCard[] }>("GET", "/api/vod/search?" + qs({ q }))).items);
  },
  /** A title's page (kept a minute; forget() after playing). */
  title(key: string): Promise<VodTitle> {
    if (liveData.profiles.active !== keptFor) {
      keptFor = liveData.profiles.active;
      pages.clear();
    }
    const had = pages.get(key);
    if (had && Date.now() - had.at < PAGE_MS) return had.p;
    // Where it was just left goes to the server first, so the page coming back from the player has Resume on it.
    const p = (saving.get(key) ?? Promise.resolve())
      .then(() => call<VodTitle>("GET", "/api/vod/title?" + qs({ key })))
      .then((t) => {
        remember([t.card]);
        return t;
      });
    p.catch(() => pages.delete(key));
    pages.set(key, { at: Date.now(), p });
    return p;
  },
  /** TMDB's extras (null: no key, or TMDB doesn't know it), kept for the session. */
  extras(key: string): Promise<VodExtras | null> {
    let p = extras.get(key);
    if (!p) {
      p = call<VodExtras | null>("GET", "/api/vod/extras?" + qs({ key })).catch(() => null);
      extras.set(key, p);
      if (extras.size > 300) extras.delete(extras.keys().next().value!);
    }
    return p;
  },
  art: (key: string) => call<{ poster: string; backdrop: string } | null>("GET", "/api/vod/art?" + qs({ key })).catch(() => null),
  play: (key: string, ep: string, copy: string) => call<VodPlay>("GET", "/api/vod/play?" + qs({ key, ep, copy })),
  /** Where it was left; keepalive so it is sent even as the page goes. */
  resume(r: VodResumeInput, keepalive = false): Promise<void> {
    pages.delete(r.key);
    const p = fetch("/api/vod/resume", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify(r), keepalive }).then(
      () => undefined,
      () => undefined,
    );
    saving.set(r.key, p);
    p.then(() => saving.get(r.key) === p && saving.delete(r.key));
    return p;
  },
  async forgetResume(key: string): Promise<void> {
    pages.delete(key);
    await call("DELETE", "/api/vod/resume?" + qs({ key }));
  },
  mylist: () =>
    call<{ items: VodCard[]; continue: VodCard[] }>("GET", "/api/vod/mylist").then((m) => {
      remember(m.items);
      return m;
    }),
  async setInList(key: string, on: boolean): Promise<boolean> {
    pages.delete(key);
    return (await call<{ inList: boolean }>("PUT", "/api/vod/mylist", { key, on })).inList;
  },
  /** Which keys are set (kept a minute). */
  keys(fresh = false): Promise<VodKeysStatus> {
    if (!fresh && keysNow && Date.now() - keysNow.at < 60_000) return keysNow.p;
    const p = call<VodKeysStatus>("GET", "/api/vod/keys");
    p.catch(() => (keysNow = null));
    keysNow = { at: Date.now(), p };
    return p;
  },
  async setKeys(k: VodKeysInput): Promise<VodKeysStatus> {
    const s = await call<VodKeysStatus>("PUT", "/api/vod/keys", k);
    keysNow = { at: Date.now(), p: Promise.resolve(s) };
    extras.clear();
    pages.clear();
    return s;
  },
  checkKey: (service: "tmdb" | "torbox" | "opensubtitles") => call<{ ok: boolean; message: string }>("POST", "/api/vod/keys/check", { service }),
  subs: (key: string, ep: string, copy: string) => call<{ items: VodSubtitle[]; error?: string }>("GET", "/api/vod/subs?" + qs({ key, ep, copy })),
  subFile: (id: string) => "/api/vod/subs/file?" + qs({ id }),
  forget(key: string): void {
    pages.delete(key);
  },
};

/**
 * A title's (or an episode's) sources, a chunk as each kind answers (newline-delimited JSON): the playlist's at once,
 * TorBox's when its library has been read. Resolves when the last has come.
 */
export async function streamSources(key: string, ep: string, onChunk: (c: VodSourcesChunk) => void, signal: AbortSignal): Promise<void> {
  const r = await fetch("/api/vod/sources?" + qs({ key, ep }), { signal });
  if (!r.ok || !r.body) {
    const d = (await r.json().catch(() => ({}))) as { error?: string };
    throw new Error(d.error || `The server answered ${r.status}`);
  }
  const reader = r.body.getReader();
  const words = new TextDecoder();
  let held = "";
  const line = (s: string) => {
    if (s.trim()) onChunk(JSON.parse(s) as VodSourcesChunk);
  };
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    held += words.decode(value, { stream: true });
    let i: number;
    while ((i = held.indexOf("\n")) >= 0) {
      line(held.slice(0, i));
      held = held.slice(i + 1);
    }
  }
  line(held);
}

/** A title's page address: #/film/<key> or #/show/<key> (an episode to land on after it). */
export function titleHash(c: { key: string; series: boolean }, episode = ""): string {
  return (c.series ? "#/show/" : "#/film/") + encodeURIComponent(c.key) + (episode ? "/" + encodeURIComponent(episode) : "");
}

/** The player's address: what plays, from which copy ("" the best), from where it was left or the start. */
export function playHash(key: string, ep: string, copy: string, from: "resume" | "start" = "resume"): string {
  return ["#/play", key, ep, copy, from].map((p, i) => (i ? encodeURIComponent(p) : p)).join("/");
}

export function openTitle(c: VodCard, episode = ""): void {
  remember([c]);
  location.hash = titleHash(c, episode);
}
