/**
 * The scoreboards, drawn on a canvas as the TV draws them (overlays StackedPainter and its six looks, KitBoards' bar):
 *
 * - The stacked family (StackedBoard's layout): the competition's header (its logo, its name in capitals), a row a
 *   club (a large crest cut to the row, its code with its red cards, a rule, the score in its column), the clock in a
 *   tab under the rows at the bottom left (the minutes added in a red tag; before kick-off Homefield's mark, KICK-OFF IN
 *   and the countdown). Holographic Cyber Glass, Swiss Minimalist, Sky Sports Studio, TNT Sports Primetime, Apple tvOS
 *   Liquid Glass and Official Broadcast Satin each give their colours and grounds.
 * - The bar family: Sky Ribbon (the Sky-style classic: blue endcaps with the sweep, the clubs on white, obsidian figures
 *   in light wells) and Broadcast Bar (the same seven blocks in charcoal and the competition's colour).
 *
 * Kind to playback: a look's grounds (gradients, shadows, gloss, scanlines) are drawn once into canvases for its size
 * and colours and made again only when one of those changes; a frame draws those, the crests, the logo and the words.
 */

import type { BoardStyle } from "../../../shared/sports";
import {
  AMBER, AMBER_INK, BLACK, contrast, css, darker, faded, glassTint, headGround, inkOn, LARGE, legible, lighter, luminance, MIN, mix,
  NEAR_BLACK, opaque, RED, WHITE, withAlpha,
} from "./colours";
import { compColour, monogram, OBSIDIAN, ribbonColour, ribbonShades, SKY_HAIRLINE, SKY_PANEL, SKY_ROYAL, SKY_WELL_FOOT, SKY_WELL_TOP, skyColour, title } from "./comps";
import {
  BAR_TALL, barSegs, cardH, cardStep, cardW, drawnCards, edges, fit, geo, type Geo, groupW, moreCards, natural, placeWithCards, rowFoot, rowTop,
  sample, tabWidth, TALL,
} from "./geometry";
import { capHeight, type Face, longestFitting, measure, words } from "./text";

/** What a board shows this frame. */
export interface BoardData {
  slug: string;
  comp: string;
  compLogo: CanvasImageSource | null;
  /** The clubs' codes, short names and full names. */
  home: string;
  away: string;
  homeName: string;
  awayName: string;
  homeFull: string;
  awayFull: string;
  /** The kits' bodies as worn (0xAARRGGBB). */
  homeKit: number;
  awayKit: number;
  homeCrest: CanvasImageSource | null;
  awayCrest: CanvasImageSource | null;
  /** The figures, null before kick-off. */
  score: [string, string] | null;
  /** "67:23", "HT", "FT", or before kick-off the countdown. */
  clock: string;
  /** "+4" in its tag, "" none; in its half's added time (Sky Ribbon's clock cap goes red). */
  added: string;
  stoppage: boolean;
  homeReds: number;
  awayReds: number;
  /** The newest card's drop-in, 0 to 1 (1: settled), each side. */
  redIn: [number, number];
  /** Before kick-off: dressed for it, the words beside the mark, KICK-OFF's brightness. */
  preOn: boolean;
  pre: string;
  prePulse: number;
  /** A goal's new figure rolling in: the side (0 none), how far (0 to 1), the figures before. */
  move: 0 | 1 | 2;
  moveAt: number;
  before: [string, string] | null;
}

export const HOMEFIELD_AMBER = 0xffffb547;
export const HOMEFIELD_INK = 0xff1e1606;

// ---- canvas helpers ---------------------------------------------------------------------------------------------------

export function canvas(w: number, h: number): HTMLCanvasElement {
  const c = document.createElement("canvas");
  c.width = Math.max(1, Math.ceil(w));
  c.height = Math.max(1, Math.ceil(h));
  return c;
}

export function ctx2d(c: HTMLCanvasElement): CanvasRenderingContext2D {
  return c.getContext("2d")!;
}

/** A linear gradient through colours at even stops (or the stops given). */
export function lin(ctx: CanvasRenderingContext2D, x0: number, y0: number, x1: number, y1: number, colours: number[], stops?: number[]): CanvasGradient {
  const g = ctx.createLinearGradient(x0, y0, x1, y1);
  colours.forEach((c, i) => g.addColorStop(stops ? stops[i] : colours.length === 1 ? 0 : i / (colours.length - 1), css(c)));
  return g;
}

/** A rounded rectangle (its own corners, kept to half its size). */
export function rrect(p: Path2D | CanvasRenderingContext2D, l: number, t: number, r: number, b: number, rad: number): void {
  const k = Math.max(0, Math.min(rad, (r - l) / 2, (b - t) / 2));
  p.moveTo(l + k, t);
  p.lineTo(r - k, t);
  p.arcTo(r, t, r, t + k, k);
  p.lineTo(r, b - k);
  p.arcTo(r, b, r - k, b, k);
  p.lineTo(l + k, b);
  p.arcTo(l, b, l, b - k, k);
  p.lineTo(l, t + k);
  p.arcTo(l, t, l + k, t, k);
  p.closePath();
}

export function rrectPath(l: number, t: number, r: number, b: number, rad: number): Path2D {
  const p = new Path2D();
  rrect(p, l, t, r, b, rad);
  return p;
}

/** A soft shadow under a shape, drawn once (the shadow alone: the shape is drawn far off and its shadow brought back). */
export function dropShadow(ctx: CanvasRenderingContext2D, shape: Path2D, colour: number, blur: number, dy: number): void {
  const far = 10_000;
  ctx.save();
  ctx.translate(0, -far);
  ctx.shadowColor = css(colour);
  ctx.shadowBlur = Math.max(1, blur);
  ctx.shadowOffsetX = 0;
  ctx.shadowOffsetY = far + dy;
  ctx.fillStyle = "#000";
  ctx.fill(shape);
  ctx.restore();
}

/** A picture fitted in a box (cx, cy, at most w x h), its proportions kept. */
export function drawFitted(ctx: CanvasRenderingContext2D, img: CanvasImageSource, cx: number, cy: number, w: number, h: number): void {
  const iw = (img as HTMLImageElement).naturalWidth || (img as HTMLCanvasElement).width || 1;
  const ih = (img as HTMLImageElement).naturalHeight || (img as HTMLCanvasElement).height || 1;
  const k = Math.min(w / iw, h / ih);
  ctx.drawImage(img, cx - (iw * k) / 2, cy - (ih * k) / 2, iw * k, ih * k);
}

/** A picture in one colour (a competition's icon in its words' colour), made once a picture and colour. */
const tints = new WeakMap<object, Map<number, HTMLCanvasElement>>();
export function tinted(img: CanvasImageSource, ink: number): HTMLCanvasElement {
  let m = tints.get(img as object);
  if (!m) tints.set(img as object, (m = new Map()));
  let c = m.get(ink);
  if (!c) {
    const iw = (img as HTMLImageElement).naturalWidth || (img as HTMLCanvasElement).width || 1;
    const ih = (img as HTMLImageElement).naturalHeight || (img as HTMLCanvasElement).height || 1;
    const k = Math.min(1, 256 / Math.max(iw, ih));
    c = canvas(iw * k, ih * k);
    const x = ctx2d(c);
    x.drawImage(img, 0, 0, c.width, c.height);
    x.globalCompositeOperation = "source-in";
    x.fillStyle = css(ink);
    x.fillRect(0, 0, c.width, c.height);
    m.set(ink, c);
  }
  return c;
}

/** The competition's mark: its logo (the Premier League's in the words' colour), else its letters in a ring. */
export function compMark(ctx: CanvasRenderingContext2D, d: Pick<BoardData, "compLogo" | "slug" | "comp">, cx: number, cy: number, hh: number, maxW: number, ink: number): void {
  if (maxW <= 1 || hh <= 1) return;
  const logo = d.compLogo;
  if (!logo) {
    const s = Math.min(hh, maxW) * 0.9;
    ctx.strokeStyle = css(ink);
    ctx.lineWidth = Math.max(1, s * 0.07);
    ctx.beginPath();
    ctx.arc(cx, cy, s / 2 - ctx.lineWidth, 0, Math.PI * 2);
    ctx.stroke();
    words(ctx, monogram(d.comp), cx, cy, s * 0.34, s * 0.7, ink, { align: 0, weight: 800 });
    return;
  }
  drawFitted(ctx, d.slug === "eng.1" ? tinted(logo, ink) : logo, cx, cy, maxW, hh);
}

