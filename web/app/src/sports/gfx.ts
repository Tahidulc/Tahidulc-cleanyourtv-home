/**
 * The board's other graphics, drawn on a canvas in its look's colours (StripLook) as the TV's are:
 *
 * - quick pop-outs (PopUps): a goal, a red or yellow card, a substitution, the minutes added, kick-off and the second half;
 * - the half-time and full-time cards and the stats pop-ups (MatchGfx's breaks): the score and the match's numbers;
 * - the strip under the board before kick-off (PreStrip): a match fact turning every eight seconds, its dots, and once the
 *   line-ups are in, the LINE-UPS IN tab with its breathing red dot and OK;
 * - the line-ups bar (LineupsBar): a lower third, a page a line (goalkeeper, defence, midfield, attack, the bench), each
 *   player with ESPN's photo of him, or a silhouette in the kit with his number (never the crest in his place);
 * - Coming up's poster (ComingUpCollage, FixturePoster): two players' cut-outs over their kits' colours, or without
 *   both photos the fixture's crests.
 *
 * Every measure is a share of the height it is drawn at; the words are set to fit and never cut.
 */

import type { LineupPlayer } from "../../../shared/sports";
import { type StripLook, compMark, drawFitted, HOMEFIELD_AMBER, HOMEFIELD_INK, homefieldMark, lin, rrect, rrectPath } from "./board";
import { BLACK, contrast, css, darker, faded, inkOn, lighter, MIN, mix, opaque, WHITE, withAlpha } from "./colours";
import type { Rect } from "./geometry";
import { measure, words } from "./text";

export interface SideView {
  code: string;
  name: string;
  full: string;
  kit: number;
  crest: CanvasImageSource | null;
  score: string;
}

export type QuickKind = "goal" | "red" | "yellow" | "sub" | "added" | "kickoff" | "second";

export interface Quick {
  kind: QuickKind;
  chip: string;
  main: string;
  minute: string;
  sub: string;
  crest: CanvasImageSource | null;
  kit: number;
  /** The score as it now is ("HAR 2–0 MIL"), goals only. */
  score: string;
}

const CARD_RED = 0xffe0242b;
const CARD_YELLOW = 0xfff2c230;
const SUB_GREEN = 0xff19c96a;
export const TAB_RED = 0xffe5484d;

function chipColour(look: StripLook, q: Quick): number {
  if (q.kind === "red") return CARD_RED;
  if (q.kind === "yellow") return CARD_YELLOW;
  if (q.kind === "goal") return look.block;
  if (q.kind === "added") return CARD_RED;
  return look.block;
}

function ground(ctx: CanvasRenderingContext2D, look: StripLook, x: number, y: number, w: number, h: number, rad: number): void {
  const p = rrectPath(x, y, x + w, y + h, rad);
  ctx.save();
  ctx.shadowColor = "rgba(0,0,0,0.45)";
  ctx.shadowBlur = h * 0.18;
  ctx.shadowOffsetY = h * 0.05;
  ctx.fillStyle = css(look.ground);
  ctx.fill(p);
  ctx.restore();
  const light = luminanceOf(look.ground) > 0.5;
  ctx.fillStyle = lin(ctx, 0, y, 0, y + h, [light ? 0x00ffffff : 0x14ffffff, 0x00ffffff]);
  ctx.fill(p);
  ctx.strokeStyle = css(light ? 0x1f000000 : 0x1fffffff);
  ctx.lineWidth = Math.max(1, h * 0.02);
  ctx.stroke(p);
}

function luminanceOf(c: number): number {
  return contrast(c, BLACK) > contrast(c, WHITE) ? 1 : 0;
}

function chip(ctx: CanvasRenderingContext2D, look: StripLook, s: string, x: number, y: number, h: number, colour: number): number {
  const size = h * 0.5;
  const w = measure(ctx, s, size, look.face, 900, 0.08) + h * 0.7;
  ctx.fillStyle = css(colour);
  ctx.fill(rrectPath(x, y, x + w, y + h, h * Math.max(0.12, look.round * 1.4)));
  words(ctx, s, x + w / 2, y + h / 2, size, 0, inkOn(colour, MIN), { face: look.face, align: 0, weight: 900, em: 0.08 });
  return w;
}

/** A quick pop-out's own width at height h. */
export function quickWidth(ctx: CanvasRenderingContext2D, look: StripLook, q: Quick, h: number): number {
  let w = h * 0.2 + measure(ctx, q.chip, h * 0.32, look.face, 900, 0.08) + h * 0.45 + h * 0.3;
  if (q.crest) w += h * 0.62 + h * 0.22;
  if (q.kind === "red" || q.kind === "yellow") w += h * 0.4;
  w += measure(ctx, q.main, h * 0.4, look.face, 800, 0.02);
  if (q.minute) w += h * 0.25 + measure(ctx, q.minute, h * 0.36, look.face, 700);
  if (q.sub) w += h * 0.3 + measure(ctx, q.sub, h * 0.32, look.face, 600, 0.02);
  if (q.score) w += h * 0.45 + measure(ctx, q.score, h * 0.38, look.face, 900, 0.03) + h * 0.3;
  return w + h * 0.35;
}

