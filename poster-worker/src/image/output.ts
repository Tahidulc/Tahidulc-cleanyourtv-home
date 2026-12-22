/** Master image -> the contract's TV and phone plates (WebP q82, cover-cropped to the exact size). */
import sharp from "sharp";
import { rgbToHex } from "../color/lab.js";
import { PLATE_SIZES } from "../themes.js";
import type { AspectRatio } from "../types.js";

export const PLATE_QUALITY = 82;

export interface Plates {
  tv: Buffer;
  phone: Buffer;
  /**
   * The colour that stands for side A (left 40% of the plate) and side B (right 40%): the strongest vivid hue
   * there, else the side's mean colour when it is neutral (apps tint text and glows with them).
   */
  dominantColorA: string;
  dominantColorB: string;
}

async function plate(master: Buffer, width: number, height: number): Promise<Buffer> {
  return sharp(master)
    .rotate()
    .resize(width, height, { fit: "cover", position: "centre", kernel: "lanczos3" })
    .removeAlpha()
    .webp({ quality: PLATE_QUALITY, effort: 5, smartSubsample: true })
    .toBuffer();
}

/**
 * Side colour from a small copy of one region: pixels are grouped in 12 hue bins weighted by saturation x value;
 * the heaviest bin wins when it covers a meaningful share of the region, else the plain mean is used.
 */
export async function sideColour(img: Buffer, left: number, w: number, height: number): Promise<string> {
  const small = await sharp(img).extract({ left, top: 0, width: w, height }).removeAlpha().resize(48, 64, { fit: "fill" }).raw().toBuffer();
  const bins = Array.from({ length: 12 }, () => ({ r: 0, g: 0, b: 0, w: 0 }));
  let mr = 0;
  let mg = 0;
  let mb = 0;
  const n = small.length / 3;
  for (let i = 0; i < small.length; i += 3) {
    const r = small[i]!;
    const g = small[i + 1]!;
    const b = small[i + 2]!;
    mr += r;
    mg += g;
    mb += b;
    const max = Math.max(r, g, b);
    const min = Math.min(r, g, b);
    const v = max / 255;
    const sat = max === 0 ? 0 : (max - min) / max;
    if (sat < 0.25 || v < 0.15) continue;
    let h = 0;
    if (max === r) h = ((g - b) / (max - min) + 6) % 6;
    else if (max === g) h = (b - r) / (max - min) + 2;
    else h = (r - g) / (max - min) + 4;
    const bin = bins[Math.floor(h * 2) % 12]!;
    const wt = sat * v;
    bin.r += r * wt;
    bin.g += g * wt;
    bin.b += b * wt;
    bin.w += wt;
  }
  const best = bins.reduce((a, b) => (b.w > a.w ? b : a));
  if (best.w >= 0.04 * n) {
    return rgbToHex({ r: Math.round(best.r / best.w), g: Math.round(best.g / best.w), b: Math.round(best.b / best.w) });
  }
  return rgbToHex({ r: Math.round(mr / n), g: Math.round(mg / n), b: Math.round(mb / n) });
}

export async function renderPlates(master: Buffer, aspect: AspectRatio): Promise<Plates> {
  const size = PLATE_SIZES[aspect];
  const tv = await plate(master, size.tv.width, size.tv.height);
  const phone = await plate(master, size.phone.width, size.phone.height);
  const w = Math.floor(size.tv.width * 0.4);
  return {
    tv,
    phone,
    dominantColorA: await sideColour(tv, 0, w, size.tv.height),
    dominantColorB: await sideColour(tv, size.tv.width - w, w, size.tv.height),
  };
}
