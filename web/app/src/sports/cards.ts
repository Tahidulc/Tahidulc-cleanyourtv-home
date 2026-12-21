/**
 * The Sports pieces other screens use: a game's card (its competition, crests, score or kick-off, and the family's
 * channels showing it, a 4K one first), Coming up's poster cards, a crest or logo picture, today's games kept for a
 * minute, and Sports' row on Home ("Coming up in sport") and its source in Search.
 */

import type { GameChannel, SportsGame, TodayResponse } from "../../../shared/sports";
import type { HomeRow } from "../screens/home";
import type { SearchSource } from "../screens/search";
import { viaProxy } from "../data/api";
import { h } from "../ui/dom";
import { initials } from "../ui/widgets";
import { sportsApi } from "./api";
import { canvas, ctx2d } from "./board";
import { hex } from "./colours";
import { drawPoster, POSTER_RATIO, type PosterView, whenWords } from "./gfx";
import { loaded, onPicture, picture } from "./images";
import { loadFaces } from "./text";
import "./sports.css";

/** A crest or logo through the proxy, the name's letters when there is none or it doesn't load. */
export function crest(url: string, name: string, cls = "sp-crest"): HTMLElement {
  const box = h("span." + cls);
  const fallback = () => box.replaceChildren(h("span.sp-initials", null, initials(name || "?")));
  if (url) {
    const img = h("img", { src: viaProxy(url), alt: "", loading: "lazy", decoding: "async", draggable: "false" }) as HTMLImageElement;
    img.addEventListener("error", fallback, { once: true });
    box.append(img);
  } else fallback();
  return box;
}

export function watch(c: GameChannel): void {
  location.hash = `#/watch/${encodeURIComponent(c.key)}`;
}

export function matchCentre(g: SportsGame): void {
  location.hash = `#/game/${encodeURIComponent(g.league)}/${encodeURIComponent(g.id)}`;
}

export function hm(t: number): string {
  return new Date(t).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit", hour12: false });
}

/** "67'", "HT", "FT", or the kick-off. */
export function stateWords(g: SportsGame): string {
  if (g.state === "pre") return hm(g.kickoff);
  if (g.state === "post") return g.detail || "FT";
  if (g.halftime) return "HT";
  return g.detail || "Live";
}

export function channelChip(c: GameChannel, onPick?: () => void): HTMLElement {
  return h(
    onPick ? "button.sp-chan" : "span.sp-chan",
    onPick ? { "data-nav": "", onclick: (e: Event) => { e.stopPropagation(); onPick(); }, title: c.why } : { title: c.why },
    c.name,
    c.uhd ? h("b.sp-4k", null, "4K") : null,
  );
}

/** A game's card; OK watches it on the best of the family's channels, or opens its match centre. */
export function gameCard(g: SportsGame): HTMLElement {
  const live = g.state === "in";
  const best = g.channels[0];
  const soccer = g.sport === "soccer";
  const open = () => (best ? watch(best) : soccer ? matchCentre(g) : undefined);
  const team = (t: SportsGame["home"]) =>
    h(
      "div.sp-team",
      null,
      crest(t.logo, t.name),
      h("span.sp-name", null, t.name),
      g.state !== "pre" ? h("span.sp-score", null, t.score || "0") : null,
    );
  return h(
    "div.sp-game" + (live ? ".live" : ""),
    { "data-nav": "", "data-game": g.id, onclick: open, title: best ? `Watch on ${best.name}` : `${g.home.name} v ${g.away.name}` },
    h(
      "div.sp-comp",
      null,
      g.leagueLogo ? crest(g.leagueLogo, g.tag, "sp-league") : null,
      h("span.sp-comp-name", null, g.leagueName),
      h("span.sp-state" + (live ? ".live" : g.state === "post" ? ".done" : ""), null, stateWords(g)),
    ),
    team(g.home),
    team(g.away),
    h(
      "div.sp-chans",
      null,
      g.channels.length ? g.channels.slice(0, 3).map((c) => channelChip(c)) : h("span.sp-none", null, "Not on your channels"),
    ),
    soccer ? h("button.sp-more", { "data-nav": "", onclick: (e: Event) => { e.stopPropagation(); matchCentre(g); } }, "Match centre") : null,
  );
}