/** Homefield's mark (PreStrip.mark): an amber tile, the house in its ink, the play arrow in amber. */
export function homefieldMark(ctx: CanvasRenderingContext2D, x: number, y: number, s: number, alpha = 1): void {
  ctx.save();
  ctx.globalAlpha *= alpha;
  ctx.fillStyle = css(HOMEFIELD_AMBER);
  ctx.beginPath();
  rrect(ctx, x, y, x + s, y + s, s * 0.26);
  ctx.fill();
  const cx = x + s / 2;
  ctx.fillStyle = css(HOMEFIELD_INK);
  ctx.beginPath();
  ctx.moveTo(cx, y + s * 0.2);
  ctx.lineTo(x + s * 0.8, y + s * 0.46);
  ctx.lineTo(x + s * 0.8, y + s * 0.8);
  ctx.lineTo(x + s * 0.2, y + s * 0.8);
  ctx.lineTo(x + s * 0.2, y + s * 0.46);
  ctx.closePath();
  ctx.fill();
  ctx.fillStyle = css(HOMEFIELD_AMBER);
  ctx.beginPath();
  ctx.moveTo(cx - s * 0.08, y + s * 0.47);
  ctx.lineTo(cx + s * 0.13, y + s * 0.6);
  ctx.lineTo(cx - s * 0.08, y + s * 0.73);
  ctx.closePath();
  ctx.fill();
  ctx.restore();
}

// ---- red cards (RedCards) ---------------------------------------------------------------------------------------------

const CARD_RED = 0xffe0242b;

/** An ease out with a small overshoot: the card drops a touch past its place and settles. */
function settle(t: number): number {
  const s = 1.4;
  const u = t - 1;
  return 1 + u * u * ((s + 1) * u + s);
}

/** n red cards from left, their middles on cy, for capitals cap high, the newest dropping in as come goes 0 to 1. */
export function redCards(ctx: CanvasRenderingContext2D, left: number, cy: number, cap: number, n: number, come: number, ink: number): void {
  const c = drawnCards(n);
  if (c <= 0 || cap <= 0) return;
  const w = cardW(cap);
  const h = cardH(cap);
  const rad = w * 0.18;
  const x0 = left + (c > 1 ? w * 0.06 : 0);
  for (let i = 0; i < c; i++) {
    const cx = x0 + i * w * cardStep(n) + w / 2;
    const tilt = c > 1 ? ((i - (c - 1) / 2) * 7 * Math.PI) / 180 : 0;
    let dy = 0;
    let k = 1;
    let a = 1;
    if (i === c - 1 && come < 1) {
      const e = settle(Math.max(0, come));
      dy = -(1 - e) * h * 0.9;
      k = 1 + 0.3 * (1 - Math.min(1, e));
      a = Math.min(1, Math.max(0, come) * 2.5);
    }
    ctx.save();
    ctx.globalAlpha *= a;
    ctx.translate(cx, cy + dy);
    ctx.translate(0, h / 2);
    ctx.rotate(tilt);
    ctx.translate(0, -h / 2);
    ctx.scale(k, k);
    ctx.beginPath();
    rrect(ctx, -w / 2, -h / 2, w / 2, h / 2, rad);
    ctx.lineWidth = Math.max(1.2, w * 0.16);
    ctx.strokeStyle = css(0x99000000);
    ctx.stroke();
    ctx.fillStyle = css(CARD_RED);
    ctx.fill();
    ctx.fillStyle = css(0x33ffffff);
    ctx.beginPath();
    rrect(ctx, -w / 2, -h / 2, w / 2, -h / 2 + h * 0.42, rad);
    ctx.fill();
    const e = Math.max(0.8, w * 0.07);
    ctx.lineWidth = e;
    ctx.strokeStyle = css(0xe6ffffff);
    ctx.beginPath();
    rrect(ctx, -w / 2 + e * 0.9, -h / 2 + e * 0.9, w / 2 - e * 0.9, h / 2 - e * 0.9, Math.max(0, rad - e));
    ctx.stroke();
    ctx.restore();
  }
  const m = moreCards(n);
  if (m) {
    const end = left + w + (c - 1) * w * cardStep(n) + (c > 1 ? w * 0.12 : 0);
    words(ctx, m, end + w * 0.2, cy, cap * 0.85 * 1.4, 0, ink, { weight: 800 });
  }
}

/** A club's name with its red cards beside it on the toward side (1 right, -1 left), as RedCards.place lays them. */
export function nameWithCards(
  ctx: CanvasRenderingContext2D, name: string, reds: number, come: number, x: number, cy: number, size: number, maxW: number, ink: number,
  face: Face, align: -1 | 0 | 1, toward: 1 | -1, weight: number, em: number, shadow = 0,
): void {
  if (reds <= 0) {
    words(ctx, name, x, cy, size, maxW, ink, { face, align, weight, em, shadow });
    return;
  }
  const cap = capHeight(ctx, size, face, weight);
  const more = moreCards(reds) ? measure(ctx, moreCards(reds), cap * 0.85 * 1.4, face, 800) : 0;
  const textW = measure(ctx, name, size, face, weight, em);
  const [nl, tw, cl, scale] = placeWithCards(textW, x, maxW, align, toward, cardW(cap) * 0.5, groupW(reds, cap, more));
  words(ctx, name, nl, cy, size, tw + 0.5, ink, { face, align: -1, weight, em, shadow });
  redCards(ctx, cl, cy, cap * scale, reds, come, ink);
}

// ---- a goal's figure rolling in ---------------------------------------------------------------------------------------

/** One side's figure, the new one rolling up into place over the old as a goal comes (d.move, d.moveAt 0 to 1). */
function figure(ctx: CanvasRenderingContext2D, d: BoardData, side: 1 | 2, s: string, cx: number, cy: number, size: number, ink: number, face: Face, weight: number, shadow: number, clipTop: number, clipFoot: number): void {
  const was = d.move === side && d.moveAt < 1 && d.before ? d.before[side - 1] : null;
  if (!was || was === s) {
    words(ctx, s, cx, cy, size, 0, ink, { face, align: 0, weight, shadow });
    return;
  }
  const t = Math.max(0, Math.min(1, d.moveAt));
  const e = 1 - Math.pow(1 - t, 3);
  const travel = (clipFoot - clipTop) * 0.9;
  ctx.save();
  ctx.beginPath();
  ctx.rect(cx - size * 2, clipTop, size * 4, clipFoot - clipTop);
  ctx.clip();
  ctx.globalAlpha = 1 - e;
  words(ctx, was, cx, cy - travel * e, size, 0, ink, { face, align: 0, weight, shadow });
  ctx.globalAlpha = Math.min(1, e * 1.4);
  words(ctx, s, cx, cy + travel * (1 - e), size, 0, ink, { face, align: 0, weight, shadow });
  ctx.restore();
}

// ---- the stacked boards (StackedPainter) --------------------------------------------------------------------------------

abstract class Stacked {
  protected outline = new Path2D();
  protected rows: [Path2D, Path2D] = [new Path2D(), new Path2D()];
  private under: HTMLCanvasElement | null = null;
  private over: HTMLCanvasElement | null = null;
  private key = "";
  /** Times its layers were drawn (a clock's tick draws none). */
  builds = 0;
  protected head = 0;
  protected homeTint = 0;
  protected awayTint = 0;
  protected homeKit = 0;
  protected awayKit = 0;

  constructor(readonly edge: number, readonly round: number) {}

  face(): Face {
    return "outfit";
  }
  weight(): number {
    return 900;
  }
  codeEm(): number {
    return 0.04;
  }
  headEm(): number {
    return 0.06;
  }
  abstract tint(kit: number): number;
  headInk(head: number): number {
    return inkOn(head, MIN);
  }
  codeInk(tint: number, _kit: number): number {
    return inkOn(tint, LARGE);
  }
  scoreInk(tint: number, kit: number): number {
    return this.codeInk(tint, kit);
  }
  tabInk(): number {
    return WHITE;
  }
  shadow(): number {
    return 0x99000000;
  }
  crest(): number {
    return 1.22;
  }
  tagRound(): number {
    return 0.22;
  }
  abstract under_(ctx: CanvasRenderingContext2D, w: number, h: number, g: Geo, tabW: number): void;
  finish(): boolean {
    return false;
  }
  over_(_ctx: CanvasRenderingContext2D, _w: number, _h: number, _g: Geo, _tabW: number): void {}
  panel(g: Geo, side: 1 | 2): [number, number, number, number] {
    return [g.l, rowTop(g, side), g.r, rowFoot(g, side)];
  }
  panelRadius(_g: Geo): number {
    return 0;
  }

