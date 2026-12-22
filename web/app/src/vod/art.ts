/**
 * Posters, backdrops, logos and faces for Movies and TV Shows: each loaded through the server's /proxy at the size it is
 * shown (TMDB's own sizes, w185 for a small poster, w780 for a backdrop; two pixels a point at most), and only as it
 * comes into sight (or is about to: a shelf's next few load with the one in sight). A card whose playlist gives no
 * poster asks TMDB for one (/api/vod/art) when it is seen, a few at a time. Until a picture comes, and when there is
 * none, the card shows the title in words on a tint of its own.
 */

import "./vod.css";
import type { VodCard } from "../../../shared/vod";
import { viaProxy } from "../data/api";
import { h } from "../ui/dom";
import { tmdbOn, vodApi } from "./api";

const TMDB = /\/t\/p\/(w\d+|h\d+|original)\//;
const SIZES = {
  poster: [92, 154, 185, 342, 500, 780],
  backdrop: [300, 780, 1280],
  logo: [92, 154, 185, 300, 500],
  face: [45, 185],
} as const;
export type ArtKind = keyof typeof SIZES;

/** The address of a picture at the size it is shown (css px wide): TMDB's nearest size up, others as they are. */
export function sized(url: string, cssWidth: number, kind: ArtKind = "poster"): string {
  if (!url) return "";
  if (!TMDB.test(url)) return viaProxy(url);
  const want = cssWidth * Math.min(2, window.devicePixelRatio || 1);
  const s = SIZES[kind].find((x) => x >= want);
  return viaProxy(url.replace(TMDB, `/t/p/${s ? "w" + s : kind === "face" ? "h632" : "original"}/`));
}

// ---- only what is in sight -------------------------------------------------------------------------------------------

const waiting = new WeakMap<Element, () => void>();
let watcher: IntersectionObserver | null = null;
/** How many of a shelf's next cards load with the one in sight. */
const AHEAD = 6;

function fire(el: Element | null): void {
  if (!el) return;
  const f = waiting.get(el);
  if (!f) return;
  waiting.delete(el);
  watcher?.unobserve(el);
  f();
}

function observer(): IntersectionObserver {
  watcher ??= new IntersectionObserver(
    (seen) => {
      for (const e of seen) {
        if (!e.isIntersecting) continue;
        fire(e.target);
        // The next few along its shelf (scrolling sideways shows them soon).
        let next = e.target.closest("[data-art-row] > *")?.nextElementSibling ?? null;
        for (let i = 0; i < AHEAD && next; i++, next = next.nextElementSibling) fire(next.querySelector("[data-art]"));
      }
    },
    // scrollMargin: a shelf's scroller counts what is just past its edge too (where browsers know it).
    { rootMargin: "300px 400px", scrollMargin: "0px 600px" } as IntersectionObserverInit,
  );
  return watcher;
}

/** Runs load once el is (nearly) in sight. */
export function whenSeen(el: HTMLElement, load: () => void): void {
  el.dataset.art = "";
  waiting.set(el, load);
  observer().observe(el);
}

// ---- TMDB's pictures for cards without, a few at a time --------------------------------------------------------------

const asked = new Map<string, Promise<{ poster: string; backdrop: string } | null>>();
const queue: Array<() => void> = [];
let busy = 0;

function artFor(key: string): Promise<{ poster: string; backdrop: string } | null> {
  let p = asked.get(key);
  if (!p) {
    p = new Promise((done) => {
      const run = () => {
        busy++;
        vodApi
          .art(key)
          .then(done)
          .finally(() => {
            busy--;
            queue.shift()?.();
          });
      };
      if (busy < 4) run();
      else queue.push(run);
    });
    asked.set(key, p);
  }
  return p;
}

// ---- the pieces ------------------------------------------------------------------------------------------------------

/** A tint of the title's own (from its name), behind its words until the picture comes. */
export function tint(name: string): string {
  let n = 0;
  for (const ch of name) n = (n * 31 + ch.charCodeAt(0)) >>> 0;
  return `hsl(${n % 360} 32% 24%)`;
}

function img(src: string, box: HTMLElement, onLoad?: (i: HTMLImageElement) => void): HTMLImageElement {
  const i = new Image();
  i.decoding = "async";
  i.alt = "";
  i.draggable = false;
  i.addEventListener(
    "load",
    () => {
      box.classList.add("loaded");
      onLoad?.(i);
    },
    { once: true },
  );
  i.addEventListener("error", () => i.remove(), { once: true });
  i.src = src;
  box.append(i);
  return i;
}

/**
 * A card's picture: its poster (2:3) or, wide, its backdrop (16:9), at width css px, loaded when seen; its name on its
 * tint meanwhile. eager: load now (a page's own poster).
 */
export function cardArt(c: VodCard, width: number, o: { wide?: boolean; eager?: boolean; cls?: string } = {}): HTMLElement {
  const box = h("div.vart" + (o.wide ? ".vart-wide" : "") + (o.cls ? "." + o.cls : ""), { style: { "--tint": tint(c.name) } as never });
  box.append(h("div.vart-words", null, h("span", null, c.name), c.year ? h("small", null, c.year) : null));
  const load = () => {
    const url = o.wide ? c.backdrop || c.poster : c.poster;
    if (url) {
      img(sized(url, width, o.wide && c.backdrop ? "backdrop" : "poster"), box);
      return;
    }
    if (!tmdbOn) return;
    artFor(c.key).then((a) => {
      if (!a) return;
      c.poster ||= a.poster;
      c.backdrop ||= a.backdrop;
      const u = o.wide ? a.backdrop || a.poster : a.poster;
      if (u && box.isConnected) img(sized(u, width, o.wide && a.backdrop ? "backdrop" : "poster"), box);
    });
  };
  if (o.eager) load();
  else whenSeen(box, load);
  return box;
}

/** A plain picture (a backdrop, a still, a logo, a face) at its size, loaded when seen (or at once). */
export function picture(url: string, width: number, kind: ArtKind, o: { eager?: boolean; cls?: string; onLoad?: (i: HTMLImageElement) => void } = {}): HTMLElement {
  const box = h("div.vpic" + (o.cls ? "." + o.cls : ""));
  if (!url) return box;
  const load = () => img(sized(url, width, kind), box, o.onLoad);
  if (o.eager) load();
  else whenSeen(box, load);
  return box;
}

/**
 * A picture's own colour (its middle, a little darkened) for the glow behind a title's page. The picture comes from
 * this server (/proxy), so a canvas may read it.
 */
export function colourOf(i: HTMLImageElement): string | null {
  try {
    const c = document.createElement("canvas");
    c.width = 6;
    c.height = 9;
    const g = c.getContext("2d", { willReadFrequently: true });
    if (!g) return null;
    g.drawImage(i, 0, 0, 6, 9);
    const d = g.getImageData(0, 0, 6, 9).data;
    let r = 0;
    let gr = 0;
    let b = 0;
    let n = 0;
    for (let k = 0; k < d.length; k += 4) {
      const lum = 0.3 * d[k] + 0.59 * d[k + 1] + 0.11 * d[k + 2];
      if (lum < 18 || lum > 240) continue; // black bars and white words say little of the picture's colour
      r += d[k];
      gr += d[k + 1];
      b += d[k + 2];
      n++;
    }
    if (!n) return null;
    const f = (v: number) => Math.round((v / n) * 0.85);
    return `rgb(${f(r)} ${f(gr)} ${f(b)})`;
  } catch {
    return null;
  }
}