/** A quick pop-out at x, y, w x h. */
export function drawQuick(ctx: CanvasRenderingContext2D, look: StripLook, q: Quick, x: number, y: number, w: number, h: number): void {
  ground(ctx, look, x, y, w, h, h * look.round * 1.6);
  if (q.kit) {
    ctx.save();
    ctx.clip(rrectPath(x, y, x + w, y + h, h * look.round * 1.6));
    ctx.fillStyle = css(opaque(q.kit));
    ctx.fillRect(x, y, h * 0.07, h);
    ctx.restore();
  }
  let cx = x + h * 0.2;
  const ch = h * 0.64;
  cx += chip(ctx, look, q.chip, cx, y + (h - ch) / 2, ch, chipColour(look, q)) + h * 0.3;
  const cy = y + h / 2;
  if (q.kind === "red" || q.kind === "yellow") {
    const cw = h * 0.28;
    const chh = h * 0.42;
    ctx.save();
    ctx.translate(cx + cw / 2, cy);
    ctx.rotate((8 * Math.PI) / 180);
    ctx.fillStyle = css(q.kind === "red" ? CARD_RED : CARD_YELLOW);
    ctx.fill(rrectPath(-cw / 2, -chh / 2, cw / 2, chh / 2, cw * 0.18));
    ctx.restore();
    cx += h * 0.4;
  }
  if (q.crest) {
    drawFitted(ctx, q.crest, cx + h * 0.31, cy, h * 0.62, h * 0.62);
    cx += h * 0.62 + h * 0.22;
  }
  const right = x + w - h * 0.35;
  let scoreW = 0;
  if (q.score) {
    scoreW = measure(ctx, q.score, h * 0.38, look.face, 900, 0.03) + h * 0.3;
    const sx = right - scoreW;
    ctx.fillStyle = css(withAlpha(look.ink, 0.1));
    ctx.fill(rrectPath(sx, y + h * 0.2, right, y + h * 0.8, h * 0.12));
    words(ctx, q.score, sx + scoreW / 2, cy, h * 0.38, scoreW - h * 0.1, look.ink, { face: look.face, align: 0, weight: 900, em: 0.03 });
    scoreW += h * 0.45;
  }
  const room = right - scoreW - cx;
  const mainW = Math.min(measure(ctx, q.main, h * 0.4, look.face, 800, 0.02), room);
  words(ctx, q.main, cx, cy, h * 0.4, mainW + 0.5, look.ink, { face: look.face, weight: 800, em: 0.02 });
  cx += mainW;
  if (q.minute && cx + h * 0.25 < right - scoreW) {
    cx += h * 0.25;
    cx += words(ctx, q.minute, cx, cy, h * 0.36, right - scoreW - cx, look.dim, { face: look.face, weight: 700 });
  }
  if (q.sub && cx + h * 0.3 < right - scoreW) {
    cx += h * 0.3;
    words(ctx, q.sub, cx, cy, h * 0.32, right - scoreW - cx, look.dim, { face: look.face, weight: 600, em: 0.02 });
  }
}

// ---- the half-time and full-time cards, the stats pop-ups -------------------------------------------------------------

export interface BreakCard {
  title: string;
  comp: string;
  slug: string;
  compLogo: CanvasImageSource | null;
  home: SideView;
  away: SideView;
  stats: Array<[string, string, string]>;
  /** A line under it (the scorers), "" none. */
  foot: string;
}

/** The card's size for a line h high: [w, h]. */
export function breakSize(card: BreakCard, h: number): [number, number] {
  return [h * 11, h * (1.15 + 1.5 + card.stats.length * 0.86 + (card.foot ? 0.7 : 0) + 0.3)];
}

/** The share of a stat for its bar: "58%" 0.58 of "58%" and "42%"; plain counts by their sum. */
function share(a: string, b: string): number {
  const x = parseFloat(a);
  const y = parseFloat(b);
  if (!Number.isFinite(x) || !Number.isFinite(y) || x + y <= 0) return 0.5;
  return x / (x + y);
}

/** A kit's colour made out on a ground (taken toward white or black until it stands apart). */
function onGround(kit: number, g: number): number {
  let c = opaque(kit);
  const toward = luminanceOf(g) ? BLACK : WHITE;
  for (let i = 1; i <= 10 && contrast(c, g) < 1.8; i++) c = mix(opaque(kit), toward, i * 0.08);
  return c;
}