// ---- Coming up's posters ------------------------------------------------------------------------------------------------

interface Faces {
  home: { photo: string } | null;
  away: { photo: string } | null;
}
const faces = new Map<string, Promise<Faces | null>>();

function facesOf(g: SportsGame): Promise<Faces | null> {
  const k = `${g.league}|${g.home.id}|${g.away.id}`;
  let p = faces.get(k);
  if (!p) {
    p = fetch(`/api/sports/faces?${new URLSearchParams({ league: g.league, home: g.home.id, away: g.away.id })}`)
      .then((r) => (r.ok ? (r.json() as Promise<Faces>) : null))
      .catch(() => null);
    faces.set(k, p);
  }
  return p;
}

/** A poster's view of a game: both players' faces when ESPN lists them, else the crests. */
export function posterView(g: SportsGame, f: Faces | null): PosterView {
  const side = (t: SportsGame["home"], home: boolean) => ({
    code: t.abbr, name: t.name, full: t.full || t.name, kit: hex(t.color, home ? 0xffc8102e : 0xff1d4fa3), crest: picture(t.logo), score: "",
  });
  return {
    comp: g.leagueName, slug: g.league, compLogo: picture(g.leagueLogo), home: side(g.home, true), away: side(g.away, false),
    homeFace: f?.home?.photo ? picture(f.home.photo) : null, awayFace: f?.away?.photo ? picture(f.away.photo) : null,
    when: whenWords(g.kickoff), where: g.channels[0]?.name ?? "",
  };
}

/** A game's poster on a canvas of w x hgt pixels, drawn again as its pictures (crests, the players) arrive. */
function posterCanvas(g: SportsGame, w: number, hgt: number, cls: string): HTMLCanvasElement {
  const c = canvas(w, hgt);
  c.className = cls;
  let f: Faces | null = null;
  let drawnOnce = false;
  const draw = () => {
    c.width = w;
    c.height = hgt;
    const ctx = ctx2d(c);
    ctx.clearRect(0, 0, w, hgt);
    drawPoster(ctx, posterView(g, f), 0, 0, w, hgt);
    drawnOnce = true;
  };
  void loadFaces().then(draw);
  const off = onPicture(() => {
    if (!c.isConnected && drawnOnce && f !== null) off();
    else draw();
  });
  void facesOf(g).then((x) => {
    f = x;
    if (x?.home?.photo) void loaded(x.home.photo);
    if (x?.away?.photo) void loaded(x.away.photo);
    draw();
  });
  for (const u of [g.home.logo, g.away.logo, g.leagueLogo]) if (u) void loaded(u);
  draw();
  return c;
}

/** Coming up's poster card (a canvas, drawn again as its pictures arrive). */
export function posterCard(g: SportsGame): HTMLElement {
  const w = Math.round(220 * (window.devicePixelRatio || 1));
  const best = g.channels[0];
  return h(
    "div.sp-poster",
    { "data-nav": "", "data-game": g.id, title: `${g.home.name} v ${g.away.name}`, onclick: () => (best && g.kickoff - Date.now() < 10 * 60_000 ? watch(best) : g.sport === "soccer" ? matchCentre(g) : best && watch(best)) },
    posterCanvas(g, w, Math.round(w / POSTER_RATIO), "sp-poster-canvas"),
  );
}

// ---- today, kept a minute, for Home and Search -----------------------------------------------------------------------

let kept: { at: number; p: Promise<TodayResponse> } | null = null;

export function today(maxAgeMs = 60_000): Promise<TodayResponse> {
  if (!kept || Date.now() - kept.at > maxAgeMs) {
    const p = sportsApi.today();
    kept = { at: Date.now(), p };
    p.catch(() => (kept = null));
  }
  return kept.p;
}