  /** Its own width for a board h high. */
  natural(ctx: CanvasRenderingContext2D, d: BoardData, h: number): number {
    const f = this.face();
    const wt = this.weight();
    const code = Math.max(measure(ctx, "WWW", 100, f, wt, this.codeEm()), measure(ctx, d.home, 100, f, wt, this.codeEm()), measure(ctx, d.away, 100, f, wt, this.codeEm()));
    const name = measure(ctx, title(d.comp), 100, f, wt, this.headEm());
    return natural(h, this.edge, code / 100, name / 100);
  }

  draw(ctx: CanvasRenderingContext2D, d: BoardData, w: number, h: number): void {
    const g = geo(w, h, this.edge, this.round);
    this.head = headGround(skyColour(d.slug));
    this.homeKit = opaque(d.homeKit);
    this.awayKit = opaque(d.awayKit);
    this.homeTint = this.tint(this.homeKit);
    this.awayTint = this.tint(this.awayKit);
    const clk = d.clock;
    let cs = g.clockSize;
    let content = this.tabContent(ctx, d, clk, cs);
    const most = g.tabMost - g.tabH * 0.7;
    if (content > most && content > 0) {
      cs = fit(cs, content, most);
      content = this.tabContent(ctx, d, clk, cs);
    }
    const tabW = tabWidth(g, content);
    this.layers(w, h, g, tabW);
    ctx.drawImage(this.under!, 0, 0);
    this.crestIn(ctx, g, d.homeCrest, 1);
    this.crestIn(ctx, g, d.awayCrest, 2);
    if (this.over) ctx.drawImage(this.over, 0, 0);
    const hi = this.headInk(this.head);
    this.header(ctx, d, g, hi, this.shade(hi));
    for (const side of [1, 2] as const) {
      const tint = side === 1 ? this.homeTint : this.awayTint;
      const kit = side === 1 ? this.homeKit : this.awayKit;
      this.row(ctx, d, g, side, this.codeInk(tint, kit), this.scoreInk(tint, kit));
    }
    this.tab(ctx, d, g, clk, cs, tabW);
  }

  /** The look's shadow under light words only. */
  private shade(ink: number): number {
    return this.shadow() !== 0 && luminance(ink) > 0.5 ? this.shadow() : 0;
  }

  private header(ctx: CanvasRenderingContext2D, d: BoardData, g: Geo, ink: number, shadow: number): void {
    const cy = (g.t + g.headB) / 2;
    const lx = g.l + g.headH * 0.3 + g.logoH * 0.6;
    compMark(ctx, d, lx, cy, g.logoH, g.logoH * 1.6, ink);
    const x = lx + g.logoH * 0.7 + g.headH * 0.2;
    words(ctx, title(d.comp), x, cy, g.headSize, g.r - g.headH * 0.4 - x, ink, { face: this.face(), weight: this.weight(), em: this.headEm(), shadow, blur: g.headH * 0.06 });
  }

  private row(ctx: CanvasRenderingContext2D, d: BoardData, g: Geo, side: 1 | 2, codeInk: number, scoreInk: number): void {
    const cy = (rowTop(g, side) + rowFoot(g, side)) / 2;
    const code = side === 1 ? d.home : d.away;
    nameWithCards(ctx, code, side === 1 ? d.homeReds : d.awayReds, d.redIn[side - 1], g.codeL, cy, g.codeSize, g.codeR - g.codeL, codeInk, this.face(), -1, 1, this.weight(), this.codeEm(), this.shade(codeInk));
    if (!d.score) return;
    let wide = measure(ctx, "0", g.scoreSize, this.face(), this.weight());
    for (const s of d.score) wide = Math.max(wide, measure(ctx, s, g.scoreSize, this.face(), this.weight()));
    const size = fit(g.scoreSize, wide, (g.r - g.ruleX) * 0.8);
    figure(ctx, d, side, d.score[side - 1], g.scoreCx, cy, size, scoreInk, this.face(), this.weight(), this.shade(scoreInk), rowTop(g, side), rowFoot(g, side));
  }

  private crestIn(ctx: CanvasRenderingContext2D, g: Geo, img: CanvasImageSource | null, side: 1 | 2): void {
    const [l, top, , foot] = this.panel(g, side);
    const cx = (l + g.crestR) / 2;
    const cy = (top + foot) / 2;
    if (!img) {
      ctx.strokeStyle = css(0x40ffffff);
      ctx.lineWidth = g.hair;
      ctx.beginPath();
      ctx.arc(cx, cy, g.rowH * 0.3, 0, Math.PI * 2);
      ctx.stroke();
      return;
    }
    const s = g.rowH * this.crest();
    ctx.save();
    if (this.panelRadius(g) > 0) ctx.clip(this.rows[side - 1]);
    ctx.beginPath();
    ctx.rect(l, top, g.crestR - l, foot - top);
    ctx.clip();
    drawFitted(ctx, img, cx, cy, s, s);
    ctx.restore();
  }

  private wm(ctx: CanvasRenderingContext2D, s: string, size: number, em: number): number {
    return measure(ctx, s, size, this.face(), 800, em);
  }

  private tabContent(ctx: CanvasRenderingContext2D, d: BoardData, clk: string, size: number): number {
    if (d.preOn) {
      const pre = d.pre ? this.wm(ctx, d.pre, size * 0.6, 0.08) + size * 0.35 : 0;
      return size * 1.05 + size * 0.35 + pre + this.wm(ctx, "0:00:00", size, 0.02);
    }
    let w = this.wm(ctx, sample(clk), size, 0.02);
    if (d.added) w += size * 0.35 + this.tagW(ctx, d.added, size);
    return w;
  }

  private tagW(ctx: CanvasRenderingContext2D, added: string, size: number): number {
    return this.wm(ctx, added, size * 0.78, 0.02) + size * 0.5;
  }

  private tab(ctx: CanvasRenderingContext2D, d: BoardData, g: Geo, clk: string, size: number, tabW: number): void {
    const cy = (g.row2B + g.b) / 2;
    let x = g.l + g.tabH * 0.35;
    const right = g.l + tabW - g.tabH * 0.35;
    const ink = this.tabInk();
    const f = this.face();
    const sh = this.shade(ink);
    if (d.preOn) {
      const ms = size * 1.05;
      homefieldMark(ctx, x, cy - ms / 2, ms);
      x += ms + size * 0.35;
      if (d.pre) {
        const pw = this.wm(ctx, d.pre, size * 0.6, 0.08);
        words(ctx, d.pre, x, cy, size * 0.6, pw + 1, mix(ink, 0xff8a9bb5, 0.35), { face: f, weight: 800, em: 0.08 });
        x += pw + size * 0.35;
      }
      words(ctx, clk, x, cy, size, Math.max(1, right - x), faded(ink, d.prePulse), { face: f, weight: 800, em: 0.02, shadow: sh });
      return;
    }
    if (!clk) return;
    const added = !!d.added;
    const tw = added ? this.tagW(ctx, d.added, size) : 0;
    const cw = Math.min(this.wm(ctx, clk, size, 0.02), Math.max(1, right - x - (added ? tw + size * 0.35 : 0)));
    words(ctx, clk, x, cy, size, cw + 1, ink, { face: f, weight: 800, em: 0.02, shadow: sh });
    if (!added) return;
    const tl = x + cw + size * 0.35;
    const th = size * 1.1;
    ctx.fillStyle = css(RED);
    ctx.beginPath();
    rrect(ctx, tl, cy - th / 2, tl + tw, cy + th / 2, th * this.tagRound());
    ctx.fill();
    words(ctx, d.added, tl + tw / 2, cy, size * 0.78, tw - size * 0.2, WHITE, { face: f, align: 0, weight: 900, em: 0.02 });
  }

  private layers(w: number, h: number, g: Geo, tabW: number): void {
    const iw = Math.max(1, Math.ceil(w));
    const ih = Math.max(1, Math.ceil(h));
    const key = [iw, ih, this.head, this.homeKit, this.awayKit, tabW.toFixed(1)].join("|");
    if (this.under && key === this.key) return;
    this.key = key;
    this.builds++;
    this.under = canvas(iw, ih);
    this.over = this.finish() ? canvas(iw, ih) : null;
    this.shape(g, tabW);
    this.under_(ctx2d(this.under), w, h, g, tabW);
    if (this.over) this.over_(ctx2d(this.over), w, h, g, tabW);
  }