export function drawBreak(ctx: CanvasRenderingContext2D, look: StripLook, card: BreakCard, x: number, y: number, w: number, h: number, line: number): void {
  ground(ctx, look, x, y, w, h, line * look.round * 2);
  const pad = line * 0.4;
  // the header: its chip and the competition
  const hh = line * 0.68;
  let cx = x + pad;
  cx += chip(ctx, look, card.title, cx, y + pad * 0.7, hh, look.block) + line * 0.3;
  compMark(ctx, { compLogo: card.compLogo, slug: card.slug, comp: card.comp }, cx + hh * 0.5, y + pad * 0.7 + hh / 2, hh, hh * 1.4, look.ink);
  cx += hh * 1.2;
  words(ctx, card.comp.toUpperCase(), cx, y + pad * 0.7 + hh / 2, line * 0.3, x + w - pad - cx, look.dim, { face: look.face, weight: 700, em: 0.08 });
  // the score
  const sy = y + line * 1.15;
  const sh = line * 1.5;
  const mid = x + w / 2;
  const cr = sh * 0.62;
  const score = `${card.home.score || "0"}  –  ${card.away.score || "0"}`;
  const scoreW = measure(ctx, score, line * 0.78, look.face, 900, 0.02);
  if (card.home.crest) drawFitted(ctx, card.home.crest, x + pad + cr / 2, sy + sh / 2, cr, cr);
  if (card.away.crest) drawFitted(ctx, card.away.crest, x + w - pad - cr / 2, sy + sh / 2, cr, cr);
  const nameRoom = mid - scoreW / 2 - line * 0.4 - (x + pad + cr + line * 0.3);
  const pickName = (s: SideView) => (measure(ctx, s.full.toUpperCase(), line * 0.42, look.face, 800, 0.02) <= nameRoom ? s.full : s.name).toUpperCase();
  words(ctx, pickName(card.home), x + pad + cr + line * 0.3, sy + sh / 2, line * 0.42, nameRoom, look.ink, { face: look.face, weight: 800, em: 0.02 });
  words(ctx, pickName(card.away), x + w - pad - cr - line * 0.3, sy + sh / 2, line * 0.42, nameRoom, look.ink, { face: look.face, align: 1, weight: 800, em: 0.02 });
  words(ctx, score, mid, sy + sh / 2, line * 0.78, 0, look.ink, { face: look.face, align: 0, weight: 900, em: 0.02 });
  // the numbers
  let ry = sy + sh;
  const hk = onGround(card.home.kit, look.ground);
  const ak = onGround(card.away.kit, look.ground);
  for (const [label, a, b] of card.stats) {
    const rh = line * 0.86;
    words(ctx, label.toUpperCase(), mid, ry + rh * 0.34, line * 0.27, w * 0.5, look.dim, { face: look.face, align: 0, weight: 700, em: 0.08 });
    words(ctx, a, x + pad, ry + rh * 0.34, line * 0.36, 0, look.ink, { face: look.face, weight: 800 });
    words(ctx, b, x + w - pad, ry + rh * 0.34, line * 0.36, 0, look.ink, { face: look.face, align: 1, weight: 800 });
    const by = ry + rh * 0.66;
    const bh = Math.max(2, line * 0.09);
    const bw = w - pad * 2;
    const k = share(a, b);
    ctx.fillStyle = css(withAlpha(look.ink, 0.12));
    ctx.fill(rrectPath(x + pad, by, x + pad + bw, by + bh, bh / 2));
    ctx.fillStyle = css(hk);
    ctx.fill(rrectPath(x + pad, by, x + pad + bw * k - bh * 0.3, by + bh, bh / 2));
    ctx.fillStyle = css(ak);
    ctx.fill(rrectPath(x + pad + bw * k + bh * 0.3, by, x + pad + bw, by + bh, bh / 2));
    ry += rh;
  }
  if (card.foot) words(ctx, card.foot, mid, ry + line * 0.35, line * 0.3, w - pad * 2, look.dim, { face: look.face, align: 0, weight: 600 });
}

// ---- the strip before kick-off (PreStrip) ------------------------------------------------------------------------------

export interface PreStripView {
  facts: string[];
  /** The fact shown, and how far its turn to the next has gone (0: none). */
  index: number;
  turn: number;
  lineupsIn: boolean;
  /** The red dot's breath, 0 to 1. */
  breath: number;
  focused: boolean;
}

const READABLE = 0xff0b1033;

