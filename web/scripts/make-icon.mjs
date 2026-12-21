// Homefield's app icon for the Mac build, drawn here from a few shapes (no picture files, nothing downloaded): a
// graphite rounded square, and on it Homefield's amber H made as a pair of goalposts with a ball over the bar. The
// same shapes are app/public/favicon.svg, the page's own icon.
//
//   node scripts/make-icon.mjs [folder]   writes Homefield.icns (32 to 1024 px, as macOS asks) and Homefield.png
//                                         (1024 px) in folder (dist-mac/icon by default); scripts/package-mac.mjs runs it
//
// Each shape is a signed distance (negative inside), so its edges are smoothed by sampling only the pixels they cross;
// the smaller sizes are the 1024 px picture averaged down.

import fs from "node:fs";
import path from "node:path";
import zlib from "node:zlib";
import { fileURLToPath } from "node:url";

const SIZE = 1024;

/** A rounded rectangle's distance: centre cx, cy, half sides hw, hh, corner radius r. */
function box(x, y, cx, cy, hw, hh, r) {
  const qx = Math.abs(x - cx) - (hw - r);
  const qy = Math.abs(y - cy) - (hh - r);
  const ox = Math.max(qx, 0);
  const oy = Math.max(qy, 0);
  return Math.hypot(ox, oy) + Math.min(Math.max(qx, qy), 0) - r;
}

// The shapes, on a 1024 px canvas (as macOS's icon grid: the square 824 across, 100 in from each side).
const body = (x, y) => box(x, y, 512, 512, 412, 412, 184);
const posts = (x, y) =>
  Math.min(box(x, y, 368, 512, 46, 262, 46), box(x, y, 656, 512, 46, 262, 46), box(x, y, 512, 590, 144, 42, 0));
const ball = (x, y) => Math.hypot(x - 512, y - 420) - 50;

const mix = (a, b, t) => a + (b - a) * t;
const smooth = (e0, e1, v) => {
  const t = Math.min(1, Math.max(0, (v - e0) / (e1 - e0)));
  return t * t * (3 - 2 * t);
};
const hex = (s) => [1, 3, 5].map((i) => parseInt(s.slice(i, i + 2), 16) / 255);
const TOP = hex("#3b3b47"), FOOT = hex("#131318"), AMBER_TOP = hex("#ffc666"), AMBER_FOOT = hex("#f39c26"), BALL = hex("#fff6e6");

/** How much of the pixel at x, y a shape covers (sampled 4 x 4 only where its edge crosses the pixel). */
function cover(shape, x, y) {
  const d = shape(x + 0.5, y + 0.5);
  if (d <= -0.75) return 1;
  if (d >= 0.75) return 0;
  let n = 0;
  for (let i = 0; i < 4; i++) for (let j = 0; j < 4; j++) if (shape(x + (i + 0.5) / 4, y + (j + 0.5) / 4) < 0) n++;
  return n / 16;
}

/** The 1024 px picture, premultiplied RGBA as floats. */
function draw() {
  const px = new Float32Array(SIZE * SIZE * 4);
  for (let y = 0; y < SIZE; y++) {
    for (let x = 0; x < SIZE; x++) {
      const cx = x + 0.5, cy = y + 0.5;
      // The square's soft shadow under it.
      let a = 0.42 * (1 - smooth(-10, 34, box(cx, cy, 512, 526, 412, 412, 184)));
      let r = 0, g = 0, b = 0;
      const cb = cover(body, x, y);
      if (cb > 0) {
        const t = (cy - 100) / 824;
        let c = [0, 1, 2].map((k) => mix(TOP[k], FOOT[k], t));
        // A sheen across its top, and a fine light rim just inside its edge.
        const sheen = 0.06 * (1 - smooth(0, 0.42, t));
        const rim = 0.1 * (1 - smooth(1.5, 4, -body(cx, cy)));
        c = c.map((v) => mix(v, 1, Math.min(1, sheen + rim)));
        // The posts' shadow on it.
        const shade = 0.34 * (1 - smooth(-6, 26, posts(cx, cy - 12)));
        c = c.map((v) => v * (1 - shade));
        r = mix(r, c[0], cb); g = mix(g, c[1], cb); b = mix(b, c[2], cb); a = mix(a, 1, cb);
        const ch = cover(posts, x, y);
        if (ch > 0) {
          const u = Math.min(1, Math.max(0, (cy - 250) / 524));
          r = mix(r, mix(AMBER_TOP[0], AMBER_FOOT[0], u), ch);
          g = mix(g, mix(AMBER_TOP[1], AMBER_FOOT[1], u), ch);
          b = mix(b, mix(AMBER_TOP[2], AMBER_FOOT[2], u), ch);
        }
        const cl = cover(ball, x, y);
        if (cl > 0) {
          r = mix(r, BALL[0], cl); g = mix(g, BALL[1], cl); b = mix(b, BALL[2], cl);
        }
      }
      const o = (y * SIZE + x) * 4;
      // Premultiplied: what is outside the square is its shadow's black.
      px[o] = r; px[o + 1] = g; px[o + 2] = b; px[o + 3] = a;
    }
  }
  return px;
}