  /** Its outline: the header's top corners round, the rows' foot round at the right, the tab hanging at the left. */
  private shape(g: Geo, tabW: number): void {
    const rad = Math.min(g.radius, Math.min(g.headH, (g.r - g.l) / 4));
    const tr = Math.min(rad, g.tabH * 0.5);
    const tx = Math.min(g.r - rad, g.l + tabW);
    const f = Math.min(tr * 0.8, Math.max(0, g.r - rad - tx));
    const p = new Path2D();
    p.moveTo(g.l, g.t + rad);
    p.quadraticCurveTo(g.l, g.t, g.l + rad, g.t);
    p.lineTo(g.r - rad, g.t);
    p.quadraticCurveTo(g.r, g.t, g.r, g.t + rad);
    p.lineTo(g.r, g.row2B - rad);
    p.quadraticCurveTo(g.r, g.row2B, g.r - rad, g.row2B);
    p.lineTo(tx + f, g.row2B);
    p.quadraticCurveTo(tx, g.row2B, tx, g.row2B + f);
    p.lineTo(tx, g.b - tr);
    p.quadraticCurveTo(tx, g.b, tx - tr, g.b);
    p.lineTo(g.l + tr, g.b);
    p.quadraticCurveTo(g.l, g.b, g.l, g.b - tr);
    p.closePath();
    this.outline = p;
    const pr = this.panelRadius(g);
    for (const side of [1, 2] as const) {
      const [l, t, r, b] = this.panel(g, side);
      const rp = new Path2D();
      if (pr > 0) rrect(rp, l, t, r, b, pr);
      else rp.rect(l, t, r - l, b - t);
      this.rows[side - 1] = rp;
    }
  }

  // helpers for the looks' layers
  protected fall(ctx: CanvasRenderingContext2D, top: number, foot: number, a: number, b: number): void {
    ctx.fillStyle = lin(ctx, 0, top, 0, foot, [a, b]);
  }
  protected solid(ctx: CanvasRenderingContext2D, c: number): void {
    ctx.fillStyle = css(c);
  }
  protected hairDown(ctx: CanvasRenderingContext2D, x: number, top: number, foot: number, c: number): void {
    ctx.fillStyle = css(c);
    ctx.fillRect(Math.floor(x), top, 1, foot - top);
  }
  protected hairAcross(ctx: CanvasRenderingContext2D, y: number, x0: number, x1: number, c: number): void {
    ctx.fillStyle = css(c);
    ctx.fillRect(x0, Math.floor(y), x1 - x0, 1);
  }
}

/** Holographic Cyber Glass (CyberGlass.java): kit-tinted glass rows over an opaque frosted ground, gloss, scanlines, a prismatic rim. */
class CyberGlass extends Stacked {
  static BASE_TOP = 0xff151b2b;
  static BASE_FOOT = 0xff070a12;
  constructor() {
    super(0.045, 0.075);
  }
  tint(kit: number): number {
    return glassTint(kit);
  }
  codeInk(): number {
    return WHITE;
  }
  headInk(): number {
    return WHITE;
  }
  finish(): boolean {
    return true;
  }
  under_(ctx: CanvasRenderingContext2D, _w: number, h: number, g: Geo, tabW: number): void {
    dropShadow(ctx, this.outline, 0xa6000000, h * 0.06, h * 0.014);
    ctx.fillStyle = lin(ctx, 0, g.t, 0, g.b, [CyberGlass.BASE_TOP, CyberGlass.BASE_FOOT]);
    ctx.fill(this.outline);
    ctx.save();
    ctx.clip(this.outline);
    const sh = headShades(this.head);
    ctx.fillStyle = lin(ctx, 0, g.t, 0, g.headB, [mix(sh[0], WHITE, 0.1), mix(sh[1], BLACK, 0.2)]);
    ctx.fillRect(g.l, g.t, g.r - g.l, g.headB - g.t);
    for (const side of [1, 2] as const) {
      const tint = side === 1 ? this.homeTint : this.awayTint;
      const top = rowTop(g, side);
      const foot = rowFoot(g, side);
      ctx.fillStyle = lin(ctx, 0, top, 0, foot, [mix(tint, WHITE, 0.26), tint, mix(tint, CyberGlass.BASE_FOOT, 0.4)], [0, 0.45, 1]);
      ctx.fillRect(g.l, top, g.r - g.l, foot - top);
      ctx.fillStyle = lin(ctx, g.l, 0, g.crestR, 0, [0x1fffffff, 0x00ffffff]);
      ctx.fillRect(g.l, top, g.crestR - g.l, foot - top);
      ctx.fillStyle = css(0x33000000);
      ctx.fillRect(g.ruleX, top, g.r - g.ruleX, foot - top);
    }
    ctx.fillStyle = lin(ctx, 0, g.row2B, 0, g.b, [mix(CyberGlass.BASE_TOP, this.head, 0.28), CyberGlass.BASE_FOOT]);
    ctx.fillRect(g.l, g.row2B, tabW, g.b - g.row2B);
    ctx.fillStyle = css(0x73000000);
    ctx.fillRect(g.l, g.headB - g.hair, g.r - g.l, g.hair);
    ctx.fillStyle = css(0x2effffff);
    ctx.fillRect(g.l, g.row1B - g.hair / 2, g.r - g.l, g.hair);
    ctx.fillStyle = css(0x59000000);
    ctx.fillRect(g.l, g.row2B, tabW, g.hair);
    for (const side of [1, 2] as const) {
      const top = rowTop(g, side) + g.rowH * 0.16;
      const foot = rowFoot(g, side) - g.rowH * 0.16;
      ctx.fillStyle = lin(ctx, 0, top, 0, foot, [0x0066e8ff, 0x4d66e8ff, 0x0066e8ff]);
      ctx.fillRect(g.ruleX - g.hair * 2.5, top, g.hair * 5, foot - top);
      ctx.fillStyle = lin(ctx, 0, top, 0, foot, [0x00e6f8ff, 0xf2e6f8ff, 0x00e6f8ff]);
      ctx.fillRect(g.ruleX - g.hair / 2, top, g.hair, foot - top);
    }
    ctx.restore();
  }
  over_(ctx: CanvasRenderingContext2D, _w: number, h: number, g: Geo): void {
    const bw = Math.max(1, h * 0.011);
    const panel = g.row2B - g.t;
    ctx.save();
    ctx.clip(this.outline);
    let p = new Path2D();
    p.moveTo(g.l, g.t);
    p.lineTo(g.r, g.t);
    p.lineTo(g.r, g.t + panel * 0.16);
    p.lineTo(g.l, g.t + panel * 0.56);
    p.closePath();
    ctx.fillStyle = lin(ctx, g.l, g.t, g.l + (g.r - g.l) * 0.3, g.t + panel * 0.7, [0x2effffff, 0x05ffffff]);
    ctx.fill(p);
    const sx = g.l + (g.r - g.l) * 0.18;
    const sw = (g.r - g.l) * 0.07;
    const lean = panel * 0.55;
    p = new Path2D();
    p.moveTo(sx, g.t);
    p.lineTo(sx + sw, g.t);
    p.lineTo(sx + sw - lean, g.t + panel * 0.5);
    p.lineTo(sx - lean, g.t + panel * 0.5);
    p.closePath();
    ctx.fillStyle = lin(ctx, 0, g.t, 0, g.t + panel * 0.5, [0x1cffffff, 0x00ffffff]);
    ctx.fill(p);
    ctx.fillStyle = css(0x12000000);
    const step = Math.max(2, h * 0.024);
    const lh = Math.max(1, step * 0.42);
    for (let y = g.t; y < g.b; y += step) ctx.fillRect(g.l, y, g.r - g.l, lh);
    ctx.strokeStyle = lin(ctx, g.l, g.t, g.r, g.b, [0x5532e6ff, 0x55a46bff, 0x55e9eef6, 0x5532e6ff]);
    ctx.lineWidth = Math.max(2, h * 0.04);
    ctx.stroke(this.outline);
    ctx.restore();
    ctx.strokeStyle = css(0x2e66e8ff);
    ctx.lineWidth = bw * 3.5;
    ctx.stroke(this.outline);
    ctx.strokeStyle = lin(ctx, g.l, g.t, g.r, g.b, [0xf0ddf8ff, 0xf07fe7ff, 0xf0cdbeff, 0xf0f1f4fa, 0xf0a9f0ff]);
    ctx.lineWidth = bw;
    ctx.stroke(this.outline);
    const rad = Math.min(g.radius, g.headH);
    ctx.fillStyle = css(0x4dffffff);
    ctx.fillRect(g.l + rad, g.t + bw, g.r - g.l - rad * 2, bw * 0.8);
  }
}

