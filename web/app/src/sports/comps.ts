/**
 * A competition's colours as the TV's boards have them, by ESPN's slug (overlays KitBoards.skyColour, ownColour,
 * capColour, TilesBoard.compColour): the Premier League's header in Sky's blue, the Champions League's midnight navy,
 * the Europa League's orange, and so on; any other a neutral dark. Pure: no logos here, only colours (each
 * competition's logo is ESPN's, loaded at runtime).
 */

import { darker, lighter, mix, WHITE, BLACK, opaque } from "./colours";

/** The Sky blue from top to foot (KitBoards.SKY_TOP, SKY_FOOT), Sky Ribbon's royal and its light palette. */
export const SKY_TOP = 0xff1e4bcc;
export const SKY_FOOT = 0xff0a22a0;
export const SKY_ROYAL = 0xff0033a0;
export const SKY_PANEL = 0xffffffff;
export const OBSIDIAN = 0xff121316;
export const SKY_WELL_TOP = 0xffeaecef;
export const SKY_WELL_FOOT = 0xffe2e4e9;
export const SKY_HAIRLINE = 0xffd9dce2;
/** The colour of a competition with none of its own (TilesBoard.NEUTRAL). */
export const NEUTRAL = 0xff20242f;
const PL_PURPLE = 0xff37003c;

/** Competitions with a colour past the boards' palette (KitBoards.ownColour). */
const OWN: Record<string, number> = {
  "uefa.champions": 0xff0a1a4f,
  "uefa.europa": 0xffe8650f,
  "uefa.europa.conf": 0xff16a34a,
  "eng.fa": 0xff8c1027,
  "eng.league_cup": 0xff0b7a3e,
  "fifa.cwc": 0xff1e44b0,
};

/** The boards' palette (TilesBoard.compColour), by the competition each slug is. */
const COMP: Record<string, number> = {
  "eng.1": 0xff42125f,
  "esp.1": 0xfff0483e,
  "esp.copa_del_rey": 0xfff0483e,
  "ita.1": 0xff17346f,
  "ger.1": 0xffd41d1d,
  "uefa.champions": 0xff132a86,
  "uefa.europa": 0xffe8650f,
  "uefa.europa.conf": 0xff16a34a,
  "eng.fa": 0xffc8102e,
  "eng.2": 0xff1d2a6b,
  "eng.3": 0xff1d2a6b,
  "eng.4": 0xff1d2a6b,
  "sco.1": 0xff0f3552,
  "fra.1": 0xff1f3a8a,
  "ned.1": 0xffd84b1f,
  "por.1": 0xff0f2a6b,
  "usa.1": 0xff1f2a44,
  "mex.1": 0xff1e7e4a,
};

export function ownColour(slug: string): number {
  return OWN[slug] ?? 0;
}

/** The boards' colour for a competition (the Broadcast Bar's endcap). */
export function compColour(slug: string): number {
  return COMP[slug] ?? NEUTRAL;
}

/** Team Capsule's centre colour (KitBoards.capColour): the Premier League's purple, the Europa League's charcoal. */
export function capColour(slug: string): number {
  if (slug === "eng.1") return PL_PURPLE;
  if (slug === "uefa.europa") return 0xff1f2024;
  return ownColour(slug) || compColour(slug);
}

/** A Sky board's competition colour (KitBoards.skyColour): the Premier League's Sky blue, the others their own. */
export function skyColour(slug: string): number {
  const own = ownColour(slug);
  if (own) return own;
  const c = capColour(slug);
  return c === PL_PURPLE || c === 0xff38003c || c === 0xff42125f ? SKY_TOP : c;
}

/** A Sky board's ground from the competition's colour, [top, foot] (KitBoards.skyShades). */
export function skyShades(comp: number): [number, number] {
  if (comp === SKY_TOP) return [SKY_TOP, SKY_FOOT];
  const base = opaque(comp);
  return [mix(base, WHITE, 0.1), mix(base, BLACK, 0.3)];
}

/** Sky Ribbon's endcaps' colour (KitBoards.ribbonColour): the Broadcast Bar's in the Champions League. */
export function ribbonColour(slug: string): number {
  return slug === "uefa.champions" ? compColour(slug) : skyColour(slug);
}

export function ribbonShades(ribbon: number, slug: string): [number, number] {
  return slug === "uefa.champions" ? [lighter(ribbon, 0.07), darker(ribbon, 0.08)] : skyShades(ribbon);
}

/** The competition's name as the boards' headers have it (CompBug.title): in capitals. */
export function title(name: string): string {
  return (name ?? "").trim().toUpperCase();
}

/** The competition in letters while its logo is not there: "PREMIER LEAGUE" "PL", "BUNDESLIGA" "BUN" (BoardClock.tag). */
export function monogram(name: string): string {
  const w = (name ?? "").trim().toUpperCase().split(/\s+/).filter(Boolean);
  if (!w.length) return "";
  if (w.length === 1) return w[0].slice(0, 3);
  return w.map((x) => x[0]).join("").slice(0, 3);
}
