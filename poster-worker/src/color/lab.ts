/**
 * Colour maths for the kit clash rule and the prompt wording: hex -> sRGB -> linear -> XYZ (D65) -> CIELAB, the
 * CIEDE2000 colour difference (Sharma, Wu and Dalal 2005, kL = kC = kH = 1; the clash rule of CONTRACT.md), CIE76
 * for reference, and the nearest of about thirty named colours.
 */

export interface Lab {
  L: number;
  a: number;
  b: number;
}

export interface Rgb {
  r: number;
  g: number;
  b: number;
}

/** "#RRGGBB", "RRGGBB", "#RGB" or "RGB" -> {r,g,b} 0..255; null when it is not a colour. */
export function parseHex(hex: string | null | undefined): Rgb | null {
  if (typeof hex !== "string") return null;
  let h = hex.trim().replace(/^#/, "");
  if (/^[0-9a-fA-F]{3}$/.test(h)) h = h.split("").map((c) => c + c).join("");
  if (!/^[0-9a-fA-F]{6}$/.test(h)) return null;
  return {
    r: parseInt(h.slice(0, 2), 16),
    g: parseInt(h.slice(2, 4), 16),
    b: parseInt(h.slice(4, 6), 16),
  };
}

/** "#RRGGBB" upper case, or null when the input is not a colour. */
export function normalizeHex(hex: string | null | undefined): string | null {
  const rgb = parseHex(hex);
  return rgb ? rgbToHex(rgb) : null;
}

export function rgbToHex({ r, g, b }: Rgb): string {
  const c = (v: number) => Math.max(0, Math.min(255, Math.round(v))).toString(16).padStart(2, "0");
  return `#${c(r)}${c(g)}${c(b)}`.toUpperCase();
}

/** One sRGB channel (0..255) to linear light (0..1). */
export function srgbToLinear(channel: number): number {
  const c = channel / 255;
  return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
}

/** Linear light (0..1) back to one sRGB channel (0..255). */
export function linearToSrgb(linear: number): number {
  const c = linear <= 0.0031308 ? 12.92 * linear : 1.055 * Math.pow(linear, 1 / 2.4) - 0.055;
  return Math.max(0, Math.min(255, c * 255));
}

/** D65 reference white (2 degree observer), Y normalised to 1. */
export const D65 = { X: 0.95047, Y: 1.0, Z: 1.08883 } as const;

export function rgbToXyz({ r, g, b }: Rgb): { X: number; Y: number; Z: number } {
  const R = srgbToLinear(r);
  const G = srgbToLinear(g);
  const B = srgbToLinear(b);
  return {
    X: 0.4124564 * R + 0.3575761 * G + 0.1804375 * B,
    Y: 0.2126729 * R + 0.7151522 * G + 0.072175 * B,
    Z: 0.0193339 * R + 0.119192 * G + 0.9503041 * B,
  };
}

const EPSILON = 216 / 24389; // (6/29)^3
const KAPPA = 24389 / 27; // (29/3)^3

function f(t: number): number {
  return t > EPSILON ? Math.cbrt(t) : (KAPPA * t + 16) / 116;
}

export function xyzToLab({ X, Y, Z }: { X: number; Y: number; Z: number }): Lab {
  const fx = f(X / D65.X);
  const fy = f(Y / D65.Y);
  const fz = f(Z / D65.Z);
  return { L: 116 * fy - 16, a: 500 * (fx - fy), b: 200 * (fy - fz) };
}

export function rgbToLab(rgb: Rgb): Lab {
  return xyzToLab(rgbToXyz(rgb));
}

/** Hex to CIELAB (D65); throws on a value that is not a colour. */
export function hexToLab(hex: string): Lab {
  const rgb = parseHex(hex);
  if (!rgb) throw new Error(`not a colour: ${JSON.stringify(hex)}`);
  return rgbToLab(rgb);
}

/** CIE76: the straight Euclidean distance in CIELAB. Kept for reference; the clash rule uses CIEDE2000. */
export function deltaE76(x: Lab, y: Lab): number {
  return Math.sqrt((x.L - y.L) ** 2 + (x.a - y.a) ** 2 + (x.b - y.b) ** 2);
}

const RAD = Math.PI / 180;
const POW25_7 = Math.pow(25, 7);

/** CIEDE2000 colour difference (Sharma et al. 2005), kL = kC = kH = 1. */
export function deltaE2000(x: Lab, y: Lab): number {
  const { L: L1, a: a1, b: b1 } = x;
  const { L: L2, a: a2, b: b2 } = y;

  const C1 = Math.hypot(a1, b1);
  const C2 = Math.hypot(a2, b2);
  const Cbar = (C1 + C2) / 2;
  const Cbar7 = Math.pow(Cbar, 7);
  const G = 0.5 * (1 - Math.sqrt(Cbar7 / (Cbar7 + POW25_7)));

  const a1p = (1 + G) * a1;
  const a2p = (1 + G) * a2;
  const C1p = Math.hypot(a1p, b1);
  const C2p = Math.hypot(a2p, b2);

  const hueAngle = (b: number, ap: number): number => {
    if (b === 0 && ap === 0) return 0;
    const h = Math.atan2(b, ap) / RAD;
    return h >= 0 ? h : h + 360;
  };
  const h1p = hueAngle(b1, a1p);
  const h2p = hueAngle(b2, a2p);

  const dLp = L2 - L1;
  const dCp = C2p - C1p;

  let dhp = 0;
  if (C1p * C2p !== 0) {
    const diff = h2p - h1p;
    if (Math.abs(diff) <= 180) dhp = diff;
    else if (diff > 180) dhp = diff - 360;
    else dhp = diff + 360;
  }
  const dHp = 2 * Math.sqrt(C1p * C2p) * Math.sin((dhp / 2) * RAD);

  const Lbarp = (L1 + L2) / 2;
  const Cbarp = (C1p + C2p) / 2;

  let hbarp: number;
  if (C1p * C2p === 0) {
    hbarp = h1p + h2p;
  } else if (Math.abs(h1p - h2p) <= 180) {
    hbarp = (h1p + h2p) / 2;
  } else if (h1p + h2p < 360) {
    hbarp = (h1p + h2p + 360) / 2;
  } else {
    hbarp = (h1p + h2p - 360) / 2;
  }

  const T =
    1 -
    0.17 * Math.cos((hbarp - 30) * RAD) +
    0.24 * Math.cos(2 * hbarp * RAD) +
    0.32 * Math.cos((3 * hbarp + 6) * RAD) -
    0.2 * Math.cos((4 * hbarp - 63) * RAD);

  const dTheta = 30 * Math.exp(-(((hbarp - 275) / 25) ** 2));
  const Cbarp7 = Math.pow(Cbarp, 7);
  const RC = 2 * Math.sqrt(Cbarp7 / (Cbarp7 + POW25_7));
  const SL = 1 + (0.015 * (Lbarp - 50) ** 2) / Math.sqrt(20 + (Lbarp - 50) ** 2);
  const SC = 1 + 0.045 * Cbarp;
  const SH = 1 + 0.015 * Cbarp * T;
  const RT = -Math.sin(2 * dTheta * RAD) * RC;

  const l = dLp / SL;
  const c = dCp / SC;
  const h = dHp / SH;
  return Math.sqrt(l * l + c * c + h * h + RT * c * h);
}

/** CIEDE2000 between two hex colours. */
export function deltaEHex(hexA: string, hexB: string): number {
  return deltaE2000(hexToLab(hexA), hexToLab(hexB));
}

/** The kit clash threshold of CONTRACT.md: CIEDE2000 below this reads as the same colour on a TV. */
export const CLASH_THRESHOLD = 28;

export function clashes(hexA: string, hexB: string): boolean {
  return deltaEHex(hexA, hexB) < CLASH_THRESHOLD;
}

/** The named colours the prompts use. Anchors are typical sports colours; edit freely, order breaks ties. */
export const NAMED_COLORS: ReadonlyArray<readonly [name: string, hex: string]> = [
  ["black", "#050505"],
  ["charcoal", "#2F3136"],
  ["slate grey", "#5B6770"],
  ["grey", "#8C8C8C"],
  ["silver", "#C4C8CC"],
  ["white", "#FFFFFF"],
  ["ivory", "#F2EDD7"],
  ["crimson", "#C8102E"],
  ["red", "#E10600"],
  ["claret", "#6C1D45"],
  ["maroon", "#7B1113"],
  ["pink", "#F7A8C4"],
  ["magenta", "#C2185B"],
  ["purple", "#5B2A86"],
  ["lavender", "#B57EDC"],
  ["navy", "#0B1F4B"],
  ["royal blue", "#1F4FBF"],
  ["sky blue", "#6CABDD"],
  ["teal", "#00827F"],
  ["turquoise", "#30D5C8"],
  ["bottle green", "#0B5D3B"],
  ["green", "#1E9E4A"],
  ["lime", "#B5D334"],
  ["yellow", "#FFE500"],
  ["gold", "#D4AF37"],
  ["amber", "#FFB300"],
  ["orange", "#F26522"],
  ["papaya orange", "#FF8700"],
  ["brown", "#6B4423"],
  ["tan", "#C8A97E"],
];

const NAMED_LABS: ReadonlyArray<readonly [string, Lab]> = NAMED_COLORS.map(([n, h]) => [n, hexToLab(h)] as const);

/** The nearest named colour by CIEDE2000 ("crimson", "royal blue", "papaya orange"). */
export function colorName(hex: string): string {
  const rgb = parseHex(hex);
  if (!rgb) return "grey";
  const lab = rgbToLab(rgb);
  let best = NAMED_LABS[0]![0];
  let bestD = Infinity;
  for (const [name, ref] of NAMED_LABS) {
    const d = deltaE2000(lab, ref);
    if (d < bestD) {
      bestD = d;
      best = name;
    }
  }
  return best;
}

/** WCAG relative luminance, 0 (black) .. 1 (white). */
export function relativeLuminance(hex: string): number {
  const rgb = parseHex(hex);
  if (!rgb) return 0;
  return 0.2126 * srgbToLinear(rgb.r) + 0.7152 * srgbToLinear(rgb.g) + 0.0722 * srgbToLinear(rgb.b);
}

/** Mix two colours in linear light; t = 0 gives a, t = 1 gives b. */
export function mixHex(a: string, b: string, t: number): string {
  const x = parseHex(a) ?? { r: 0, g: 0, b: 0 };
  const y = parseHex(b) ?? { r: 0, g: 0, b: 0 };
  const m = (p: number, q: number) => linearToSrgb(srgbToLinear(p) * (1 - t) + srgbToLinear(q) * t);
  return rgbToHex({ r: m(x.r, y.r), g: m(x.g, y.g), b: m(x.b, y.b) });
}

/** Darken (amount > 0) towards black or lighten (amount < 0) towards white, 0..1. */
export function shadeHex(hex: string, amount: number): string {
  return amount >= 0 ? mixHex(hex, "#000000", amount) : mixHex(hex, "#FFFFFF", -amount);
}

/** White or black, whichever reads better on the colour (for a trim when none is known). */
export function contrastingTrim(hex: string): string {
  return relativeLuminance(hex) > 0.4 ? "#111111" : "#FFFFFF";
}