/** Swiss Minimalist (SwissBoard.java): flat matte fills, one-pixel hairlines, Inter set tight, words by the contrast rule. */
class Swiss extends Stacked {
  static CHARCOAL = 0xff151618;
  constructor() {
    super(0.012, 0.022);
  }
  face(): Face {
    return "inter";
  }
  codeEm(): number {
    return -0.01;
  }
  headEm(): number {
    return 0.01;
  }
  tint(kit: number): number {
    return opaque(kit);
  }
  codeInk(tint: number): number {
    return inkOn(tint, MIN);
  }
  shadow(): number {
    return 0;
  }
  tagRound(): number {
    return 0.08;
  }
  under_(ctx: CanvasRenderingContext2D, _w: number, _h: number, g: Geo, tabW: number): void {
    this.solid(ctx, Swiss.CHARCOAL);
    ctx.fill(this.outline);
    ctx.save();
    ctx.clip(this.outline);
    this.solid(ctx, this.head);
    ctx.fillRect(g.l, g.t, g.r - g.l, g.headB - g.t);
    for (const side of [1, 2] as const) {
      const tint = side === 1 ? this.homeTint : this.awayTint;
      const rule = inkOn(tint, MIN) === WHITE ? 0x8cffffff : 0x590b1020;
      const top = rowTop(g, side);
      const foot = rowFoot(g, side);
      this.solid(ctx, tint);
      ctx.fillRect(g.l, top, g.r - g.l, foot - top);
      this.hairDown(ctx, g.crestR, top, foot, rule);
      this.hairDown(ctx, g.ruleX, top + g.rowH * 0.18, foot - g.rowH * 0.18, rule);
    }
    this.solid(ctx, Swiss.CHARCOAL);
    ctx.fillRect(g.l, g.row2B, tabW, g.b - g.row2B);
    this.hairAcross(ctx, g.headB, g.l, g.r, 0xe6ffffff);
    this.hairAcross(ctx, g.row1B, g.l, g.r, 0xe6ffffff);
    this.hairAcross(ctx, g.row2B, g.l, g.l + tabW, 0xe6ffffff);
    ctx.restore();
  }
}

/** Sky Sports Studio (SkyStudioBoard.java): satin-white rows barely tinted by the kit, a kit block behind each crest, navy figures. */
class SkyStudio extends Stacked {
  static NAVY = 0xff0b1a3d;
  static SATIN = 0xfff6f7f9;
  constructor() {
    super(0.035, 0.04);
  }
  tint(kit: number): number {
    return mix(opaque(kit), SkyStudio.SATIN, 0.9);
  }
  codeInk(tint: number, kit: number): number {
    return legible(opaque(kit), tint, MIN);
  }
  scoreInk(): number {
    return SkyStudio.NAVY;
  }
  shadow(): number {
    return 0x59000000;
  }
  under_(ctx: CanvasRenderingContext2D, _w: number, h: number, g: Geo, tabW: number): void {
    dropShadow(ctx, this.outline, 0x73000000, h * 0.05, h * 0.012);
    this.solid(ctx, SkyStudio.NAVY);
    ctx.fill(this.outline);
    ctx.save();
    ctx.clip(this.outline);
    this.fall(ctx, g.t, g.headB, lighter(this.head, 0.08), darker(this.head, 0.1));
    ctx.fillRect(g.l, g.t, g.r - g.l, g.headB - g.t);
    for (const side of [1, 2] as const) {
      const tint = side === 1 ? this.homeTint : this.awayTint;
      const kit = side === 1 ? this.homeKit : this.awayKit;
      const top = rowTop(g, side);
      const foot = rowFoot(g, side);
      this.fall(ctx, top, foot, mix(tint, WHITE, 0.6), mix(tint, 0xffd9dee6, 0.45));
      ctx.fillRect(g.l, top, g.r - g.l, foot - top);
      this.solid(ctx, kit);
      ctx.fillRect(g.l, top, g.crestR - g.l, foot - top);
      this.solid(ctx, 0x120b1a3d);
      ctx.fillRect(g.ruleX, top, g.r - g.ruleX, foot - top);
      this.hairDown(ctx, g.ruleX, top, foot, 0x2e0b1a3d);
    }
    this.hairAcross(ctx, g.row1B, g.l, g.r, 0x260b1a3d);
    this.hairAcross(ctx, g.headB, g.l, g.r, 0x330b1a3d);
    this.solid(ctx, SkyStudio.NAVY);
    ctx.fillRect(g.l, g.row2B, tabW, g.b - g.row2B);
    ctx.restore();
  }
}

/** TNT Sports Primetime (TntBoard.java): matte obsidian and graphite, the kit's colour falling away across the code. */
class Tnt extends Stacked {
  static OBSIDIAN = 0xff0b0c0e;
  static GRAPHITE_TOP = 0xff23262b;
  static GRAPHITE_FOOT = 0xff17191d;
  constructor() {
    super(0.03, 0.03);
  }
  tint(): number {
    return Tnt.GRAPHITE_TOP;
  }
  codeInk(): number {
    return WHITE;
  }
  headInk(): number {
    return WHITE;
  }
  shadow(): number {
    return 0;
  }
  under_(ctx: CanvasRenderingContext2D, _w: number, h: number, g: Geo, tabW: number): void {
    dropShadow(ctx, this.outline, 0x8c000000, h * 0.044, h * 0.01);
    this.solid(ctx, Tnt.OBSIDIAN);
    ctx.fill(this.outline);
    ctx.save();
    ctx.clip(this.outline);
    this.fall(ctx, g.t, g.headB, lighter(this.head, 0.05), darker(this.head, 0.14));
    ctx.fillRect(g.l, g.t, g.r - g.l, g.headB - g.t);
    this.hairAcross(ctx, g.t + 1, g.l, g.r, 0x1fffffff);
    for (const side of [1, 2] as const) {
      const kit = side === 1 ? this.homeKit : this.awayKit;
      const top = rowTop(g, side);
      const foot = rowFoot(g, side);
      this.fall(ctx, top, foot, Tnt.GRAPHITE_TOP, Tnt.GRAPHITE_FOOT);
      ctx.fillRect(g.l, top, g.r - g.l, foot - top);
      const end = g.codeL + (g.codeR - g.codeL) * 0.8;
      const span = Math.max(1, end - g.l);
      ctx.fillStyle = lin(ctx, g.l, 0, end, 0, [kit, withAlpha(kit, 0x30 / 255), withAlpha(kit, 0)], [
        Math.min(1, (g.crestR - g.l) / span), Math.min(1, Math.max((g.crestR - g.l) / span, (g.codeL - g.l) / span)), 1,
      ]);
      ctx.fillRect(g.l, top, end - g.l, foot - top);
      this.hairDown(ctx, g.ruleX, top + g.rowH * 0.2, foot - g.rowH * 0.2, 0x40ffffff);
    }
    this.hairAcross(ctx, g.row1B, g.l, g.r, 0x33000000);
    this.hairAcross(ctx, g.headB, g.l, g.r, 0x59000000);
    this.solid(ctx, Tnt.OBSIDIAN);
    ctx.fillRect(g.l, g.row2B, tabW, g.b - g.row2B);
    ctx.restore();
  }
}