/** The strip's own width for its facts at height h. */
export function preWidth(ctx: CanvasRenderingContext2D, look: StripLook, v: PreStripView, h: number): number {
  let f = 0;
  for (const s of v.facts) f = Math.max(f, measure(ctx, s, h * 0.42, look.face, 700, 0.01));
  return h * 0.4 + h * 0.6 + h * 0.3 + f + h * 0.4 + (v.facts.length > 1 ? v.facts.length * h * 0.2 + h * 0.3 : 0) + (v.lineupsIn ? tabWidth(ctx, look, h) + h * 0.25 : 0);
}

function tabWidth(ctx: CanvasRenderingContext2D, look: StripLook, h: number): number {
  return h * 0.3 + h * 0.26 + h * 0.2 + measure(ctx, "LINE-UPS IN", h * 0.36, look.face, 900, 0.08) + h * 0.25 + h * 0.62 + h * 0.2;
}

/** Draws the strip; the LINE-UPS IN tab's box when shown (to click), else null. */
export function drawPreStrip(ctx: CanvasRenderingContext2D, look0: StripLook, v: PreStripView, x: number, y: number, w: number, h: number): Rect | null {
  // white words on a ground kept dark enough for them (readable)
  const look = { ...look0, ground: contrast(WHITE, look0.ground) < MIN ? READABLE : look0.ground, ink: WHITE, dim: 0xffc9d6f5 };
  ground(ctx, look, x, y, w, h, h * Math.max(0.24, look0.round * 1.6));
  const cy = y + h / 2;
  // its icon: a ball's outline
  const ir = h * 0.24;
  const ix = x + h * 0.4 + ir;
  ctx.strokeStyle = css(look.dim);
  ctx.lineWidth = Math.max(1, h * 0.06);
  ctx.beginPath();
  ctx.arc(ix, cy, ir, 0, Math.PI * 2);
  ctx.stroke();
  ctx.fillStyle = css(look.dim);
  ctx.beginPath();
  for (let i = 0; i < 5; i++) {
    const a = -Math.PI / 2 + (i * 2 * Math.PI) / 5;
    const px = ix + Math.cos(a) * ir * 0.42;
    const py = cy + Math.sin(a) * ir * 0.42;
    if (i === 0) ctx.moveTo(px, py);
    else ctx.lineTo(px, py);
  }
  ctx.closePath();
  ctx.fill();
  let left = x + h * 0.4 + h * 0.6 + h * 0.3;
  let right = x + w - h * 0.25;
  let tab: Rect | null = null;
  if (v.lineupsIn) {
    const tw = tabWidth(ctx, look, h);
    const tx = right - tw;
    const th = h * 0.72;
    const ty = cy - th / 2;
    tab = { x: tx, y: ty, w: tw, h: th };
    const tg = v.focused ? WHITE : mix(look.ground, WHITE, 0.14);
    const tink = v.focused ? READABLE : WHITE;
    ctx.fillStyle = css(tg);
    ctx.fill(rrectPath(tx, ty, tx + tw, ty + th, th * 0.3));
    if (v.focused) {
      ctx.strokeStyle = css(0xffffb547);
      ctx.lineWidth = Math.max(1.5, h * 0.06);
      ctx.stroke(rrectPath(tx - h * 0.04, ty - h * 0.04, tx + tw + h * 0.04, ty + th + h * 0.04, th * 0.34));
    }
    const dr = h * 0.13;
    let dx = tx + h * 0.3 + dr;
    ctx.fillStyle = css(withAlpha(TAB_RED, 0.25 * v.breath));
    ctx.beginPath();
    ctx.arc(dx, cy, dr * (1.5 + 0.5 * v.breath), 0, Math.PI * 2);
    ctx.fill();
    ctx.fillStyle = css(faded(TAB_RED, 0.65 + 0.35 * v.breath));
    ctx.beginPath();
    ctx.arc(dx, cy, dr, 0, Math.PI * 2);
    ctx.fill();
    dx += dr + h * 0.2;
    dx += words(ctx, "LINE-UPS IN", dx, cy, h * 0.36, 0, tink, { face: look.face, weight: 900, em: 0.08 }) + h * 0.25;
    const kw = h * 0.62;
    const kh = h * 0.42;
    ctx.strokeStyle = css(withAlpha(tink, 0.7));
    ctx.lineWidth = Math.max(1, h * 0.04);
    ctx.stroke(rrectPath(dx, cy - kh / 2, dx + kw, cy + kh / 2, kh * 0.25));
    words(ctx, "OK", dx + kw / 2, cy, h * 0.24, kw * 0.8, tink, { face: look.face, align: 0, weight: 900, em: 0.04 });
    right = tx - h * 0.25;
  }
  if (v.facts.length > 1) {
    const dr = h * 0.05;
    const dw = v.facts.length * h * 0.2;
    let dx = right - dw + h * 0.1;
    for (let i = 0; i < v.facts.length; i++) {
      ctx.fillStyle = css(i === v.index ? WHITE : withAlpha(look.dim, 0.5));
      ctx.beginPath();
      ctx.arc(dx, cy, i === v.index ? dr * 1.3 : dr, 0, Math.PI * 2);
      ctx.fill();
      dx += h * 0.2;
    }
    right -= dw + h * 0.3;
  }
  const room = right - left;
  const fact = v.facts[v.index] ?? "";
  ctx.save();
  ctx.beginPath();
  ctx.rect(left, y, room, h);
  ctx.clip();
  if (v.turn > 0 && v.facts.length > 1) {
    const e = 1 - Math.pow(1 - v.turn, 3);
    const next = v.facts[(v.index + 1) % v.facts.length];
    ctx.globalAlpha = 1 - e;
    words(ctx, fact, left, cy - h * 0.5 * e, h * 0.42, room, WHITE, { face: look.face, weight: 700, em: 0.01, shadow: 0x66000000 });
    ctx.globalAlpha = e;
    words(ctx, next, left, cy + h * 0.5 * (1 - e), h * 0.42, room, WHITE, { face: look.face, weight: 700, em: 0.01, shadow: 0x66000000 });
  } else words(ctx, fact, left, cy, h * 0.42, room, WHITE, { face: look.face, weight: 700, em: 0.01, shadow: 0x66000000 });
  ctx.restore();
  left = 0;
  return tab;
}