/** The picture averaged down to size (premultiplied, so the edges keep their colour), as 8-bit straight RGBA. */
function shrink(px, size) {
  const f = SIZE / size;
  const out = Buffer.alloc(size * size * 4);
  for (let y = 0; y < size; y++) {
    for (let x = 0; x < size; x++) {
      const s = [0, 0, 0, 0];
      for (let j = 0; j < f; j++) {
        for (let i = 0; i < f; i++) {
          const o = ((y * f + j) * SIZE + x * f + i) * 4;
          for (let k = 0; k < 4; k++) s[k] += px[o + k];
        }
      }
      const n = f * f;
      const a = s[3] / n;
      const o = (y * size + x) * 4;
      for (let k = 0; k < 3; k++) out[o + k] = a > 0 ? Math.round(Math.min(1, s[k] / n / a) * 255) : 0;
      out[o + 3] = Math.round(a * 255);
    }
  }
  return out;
}

const CRC = new Uint32Array(256).map((_, n) => {
  let c = n;
  for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
  return c >>> 0;
});
function crc32(buf) {
  let c = 0xffffffff;
  for (const b of buf) c = CRC[(c ^ b) & 0xff] ^ (c >>> 8);
  return (c ^ 0xffffffff) >>> 0;
}

/** RGBA as a PNG file. */
function png(rgba, size) {
  const raw = Buffer.alloc((size * 4 + 1) * size);
  for (let y = 0; y < size; y++) rgba.copy(raw, y * (size * 4 + 1) + 1, y * size * 4, (y + 1) * size * 4);
  const chunk = (type, data) => {
    const head = Buffer.alloc(8);
    head.writeUInt32BE(data.length, 0);
    head.write(type, 4, "ascii");
    const crc = Buffer.alloc(4);
    crc.writeUInt32BE(crc32(Buffer.concat([head.subarray(4), data])), 0);
    return Buffer.concat([head, data, crc]);
  };
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(size, 0);
  ihdr.writeUInt32BE(size, 4);
  ihdr.set([8, 6, 0, 0, 0], 8);
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk("IHDR", ihdr),
    chunk("IDAT", zlib.deflateSync(raw, { level: 9 })),
    chunk("IEND", Buffer.alloc(0)),
  ]);
}

/** The sizes an .icns holds, each a PNG: its kind and its side. */
const KINDS = [["ic11", 32], ["ic12", 64], ["ic07", 128], ["ic13", 256], ["ic08", 256], ["ic14", 512], ["ic09", 512], ["ic10", 1024]];

function icns(pngs) {
  const parts = KINDS.map(([kind, size]) => {
    const data = pngs.get(size);
    const head = Buffer.alloc(8);
    head.write(kind, 0, "ascii");
    head.writeUInt32BE(data.length + 8, 4);
    return Buffer.concat([head, data]);
  });
  const head = Buffer.alloc(8);
  head.write("icns", 0, "ascii");
  head.writeUInt32BE(8 + parts.reduce((n, p) => n + p.length, 0), 4);
  return Buffer.concat([head, ...parts]);
}

/** Writes Homefield.icns and Homefield.png in folder; returns the .icns file's path. */
export function makeIcon(folder) {
  const px = draw();
  const pngs = new Map();
  for (const size of new Set(KINDS.map(([, s]) => s))) pngs.set(size, png(shrink(px, size), size));
  fs.mkdirSync(folder, { recursive: true });
  const file = path.join(folder, "Homefield.icns");
  fs.writeFileSync(file, icns(pngs));
  fs.writeFileSync(path.join(folder, "Homefield.png"), pngs.get(1024));
  return file;
}

if (process.argv[1] && fileURLToPath(import.meta.url) === path.resolve(process.argv[1])) {
  const web = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
  const folder = path.resolve(process.argv[2] ?? path.join(web, "dist-mac", "icon"));
  console.log("made", makeIcon(folder));
}