/** Apple tvOS Liquid Glass (LiquidGlassBoard.java): rounded frosted panels a little apart, sheens, one-pixel rims of light. */
class LiquidGlass extends Stacked {
  static BASE_TOP = 0xff1c2029;
  static BASE_FOOT = 0xff0c0e12;
  constructor() {
    super(0.05, 0.11);
  }
  private gap(g: Geo): number {
    return Math.max(1, g.rowH * 0.07);
  }
  tint(kit: number): number {
    return glassTint(mix(opaque(kit), LiquidGlass.BASE_TOP, 0.12));
  }
  codeInk(): number {
    return WHITE;
  }
  headInk(): number {
    return WHITE;
  }
  shadow(): number {
    return 0x66000000;
  }
  panel(g: Geo, side: 1 | 2): [number, number, number, number] {
    const gp = this.gap(g);
    return [g.l + gp, rowTop(g, side) + gp * (side === 1 ? 0.9 : 0.45), g.r - gp, rowFoot(g, side) - gp * (side === 1 ? 0.45 : 0.9)];
  }
  panelRadius(g: Geo): number {
    return g.rowH * 0.3;
  }
  under_(ctx: CanvasRenderingContext2D, _w: number, h: number, g: Geo, tabW: number): void {
    dropShadow(ctx, this.outline, 0x80000000, h * 0.07, h * 0.014);
    this.fall(ctx, g.t, g.b, LiquidGlass.BASE_TOP, LiquidGlass.BASE_FOOT);
    ctx.fill(this.outline);
    ctx.save();
    ctx.clip(this.outline);
    const rad = Math.min(g.radius, Math.min(g.headH, (g.r - g.l) / 4));
    const hb = g.headB - this.gap(g) * 0.45;
    this.fall(ctx, g.t, hb, mix(this.head, WHITE, 0.16), mix(this.head, LiquidGlass.BASE_FOOT, 0.22));
    ctx.fill(rrectPath(g.l, g.t, g.r, hb, rad));
    this.fall(ctx, g.t, g.t + g.headH * 0.55, 0x38ffffff, 0x00ffffff);
    ctx.fillRect(g.l, g.t, g.r - g.l, g.headH * 0.55);
    ctx.strokeStyle = css(0x8cffffff);
    ctx.lineWidth = 1;
    ctx.stroke(rrectPath(g.l + 1.5, g.t + 1.5, g.r - 1.5, hb - 0.5, Math.max(0, rad - 1.5)));
    const pr = this.panelRadius(g);
    for (const side of [1, 2] as const) {
      const tint = side === 1 ? this.homeTint : this.awayTint;
      const [l, top, r, foot] = this.panel(g, side);
      this.fall(ctx, top, foot, mix(tint, WHITE, 0.2), mix(tint, LiquidGlass.BASE_FOOT, 0.28));
      ctx.fill(this.rows[side - 1]);
      ctx.save();
      ctx.clip(this.rows[side - 1]);
      this.fall(ctx, top, (top + foot) / 2, 0x33ffffff, 0x00ffffff);
      ctx.fillRect(l, top, r - l, (foot - top) / 2);
      ctx.restore();
      this.hairDown(ctx, g.ruleX, top + (foot - top) * 0.22, foot - (foot - top) * 0.22, 0x4dffffff);
      ctx.strokeStyle = lin(ctx, 0, top, 0, foot, [0xd9ffffff, 0x40ffffff, 0x1fffffff]);
      ctx.lineWidth = 1;
      ctx.stroke(rrectPath(l + 0.5, top + 0.5, r - 0.5, foot - 0.5, pr));
    }
    const gp = this.gap(g);
    const tr = Math.min(g.tabH * 0.45, pr);
    const tl = g.l + gp;
    const tt = g.row2B + gp * 0.45;
    const trr = g.l + tabW - gp * 0.5;
    const tb = g.b - gp * 0.6;
    this.fall(ctx, tt, tb, 0xff2b303a, 0xff14171c);
    ctx.fill(rrectPath(tl, tt, trr, tb, tr));
    ctx.strokeStyle = css(0x66ffffff);
    ctx.stroke(rrectPath(tl + 0.5, tt + 0.5, trr - 0.5, tb - 0.5, tr));
    ctx.restore();
    ctx.strokeStyle = css(0x33ffffff);
    ctx.lineWidth = 1;
    ctx.stroke(this.outline);
  }
}

/** Official Broadcast Satin (SatinBoard.java): each row in its kit's own colour with a satin sheen, a metallic silver frame. */
class Satin extends Stacked {
  static BLACK = 0xff0a0a0b;
  constructor() {
    super(0.03, 0.03);
  }
  tint(kit: number): number {
    return opaque(kit);
  }
  headInk(): number {
    return WHITE;
  }
  shadow(): number {
    return 0x73000000;
  }
  under_(ctx: CanvasRenderingContext2D, _w: number, h: number, g: Geo, tabW: number): void {
    dropShadow(ctx, this.outline, 0x80000000, h * 0.044, h * 0.01);
    this.solid(ctx, Satin.BLACK);
    ctx.fill(this.outline);
    ctx.save();
    ctx.clip(this.outline);
    ctx.fillStyle = lin(ctx, 0, g.t, 0, g.headB, [lighter(this.head, 0.16), this.head, darker(this.head, 0.2)], [0, 0.45, 1]);
    ctx.fillRect(g.l, g.t, g.r - g.l, g.headB - g.t);
    for (const side of [1, 2] as const) {
      const tint = side === 1 ? this.homeTint : this.awayTint;
      const top = rowTop(g, side);
      const foot = rowFoot(g, side);
      this.fall(ctx, top, foot, lighter(tint, 0.07), darker(tint, 0.08));
      ctx.fillRect(g.l, top, g.r - g.l, foot - top);
      const ink = this.codeInk(tint, tint);
      this.hairDown(ctx, g.ruleX, top + g.rowH * 0.16, foot - g.rowH * 0.16, ink === WHITE ? 0xf2ffffff : 0x990b1020);
    }
    this.hairAcross(ctx, g.row1B, g.l, g.r, 0x4d000000);
    this.hairAcross(ctx, g.headB, g.l, g.r, 0x66000000);
    this.solid(ctx, Satin.BLACK);
    ctx.fillRect(g.l, g.row2B, tabW, g.b - g.row2B);
    this.hairAcross(ctx, g.row2B, g.l, g.l + tabW, 0x8cc9ced6);
    ctx.restore();
    ctx.strokeStyle = lin(ctx, g.l, g.t, g.r, g.b, [0xfff6f8fb, 0xffb4bbc6, 0xffeef1f5, 0xff9ea6b2]);
    ctx.lineWidth = 1;
    ctx.stroke(this.outline);
  }
}

/** A stacked header's ground shades (KitBoards.skyShades of its colour). */
function headShades(head: number): [number, number] {
  return [mix(opaque(head), WHITE, 0.1), mix(opaque(head), BLACK, 0.3)];
}

// ---- the bar boards (KitBoards.bar) -------------------------------------------------------------------------------------

const CHARCOAL_TOP = 0xff1e1f22;
const CHARCOAL_FOOT = 0xff17181b;
const CELL = 0xff111214;
const SEAM = 0xff0c0d0f;
const DIVIDER = 0x14ffffff;
const SKY_SWEEP = 0x26ffffff;
/** The sweep's bands' widths and gaps, in heights, and how far a band leans (KitBoards.SWEEP). */
const SWEEP = [0.62, 0.34, 0.9, 0.24, 0.44, 0.7, 0.76, 0.4];

class Bar {
  builds = 0;
  private sweep: Path2D | null = null;
  private sweepKey = "";

  constructor(readonly sky: boolean) {}

  private codesW(ctx: CanvasRenderingContext2D, d: BoardData, size: number): number {
    return Math.max(measure(ctx, "WWW", size, "outfit", 800, 0.04), measure(ctx, d.home, size, "outfit", 800, 0.04), measure(ctx, d.away, size, "outfit", 800, 0.04));
  }

  private cell(ctx: CanvasRenderingContext2D, d: BoardData, u: number): number {
    if (this.sky) return Math.max(u * 0.86, measure(ctx, "0", u * 0.6, "outfit", 800) + u * 0.34);
    const num = Math.max(measure(ctx, d.score?.[0] ?? "0", u * 0.6, "outfit", 800), measure(ctx, d.score?.[1] ?? "0", u * 0.6, "outfit", 800));
    return Math.max(u * 0.86, num + u * 0.34);
  }

  private segs(ctx: CanvasRenderingContext2D, d: BoardData, u: number, extra = 0): number[] {
    const clockW = measure(ctx, d.preOn ? "0:00:00" : sample(d.clock), u * 0.42, "outfit", 800, 0.02);
    return barSegs(u, this.codesW(ctx, d, u * 0.42), this.cell(ctx, d, u), clockW, extra);
  }

  natural(ctx: CanvasRenderingContext2D, d: BoardData, h: number): number {
    return this.segs(ctx, d, h / BAR_TALL).reduce((a, b) => a + b, 0);
  }

