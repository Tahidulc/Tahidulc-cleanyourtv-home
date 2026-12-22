/**
 * Home's copy kept for a fast start: the rows as last drawn (their words, pictures' addresses, where each card goes,
 * and a card's own picture element as its HTML, or as a small JPEG when it is drawn on a canvas: Coming up's
 * posters), kept in this browser. The next time Home opens it is drawn from this
 * at once, before the server has read the channels and guide again; the live rows replace it as they come.
 * Settings › Data and cache can let it go.
 */

import type { HomeCard } from "../screens/home";
import type { LoungeRow } from "../screens/lounge";

const KEY = "homefield.home";
/** A copy older than this isn't shown (what was on then is long over). */
const KEEP_MS = 12 * 3600_000;
const MAX_BYTES = 1_500_000;

type KeptCard = Omit<HomeCard, "art" | "open" | "held"> & { artHtml?: string };
interface Kept {
  at: number;
  rows: Array<Omit<LoungeRow, "cards"> & { cards: KeptCard[] }>;
}

export function save(rows: LoungeRow[]): void {
  // Nothing to show is never kept over a copy that has something.
  if (!rows.some((r) => r.cards.length)) return;
  try {
    const kept: Kept = {
      at: Date.now(),
      rows: rows
        .filter((r) => r.cards.length)
        .map((r) => ({
          id: r.id,
          title: r.title,
          shape: r.shape,
          cards: r.cards.slice(0, 20).map(({ art, open: _o, held: _h, ...c }) => {
            const shot = art && !c.picture ? snapshot(art) : undefined;
            return shot ? { ...c, picture: shot } : { ...c, artHtml: art?.outerHTML };
          }),
        })),
    };
    const text = JSON.stringify(kept);
    if (text.length < MAX_BYTES) localStorage.setItem(KEY, text);
  } catch {
    // no room, or storage off: Home just starts from the server
  }
}

export function load(now = Date.now()): LoungeRow[] | null {
  try {
    const kept = JSON.parse(localStorage.getItem(KEY) ?? "null") as Kept | null;
    if (!kept || !Array.isArray(kept.rows) || !kept.rows.length || now - kept.at > KEEP_MS || now < kept.at) return null;
    return kept.rows.map((r) => ({
      ...r,
      cards: r.cards.map(({ artHtml, ...c }) => ({
        ...c,
        art: artHtml ? fromHtml(artHtml) : undefined,
        open: () => {
          if (c.href) location.hash = c.href;
        },
      })),
    }));
  } catch {
    return null;
  }
}

/** A canvas's picture as a small JPEG (made again at most every 20 s while it may still be drawing its pictures). */
const shots = new WeakMap<HTMLCanvasElement, { at: number; url: string }>();
const SHOT_W = 240;

function snapshot(art: HTMLElement): string | undefined {
  const c = (art.tagName === "CANVAS" ? art : art.querySelector?.("canvas")) as HTMLCanvasElement | null;
  if (!c || c.width < 20 || c.height < 20) return undefined;
  const had = shots.get(c);
  if (had && Date.now() - had.at < 20_000) return had.url;
  try {
    const k = Math.min(1, SHOT_W / c.width);
    const small = document.createElement("canvas");
    small.width = Math.round(c.width * k);
    small.height = Math.round(c.height * k);
    small.getContext("2d")!.drawImage(c, 0, 0, small.width, small.height);
    const url = small.toDataURL("image/jpeg", 0.8);
    shots.set(c, { at: Date.now(), url });
    return url;
  } catch {
    // a picture from elsewhere on it: not kept
    return undefined;
  }
}

export function forget(): void {
  try {
    localStorage.removeItem(KEY);
  } catch {
    // nothing kept
  }
}

/** The card's picture element again, scripts and handlers never kept (it was made by this page, but read carefully). */
function fromHtml(html: string): HTMLElement | undefined {
  const t = document.createElement("template");
  t.innerHTML = html;
  const el = t.content.firstElementChild as HTMLElement | null;
  if (!el) return undefined;
  for (const x of [el, ...el.querySelectorAll<HTMLElement>("*")]) {
    if (/^(SCRIPT|IFRAME|OBJECT|EMBED)$/.test(x.tagName)) x.remove();
    for (const a of [...x.attributes]) if (/^on/i.test(a.name) || /^\s*javascript:/i.test(a.value)) x.removeAttribute(a.name);
  }
  return el;
}
