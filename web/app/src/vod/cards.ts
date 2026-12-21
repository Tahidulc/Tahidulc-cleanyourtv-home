/**
 * Movies and TV Shows' cards, as the TV app's 07 rows have them: a poster that lifts with its name and year under it
 * (Card07), a wide picture with how far in for Continue watching, a big number beside the poster for Top 10, and the card
 * at the end of a shelf that opens all of its list (PosterGrid). OK (or a click) on a card opens its title's page.
 */

import type { VodCard } from "../../../shared/vod";
import { h } from "../ui/dom";
import { openTitle } from "./api";
import { cardArt } from "./art";
import { vicon } from "./icons";

/** A poster's width in css px for the picture's size: the rem the page has times the card's width. */
export function cssWidth(rem: number): number {
  return rem * parseFloat(getComputedStyle(document.documentElement).fontSize || "16");
}

function marks(c: VodCard): HTMLElement | null {
  const m: HTMLElement[] = [];
  if (c.torbox) m.push(h("span.vmark.vmark-torbox", { title: "In your TorBox" }, vicon("cloud", 14)));
  if (c.picture === "4K") m.push(h("span.vmark", null, "4K"));
  return m.length ? h("div.vmarks", null, m) : null;
}

export function facts(c: VodCard): string {
  return [c.year, c.rating ? `★ ${c.rating}` : ""].filter(Boolean).join("   ");
}

/** A poster card; onFocus tells the page which title the remote is on (its big card follows). */
export function posterCard(c: VodCard, o: { onFocus?: (c: VodCard) => void; rem?: number } = {}): HTMLElement {
  const el = h(
    "div.vcard",
    { "data-nav": "", "data-key": c.key, title: c.name + (c.year ? ` (${c.year})` : ""), onclick: () => openTitle(c) },
    h("div.vcard-lift", null, cardArt(c, cssWidth(o.rem ?? 10.5)), marks(c)),
    h("div.vcard-words", null, h("div.vcard-name", null, c.name), h("div.vcard-sub", null, facts(c))),
  );
  if (o.onFocus) el.addEventListener("focus", () => o.onFocus!(c));
  return el;
}

/** Continue watching: the wide picture, how far in, and where it carries on ("S2 E3 · Pilot", "45 min left"). */
export function continueCard(c: VodCard, o: { onFocus?: (c: VodCard) => void } = {}): HTMLElement {
  const el = h(
    "div.vcard.vcard-wide",
    { "data-nav": "", "data-key": c.key, title: c.name, onclick: () => openTitle(c, c.episode ?? "") },
    h(
      "div.vcard-lift",
      null,
      cardArt(c, cssWidth(17), { wide: true }),
      h("div.vcard-play", null, vicon("play", 18)),
      c.progress ? h("div.vbar", null, h("div.vbar-fill", { style: { width: `${Math.round(c.progress * 100)}%` } })) : null,
    ),
    h("div.vcard-words", null, h("div.vcard-name", null, c.name), h("div.vcard-sub", null, c.sub || facts(c))),
  );
  if (o.onFocus) el.addEventListener("focus", () => o.onFocus!(c));
  return el;
}

/** Top 10: the number beside the poster. */
export function topCard(c: VodCard, rank: number, o: { onFocus?: (c: VodCard) => void } = {}): HTMLElement {
  const el = h(
    "div.vcard.vcard-top",
    { "data-nav": "", "data-key": c.key, title: `${rank}. ${c.name}`, onclick: () => openTitle(c) },
    h("div.vtop-rank", { "aria-hidden": "true" }, String(rank)),
    h("div.vcard-lift", null, cardArt(c, cssWidth(9)), marks(c)),
  );
  if (o.onFocus) el.addEventListener("focus", () => o.onFocus!(c));
  return el;
}

/** The card at a long shelf's end: all of its list (the grid). */
export function allCard(total: number, href: string): HTMLElement {
  return h(
    "a.vcard.vcard-all",
    { "data-nav": "", href, title: "See all" },
    h("div.vcard-lift", null, h("div.vall", null, h("b", null, total.toLocaleString()), h("span", null, "See all"))),
  );
}

/** A row of cards with its title; the cards scroll sideways. */
export function shelf(title: string, items: HTMLElement[], o: { id?: string; count?: string; cls?: string } = {}): HTMLElement {
  return h(
    "section.vrow" + (o.cls ? "." + o.cls : ""),
    { dataset: o.id ? { row: o.id } : undefined },
    h("h2.vrow-title", null, title, o.count ? h("span.vrow-count", null, o.count) : null),
    h("div.vshelf", { "data-art-row": "" }, items),
  );
}

// ---- words -----------------------------------------------------------------------------------------------------------

/** "2h 8m", "45m". */
export function length(minutes: number): string {
  if (!minutes) return "";
  const hr = Math.floor(minutes / 60);
  const m = Math.round(minutes % 60);
  return hr ? `${hr}h${m ? ` ${m}m` : ""}` : `${m}m`;
}

/** "1:05:55" or "42:07" from seconds. */
export function clock(s: number): string {
  if (!isFinite(s) || s < 0) s = 0;
  const t = Math.floor(s);
  const hr = Math.floor(t / 3600);
  const m = Math.floor((t % 3600) / 60);
  const sec = t % 60;
  const two = (n: number) => String(n).padStart(2, "0");
  return hr ? `${hr}:${two(m)}:${two(sec)}` : `${m}:${two(sec)}`;
}

/** "58.2 GB", "700 MB". */
export function bytes(n: number): string {
  if (!n) return "";
  if (n >= 1e12) return `${(n / 1e12).toFixed(1)} TB`;
  if (n >= 1e9) return `${(n / 1e9).toFixed(1)} GB`;
  return `${Math.round(n / 1e6)} MB`;
}

/** "1h 12m left", "23 min left". */
export function left(ms: number): string {
  const m = Math.max(1, Math.round(ms / 60_000));
  return m >= 60 ? `${length(m)} left` : `${m} min left`;
}
