/**
 * Cuts one pose out of a REAL photo: the original pixels plus the helper's mask as alpha. Never redrawn, never
 * upscaled (only scaled down when very large), never retouched. A flip is only ever applied to a head-and-neck
 * crop (see choosePoses).
 */
import sharp from "sharp";
import type { PhotoAnalysis } from "./classify.js";
import type { CropKind, PoseEntry } from "./types.js";
import { LM } from "./types.js";

export interface CropBox {
  left: number;
  top: number;
  width: number;
  height: number;
}

const clamp = (v: number, lo: number, hi: number) => Math.max(lo, Math.min(hi, v));

/** The rectangle of the photo a crop kind keeps, in photo pixels. */
export function cropBox(a: PhotoAnalysis, crop: CropKind, includeRaisedArms = false): CropBox {
  const W = a.width;
  const H = a.height;
  const face = a.face!;
  const [fx0, fy0, fx1, fy1] = face.box;
  const fw = fx1 - fx0;
  const fh = fy1 - fy0;
  const cx = (fx0 + fx1) / 2;
  const [mx0, my0, mx1, my1] = a.maskBox ?? [0, 0, W, H];
  const lm = a.landmarks;
  const yOf = (i: number) => (lm?.[i] ? lm[i]![1] * H : undefined);
  const shoulderY = lm && lm[LM.leftShoulder] && lm[LM.rightShoulder] ? ((yOf(LM.leftShoulder) ?? 0) + (yOf(LM.rightShoulder) ?? 0)) / 2 : undefined;
  const hipY = lm && lm[LM.leftHip] && lm[LM.rightHip] ? ((yOf(LM.leftHip) ?? 0) + (yOf(LM.rightHip) ?? 0)) / 2 : undefined;
  const chinY = face.chin[1];

  let top = includeRaisedArms ? my0 : Math.max(my0, fy0 - 1.0 * fh);
  let bottom: number;
  let left = mx0;
  let right = mx1;
  switch (crop) {
    case "head": {
      bottom = chinY + 0.25 * fh;
      if (shoulderY !== undefined) bottom = Math.min(bottom, shoulderY - 0.05 * fh);
      bottom = Math.max(bottom, chinY + 0.05 * fh);
      left = Math.max(mx0, cx - 0.95 * fw);
      right = Math.min(mx1, cx + 0.95 * fw);
      break;
    }
    case "headShoulders":
      bottom = shoulderY !== undefined ? shoulderY + 0.9 * fh : chinY + 1.6 * fh;
      left = Math.max(mx0, cx - 2.4 * fw);
      right = Math.min(mx1, cx + 2.4 * fw);
      break;
    case "waistUp":
      bottom = hipY !== undefined && shoulderY !== undefined ? hipY + 0.15 * Math.abs(hipY - shoulderY) : chinY + 3 * fh;
      break;
    case "fullBody":
      bottom = my1;
      break;
  }
  bottom = Math.min(bottom, my1, H);
  const pad = 0.02 * (bottom - top);
  top = clamp(Math.floor(top - pad), 0, H - 1);
  left = clamp(Math.floor(left - pad), 0, W - 1);
  const b = clamp(Math.ceil(bottom + (crop === "head" ? 0 : pad)), top + 1, H);
  const r = clamp(Math.ceil(right + pad), left + 1, W);
  return { left, top, width: r - left, height: b - top };
}

export interface Cutout {
  webp: Buffer;
  w: number;
  h: number;
  meta: Pick<PoseEntry, "yaw" | "eyes" | "bbox" | "flipped" | "crop">;
}

const r1 = (v: number) => Math.round(v * 10) / 10;

/** Renders the cut-out WebP (alpha = mask) and its metadata in cut-out pixels. */
export async function renderCutout(a: PhotoAnalysis, crop: CropKind, flip: boolean, maxHeight = 1600): Promise<Cutout> {
  if (!a.maskPath || !a.face) throw new Error("photo has no mask or face");
  const box = cropBox(a, crop, crop === "waistUp" || crop === "fullBody");
  const rgb = await sharp(a.photo.path).rotate().removeAlpha().extract(box).raw().toBuffer({ resolveWithObject: true });
  const mask = await sharp(a.maskPath).extract(box).extractChannel(0).raw().toBuffer();
  const { width: w, height: h } = rgb.info;
  if (rgb.info.channels !== 3 || mask.length !== w * h) throw new Error("photo and mask do not line up");
  const rgba = Buffer.alloc(w * h * 4);
  for (let i = 0, j = 0, k = 0; k < w * h; k++, i += 3, j += 4) {
    rgba[j] = rgb.data[i]!;
    rgba[j + 1] = rgb.data[i + 1]!;
    rgba[j + 2] = rgb.data[i + 2]!;
    rgba[j + 3] = mask[k]!;
  }
  const scale = h > maxHeight ? maxHeight / h : 1;
  const ow = Math.max(1, Math.round(w * scale));
  const oh = Math.max(1, Math.round(h * scale));
  let img = sharp(rgba, { raw: { width: w, height: h, channels: 4 } });
  if (flip) img = img.flop();
  if (scale < 1) img = img.resize(ow, oh, { kernel: "lanczos3" });
  const webp = await img.webp({ quality: 86, alphaQuality: 90, effort: 4 }).toBuffer();

  const [fx0, fy0, fx1, fy1] = a.face.box;
  const [ex, ey, ed] = a.face.eyes;
  let bx = (fx0 - box.left) * scale;
  const by = (fy0 - box.top) * scale;
  const bw = (fx1 - fx0) * scale;
  const bh = (fy1 - fy0) * scale;
  let eyeX = (ex - box.left) * scale;
  if (flip) {
    eyeX = ow - eyeX;
    bx = ow - (bx + bw);
  }
  return {
    webp,
    w: ow,
    h: oh,
    meta: {
      yaw: r1(flip ? -a.yaw : a.yaw),
      eyes: [r1(eyeX), r1((ey - box.top) * scale), r1(ed * scale)],
      bbox: [r1(bx), r1(by), r1(bw), r1(bh)],
      flipped: flip,
      crop,
    },
  };
}