  draw(ctx: CanvasRenderingContext2D, d: BoardData, w: number, h: number): void {
    const u = h / BAR_TALL;
    const own = this.natural(ctx, d, h);
    const x = edges(this.segs(ctx, d, u, w - own));
    const e = u * 0.05;
    const left = x[0] + e;
    const right = x[7] - e;
    const rad = u * 0.3;
    const comp = compColour(d.slug);
    const ribbon = ribbonColour(d.slug);
    const capW = right - x[6];
    const tw = capW * 0.7;
    const tl = x[6] + (capW - tw) / 2;
    const outer = rrectPath(left, 0, right, u, rad);
    const tab = rrectPath(tl, u * 0.5, tl + tw, u * 1.26, u * 0.12);
    if (d.added) {
      dropShadow(ctx, tab, 0x59000000, u * 0.08, u * 0.03);
      ctx.fillStyle = css(RED);
      ctx.fill(tab);
      words(ctx, d.added, tl + tw / 2, u * 1.08, u * 0.24, tw - u * 0.1, WHITE, { align: 0, weight: 800, em: 0.02 });
    } else if (d.preOn) {
      dropShadow(ctx, tab, 0x59000000, u * 0.08, u * 0.03);
      ctx.fillStyle = css(this.sky ? ribbon : darker(comp, 0.12));
      ctx.fill(tab);
      const pw = measure(ctx, d.pre, 1, "outfit", 800, 0.08);
      const ps = Math.min(u * 0.15, (tw - u * 0.16) / Math.max(0.01, 1.3 + 0.4 + pw));
      const total = ps * 1.3 + ps * 0.4 + pw * ps;
      const l0 = tl + tw / 2 - total / 2;
      homefieldMark(ctx, l0, u * 1.08 - (ps * 1.3) / 2, ps * 1.3);
      words(ctx, d.pre, l0 + ps * 1.7, u * 1.08, ps, 0, WHITE, { weight: 800, em: 0.08 });
    }
    if (this.sky) this.ambient(ctx, left, 0, right, u, rad, u);
    else dropShadow(ctx, outer, 0x8c000000, u * 0.16, u * 0.05);
    ctx.save();
    ctx.clip(outer);
    if (this.sky) {
      const shades = ribbonShades(ribbon, d.slug);
      this.skyGround(ctx, left, 0, x[1], u, shades);
      if (d.stoppage) {
        ctx.fillStyle = lin(ctx, 0, 0, 0, u, [lighter(RED, 0.07), darker(RED, 0.08)]);
        ctx.fillRect(x[6], 0, right - x[6], u);
      } else this.skyGround(ctx, x[6], 0, right, u, shades);
      ctx.fillStyle = css(SKY_PANEL);
      ctx.fillRect(x[2], 0, x[5] - x[2], u);
    } else {
      ctx.fillStyle = lin(ctx, 0, 0, 0, u, [lighter(comp, 0.07), darker(comp, 0.08)]);
      ctx.fillRect(left, 0, x[1] - left, u);
      const cg = d.stoppage ? RED : comp;
      ctx.fillStyle = lin(ctx, 0, 0, 0, u, [lighter(cg, 0.07), darker(cg, 0.08)]);
      ctx.fillRect(x[6], 0, right - x[6], u);
      ctx.fillStyle = lin(ctx, 0, 0, 0, u, [CHARCOAL_TOP, CHARCOAL_FOOT]);
      ctx.fillRect(x[2], 0, x[3] - x[2], u);
      ctx.fillRect(x[4], 0, x[5] - x[4], u);
    }
    this.kitStrip(ctx, d.homeKit, x[1], x[2], u);
    this.kitStrip(ctx, d.awayKit, x[5], x[6], u);
    const px = Math.max(1, u * 0.02);
    if (this.sky) {
      ctx.fillStyle = css(SKY_HAIRLINE);
      const sx = (x[3] + x[4]) / 2;
      ctx.fillRect(sx - px / 2, u * 0.13, px, u * 0.74);
      compMark(ctx, d, (left + x[1]) / 2, u / 2, u * 0.75, x[1] - left - u * 0.12, WHITE);
    } else {
      ctx.fillStyle = css(SEAM);
      ctx.fillRect(x[3], 0, x[4] - x[3], u);
      ctx.fillStyle = css(DIVIDER);
      ctx.fillRect(x[3], 0, px, u);
      ctx.fillRect(x[4] - px, 0, px, u);
      compMark(ctx, d, (left + x[1]) / 2, u / 2, u * 0.62, x[1] - left - u * 0.2, WHITE);
    }
    words(ctx, d.clock, (x[6] + right) / 2, u / 2, u * 0.42, right - x[6] - u * 0.2, d.preOn ? faded(WHITE, d.prePulse) : WHITE, { align: 0, weight: 800, em: 0.02 });
    const ink = this.sky ? OBSIDIAN : WHITE;
    const box = u * 0.72;
    const cellW = this.cell(ctx, d, u);
    const cy = u / 2;
    if (d.homeCrest) drawFitted(ctx, d.homeCrest, x[2] + u * 0.2 + box / 2, cy, box, box);
    if (d.awayCrest) drawFitted(ctx, d.awayCrest, x[5] - u * 0.2 - box / 2, cy, box, box);
    const codeW = x[3] - x[2] - u * (0.2 + 0.72 + 0.18 + 0.22 + 0.14) - cellW;
    const cap = capHeight(ctx, u * 0.42, "outfit", 800);
    const room = codeW - (Math.max(d.homeReds, d.awayReds) > 0 ? cardW(cap) * 0.5 + groupW(Math.max(d.homeReds, d.awayReds), cap) : 0);
    // both clubs' full names where the bar has the room, else both short names, else both codes
    const pick = (full: string, short: string, code: string) => longestFitting(ctx, [full, short, code], u * 0.42, room, "outfit", 800, 0.04);
    const homeN = pick(d.homeFull, d.homeName, d.home);
    const awayN = pick(d.awayFull, d.awayName, d.away);
    const forms = [homeN === d.homeFull && awayN === d.awayFull, homeN !== d.home && awayN !== d.away];
    const [hn, an] = forms[0] ? [d.homeFull, d.awayFull] : forms[1] ? [d.homeName, d.awayName] : [d.home, d.away];
    nameWithCards(ctx, hn.toUpperCase(), d.homeReds, d.redIn[0], x[2] + u * 1.1, cy, u * 0.42, codeW, ink, "outfit", -1, 1, 800, 0.04);
    nameWithCards(ctx, an.toUpperCase(), d.awayReds, d.redIn[1], x[5] - u * 1.1, cy, u * 0.42, codeW, ink, "outfit", 1, -1, 800, 0.04);
    const hl = x[3] - u * 0.14 - cellW;
    const ar = x[4] + u * 0.14;
    if (this.sky) {
      this.skyWell(ctx, hl, u * 0.13, hl + cellW, u * 0.87, u);
      this.skyWell(ctx, ar, u * 0.13, ar + cellW, u * 0.87, u);
    } else {
      this.darkCell(ctx, hl, u * 0.13, hl + cellW, u * 0.87, u);
      this.darkCell(ctx, ar, u * 0.13, ar + cellW, u * 0.87, u);
    }
    if (d.score) {
      let size = u * 0.6;
      if (this.sky) {
        const num = Math.max(measure(ctx, d.score[0], size, "outfit", 800), measure(ctx, d.score[1], size, "outfit", 800));
        const roomW = cellW - u * 0.2;
        if (num > roomW && num > 0) size *= Math.max(0.5, roomW / num);
      }
      figure(ctx, d, 1, d.score[0], hl + cellW / 2, cy, size, ink, "outfit", 800, 0, u * 0.13, u * 0.87);
      figure(ctx, d, 2, d.score[1], ar + cellW / 2, cy, size, ink, "outfit", 800, 0, u * 0.13, u * 0.87);
    }
    ctx.restore();
    ctx.strokeStyle = css(this.sky ? 0x1f000000 : 0x1fffffff);
    ctx.lineWidth = Math.max(1, u * 0.025);
    ctx.stroke(outer);
    const lw = Math.max(1, u * 0.025);
    ctx.fillStyle = css(0x2effffff);
    ctx.fillRect(left + rad, lw * 0.5, right - left - rad * 2, lw);
  }

