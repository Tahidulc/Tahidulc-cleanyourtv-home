/**
 * The boards' layouts, pure (no canvas): the stacked boards' (overlays StackedBoard.java) and the bar boards'
 * (KitBoards' Broadcast Bar and Sky Ribbon), the red cards' (RedCards), and where a board and its pop-ups go on the
 * picture (BoardPrefs.Place, PopUps). Every measure comes from the board's own width and height as drawn, never a
 * fixed pixel; words are measured by the caller (a function of a size) so the tests need no canvas.
 */

// ---- the stacked boards ---------------------------------------------------------------------------------------------

/** How many rows high a stacked board is drawn (its box: the header, two rows, the clock's tab). */
export const TALL = 2.6;
/** The header's, each club row's share of the panel's height (the tab the rest). */
export const HEAD = 0.25;
export const ROW = 0.285;
/** The crest section and score column as shares of a row's height, and the most of the width either may take. */
export const CREST = 1.25;
export const SCORE = 1.2;
export const MOST = 0.32;
/** The words' sizes as shares of their part's height. */
export const CODE_SIZE = 0.5;
export const SCORE_SIZE = 0.72;
export const HEAD_SIZE = 0.46;
export const CLOCK_SIZE = 0.56;
export const LOGO = 0.66;
/** The smallest words are ever set to fit (a share of their size). */
export const MIN_FIT = 0.35;

/** A bar board's box in rows: the bar, and the minutes' tab under it (KitBoards.BAR_TALL). */
export const BAR_TALL = 1.3;

export interface Geo {
  l: number;
  t: number;
  r: number;
  b: number;
  headB: number;
  row1B: number;
  row2B: number;
  headH: number;
  rowH: number;
  tabH: number;
  crestR: number;
  ruleX: number;
  codeL: number;
  codeR: number;
  scoreCx: number;
  pad: number;
  radius: number;
  hair: number;
  codeSize: number;
  scoreSize: number;
  headSize: number;
  clockSize: number;
  logoH: number;
  tabMost: number;
}

export const rowTop = (g: Geo, side: 1 | 2): number => (side === 1 ? g.headB : g.row1B);
export const rowFoot = (g: Geo, side: 1 | 2): number => (side === 1 ? g.row1B : g.row2B);

/** The layout of a stacked board w x h; edge: the room kept round it for its shadow, round: its corners (shares of h). */
export function geo(w: number, h: number, edge: number, round: number): Geo {
  const e = Math.max(0, h * edge);
  const l = e;
  const r = Math.max(e + 1, w - e);
  const t = e * 0.4;
  const b = Math.max(t + 1, h - e * 1.4);
  const ph = b - t;
  const pw = r - l;
  const headH = ph * HEAD;
  const rowH = ph * ROW;
  const tabH = ph - headH - rowH * 2;
  const headB = t + headH;
  const row1B = headB + rowH;
  const row2B = row1B + rowH;
  const pad = Math.min(rowH * 0.18, pw * 0.03);
  const crestR = l + Math.min(rowH * CREST, pw * MOST);
  const score = Math.min(rowH * SCORE, pw * MOST * 0.9);
  const ruleX = r - score;
  const codeL = crestR + pad;
  return {
    l, t, r, b, headB, row1B, row2B, headH, rowH, tabH, crestR, ruleX, codeL,
    codeR: Math.max(codeL, ruleX - pad),
    scoreCx: (ruleX + r) / 2,
    pad,
    radius: h * round,
    hair: Math.max(1, h * 0.008),
    codeSize: rowH * CODE_SIZE,
    scoreSize: rowH * SCORE_SIZE,
    headSize: headH * HEAD_SIZE,
    clockSize: tabH * CLOCK_SIZE,
    logoH: Math.min(headH * LOGO, pw * 0.11),
    tabMost: pw * 0.75,
  };
}

/** The size words wide at size are set at to fit room: their own where they fit, else smaller, never under MIN_FIT. */
export function fit(size: number, wide: number, room: number): number {
  if (wide <= 0 || room <= 0 || wide <= room) return size;
  return size * Math.max(MIN_FIT, room / wide);
}

