/**
 * Programme pictures for the guide's band, the info banner, the catch-up archive and the recordings, as the TV app's
 * ProgrammePictures finds them, in this order:
 *
 *   1. the picture the family chose by hand (Change picture) for this airing,
 *   2. or for every time a programme of this title is on,
 *   3. the guide's own picture of the programme (XMLTV <icon>),
 *   4. the show's picture found by its title on TVMaze (Settings: Programme pictures online; only the title is sent),
 *
 * else none (the screens then show the channel's logo). What TVMaze answered is kept (picture-cache.json), so a title
 * is asked once; the family's choices are kept in picture-choices.json. Every picture reaches the page through /proxy.
 */

import type { DataDir } from "../config";
import type { Programme } from "../../../shared/types";
import type { PictureAnswer, PictureCandidate } from "../../../shared/live";
import { isHttpUrl } from "../proxy";
import * as up from "../upstream";

interface Choices {
  airing: Record<string, string>;
  show: Record<string, string>;
}

const CACHE_MAX = 4000;
const SPACING_MS = 350;

/** A programme's title made comparable: "New: The Briefing (S2 E4)" and "the briefing" are one show. */
export function titleKey(title: string): string {
  return (title ?? "")
    .normalize("NFKD")
    .replace(/[\u0300-\u036f]/g, "")
    .toLowerCase()
    .replace(/^(new|live|premiere|repeat|re-run)\s*[:\-–]\s*/i, "")
    .replace(/\(?\bs\d+\s*,?\s*e\d+\b\)?/g, "")
    .replace(/\((19|20)\d\d\)/g, "")
    .replace(/[^\p{L}\p{N}]+/gu, " ")
    .trim();
}

export function airingId(key: string, start: number): string {
  return `${key}@${start}`;
}

export class Pictures {
  private choices: Choices;
  private cache: Record<string, string>;
  private inFlight = new Map<string, Promise<string>>();
  private queue: Promise<unknown> = Promise.resolve();
  private unsaved = 0;
  private flushTimer: NodeJS.Timeout | null = null;

  constructor(readonly data: DataDir, readonly tvmaze: string = process.env.HOMEFIELD_TVMAZE || "https://api.tvmaze.com") {
    const c = data.readJson<Partial<Choices>>("picture-choices.json") ?? {};
    this.choices = { airing: c.airing ?? {}, show: c.show ?? {} };
    this.cache = data.readJson<Record<string, string>>("picture-cache.json") ?? {};
  }

  /** A programme's picture now, without asking anyone (null: TVMaze may know it). */
  known(key: string, p: Programme): PictureAnswer | null {
    const a = this.choices.airing[airingId(key, p.start)];
    if (a) return { url: a, source: "chosen" };
    const t = titleKey(p.title);
    const s = t ? this.choices.show[t] : "";
    if (s) return { url: s, source: "show" };
    if (p.icon) return { url: p.icon, source: "guide" };
    if (t && t in this.cache) return { url: this.cache[t], source: this.cache[t] ? "tvmaze" : "" };
    return null;
  }

  /** A programme's picture, TVMaze asked when nothing else has one (and lookups are on). */
  async answer(key: string, p: Programme, lookup: boolean): Promise<PictureAnswer> {
    const k = this.known(key, p);
    if (k) return k;
    if (!lookup) return { url: "", source: "" };
    const url = await this.lookUp(p.title).catch(() => "");
    return { url, source: url ? "tvmaze" : "" };
  }

  /** The show's picture by title from TVMaze, kept ("" when none); one asked at a time, a little apart. */
  lookUp(title: string): Promise<string> {
    const t = titleKey(title);
    if (!t || t.length < 2) return Promise.resolve("");
    if (t in this.cache) return Promise.resolve(this.cache[t]);
    const had = this.inFlight.get(t);
    if (had) return had;
    const p = (this.queue = this.queue
      .catch(() => undefined)
      .then(async () => {
        const r = await up.get(`${this.tvmaze}/singlesearch/shows?q=${encodeURIComponent(t)}`, { timeoutMs: 6000 });
        let url = "";
        if (r.ok) {
          const show = (await r.json().catch(() => null)) as { image?: { original?: string; medium?: string } } | null;
          url = show?.image?.original || show?.image?.medium || "";
        } else if (r.status !== 404) {
          throw new Error(`TVMaze answered ${r.status}`);
        }
        this.keep(t, isHttpUrl(url) ? url : "");
        await new Promise((res) => setTimeout(res, SPACING_MS));
        return this.cache[t];
      })
      .finally(() => this.inFlight.delete(t))) as Promise<string>;
    this.inFlight.set(t, p);
    return p;
  }

  private keep(t: string, url: string): void {
    this.cache[t] = url;
    const keys = Object.keys(this.cache);
    if (keys.length > CACHE_MAX) for (const k of keys.slice(0, keys.length - CACHE_MAX)) delete this.cache[k];
    if (++this.unsaved >= 10) this.flush();
    else if (!this.flushTimer) {
      this.flushTimer = setTimeout(() => this.flush(), 5000);
      this.flushTimer.unref();
    }
  }

  /** What TVMaze answered, written out (when anything new came). */
  flush(): void {
    if (this.flushTimer) clearTimeout(this.flushTimer);
    this.flushTimer = null;
    if (!this.unsaved) return;
    this.unsaved = 0;
    this.data.writeJson("picture-cache.json", this.cache);
  }

  /** What Change picture offers: the guide's, TVMaze's shows for the words (the title by default), the chosen one. */
  async candidates(key: string, p: Programme, words: string, lookup: boolean): Promise<PictureCandidate[]> {
    const out: PictureCandidate[] = [];
    const add = (url: string, source: string) => {
      if (url && isHttpUrl(url) && !out.some((c) => c.url === url)) out.push({ url, source });
    };
    const k = this.known(key, p);
    if (k && (k.source === "chosen" || k.source === "show")) add(k.url, "Chosen");
    add(p.icon, "Guide");
    const q = titleKey(words || p.title);
    if (lookup && q) {
      try {
        const r = await up.get(`${this.tvmaze}/search/shows?q=${encodeURIComponent(q)}`, { timeoutMs: 6000 });
        if (r.ok) {
          const list = (await r.json().catch(() => [])) as Array<{ show?: { name?: string; image?: { original?: string; medium?: string } } }>;
          for (const x of Array.isArray(list) ? list.slice(0, 10) : []) add(x.show?.image?.original || x.show?.image?.medium || "", "TVMaze · " + (x.show?.name ?? ""));
        }
      } catch {
        // TVMaze not reachable: the others still offered
      }
    }
    return out;
  }

  /** A picture chosen for this airing or every time the show is on, or both taken away (back to automatic). */
  choose(key: string, p: Programme, scope: "airing" | "show" | "reset", url?: string): void {
    const a = airingId(key, p.start);
    const t = titleKey(p.title);
    if (scope === "reset") {
      delete this.choices.airing[a];
      if (t) delete this.choices.show[t];
    } else {
      if (!url || !isHttpUrl(url)) throw new Error("Choose a picture (an http:// or https:// address)");
      if (scope === "airing") this.choices.airing[a] = url;
      else if (t) this.choices.show[t] = url;
      else throw new Error("That programme has no title to keep a picture for");
    }
    // Airings long gone are let go (a week after).
    const old = Date.now() - 8 * 86_400_000;
    for (const id of Object.keys(this.choices.airing)) if (Number(id.slice(id.lastIndexOf("@") + 1)) < old) delete this.choices.airing[id];
    this.data.writeJson("picture-choices.json", this.choices);
  }
}