// ---- Sports on Home and in Search --------------------------------------------------------------------------------------

/**
 * Home's Coming up poster (the TV's ComingUpArt shape, 380 x 600, as tall as Recommended's posters), drawn at the
 * size Home shows it; one per game and kick-off, kept, so Home's minute-by-minute draws keep the same picture.
 */
const HOME_POSTER_W = 380, HOME_POSTER_H = 600;
const homePosters = new Map<string, HTMLCanvasElement>();

function homePoster(g: SportsGame): HTMLCanvasElement {
  const k = `${g.id}|${g.state}|${g.kickoff}|${g.channels[0]?.name ?? ""}`;
  let c = homePosters.get(k);
  if (!c) {
    // Home's card is 262.2 x 414 of a 1920 x 1080 screen's px (styles.css .lc-coming); drawn at the window's.
    const u = Math.max(0.5, Math.min(window.innerWidth / 1920, window.innerHeight / 1080));
    const k2 = Math.min(2, window.devicePixelRatio || 1) * u * (414 / HOME_POSTER_H);
    c = posterCanvas(g, Math.round(HOME_POSTER_W * k2), Math.round(HOME_POSTER_H * k2), "lc-fill");
    if (homePosters.size > 40) homePosters.clear();
    homePosters.set(k, c);
  }
  return c;
}

/**
 * Home's Coming up on your channels (the TV's LoungePage row, screens/home.ts's "coming" slot): live games on the
 * family's channels, then the next to come, as Coming up's posters. OK watches a game on now (or about to start) on its
 * channel, else opens its match centre.
 */
export const sportsHomeRow: HomeRow = {
  id: "coming",
  title: "Coming up on your channels",
  shape: "coming",
  async cards() {
    const t = await today().catch(() => null);
    if (!t) return [];
    const live = t.games.filter((g) => g.state === "in" && g.channels.length);
    const seen = new Set(live.map((g) => g.id));
    const next = t.comingUp.filter((g) => !seen.has(g.id));
    return [...live, ...next].slice(0, 12).map((g) => ({
      key: g.id,
      title: `${g.home.name} v ${g.away.name}`,
      subtitle: `${g.state === "in" ? stateWords(g) + " · " : whenWords(g.kickoff).toLowerCase().replace(/^\w/, (c) => c.toUpperCase()) + " · "}${g.channels[0]?.name ?? g.leagueName}`,
      art: homePoster(g),
      progress: null,
      open: () => (g.channels[0] && (g.state === "in" || g.kickoff - Date.now() < 10 * 60_000) ? watch(g.channels[0]) : g.sport === "soccer" ? matchCentre(g) : undefined),
    }));
  },
};

const fold = (s: string) => s.normalize("NFKD").replace(/[\u0300-\u036f]/g, "").toLowerCase();

/** Search's Sports: today's games and Coming up by club or competition. */
export const sportsSearch: SearchSource = {
  name: "Sports",
  async search(q) {
    const t = await today().catch(() => null);
    if (!t) return [];
    const f = fold(q.trim());
    if (f.length < 2) return [];
    const all = new Map<string, SportsGame>();
    for (const g of [...t.games, ...t.comingUp]) all.set(g.id, g);
    return [...all.values()]
      .filter((g) => [g.home.name, g.home.full, g.away.name, g.away.full, g.leagueName].some((x) => fold(x || "").includes(f)))
      .slice(0, 12)
      .map((g) => ({
        title: `${g.home.name} v ${g.away.name}`,
        subtitle: `${g.leagueName} · ${g.state === "pre" ? whenWords(g.kickoff).toLowerCase() : `${g.home.score}–${g.away.score} ${stateWords(g)}`}${g.channels[0] ? " · " + g.channels[0].name : ""}`,
        art: crest(g.home.logo, g.home.name, "row-logo"),
        progress: null,
        open: () => (g.state === "in" && g.channels[0] ? watch(g.channels[0]) : g.sport === "soccer" ? matchCentre(g) : g.channels[0] && watch(g.channels[0])),
      }));
  },
};