/**
 * A stacked board's own width for a height h, from its words' widths at size 1 (em): the widest code (never under
 * three wide letters) and the competition's name; the header widens it up to half as much again.
 */
export function natural(h: number, edge: number, codeEm: number, nameEm: number): number {
  const g = geo(1000, h, edge, 0);
  const e = Math.max(0, h * edge);
  const rows = g.rowH * CREST + g.pad + codeEm * g.codeSize + g.pad * 2 + g.rowH * SCORE;
  const head = g.headH * 0.3 + g.logoH * 1.25 + g.headH * 0.3 + nameEm * g.headSize + g.headH * 0.45;
  return 2 * e + Math.max(rows, Math.min(head, rows * 1.5));
}

/** The clock tab's width for words content wide: at least the crest section's, at most tabMost. */
export function tabWidth(g: Geo, content: number): number {
  return Math.max(g.crestR - g.l, Math.min(g.tabMost, content + g.tabH * 0.7));
}

/** The clock's widest sample for its width (a clock of five letters or fewer is as wide as 88:88). */
export function sample(clock: string): string {
  return !clock || clock.length <= 5 ? "88:88" : clock;
}

// ---- the bar boards (Broadcast Bar, Sky Ribbon) ---------------------------------------------------------------------

/**
 * The bar's seven blocks for a row u high (KitBoards.segs): the competition's endcap, home's kit strip, home's section,
 * the seam, away's section, away's kit strip, the clock's endcap. code: the wider code's width at u * 0.42; cell: the
 * score well's; clockW: the clock's widest sample at u * 0.42. Widened (KitBoards.widen): the extra half to each section.
 */
export function barSegs(u: number, code: number, cell: number, clockW: number, extra = 0): number[] {
  const e = u * 0.05;
  const section = u * 0.2 + u * 0.72 + u * 0.18 + code + u * 0.22 + cell + u * 0.14;
  const clock = Math.max(u * 1.45, clockW + u * 0.6) + e;
  const s = [u * 1.2 + e, u * 0.28, section, u * 0.14, section, u * 0.28, clock];
  if (extra > 0) {
    s[2] += extra / 2;
    s[4] += extra / 2;
  } else if (extra < 0) {
    // narrower than its own: the sections give, never below their crest and well
    const give = Math.min(-extra / 2, Math.max(0, code * 0.6));
    s[2] -= give;
    s[4] -= give;
  }
  return s;
}

/** The blocks' edges from 0: [0, x1, ..., x7]. */
export function edges(segs: number[]): number[] {
  const x = [0];
  for (const s of segs) x.push(x[x.length - 1] + s);
  return x;
}

// ---- red cards (RedCards) -------------------------------------------------------------------------------------------

export const CARD_WIDE = 0.7;
export const CARD_TALL = 1.05;
const STEP = 0.62;
const STEP_MORE = 0.45;
const MOST_DRAWN = 3;
const GAP = 0.5;

export const cardW = (cap: number): number => cap * CARD_WIDE;
export const cardH = (cap: number): number => cap * CARD_TALL;
export const drawnCards = (n: number): number => Math.max(0, Math.min(MOST_DRAWN, n));
export const moreCards = (n: number): string => (n > MOST_DRAWN ? `×${n}` : "");
export const cardStep = (n: number): number => (n > MOST_DRAWN ? STEP_MORE : STEP);

/** The width n red cards take (the fan and any "×N"), capitals cap high, the "×N" words measured by more. */
export function groupW(n: number, cap: number, more = 0): number {
  const c = drawnCards(n);
  if (c <= 0) return 0;
  const w = cardW(cap);
  let g = w + (c - 1) * w * cardStep(n);
  if (c > 1) g += w * 0.12;
  return more > 0 ? g + w * 0.2 + more : g;
}