// ---- the line-ups bar (LineupsBar) -------------------------------------------------------------------------------------

export const LINES = ["GOALKEEPER", "DEFENCE", "MIDFIELD", "ATTACK", "BENCH"];
export const LINE_COLOURS = [0xfff2c230, 0xff4d8dff, 0xff19c96a, 0xffff5468, 0xff9aa3b5];
const GOLD = 0xfff2c230;

/** A player's line from ESPN's position (G, D, M, F and their kinds: CD-L, LB, DM, CM-R, LW, ST…); 4 the bench. */
export function lineOf(p: LineupPlayer): number {
  if (!p.starter) return 4;
  const s = (p.position || "").toUpperCase();
  if (/^G/.test(s)) return 0;
  if (/^(D|CB|CD|LB|RB|WB|LWB|RWB|SW)/.test(s)) return 1;
  if (/^(M|DM|CM|AM|LM|RM)/.test(s)) return 2;
  if (/^(F|ST|CF|LW|RW|W|SS|FW)/.test(s)) return 3;
  return 2;
}

export interface LineupsPage {
  side: SideView;
  formation: string;
  line: number;
  players: LineupPlayer[];
  /** The page's number and how many (dots). */
  page: number;
  pages: number;
}

/** The pages for both sides: each line's starters (at most 5 a page), then the bench (at most 6). */
export function lineupPages(home: SideView, away: SideView, homeP: LineupPlayer[], awayP: LineupPlayer[], homeF: string, awayF: string): LineupsPage[] {
  const out: LineupsPage[] = [];
  const add = (side: SideView, players: LineupPlayer[], formation: string) => {
    for (let line = 0; line < 5; line++) {
      const of = players.filter((p) => lineOf(p) === line).sort((a, b) => (line === 4 ? 0 : a.place - b.place));
      const per = line === 4 ? 6 : 5;
      for (let i = 0; i < of.length; i += per) out.push({ side, formation, line, players: of.slice(i, i + per), page: 0, pages: 0 });
    }
  };
  add(home, homeP, homeF);
  add(away, awayP, awayF);
  out.forEach((p, i) => {
    p.page = i;
    p.pages = out.length;
  });
  return out;
}

/** A silhouette in the kit with his number, where there is no photo of him. */
function silhouette(ctx: CanvasRenderingContext2D, cx: number, cy: number, r: number, kit: number, number: string): void {
  const k = opaque(kit);
  ctx.fillStyle = css(mix(k, WHITE, 0.82));
  ctx.beginPath();
  ctx.arc(cx, cy - r * 0.34, r * 0.34, 0, Math.PI * 2);
  ctx.fill();
  ctx.fillStyle = css(k);
  ctx.beginPath();
  ctx.moveTo(cx - r * 0.78, cy + r);
  ctx.quadraticCurveTo(cx - r * 0.74, cy + r * 0.08, cx, cy + r * 0.06);
  ctx.quadraticCurveTo(cx + r * 0.74, cy + r * 0.08, cx + r * 0.78, cy + r);
  ctx.closePath();
  ctx.fill();
  if (number) words(ctx, number, cx, cy + r * 0.55, r * 0.42, r * 0.9, inkOn(k, 3), { align: 0, weight: 900 });
}