  private ambient(ctx: CanvasRenderingContext2D, l: number, t: number, r: number, b: number, rad: number, u: number): void {
    for (let i = 0; i < 4; i++) {
      const g = u * (0.012 + 0.02 * i);
      ctx.fillStyle = css(((0x1a - i * 4) << 24) >>> 0);
      ctx.beginPath();
      rrect(ctx, l - g * 0.6, t + u * 0.03 - g * 0.2, r + g * 0.6, b + u * 0.04 + g, rad + g);
      ctx.fill();
    }
  }

  private skyGround(ctx: CanvasRenderingContext2D, l: number, t: number, r: number, b: number, shade: [number, number]): void {
    ctx.fillStyle = lin(ctx, 0, t, 0, b, shade);
    ctx.fillRect(l, t, r - l, b - t);
    const hgt = b - t;
    const key = `${hgt.toFixed(1)}`;
    if (!this.sweep || this.sweepKey !== key) {
      // the sweep's bands, each a soft parallelogram leaning right toward its foot, across a wide strip
      const p = new Path2D();
      const lean = hgt * 0.5;
      let x0 = -lean + hgt * 0.5;
      for (let i = 0; x0 < 40 * hgt; i = (i + 2) % SWEEP.length) {
        const w = SWEEP[i] * hgt;
        p.moveTo(x0, t);
        p.lineTo(x0 + w, t);
        p.lineTo(x0 + w + lean, b);
        p.lineTo(x0 + lean, b);
        p.closePath();
        x0 += w + SWEEP[i + 1] * hgt;
      }
      this.sweep = p;
      this.sweepKey = key;
    }
    ctx.save();
    ctx.beginPath();
    ctx.rect(l, t, r - l, b - t);
    ctx.clip();
    ctx.translate(l, 0);
    ctx.fillStyle = lin(ctx, 0, t, 0, t + hgt * 0.85, [SKY_SWEEP, 0x00ffffff]);
    ctx.fill(this.sweep);
    ctx.restore();
  }

  private kitStrip(ctx: CanvasRenderingContext2D, kit: number, l: number, r: number, u: number): void {
    ctx.fillStyle = lin(ctx, 0, 0, 0, u, [lighter(kit, 0.12), opaque(kit), darker(kit, 0.12)], [0, 0.45, 1]);
    ctx.fillRect(l, 0, r - l, u);
    // a hairline either side so a white kit stands apart from the white panel
    if (contrast(kit, this.sky ? SKY_PANEL : CHARCOAL_TOP) < 1.4) {
      ctx.fillStyle = css(this.sky ? 0x1f000000 : 0x26ffffff);
      ctx.fillRect(l, 0, 1, u);
      ctx.fillRect(r - 1, 0, 1, u);
    }
  }

  private skyWell(ctx: CanvasRenderingContext2D, l: number, t: number, r: number, b: number, u: number): void {
    const rad = u * 0.2;
    const w = Math.max(1, u * 0.02);
    ctx.fillStyle = lin(ctx, 0, t, 0, b, [SKY_WELL_TOP, SKY_WELL_FOOT]);
    ctx.fill(rrectPath(l, t, r, b, rad));
    ctx.fillStyle = css(0x24000000);
    ctx.fillRect(l + rad * 0.6, t + w * 0.5, r - l - rad * 1.2, w);
    ctx.fillStyle = css(0x80ffffff);
    ctx.fillRect(l + rad * 0.6, b - w * 1.5, r - l - rad * 1.2, w);
    ctx.strokeStyle = css(SKY_HAIRLINE);
    ctx.lineWidth = w;
    ctx.stroke(rrectPath(l + w / 2, t + w / 2, r - w / 2, b - w / 2, rad));
  }

  private darkCell(ctx: CanvasRenderingContext2D, l: number, t: number, r: number, b: number, u: number): void {
    const rad = u * 0.2;
    const w = Math.max(1, u * 0.02);
    ctx.fillStyle = css(CELL);
    ctx.fill(rrectPath(l, t, r, b, rad));
    ctx.fillStyle = css(0x66000000);
    ctx.fillRect(l + rad * 0.6, t + w * 0.5, r - l - rad * 1.2, w);
    ctx.strokeStyle = css(0x12ffffff);
    ctx.lineWidth = w;
    ctx.stroke(rrectPath(l + w / 2, t + w / 2, r - w / 2, b - w / 2, rad));
  }
}

// ---- the looks --------------------------------------------------------------------------------------------------------

export type Painter = Stacked | Bar;

/** A new painter for a look (each keeps its own layers: one for the overlay, one for the settings' preview). */
export function painterFor(style: BoardStyle): Painter {
  switch (style) {
    case "swiss": return new Swiss();
    case "sky_studio": return new SkyStudio();
    case "tnt_prime": return new Tnt();
    case "liquid_glass": return new LiquidGlass();
    case "broadcast_satin": return new Satin();
    case "sky_ribbon": return new Bar(true);
    case "broadcast_bar": return new Bar(false);
    case "cyber_glass":
    default: return new CyberGlass();
  }
}

/** A look's height in rows (its box): the stacked boards' 2.6, the bars' 1.3. */
export function tallOf(style: BoardStyle): number {
  return style === "sky_ribbon" || style === "broadcast_bar" ? BAR_TALL : TALL;
}

export function isBar(style: BoardStyle): boolean {
  return style === "sky_ribbon" || style === "broadcast_bar";
}

/** The looks' names as the menu offers them (CompBug.Kind's labels). */
export const STYLE_NAMES: Record<BoardStyle, string> = {
  cyber_glass: "Holographic Cyber Glass",
  swiss: "Swiss Minimalist",
  sky_studio: "Sky Sports Studio",
  tnt_prime: "TNT Sports Primetime",
  liquid_glass: "Apple tvOS Liquid Glass",
  broadcast_satin: "Official Broadcast Satin",
  sky_ribbon: "Sky Ribbon",
  broadcast_bar: "Broadcast Bar",
};

// ---- the pop-outs' colours (KitBoards.strip) ----------------------------------------------------------------------------

export interface StripLook {
  ground: number;
  ink: number;
  dim: number;
  /** The chip's colour (the competition's, or the look's own). */
  block: number;
  /** Corners as a share of the strip's height. */
  round: number;
  face: Face;
}

const POPS: Partial<Record<BoardStyle, { foot: number; dim: number; radius: number; face: Face }>> = {
  swiss: { foot: 0xff151618, dim: 0xffb9bdc5, radius: 3, face: "inter" },
  sky_studio: { foot: 0xff0b1a3d, dim: 0xffb9c3d6, radius: 5, face: "outfit" },
  tnt_prime: { foot: 0xff0b0c0e, dim: 0xffb5b9c1, radius: 4, face: "outfit" },
  liquid_glass: { foot: 0xff0c0e12, dim: 0xffc3cad6, radius: 18, face: "outfit" },
  broadcast_satin: { foot: 0xff0a0a0b, dim: 0xffc9ced6, radius: 4, face: "outfit" },
};

/** The pop-outs', strip's and line-ups' colours for a look and competition. */
export function stripLook(style: BoardStyle, slug: string): StripLook {
  if (style === "sky_ribbon") return { ground: SKY_PANEL, ink: OBSIDIAN, dim: 0xff5b606b, block: SKY_ROYAL, round: 0.14, face: "outfit" };
  if (style === "cyber_glass") {
    const head = skyColour(slug);
    const ground = mix(head, 0xff070a12, 0.78);
    return { ground, ink: WHITE, dim: legible(0xffb8c6da, ground, MIN), block: head, round: Math.min(0.14, 12 / 86), face: "outfit" };
  }
  const p = POPS[style];
  if (p) {
    const head = headGround(skyColour(slug));
    const ground = mix(head, p.foot, 0.88);
    return { ground, ink: WHITE, dim: legible(p.dim, ground, MIN), block: head, round: Math.min(0.14, p.radius / 86), face: p.face };
  }
  const panel = slug === "eng.1" ? 0xff38003c : compColour(slug);
  const ink = inkOn(panel, MIN);
  const dim = legible(mix(ink, panel, 0.28), panel, MIN);
  const block = ink === WHITE ? mix(panel, BLACK, 0.4) : mix(panel, WHITE, 0.55);
  return { ground: panel, ink, dim, block, round: 0.14, face: "outfit" };
}

/** The extra-time amber (unused by most), kept for the bar's clock in extra time. */
export const EXTRA = { AMBER, AMBER_INK, NEAR_BLACK };
