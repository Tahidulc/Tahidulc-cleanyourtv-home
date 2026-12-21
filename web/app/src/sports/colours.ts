/**
 * Colours as 0xAARRGGBB numbers, as the TV's boards keep them (overlays BoardColours, StackedBoard, CompBug's helpers),
 * and the CSS for them. Pure: the tests call these, and every board look takes its words' colours from them (white
 * words where they read, else near-black, at WCAG's 4.5 or 3 to 1).
 */

export const WHITE = 0xffffffff;
export const BLACK = 0xff000000;
/** TextInk.NEAR_BLACK: the dark words' colour. */
export const NEAR_BLACK = 0xff0b1020;
/** WCAG's 4.5 to 1 (TextInk.MIN), and 3 to 1 for large heavy words (StackedBoard.LARGE). */
export const MIN = 4.5;
export const LARGE = 3;
/** The deep blue-black a kit's colour is taken toward until white reads on it (StackedBoard.DEEP). */
export const DEEP = 0xff0a0e1a;
/** The minutes-added tag's red (AddedTime.RED), extra time's amber and its ink (TwoLegs). */
export const RED = 0xffd7192f;
export const AMBER = 0xfff5a623;
export const AMBER_INK = 0xff1a1206;

const u = (c: number): number => c >>> 0;

export const alphaOf = (c: number): number => (c >>> 24) & 255;

/** "c8102e", "#C8102E" or "fff" as an opaque colour; d when it isn't one. */
export function hex(s: string | null | undefined, d = 0xff20242f): number {
  let t = (s ?? "").trim().replace(/^#/, "");
  if (/^[0-9a-f]{3}$/i.test(t)) t = t.replace(/./g, (x) => x + x);
  return /^[0-9a-f]{6}$/i.test(t) ? u(0xff000000 | parseInt(t, 16)) : d;
}

export function opaque(c: number): number {
  return u(0xff000000 | (c & 0xffffff));
}

/** a toward b by t (0 to 1), alpha too (BoardColours.mix). */
export function mix(a: number, b: number, t: number): number {
  const k = Math.max(0, Math.min(1, t));
  const ch = (x: number, s: number) => (x >>> s) & 255;
  const m = (s: number) => Math.round(ch(a, s) + (ch(b, s) - ch(a, s)) * k);
  return u((m(24) << 24) | (m(16) << 16) | (m(8) << 8) | m(0));
}

function channel(v: number): number {
  const s = v / 255;
  return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
}

/** WCAG's relative luminance (0 black to 1 white), alpha ignored. */
export function luminance(c: number): number {
  return 0.2126 * channel((c >>> 16) & 255) + 0.7152 * channel((c >>> 8) & 255) + 0.0722 * channel(c & 255);
}

/** WCAG's contrast ratio of two colours (1 to 21), each taken opaque. */
export function contrast(a: number, b: number): number {
  const la = luminance(a);
  const lb = luminance(b);
  return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
}

/** ink kept if it reads on ground at min, else moved toward white or black (whichever reads better) until it does. */
export function legible(ink: number, ground: number, min: number): number {
  const g = opaque(ground);
  const i = opaque(ink);
  if (contrast(i, g) >= min) return i;
  const toward = contrast(WHITE, g) >= contrast(BLACK, g) ? WHITE : BLACK;
  for (let k = 1; k <= 20; k++) {
    const c = mix(i, toward, k / 20);
    if (contrast(c, g) >= min) return c;
  }
  return toward;
}

/** Words' colour on a ground: white where it reads at min, else the near-black, else pure black (StackedBoard.inkOn). */
export function inkOn(ground: number, min: number): number {
  const g = opaque(ground);
  const w = contrast(WHITE, g);
  if (w >= min) return WHITE;
  if (contrast(NEAR_BLACK, g) >= min) return NEAR_BLACK;
  return contrast(BLACK, g) >= w ? BLACK : WHITE;
}

/** A row's glass from its kit: the kit's own colour, taken toward the deep blue-black only as far as white needs at 3 to 1. */
export function glassTint(body: number): number {
  let c = opaque(body);
  for (let i = 1; i <= 20 && contrast(WHITE, c) < LARGE; i++) c = mix(opaque(body), DEEP, i * 0.05);
  return c;
}

/** The header's ground for a competition's colour: taken toward black only as far as white needs at 4.5 to 1. */
export function headGround(colour: number): number {
  const base = opaque(colour);
  let c = base;
  for (let i = 1; i <= 20 && contrast(WHITE, c) < MIN; i++) c = mix(base, BLACK, i * 0.05);
  return c;
}

/** This much nearer white (0: as it is, 1: white), opaque (CompBug.lighter). */
export function lighter(c: number, by: number): number {
  return mix(opaque(c), WHITE, by);
}

/** This much nearer black, opaque (CompBug.darker). */
export function darker(c: number, by: number): number {
  const k = 1 - Math.max(0, Math.min(1, by));
  const ch = (s: number) => Math.round(((c >>> s) & 255) * k);
  return u(0xff000000 | (ch(16) << 16) | (ch(8) << 8) | ch(0));
}

/** Its alpha times a (0 to 1) (CompBug.faded). */
export function faded(c: number, a: number): number {
  return u((Math.round(alphaOf(c) * Math.max(0, Math.min(1, a))) << 24) | (c & 0xffffff));
}

/** Its colour at alpha a (0 to 1). */
export function withAlpha(c: number, a: number): number {
  return u((Math.round(255 * Math.max(0, Math.min(1, a))) << 24) | (c & 0xffffff));
}

/** Whether words on it should be dark (a light ground). */
export function light(c: number): boolean {
  return inkOn(c, MIN) !== WHITE;
}

/** The CSS for a colour. */
export function css(c: number): string {
  const a = alphaOf(c);
  const rgb = `${(c >>> 16) & 255},${(c >>> 8) & 255},${c & 255}`;
  return a === 255 ? `rgb(${rgb})` : `rgba(${rgb},${(a / 255).toFixed(3)})`;
}