/** A player's face in its round: ESPN's photo of him on his kit's colour, else his silhouette. */
export function face(ctx: CanvasRenderingContext2D, img: CanvasImageSource | null, cx: number, cy: number, r: number, kit: number, number: string, ringInk: number): void {
  ctx.save();
  ctx.beginPath();
  ctx.arc(cx, cy, r, 0, Math.PI * 2);
  ctx.clip();
  ctx.fillStyle = lin(ctx, 0, cy - r, 0, cy + r, [lighter(kit, 0.18), darker(kit, 0.25)]);
  ctx.fillRect(cx - r, cy - r, r * 2, r * 2);
  if (img) {
    const iw = (img as HTMLImageElement).naturalWidth || 350;
    const ih = (img as HTMLImageElement).naturalHeight || 254;
    // a head-and-shoulders cut-out: fill the round's width, its top a little above
    const k = (r * 2.3) / iw;
    ctx.drawImage(img, cx - (iw * k) / 2, cy + r - ih * k, iw * k, ih * k);
  } else silhouette(ctx, cx, cy, r, kit, number);
  ctx.restore();
  ctx.strokeStyle = css(withAlpha(ringInk, 0.35));
  ctx.lineWidth = Math.max(1, r * 0.06);
  ctx.beginPath();
  ctx.arc(cx, cy, r, 0, Math.PI * 2);
  ctx.stroke();
}

/**
 * The line-ups bar at x, y, w x h (the tab above it included in h); turn 0 to 1 the page's change (players fading and
 * sliding in); photo: ESPN's picture of a player when loaded.
 */
export function drawLineups(
  ctx: CanvasRenderingContext2D, look: StripLook, page: LineupsPage, comp: string, kickWords: string, x: number, y: number, w: number, h: number, turn: number,
  photo: (p: LineupPlayer) => CanvasImageSource | null,
): void {
  const tabH = h * 0.2;
  const body = h - tabH;
  const by = y + tabH;
  // the tab above it: LINE-UPS · the kick-off
  const tabWords = `LINE-UPS${kickWords ? " · " + kickWords : ""}${comp ? " · " + comp.toUpperCase() : ""}`;
  const tw = measure(ctx, tabWords, tabH * 0.56, look.face, 900, 0.08) + tabH * 1.2;
  ctx.fillStyle = css(look.block);
  ctx.fill(rrectPath(x, y, x + Math.min(tw, w * 0.7), by + tabH * 0.5, tabH * 0.35));
  words(ctx, tabWords, x + tabH * 0.6, y + tabH / 2, tabH * 0.56, Math.min(tw, w * 0.7) - tabH * 1.2, inkOn(look.block, MIN), { face: look.face, weight: 900, em: 0.08 });
  ground(ctx, look, x, by, w, body, body * look.round);
  // the team's block in its kit
  const kit = opaque(page.side.kit);
  const teamW = body * 2.7;
  ctx.save();
  ctx.clip(rrectPath(x, by, x + w, by + body, body * look.round));
  ctx.fillStyle = lin(ctx, 0, by, 0, by + body, [lighter(kit, 0.08), darker(kit, 0.12)]);
  ctx.fillRect(x, by, teamW, body);
  ctx.restore();
  const tink = inkOn(kit, MIN);
  if (page.side.crest) drawFitted(ctx, page.side.crest, x + body * 0.42, by + body * 0.36, body * 0.46, body * 0.46);
  words(ctx, page.side.name.toUpperCase(), x + body * 0.78, by + body * 0.36, body * 0.2, teamW - body * 0.9, tink, { face: look.face, weight: 900, em: 0.03 });
  words(ctx, page.formation || "", x + body * 0.2, by + body * 0.74, body * 0.18, teamW - body * 0.4, withAlpha(tink, 0.8), { face: look.face, weight: 700, em: 0.06 });
  // the line's name in its colour
  const lx = x + teamW + body * 0.22;
  const lc = LINE_COLOURS[page.line];
  ctx.fillStyle = css(lc);
  ctx.fill(rrectPath(lx, by + body * 0.12, lx + body * 0.05, by + body * 0.32, body * 0.025));
  words(ctx, LINES[page.line], lx + body * 0.12, by + body * 0.22, body * 0.15, 0, look.dim, { face: look.face, weight: 900, em: 0.12 });
  // its dots
  const dr = body * 0.022;
  let dx = x + w - body * 0.2 - page.pages * body * 0.07;
  for (let i = 0; i < page.pages; i++) {
    ctx.fillStyle = css(i === page.page ? look.ink : withAlpha(look.dim, 0.45));
    ctx.beginPath();
    ctx.arc(dx, by + body * 0.22, dr, 0, Math.PI * 2);
    ctx.fill();
    dx += body * 0.07;
  }
  // the players
  const per = page.line === 4 ? 6 : 5;
  const left = lx;
  const room = x + w - body * 0.2 - left;
  const slot = room / per;
  const r = Math.min(body * 0.25, slot * 0.3);
  const e = 1 - Math.pow(1 - Math.min(1, Math.max(0, turn)), 3);
  const n = page.players.length;
  const start = left + (room - slot * n) / 2;
  page.players.forEach((p, i) => {
    const delay = i * 0.08;
    const t = Math.max(0, Math.min(1, (e - delay) / (1 - delay * 0.9)));
    ctx.save();
    ctx.globalAlpha = t;
    const cx = start + slot * i + slot / 2 + (1 - t) * body * 0.25;
    const cy = by + body * 0.52;
    face(ctx, photo(p), cx, cy, r, kit, p.number, look.ink);
    if (p.captain) {
      const gr = r * 0.3;
      ctx.fillStyle = css(GOLD);
      ctx.beginPath();
      ctx.arc(cx + r * 0.78, cy - r * 0.72, gr, 0, Math.PI * 2);
      ctx.fill();
      words(ctx, "C", cx + r * 0.78, cy - r * 0.72, gr * 1.15, 0, 0xff1a1206, { face: look.face, align: 0, weight: 900 });
    }
    const label = `${p.number ? p.number + " " : ""}${(p.short || p.name).toUpperCase()}`;
    words(ctx, label, cx, by + body * 0.88, body * 0.13, slot * 0.94, look.ink, { face: look.face, align: 0, weight: 800, em: 0.02 });
    ctx.restore();
  });
}