/** The room a name gives its n red cards: the gap and the cards (0 for none). */
export function reserve(n: number, cap: number, more = 0): number {
  return n <= 0 ? 0 : cardW(cap) * GAP + groupW(n, cap, more);
}

/** A name never gives way past this share of its room to its cards (past that the cards shrink). */
const NAME_FLOOR = 0.4;

/**
 * A name textW wide and its cards laid out together about x (align -1 from x, 0 centred, 1 up to x) in maxW (0 any),
 * the cards on the toward side (1 right, -1 left) after the gap (RedCards.place): [name's left, its width, the cards'
 * left, the cards' scale].
 */
export function placeWithCards(textW: number, x: number, maxW: number, align: number, toward: number, gap: number, group: number): [number, number, number, number] {
  let scale = 1;
  let res = gap + group;
  let room = maxW > 1 ? maxW - res : 0;
  if (maxW > 1 && room < maxW * NAME_FLOOR) {
    room = maxW * NAME_FLOOR;
    scale = res > 0 ? (maxW - room) / res : 1;
    res = maxW - room;
  }
  const tw = room > 0 ? Math.min(textW, room) : textW;
  const total = tw + res;
  const left = align < 0 ? x : align > 0 ? x - total : x - total / 2;
  if (toward >= 0) return [left, tw, left + tw + gap * scale, scale];
  return [left + res, tw, left, scale];
}

// ---- where it goes ----------------------------------------------------------------------------------------------------

export interface Rect {
  x: number;
  y: number;
  w: number;
  h: number;
}

/** The picture's own box in a stage w x h for a video vw x vh shown whole (object-fit: contain). */
export function pictureBox(w: number, h: number, vw: number, vh: number): Rect {
  if (!(vw > 0 && vh > 0) || !(w > 0 && h > 0)) return { x: 0, y: 0, w, h };
  const k = Math.min(w / vw, h / vh);
  const pw = vw * k;
  const ph = vh * k;
  return { x: (w - pw) / 2, y: (h - ph) / 2, w: pw, h: ph };
}

/** The safe area's margin (PopUps.SAFE), a share of the picture's width and height. */
export const SAFE = 0.05;

export type PopPlaceName = "board" | "lower-third" | "under-board" | "opposite" | "top";

/**
 * Where a pop-up w x h goes on a picture p for a board at b (PopUps): out of the board (just under it, or over it for
 * a board in the bottom half), the lower-third's centre, under the board with a gap, the corner opposite, or a banner
 * at the top centre; always in the safe area and clear of the board.
 */
export function popPlace(place: PopPlaceName, p: Rect, b: Rect, w: number, h: number): Rect {
  const safeX = p.w * SAFE;
  const safeY = p.h * SAFE;
  const top = b.y + b.h / 2 < p.y + p.h / 2;
  const gap = Math.max(4, h * 0.25);
  const clampX = (x: number) => Math.max(p.x + safeX, Math.min(p.x + p.w - safeX - w, x));
  const clampY = (y: number) => Math.max(p.y + safeY, Math.min(p.y + p.h - safeY - h, y));
  switch (place) {
    case "board":
      return { x: clampX(b.x), y: top ? b.y + b.h + gap * 0.4 : b.y - h - gap * 0.4, w, h };
    case "under-board":
      return { x: clampX(b.x), y: clampY(top ? b.y + b.h + gap * 1.6 : b.y - h - gap * 1.6), w, h };
    case "opposite": {
      const left = b.x + b.w / 2 < p.x + p.w / 2;
      const x = left ? p.x + p.w - safeX - w : p.x + safeX;
      const y = top ? p.y + p.h - safeY - h : p.y + safeY;
      return { x, y, w, h };
    }
    case "top":
      return { x: p.x + (p.w - w) / 2, y: top ? clampY(b.y + b.h + gap) : p.y + safeY, w, h };
    case "lower-third":
    default:
      return { x: p.x + (p.w - w) / 2, y: top ? p.y + p.h * 0.78 - h : clampY(b.y - h - gap * 1.6), w, h };
  }
}