// ---- Coming up's poster (ComingUpCollage, FixturePoster) ---------------------------------------------------------------

export interface PosterView {
  comp: string;
  slug: string;
  compLogo: CanvasImageSource | null;
  home: SideView;
  away: SideView;
  /** Each side's player cut-out (ESPN's headshot); without both, the fixture's crests are the poster. */
  homeFace: CanvasImageSource | null;
  awayFace: CanvasImageSource | null;
  /** "TONIGHT · 20:00", and where ("Sky Sports Premier League"). */
  when: string;
  where: string;
}

/** The poster's width for its height (4:5). */
export const POSTER_RATIO = 0.8;

export function drawPoster(ctx: CanvasRenderingContext2D, v: PosterView, x: number, y: number, W: number, H: number): void {
  const hk = opaque(v.home.kit);
  const ak = opaque(v.away.kit);
  const r = Math.min(W, H) * 0.045;
  const outline = rrectPath(x, y, x + W, y + H, r);
  ctx.save();
  ctx.shadowColor = "rgba(0,0,0,0.5)";
  ctx.shadowBlur = H * 0.04;
  ctx.shadowOffsetY = H * 0.012;
  ctx.fillStyle = "#0b0d14";
  ctx.fill(outline);
  ctx.restore();
  ctx.save();
  ctx.clip(outline);
  // the kits' colours split on a slant
  const deep = (c: number) => mix(c, 0xff07090f, 0.42);
  ctx.fillStyle = lin(ctx, x, y, x, y + H, [lighter(deep(hk), 0.06), deep(hk)]);
  ctx.fillRect(x, y, W, H);
  ctx.fillStyle = lin(ctx, x, y, x, y + H, [lighter(deep(ak), 0.06), deep(ak)]);
  ctx.beginPath();
  ctx.moveTo(x + W * 0.6, y);
  ctx.lineTo(x + W, y);
  ctx.lineTo(x + W, y + H);
  ctx.lineTo(x + W * 0.4, y + H);
  ctx.closePath();
  ctx.fill();
  // a light seam along the slant
  ctx.strokeStyle = css(0x33ffffff);
  ctx.lineWidth = Math.max(1, W * 0.006);
  ctx.beginPath();
  ctx.moveTo(x + W * 0.6, y);
  ctx.lineTo(x + W * 0.4, y + H);
  ctx.stroke();
  // light rays from the top
  ctx.fillStyle = lin(ctx, x, y, x, y + H * 0.6, [0x26ffffff, 0x00ffffff]);
  ctx.beginPath();
  ctx.moveTo(x + W * 0.35, y);
  ctx.lineTo(x + W * 0.65, y);
  ctx.lineTo(x + W * 0.9, y + H * 0.6);
  ctx.lineTo(x + W * 0.1, y + H * 0.6);
  ctx.closePath();
  ctx.fill();
  const both = !!(v.homeFace && v.awayFace);
  if (both) {
    // the players, each on his own side, as ESPN's cut-outs are (never turned or altered)
    const fh = H * 0.5;
    const draw = (img: CanvasImageSource, cx: number) => {
      const iw = (img as HTMLImageElement).naturalWidth || 350;
      const ih = (img as HTMLImageElement).naturalHeight || 254;
      const k = fh / ih;
      ctx.drawImage(img, cx - (iw * k) / 2, y + H * 0.7 - fh, iw * k, fh);
    };
    draw(v.homeFace!, x + W * 0.3);
    draw(v.awayFace!, x + W * 0.7);
  } else {
    // the fixture's poster: the crests large
    const cs = W * 0.34;
    if (v.home.crest) drawFitted(ctx, v.home.crest, x + W * 0.27, y + H * 0.45, cs, cs);
    if (v.away.crest) drawFitted(ctx, v.away.crest, x + W * 0.73, y + H * 0.45, cs, cs);
    words(ctx, "V", x + W / 2, y + H * 0.45, W * 0.07, 0, 0xccffffff, { align: 0, weight: 900 });
  }
  // the foot, dark enough for its words
  ctx.fillStyle = lin(ctx, x, y + H * 0.55, x, y + H, [0x000b0d14, 0xe60b0d14, 0xff0b0d14], [0, 0.45, 1]);
  ctx.fillRect(x, y + H * 0.55, W, H * 0.45);
  // the head: Homefield's mark, COMING UP, the competition
  const ms = H * 0.055;
  homefieldMark(ctx, x + W * 0.06, y + H * 0.045, ms);
  const cw = measure(ctx, "COMING UP", H * 0.028, "outfit", 900, 0.12) + H * 0.04;
  const chx = x + W * 0.06 + ms + W * 0.03;
  ctx.fillStyle = css(HOMEFIELD_AMBER);
  ctx.fill(rrectPath(chx, y + H * 0.05, chx + cw, y + H * 0.05 + H * 0.045, H * 0.01));
  words(ctx, "COMING UP", chx + cw / 2, y + H * 0.0725, H * 0.028, 0, HOMEFIELD_INK, { align: 0, weight: 900, em: 0.12 });
  compMark(ctx, { compLogo: v.compLogo, slug: v.slug, comp: v.comp }, x + W * 0.88, y + H * 0.0725, H * 0.06, H * 0.09, WHITE);
  // the crests and the names
  if (both) {
    const cs = W * 0.13;
    if (v.home.crest) drawFitted(ctx, v.home.crest, x + W * 0.14, y + H * 0.7, cs, cs);
    if (v.away.crest) drawFitted(ctx, v.away.crest, x + W * 0.86, y + H * 0.7, cs, cs);
  }
  const name = (s: SideView) => (measure(ctx, s.full.toUpperCase(), H * 0.05, "outfit", 900, 0.01) <= W * 0.88 ? s.full : s.name).toUpperCase();
  words(ctx, name(v.home), x + W / 2, y + H * 0.775, H * 0.05, W * 0.88, WHITE, { align: 0, weight: 900, em: 0.01, shadow: 0x99000000 });
  words(ctx, "V", x + W / 2, y + H * 0.825, H * 0.026, 0, 0xffc9ced6, { align: 0, weight: 800, em: 0.1 });
  words(ctx, name(v.away), x + W / 2, y + H * 0.872, H * 0.05, W * 0.88, WHITE, { align: 0, weight: 900, em: 0.01, shadow: 0x99000000 });
  words(ctx, v.when, x + W / 2, y + H * 0.93, H * 0.028, W * 0.88, HOMEFIELD_AMBER, { align: 0, weight: 800, em: 0.08 });
  if (v.where) words(ctx, v.where.toUpperCase(), x + W / 2, y + H * 0.965, H * 0.02, W * 0.88, 0xffc9ced6, { align: 0, weight: 700, em: 0.08 });
  ctx.restore();
  ctx.strokeStyle = css(0x26ffffff);
  ctx.lineWidth = Math.max(1, W * 0.004);
  ctx.stroke(outline);
}

/** "TONIGHT · 20:00", "TOMORROW · 17:30", "SAT 14 DEC · 15:00" for a kick-off. */
export function whenWords(kickoff: number, now = Date.now()): string {
  const d = new Date(kickoff);
  const hm = d.toLocaleTimeString([], { hour: "2-digit", minute: "2-digit", hour12: false });
  const day = (t: number) => {
    const x = new Date(t);
    return new Date(x.getFullYear(), x.getMonth(), x.getDate()).getTime();
  };
  const diff = Math.round((day(kickoff) - day(now)) / 86_400_000);
  if (diff === 0) return `${d.getHours() >= 17 ? "TONIGHT" : "TODAY"} · ${hm}`;
  if (diff === 1) return `TOMORROW · ${hm}`;
  return `${d.toLocaleDateString([], { weekday: "short", day: "numeric", month: "short" }).toUpperCase()} · ${hm}`;
}

/** Rounds a rect to whole pixels. */
export function snap(r: Rect): Rect {
  return { x: Math.round(r.x), y: Math.round(r.y), w: Math.round(r.w), h: Math.round(r.h) };
}

export { rrect };
