/**
 * ProceduralAdapter: no key, no model. Renders a people-free SVG plate per theme (gradients, chevrons, bokeh discs,
 * feTurbulence grain and grunge, beams, shard polygons, a generic cup shape) and rasterises it with sharp. Good
 * enough to run the whole pipeline end to end, and deterministic: the same prompt and hints give the same bytes.
 * It draws no text and no figures of any kind.
 */
import sharp from "sharp";
import { mixHex, normalizeHex, shadeHex } from "../color/lab.js";
import { PLATE_SIZES } from "../themes.js";
import type { PosterTheme } from "../types.js";
import { seededRandom } from "../util/hash.js";
import type { GenerateRequest, ImageGeneratorAdapter, ProceduralHints } from "./adapter.js";

const n = (v: number) => (Math.round(v * 10) / 10).toString();
const dark = (c: string, t: number) => shadeHex(c, t);
const light = (c: string, t: number) => shadeHex(c, -t);

interface Ctx {
  W: number;
  H: number;
  A: string;
  A2: string;
  B: string;
  B2: string;
  rnd: () => number;
  defs: string[];
  body: string[];
  ids: number;
}

function id(c: Ctx, prefix: string): string {
  c.ids += 1;
  return `${prefix}${c.ids}`;
}

function linear(c: Ctx, stops: Array<[number, string, number?]>, x1 = 0, y1 = 0, x2 = 0, y2 = 1): string {
  const gid = id(c, "g");
  const s = stops.map(([o, col, op]) => `<stop offset="${n(o)}" stop-color="${col}" stop-opacity="${op ?? 1}"/>`).join("");
  c.defs.push(`<linearGradient id="${gid}" x1="${x1}" y1="${y1}" x2="${x2}" y2="${y2}">${s}</linearGradient>`);
  return `url(#${gid})`;
}

function radial(c: Ctx, stops: Array<[number, string, number?]>, cx = 0.5, cy = 0.5, r = 0.5): string {
  const gid = id(c, "r");
  const s = stops.map(([o, col, op]) => `<stop offset="${n(o)}" stop-color="${col}" stop-opacity="${op ?? 1}"/>`).join("");
  c.defs.push(`<radialGradient id="${gid}" cx="${n(cx)}" cy="${n(cy)}" r="${n(r)}">${s}</radialGradient>`);
  return `url(#${gid})`;
}

function blur(c: Ctx, sd: number): string {
  const fid = id(c, "b");
  c.defs.push(`<filter id="${fid}" x="-50%" y="-50%" width="200%" height="200%"><feGaussianBlur stdDeviation="${n(sd)}"/></filter>`);
  return `url(#${fid})`;
}

/** Dark mottled patches (grunge) from fractal noise. */
function grungeFilter(c: Ctx, freq: number, seed: number, strength = 1.8): string {
  const fid = id(c, "t");
  c.defs.push(
    `<filter id="${fid}" x="0" y="0" width="100%" height="100%"><feTurbulence type="fractalNoise" baseFrequency="${freq}" numOctaves="5" seed="${seed}"/>` +
      `<feColorMatrix type="matrix" values="0 0 0 0 0  0 0 0 0 0  0 0 0 0 0  ${strength} 0 0 0 -0.75"/></filter>`,
  );
  return `url(#${fid})`;
}

function rect(c: Ctx, x: number, y: number, w: number, h: number, fill: string, extra = ""): void {
  c.body.push(`<rect x="${n(x)}" y="${n(y)}" width="${n(w)}" height="${n(h)}" fill="${fill}" ${extra}/>`);
}

function poly(c: Ctx, pts: Array<[number, number]>, fill: string, extra = ""): void {
  c.body.push(`<polygon points="${pts.map(([x, y]) => `${n(x)},${n(y)}`).join(" ")}" fill="${fill}" ${extra}/>`);
}

function circle(c: Ctx, x: number, y: number, r: number, fill: string, extra = ""): void {
  c.body.push(`<circle cx="${n(x)}" cy="${n(y)}" r="${n(r)}" fill="${fill}" ${extra}/>`);
}

function ellipse(c: Ctx, x: number, y: number, rx: number, ry: number, fill: string, extra = ""): void {
  c.body.push(`<ellipse cx="${n(x)}" cy="${n(y)}" rx="${n(rx)}" ry="${n(ry)}" fill="${fill}" ${extra}/>`);
}

function line(c: Ctx, pts: Array<[number, number]>, stroke: string, width: number, extra = ""): void {
  c.body.push(
    `<polyline points="${pts.map(([x, y]) => `${n(x)},${n(y)}`).join(" ")}" fill="none" stroke="${stroke}" stroke-width="${n(width)}" stroke-linejoin="round" ${extra}/>`,
  );
}

function grain(c: Ctx, opacity = 0.1): void {
  const fid = id(c, "n");
  c.defs.push(
    `<filter id="${fid}" x="0" y="0" width="100%" height="100%"><feTurbulence type="fractalNoise" baseFrequency="0.9" numOctaves="2" seed="11" stitchTiles="stitch"/>` +
      `<feColorMatrix type="saturate" values="0"/><feComponentTransfer><feFuncA type="table" tableValues="0 ${opacity}"/></feComponentTransfer></filter>`,
  );
  rect(c, 0, 0, c.W, c.H, "#808080", `filter="url(#${fid})"`);
}

function vignette(c: Ctx, strength = 0.6): void {
  rect(c, 0, 0, c.W, c.H, radial(c, [[0.55, "#000000", 0], [1, "#000000", strength]], 0.5, 0.5, 0.75));
}

function fadeBand(c: Ctx, y0: number, y1: number, colour: string, from: number, to: number): void {
  rect(c, 0, y0, c.W, y1 - y0, linear(c, [[0, colour, from], [1, colour, to]]));
}

function cityLights(c: Ctx, y0: number, y1: number, count: number): void {
  const warm = ["#FFC46B", "#FFE7B0", "#FFD38A", "#9CC9FF"];
  for (let i = 0; i < count; i++) {
    const x = c.rnd() * c.W;
    const y = y0 + c.rnd() * (y1 - y0);
    circle(c, x, y, 0.8 + c.rnd() * 1.8, warm[Math.floor(c.rnd() * warm.length)]!, `opacity="${n(0.25 + c.rnd() * 0.6)}"`);
  }
}

/** A generic cup: bowl, two handles, stem, base. Shape only: no marks, no figure on top. */
function cup(c: Ctx, cx: number, top: number, height: number, faceted: boolean): void {
  const w = height * 0.62;
  const gold = linear(c, [[0, "#FFF3C4"], [0.35, "#F2C14E"], [0.7, "#B8860B"], [1, "#7A5A12"]], 0, 0, 1, 0);
  const bowlBottom = top + height * 0.48;
  const stemBottom = top + height * 0.72;
  if (faceted) {
    const golds = ["#F6D365", "#E2B33C", "#C9962A", "#A87A1C", "#FFF0B3", "#D9DDE3", "#AEB4BD"];
    const cols = 6;
    for (let i = 0; i < cols; i++) {
      const x0 = cx - w / 2 + (w * i) / cols;
      const x1 = cx - w / 2 + (w * (i + 1)) / cols;
      const inset = (x: number) => cx + (x - cx) * 0.55;
      poly(c, [[x0, top], [x1, top], [inset(x1), bowlBottom]], golds[(i * 3) % golds.length]!);
      poly(c, [[x0, top], [inset(x0), bowlBottom], [inset(x1), bowlBottom]], golds[(i * 3 + 1) % golds.length]!);
    }
    poly(c, [[cx - w / 2, top + height * 0.06], [cx - w * 0.78, top + height * 0.12], [cx - w * 0.62, top + height * 0.3], [cx - w * 0.42, top + height * 0.3], [cx - w * 0.56, top + height * 0.16]], "#C9962A");
    poly(c, [[cx + w / 2, top + height * 0.06], [cx + w * 0.78, top + height * 0.12], [cx + w * 0.62, top + height * 0.3], [cx + w * 0.42, top + height * 0.3], [cx + w * 0.56, top + height * 0.16]], "#E2B33C");
    poly(c, [[cx - w * 0.08, bowlBottom], [cx + w * 0.08, bowlBottom], [cx + w * 0.05, stemBottom], [cx - w * 0.05, stemBottom]], "#A87A1C");
    poly(c, [[cx - w * 0.3, stemBottom], [cx + w * 0.3, stemBottom], [cx + w * 0.4, top + height * 0.86], [cx - w * 0.4, top + height * 0.86]], "#F6D365");
    poly(c, [[cx - w * 0.45, top + height * 0.86], [cx + w * 0.45, top + height * 0.86], [cx + w * 0.45, top + height], [cx - w * 0.45, top + height]], "#7A5A12");
    return;
  }
  c.body.push(
    `<path d="M ${n(cx - w / 2)} ${n(top)} L ${n(cx + w / 2)} ${n(top)} C ${n(cx + w / 2)} ${n(top + height * 0.36)} ${n(cx + w * 0.2)} ${n(bowlBottom)} ${n(cx)} ${n(bowlBottom)} C ${n(cx - w * 0.2)} ${n(bowlBottom)} ${n(cx - w / 2)} ${n(top + height * 0.36)} ${n(cx - w / 2)} ${n(top)} Z" fill="${gold}"/>`,
  );
  for (const s of [-1, 1]) {
    c.body.push(
      `<path d="M ${n(cx + (s * w) / 2)} ${n(top + height * 0.06)} C ${n(cx + s * w * 0.85)} ${n(top + height * 0.04)} ${n(cx + s * w * 0.8)} ${n(top + height * 0.32)} ${n(cx + s * w * 0.3)} ${n(top + height * 0.36)}" fill="none" stroke="${gold}" stroke-width="${n(height * 0.035)}" stroke-linecap="round"/>`,
    );
  }
  rect(c, cx - w * 0.05, bowlBottom, w * 0.1, stemBottom - bowlBottom, gold);
  poly(c, [[cx - w * 0.28, stemBottom], [cx + w * 0.28, stemBottom], [cx + w * 0.38, top + height * 0.86], [cx - w * 0.38, top + height * 0.86]], gold);
  rect(c, cx - w * 0.44, top + height * 0.86, w * 0.88, height * 0.14, "#3A2A08");
  c.body.push(
    `<path d="M ${n(cx - w * 0.36)} ${n(top + height * 0.04)} C ${n(cx - w * 0.34)} ${n(top + height * 0.24)} ${n(cx - w * 0.18)} ${n(top + height * 0.4)} ${n(cx - w * 0.08)} ${n(top + height * 0.44)}" fill="none" stroke="#FFFFFF" stroke-opacity="0.55" stroke-width="${n(height * 0.012)}"/>`,
  );
}

type Renderer = (c: Ctx) => void;

const RENDERERS: Record<PosterTheme, Renderer> = {
  SPLIT_PANEL_CHIAROSCURO: (c) => {
    const { W, H, A, B } = c;
    const col = W / 5;
    rect(c, 0, 0, W, H, "#050A18");
    for (const [x0, base] of [[0, A], [3 * col, B]] as Array<[number, string]>) {
      rect(c, x0, 0, 2 * col, H, linear(c, [[0, light(base, 0.12)], [0.35, base], [0.7, dark(base, 0.6)], [1, "#05070D"]]));
      for (let i = 0; i < 9; i++) {
        const x = x0 + c.rnd() * 2 * col;
        const y = c.rnd() * H * 0.55;
        const len = H * (0.25 + c.rnd() * 0.4);
        const wdt = 12 + c.rnd() * 60;
        const dx = 60 + c.rnd() * 120;
        poly(c, [[x, y], [x + wdt, y], [x + wdt - dx, y + len], [x - dx, y + len]], dark(base, 0.8), `opacity="${n(0.25 + c.rnd() * 0.3)}"`);
      }
    }
    rect(c, 2 * col, 0, col, H, linear(c, [[0, "#0B1530"], [0.7, "#070E22"], [1, "#04070F"]]));
    rect(c, 2 * col, 0, col, H, linear(c, [[0, "#000000", 0.55], [0.18, "#000000", 0], [0.82, "#000000", 0], [1, "#000000", 0.55]], 0, 0, 1, 0));
    for (let i = 1; i < 5; i++) rect(c, i * col - 1.5, 0, 3, H * 0.72, "#000000", 'opacity="0.45"');
    rect(c, 0, 0, W, H, radial(c, [[0, "#FFFFFF", 0.18], [1, "#FFFFFF", 0]], 0.5, 0.0, 0.7));
    // night venue aerial
    rect(c, 0, H * 0.72, W, H * 0.28, linear(c, [[0, "#03060C", 0.2], [0.25, "#03060C"], [1, "#020409"]]));
    cityLights(c, H * 0.76, H, 160);
    ellipse(c, W / 2, H * 0.875, W * 0.34, H * 0.075, "#0D1722", 'stroke="#1D2B3A" stroke-width="4"');
    ellipse(c, W / 2, H * 0.875, W * 0.2, H * 0.042, "#1E6B3A", `filter="${blur(c, 3)}" opacity="0.9"`);
    for (const [fx, fy] of [[0.18, 0.82], [0.82, 0.82], [0.2, 0.94], [0.8, 0.94]] as Array<[number, number]>) {
      circle(c, W * fx, H * fy, 26, "#FFF3D6", `opacity="0.35" filter="${blur(c, 10)}"`);
      circle(c, W * fx, H * fy, 4, "#FFFFFF");
    }
    // mist band
    rect(c, 0, H * 0.635, W, H * 0.1, linear(c, [[0, mixHex(A, "#FFFFFF", 0.6)], [0.5, "#DDE6F5"], [1, mixHex(B, "#FFFFFF", 0.6)]], 0, 0, 1, 0), `opacity="0.32" filter="${blur(c, 16)}"`);
    fadeBand(c, 0, H * 0.06, "#000000", 0.85, 0);
    vignette(c, 0.55);
    grain(c, 0.12);
  },
  SPLIT_GRUNGE_PROFILE: (c) => {
    const { W, H, A, B } = c;
    const seam: Array<[number, number]> = [];
    for (let y = 0; y <= H + 1; y += H / 28) seam.push([W / 2 + (c.rnd() - 0.5) * W * 0.04, y]);
    rect(c, 0, 0, W, H, A);
    poly(c, [...seam, [W, H], [W, 0]], B);
    rect(c, 0, 0, W / 2, H, radial(c, [[0, "#FFFFFF", 0.28], [1, "#FFFFFF", 0]], 0.1, 0.05, 0.9));
    rect(c, W / 2, 0, W / 2, H, radial(c, [[0, "#FFFFFF", 0.28], [1, "#FFFFFF", 0]], 0.9, 0.05, 0.9));
    const maskId = id(c, "m");
    c.defs.push(
      `<mask id="${maskId}"><rect width="${W}" height="${H}" fill="#FFFFFF"/><ellipse cx="${n(W / 2)}" cy="${n(H * 0.43)}" rx="${n(W * 0.13)}" ry="${n(H * 0.15)}" fill="#000000" filter="${blur(c, 30)}"/></mask>`,
    );
    rect(c, 0, 0, W, H, "#000000", `filter="${grungeFilter(c, 0.012, 3)}" opacity="0.55" mask="url(#${maskId})"`);
    rect(c, 0, 0, W, H, "#FFFFFF", `filter="${grungeFilter(c, 0.03, 8, 1.4)}" opacity="0.12" mask="url(#${maskId})"`);
    for (let i = 0; i < 16; i++) {
      const left = i % 2 === 0;
      let x = (left ? 0.05 : 0.55) * W + c.rnd() * 0.4 * W;
      let y = c.rnd() * H * 0.8;
      if (Math.abs(x - W / 2) < W * 0.12 && y > H * 0.28 && y < H * 0.58) y += H * 0.3;
      const pts: Array<[number, number]> = [[x, y]];
      for (let k = 0; k < 5; k++) {
        x += (c.rnd() - 0.5) * 50;
        y += 15 + c.rnd() * 35;
        pts.push([x, y]);
      }
      line(c, pts, "#000000", 1 + c.rnd() * 1.5, 'opacity="0.35"');
    }
    line(c, seam, "#000000", 12, `opacity="0.5" filter="${blur(c, 3)}"`);
    line(c, seam, "#FFFFFF", 2, 'opacity="0.55"');
    fadeBand(c, H * 0.72, H, "#000000", 0, 0.88);
    rect(c, 0, 0, W, H, radial(c, [[0, "#000000", 0.45], [1, "#000000", 0]], 0, 0, 0.25));
    rect(c, 0, 0, W, H, radial(c, [[0, "#000000", 0.45], [1, "#000000", 0]], 1, 0, 0.25));
    grain(c, 0.12);
  },
  MONOCHROME_FACEOFF: (c) => {
    const { W, H, A, B } = c;
    rect(c, 0, 0, W, H, linear(c, [[0, "#2D2D2D"], [0.6, "#1C1C1C"], [1, "#0E0E0E"]]));
    rect(c, 0, 0, W, H, radial(c, [[0, mixHex("#C8772E", A, 0.15), 0.6], [1, "#C8772E", 0]], 0, 0.4, 0.55));
    rect(c, 0, 0, W, H, radial(c, [[0, mixHex("#C8772E", B, 0.15), 0.6], [1, "#C8772E", 0]], 1, 0.4, 0.55));
    for (let i = 0; i < 6; i++) {
      ellipse(c, c.rnd() * W, H * (0.1 + c.rnd() * 0.5), W * (0.2 + c.rnd() * 0.25), H * (0.04 + c.rnd() * 0.05), "#A87B4F", `opacity="${n(0.1 + c.rnd() * 0.1)}" filter="${blur(c, 30)}"`);
    }
    rect(c, 0, 0, W, H, "#FFFFFF", `filter="${grungeFilter(c, 0.008, 5, 1.2)}" opacity="0.08"`);
    const tear = (edge: "l" | "r" | "t" | "b"): Array<[number, number]> => {
      const pts: Array<[number, number]> = [];
      const steps = 40;
      for (let i = 0; i <= steps; i++) {
        const t = i / steps;
        const d = (0.02 + c.rnd() * 0.035) * (edge === "l" || edge === "r" ? W : H);
        if (edge === "l") pts.push([d, t * H]);
        if (edge === "r") pts.push([W - d, t * H]);
        if (edge === "t") pts.push([t * W, d]);
        if (edge === "b") pts.push([t * W, H - d]);
      }
      if (edge === "l") return [[0, H], [0, 0], ...pts];
      if (edge === "r") return [[W, 0], [W, H], ...pts.reverse()];
      if (edge === "t") return [[0, 0], [W, 0], ...pts.reverse()];
      return [[W, H], [0, H], ...pts];
    };
    for (const e of ["l", "r", "t", "b"] as const) poly(c, tear(e), "#0A0A0A", 'stroke="#3A3A3A" stroke-width="1.5"');
    rect(c, W * 0.48, 0, W * 0.04, H, "#050505", `opacity="0.85" filter="${blur(c, 5)}"`);
    fadeBand(c, H * 0.64, H * 0.78, "#050505", 0, 0.95);
    rect(c, 0, H * 0.78, W, H * 0.22, "#040404", 'opacity="0.95"');
    ellipse(c, W / 2, H * 0.88, W * 0.5, H * 0.04, "#6B4A2A", `opacity="0.2" filter="${blur(c, 24)}"`);
    grain(c, 0.16);
  },
  EDITORIAL_CHESTERFIELD: (c) => {
    const { W, H, A, B } = c;
    rect(c, 0, 0, W, H, "#F2F0EC");
    rect(c, 0, 0, W, H, "#000000", `filter="${grungeFilter(c, 0.02, 4, 1.1)}" opacity="0.1"`);
    rect(c, 0, 0, W, H, "#6B655C", `filter="${grungeFilter(c, 0.09, 6, 1.4)}" opacity="0.08"`);
    rect(c, 0, 0, W, H, radial(c, [[0, "#FFFFFF", 0.5], [1, "#FFFFFF", 0]], 0.15, 0.05, 0.8));
    for (let i = 0; i < 7; i++) {
      let x = c.rnd() * W;
      let y = c.rnd() * H * 0.8;
      const pts: Array<[number, number]> = [[x, y]];
      for (let k = 0; k < 6; k++) {
        x += (c.rnd() - 0.5) * 70;
        y += 10 + c.rnd() * 30;
        pts.push([x, y]);
      }
      line(c, pts, "#B9B4AA", 1, 'opacity="0.6"');
    }
    rect(c, 0, H * 0.86, W, H * 0.14, linear(c, [[0, "#D8D4CD"], [1, "#C9C5BE"]]));
    rect(c, 0, H * 0.86, W, 3, "#BDB8AF");
    ellipse(c, W / 2, H * 0.945, W * 0.47, H * 0.018, "#000000", `opacity="0.28" filter="${blur(c, 10)}"`);
    const leather = (base: string) => linear(c, [[0, light(base, 0.12)], [0.5, base], [1, dark(base, 0.35)]]);
    const sofa = (x0: number, x1: number, base: string) => {
      rect(c, x0, H * 0.58, x1 - x0, H * 0.22, leather(base), 'rx="18"');
      rect(c, x0, H * 0.76, x1 - x0, H * 0.15, leather(dark(base, 0.08)), 'rx="14"');
    };
    sofa(W * 0.1, W * 0.5, A);
    sofa(W * 0.5, W * 0.9, B);
    for (const [x, base] of [[W * 0.04, A], [W * 0.86, B]] as Array<[number, string]>) {
      rect(c, x, H * 0.67, W * 0.1, H * 0.25, leather(dark(base, 0.05)), 'rx="20"');
      ellipse(c, x + W * 0.05, H * 0.675, W * 0.055, H * 0.022, light(base, 0.08));
    }
    for (let row = 0; row < 3; row++) {
      for (let k = 0; k < 15; k++) {
        const x = W * 0.13 + k * W * 0.053 + (row % 2) * W * 0.026;
        if (x > W * 0.88) continue;
        const y = H * (0.61 + row * 0.05);
        circle(c, x, y, 3.2, "#000000", 'opacity="0.45"');
      }
    }
    rect(c, W * 0.1, H * 0.58, W * 0.8, H * 0.33, "#FFFFFF", `filter="${grungeFilter(c, 0.05, 9, 1.3)}" opacity="0.1"`);
    rect(c, W / 2 - 1.5, H * 0.58, 3, H * 0.33, "#000000", 'opacity="0.5"');
    for (const x of [0.12, 0.3, 0.7, 0.88]) rect(c, W * x - 6, H * 0.91, 12, H * 0.03, "#2A1C10");
    grain(c, 0.16);
  },
  WPAP_POP_ART: (c) => {
    const { W, H, A, A2, B, B2 } = c;
    rect(c, 0, 0, W, H, "#0A1430");
    const shades = (base: string, accent: string) => [light(base, 0.35), light(base, 0.15), base, dark(base, 0.25), dark(base, 0.5), accent];
    const facets = (x0: number, x1: number, colours: string[], cell: number) => {
      const cols = Math.ceil((x1 - x0) / cell);
      const rows = Math.ceil(H / cell);
      const pt = (i: number, j: number): [number, number] => [
        x0 + i * cell + (i > 0 && i < cols ? (c.rnd() - 0.5) * cell * 0.6 : 0),
        j * cell + (j > 0 && j < rows ? (c.rnd() - 0.5) * cell * 0.6 : 0),
      ];
      const grid: Array<Array<[number, number]>> = [];
      for (let i = 0; i <= cols; i++) {
        grid.push([]);
        for (let j = 0; j <= rows; j++) grid[i]!.push(pt(i, j));
      }
      for (let i = 0; i < cols; i++) {
        for (let j = 0; j < rows; j++) {
          const p00 = grid[i]![j]!, p10 = grid[i + 1]![j]!, p01 = grid[i]![j + 1]!, p11 = grid[i + 1]![j + 1]!;
          const pickC = () => colours[Math.floor(c.rnd() * (c.rnd() < 0.1 ? colours.length : colours.length - 1))]!;
          poly(c, [p00, p10, p11], pickC());
          poly(c, [p00, p11, p01], pickC());
        }
      }
    };
    facets(0, W * 0.5, shades(A, A2), W * 0.1);
    facets(W * 0.5, W, shades(B, B2), W * 0.1);
    facets(W * 0.36, W * 0.64, ["#0A1430", "#0E1B3D", "#13234B", "#081022"], W * 0.07);
    for (const x0 of [W * 0.37, W * 0.63]) {
      const pts: Array<[number, number]> = [];
      for (let k = 0; k <= 10; k++) pts.push([x0 + (k % 2 === 0 ? -1 : 1) * W * 0.025, (k / 10) * H]);
      line(c, pts, "#FFFFFF", 12);
    }
    cup(c, W / 2, H * 0.32, H * 0.42, true);
    poly(c, [[W * 0.3, 0], [W * 0.7, 0], [W * 0.5, H * 0.16]], "#081022");
    rect(c, 0, H * 0.86, W, H * 0.14, "#070D1C");
    grain(c, 0.06);
  },
  BROADCAST_CHEVRON: (c) => {
    const { W, H, A, B } = c;
    rect(c, 0, 0, W, H, linear(c, [[0, "#070A12"], [1, "#030407"]]));
    rect(c, 0, 0, W, H, radial(c, [[0, dark(A, 0.2), 0.55], [1, A, 0]], 0.15, 0.4, 0.6));
    rect(c, 0, 0, W, H, radial(c, [[0, dark(B, 0.2), 0.55], [1, B, 0]], 0.85, 0.4, 0.6));
    const chevron = (tipX: number, y: number, size: number, dir: 1 | -1, fill: string, op: number) => {
      const t = size * 0.32;
      const back = tipX - dir * size;
      const pts: Array<[number, number]> = [
        [back, y - size],
        [tipX, y],
        [back, y + size],
        [back - dir * t, y + size],
        [tipX - dir * t, y],
        [back - dir * t, y - size],
      ];
      poly(c, pts, fill, `opacity="${n(op)}" filter="${blur(c, 14)}"`);
      poly(c, pts, fill, `opacity="${n(op)}"`);
    };
    for (let i = 0; i < 6; i++) {
      const y = H * (0.1 + i * 0.1);
      const size = H * 0.06;
      chevron(W * (0.42 - i * 0.012), y, size, 1, light(A, 0.1), 0.9 - i * 0.1);
      chevron(W * (0.3 - i * 0.012), y, size * 0.9, 1, A, 0.5 - i * 0.05);
      chevron(W * (0.58 + i * 0.012), y, size, -1, light(B, 0.1), 0.9 - i * 0.1);
      chevron(W * (0.7 + i * 0.012), y, size * 0.9, -1, B, 0.5 - i * 0.05);
    }
    rect(c, W * 0.42, 0, W * 0.16, H, linear(c, [[0, A, 0], [0.4, A, 0.5], [0.5, "#FFFFFF", 0.7], [0.6, B, 0.5], [1, B, 0]], 0, 0, 1, 0), `filter="${blur(c, 22)}"`);
    rect(c, W * 0.492, 0, W * 0.016, H, "#FFFFFF", 'opacity="0.95"');
    for (let i = 0; i < 8; i++) {
      const x = W * (0.06 + i * 0.125);
      circle(c, x, H * 0.75, 24, "#FFF4DA", `opacity="0.35" filter="${blur(c, 12)}"`);
      circle(c, x, H * 0.75, 3, "#FFFFFF");
    }
    ellipse(c, W / 2, H * 0.8, W * 0.6, H * 0.06, "#B8C7B0", `opacity="0.18" filter="${blur(c, 30)}"`);
    fadeBand(c, H * 0.66, H, "#020305", 0, 0.94);
    grain(c, 0.1);
  },
  NEON_ENERGY_BEAM: (c) => {
    const { W, H, A, B } = c;
    rect(c, 0, 0, W, H, linear(c, [[0, "#0C0E13"], [0.7, "#07080B"], [1, "#030304"]]));
    rect(c, 0, H * 0.72, W, H * 0.28, linear(c, [[0, "#0E1016"], [1, "#030304"]]));
    // the beam's colour spilling into the studio: A haze on the left, B on the right
    rect(c, 0, 0, W, H, radial(c, [[0, A, 0.26], [0.6, A, 0.08], [1, A, 0]], 0.22, 0.42, 0.55));
    rect(c, 0, 0, W, H, radial(c, [[0, B, 0.26], [0.6, B, 0.08], [1, B, 0]], 0.78, 0.42, 0.55));
    const beamGrad = linear(c, [[0, A, 0], [0.42, A, 0.9], [0.5, "#FFFFFF", 1], [0.58, B, 0.9], [1, B, 0]], 0, 0, 1, 0);
    rect(c, W * 0.38, 0, W * 0.24, H * 0.8, beamGrad, `opacity="0.5" filter="${blur(c, 40)}"`);
    rect(c, W * 0.465, 0, W * 0.07, H * 0.8, beamGrad, `filter="${blur(c, 8)}"`);
    rect(c, W * 0.496, 0, W * 0.008, H * 0.8, "#FFFFFF");
    rect(c, W * 0.44, H * 0.8, W * 0.12, H * 0.16, beamGrad, `opacity="0.3" filter="${blur(c, 20)}"`);
    const bolt: Array<[number, number]> = [];
    for (let k = 0; k <= 30; k++) bolt.push([W / 2 + (c.rnd() - 0.5) * W * 0.03, (k / 30) * H * 0.8]);
    line(c, bolt, "#FFFFFF", 2, 'opacity="0.8"');
    for (let i = 0; i < 90; i++) {
      const side = c.rnd() < 0.5 ? -1 : 1;
      const x = W / 2 + side * c.rnd() * W * 0.22;
      const y = H * (0.1 + c.rnd() * 0.7);
      const col = side < 0 ? light(A, 0.3) : light(B, 0.3);
      circle(c, x, y, 0.8 + c.rnd() * 2.4, col, `opacity="${n(0.4 + c.rnd() * 0.6)}"`);
    }
    const metal = linear(c, [[0, "#2A2E36"], [0.5, "#8A919C"], [1, "#2A2E36"]], 0, 0, 1, 1);
    for (let i = 0; i < 3; i++) {
      const y = H * (0.2 + i * 0.2);
      poly(c, [[0, y], [W * 0.09, y + H * 0.05], [W * 0.09, y + H * 0.075], [0, y + H * 0.025]], metal, `stroke="${A}" stroke-width="2"`);
      poly(c, [[W, y], [W * 0.91, y + H * 0.05], [W * 0.91, y + H * 0.075], [W, y + H * 0.025]], metal, `stroke="${B}" stroke-width="2"`);
    }
    fadeBand(c, 0, H * 0.12, "#000000", 0.9, 0);
    fadeBand(c, H * 0.76, H, "#000000", 0, 0.75);
    grain(c, 0.1);
  },
  BOKEH_TIERED_COLLAGE: (c) => {
    const { W, H, A, A2, B, B2 } = c;
    rect(c, 0, 0, W, H, linear(c, [[0, "#06080F"], [1, "#0B0F1C"]]));
    const tiers: Array<[number, number, number, number, number]> = [
      [90, 6, 18, 0.18, 0],
      [40, 20, 50, 0.22, 4],
      [14, 60, 130, 0.16, 10],
    ];
    for (const [count, r0, r1, op, sd] of tiers) {
      const f = sd > 0 ? blur(c, sd) : "";
      for (let i = 0; i < count; i++) {
        const left = i % 2 === 0;
        const x = (left ? 0 : W / 2) + c.rnd() * (W / 2);
        const y = c.rnd() * H * 0.85;
        const palette = left ? [A, light(A, 0.3), A2, "#FFE9C2"] : [B, light(B, 0.3), B2, "#FFE9C2"];
        const col = palette[Math.floor(c.rnd() * palette.length)]!;
        const r = r0 + c.rnd() * (r1 - r0);
        circle(c, x, y, r, col, `opacity="${n(op + c.rnd() * op)}"${f ? ` filter="${f}"` : ""}`);
        if (r > 30) circle(c, x, y, r, "none", `stroke="${col}" stroke-width="2" opacity="${n(op)}"`);
      }
    }
    rect(c, W * 0.3, 0, W * 0.4, H, "#FFFFFF", `opacity="0.05" filter="${blur(c, 40)}"`);
    fadeBand(c, H * 0.7, H, "#000000", 0, 0.9);
    grain(c, 0.1);
  },
  DIAGONAL_SIX_SLICE: (c) => {
    const { W, H, A, B } = c;
    rect(c, 0, 0, W, H, "#05070C");
    const sw = W / 6;
    const skew = W * 0.12;
    for (let i = 0; i < 6; i++) {
      const base = i < 3 ? A : B;
      const top = i * sw + skew / 2;
      const bottom = i * sw - skew / 2;
      const pts: Array<[number, number]> = [[top, 0], [top + sw, 0], [bottom + sw, H], [bottom, H]];
      poly(c, pts, linear(c, [[0, "#0B0E16"], [1, "#05060A"]]));
      poly(c, pts, radial(c, [[0, light(base, 0.1), 0.8], [0.6, base, 0.35], [1, base, 0]], 0.5, 0.3, 0.6));
    }
    rect(c, 0, 0, W, H, "#FFFFFF", `filter="${grungeFilter(c, 0.04, 12, 1.2)}" opacity="0.05"`);
    for (let i = 1; i < 6; i++) {
      const top = i * sw + skew / 2;
      const bottom = i * sw - skew / 2;
      const t = W * 0.007;
      poly(c, [[top - t, 0], [top + t, 0], [bottom + t, H], [bottom - t, H]], "#FFFFFF", 'opacity="0.95"');
    }
    fadeBand(c, H * 0.6, H * 0.84, "#000000", 0, 0.7);
    rect(c, 0, H * 0.84, W, H * 0.16, "#04060A", 'opacity="0.9"');
    grain(c, 0.1);
  },
  ARENA_SPOTLIGHT_DUEL: (c) => {
    const { W, H, A, B } = c;
    rect(c, 0, 0, W, H, linear(c, [[0, "#040507"], [0.7, "#07090D"], [1, "#0A0C10"]]));
    rect(c, 0, H * 0.72, W, H * 0.28, linear(c, [[0, "#11141A"], [1, "#050607"]]));
    rect(c, 0, 0, W, H, radial(c, [[0, A, 0.3], [1, A, 0]], 0.2, 0.5, 0.45));
    rect(c, 0, 0, W, H, radial(c, [[0, B, 0.3], [1, B, 0]], 0.8, 0.5, 0.45));
    for (const cx of [0.28, 0.72]) {
      const x = W * cx;
      const beam = linear(c, [[0, "#FFF4D6", 0.6], [1, "#F5D58A", 0.18]]);
      poly(c, [[x - W * 0.03, 0], [x + W * 0.03, 0], [x + W * 0.16, H * 0.8], [x - W * 0.16, H * 0.8]], beam, `filter="${blur(c, 14)}"`);
      poly(c, [[x - W * 0.012, 0], [x + W * 0.012, 0], [x + W * 0.07, H * 0.8], [x - W * 0.07, H * 0.8]], beam, `opacity="0.6" filter="${blur(c, 6)}"`);
      ellipse(c, x, H * 0.8, W * 0.2, H * 0.035, "#FFE9B8", `opacity="0.6" filter="${blur(c, 10)}"`);
      ellipse(c, x, H * 0.88, W * 0.14, H * 0.04, "#FFE9B8", `opacity="0.2" filter="${blur(c, 22)}"`);
    }
    rect(c, 0, 0, W, H, "#FFFFFF", `filter="${grungeFilter(c, 0.006, 21, 1.1)}" opacity="0.1"`);
    fadeBand(c, 0, H * 0.15, "#000000", 0.9, 0);
    grain(c, 0.1);
  },
  MATCHDAY_GLOW_SPLIT: (c) => {
    const { W, H, A, B } = c;
    rect(c, 0, 0, W, H, "#05070B");
    const softId = id(c, "s");
    c.defs.push(`<filter id="${softId}"><feGaussianBlur stdDeviation="3"/></filter>`);
    c.body.push(`<g filter="url(#${softId})">`);
    rect(c, 0, H * 0.25, W, H * 0.04, "#0A0D13");
    for (let i = 0; i < 6; i++) {
      const y = H * (0.3 + i * 0.065);
      const sag = H * 0.03;
      c.body.push(
        `<path d="M 0 ${n(y)} Q ${n(W / 2)} ${n(y + sag)} ${n(W)} ${n(y)} L ${n(W)} ${n(y + H * 0.06)} Q ${n(W / 2)} ${n(y + H * 0.06 + sag)} 0 ${n(y + H * 0.06)} Z" fill="${i % 2 ? "#0E131C" : "#121926"}"/>`,
      );
      for (let k = 0; k < 60; k++) {
        const x = c.rnd() * W;
        rect(c, x, y + H * 0.01 + c.rnd() * H * 0.04, 2, 2, "#AFC4E8", `opacity="${n(0.08 + c.rnd() * 0.15)}"`);
      }
    }
    rect(c, 0, H * 0.7, W, H * 0.1, linear(c, [[0, "#1A5E33"], [1, "#0E3A20"]]));
    rect(c, 0, H * 0.705, W, 2, "#E8F0E8", 'opacity="0.5"');
    c.body.push("</g>");
    for (let k = 0; k < 7; k++) {
      const x = W * (0.08 + k * 0.14);
      circle(c, x, H * 0.29, 40, "#FFF6DD", `opacity="0.3" filter="${blur(c, 18)}"`);
      circle(c, x, H * 0.29, 5, "#FFFFFF");
    }
    rect(c, 0, 0, W, H, radial(c, [[0, A, 0.75], [0.5, A, 0.3], [1, A, 0]], 0, 0.6, 0.75));
    rect(c, 0, 0, W, H, radial(c, [[0, B, 0.75], [0.5, B, 0.3], [1, B, 0]], 1, 0.6, 0.75));
    fadeBand(c, 0, H * 0.3, "#020304", 0.95, 0);
    fadeBand(c, H * 0.8, H, "#030406", 0, 0.7);
    grain(c, 0.1);
  },
  SCOREBOARD_DIAGONAL_BANNER: (c) => {
    const { W, H, A, B } = c;
    rect(c, 0, 0, W / 2, H, linear(c, [[0, light(A, 0.08)], [1, dark(A, 0.25)]]));
    rect(c, W / 2, 0, W / 2, H, linear(c, [[0, light(B, 0.08)], [1, dark(B, 0.25)]]));
    rect(c, W * 0.35, 0, W * 0.3, H, linear(c, [[0, A], [0.5, mixHex(A, B, 0.5)], [1, B]], 0, 0, 1, 0));
    rect(c, W * 0.35, 0, W * 0.3, H, linear(c, [[0, "#000000", 0], [0.5, "#000000", 0.35], [1, "#000000", 0]], 0, 0, 1, 0));
    poly(c, [[0, 0], [W * 0.1, 0], [W * 0.07, H], [0, H]], dark(A, 0.4));
    poly(c, [[W * 0.9, 0], [W, 0], [W, H], [W * 0.93, H]], dark(B, 0.4));
    line(c, [[W * 0.1, 0], [W * 0.07, H]], "#FFFFFF", 6, `opacity="0.45" filter="${blur(c, 4)}"`);
    line(c, [[W * 0.1, 0], [W * 0.07, H]], "#FFFFFF", 2, 'opacity="0.6"');
    line(c, [[W * 0.9, 0], [W * 0.93, H]], "#FFFFFF", 6, `opacity="0.45" filter="${blur(c, 4)}"`);
    line(c, [[W * 0.9, 0], [W * 0.93, H]], "#FFFFFF", 2, 'opacity="0.6"');
    poly(c, [[W * 0.2, 0], [W * 0.32, 0], [W * 0.26, H], [W * 0.14, H]], "#FFFFFF", 'opacity="0.05"');
    poly(c, [[W * 0.7, 0], [W * 0.82, 0], [W * 0.88, H], [W * 0.76, H]], "#FFFFFF", 'opacity="0.05"');
    grain(c, 0.08);
  },
  SCOREBOARD_TROPHY_GOAL_POPUP: (c) => {
    const { W, H } = c;
    rect(c, 0, 0, W, H, linear(c, [[0, "#000000"], [1, "#050403"]]));
    rect(c, W * 0.48, 0, W * 0.52, H, "#FFFFFF", `filter="${grungeFilter(c, 0.004, 17, 1.0)}" opacity="0.08"`);
    rect(c, 0, 0, W, H, radial(c, [[0, "#FFC85A", 0.45], [1, "#FFC85A", 0]], 0.75, 0.25, 0.22));
    poly(c, [[W * 0.7, 0], [W * 0.8, 0], [W * 0.92, H * 0.46], [W * 0.58, H * 0.46]], linear(c, [[0, "#FFD98A", 0.55], [1, "#FFD98A", 0.08]]), `filter="${blur(c, 18)}"`);
    cup(c, W * 0.75, H * 0.06, H * 0.38, false);
    for (let i = 0; i < 70; i++) {
      const x = W * (0.55 + c.rnd() * 0.43);
      const y = H * (0.05 + c.rnd() * 0.85);
      circle(c, x, y, 1 + c.rnd() * 2.2, c.rnd() < 0.5 ? "#FF9A3C" : "#FFC46B", `opacity="${n(0.35 + c.rnd() * 0.55)}"`);
    }
    circle(c, W * 0.75, H * 0.1, W * 0.035, "#FFFFFF", `opacity="0.55" filter="${blur(c, 12)}"`);
    ellipse(c, W * 0.75, H * 0.1, W * 0.25, H * 0.004, "#FFFFFF", `opacity="0.35" filter="${blur(c, 2)}"`);
    circle(c, W * 0.66, H * 0.2, W * 0.012, "#FFE2A8", 'opacity="0.18"');
    circle(c, W * 0.62, H * 0.26, W * 0.02, "#FFE2A8", 'opacity="0.1"');
    rect(c, 0, 0, W * 0.48, H, "#000000");
    rect(c, W * 0.48, 0, W * 0.03, H, linear(c, [[0, "#000000", 1], [1, "#000000", 0]], 0, 0, 1, 0));
    fadeBand(c, H * 0.5, H, "#000000", 0, 0.6);
    grain(c, 0.06);
  },
};

function hexOr(v: string | undefined, fallback: string): string {
  return normalizeHex(v) ?? fallback;
}

/** The SVG of a plate (exported for tests and previews). */
export function renderSvg(hints: ProceduralHints, width: number, height: number, seed: string): string {
  const c: Ctx = {
    W: width,
    H: height,
    A: hexOr(hints.colorA, "#C8102E"),
    A2: hexOr(hints.colorA2, "#FFFFFF"),
    B: hexOr(hints.colorB, "#0A3D91"),
    B2: hexOr(hints.colorB2, "#FFFFFF"),
    rnd: seededRandom(seed),
    defs: [],
    body: [],
    ids: 0,
  };
  RENDERERS[hints.theme](c);
  return `<svg xmlns="http://www.w3.org/2000/svg" width="${width}" height="${height}" viewBox="0 0 ${width} ${height}"><defs>${c.defs.join("")}</defs>${c.body.join("")}</svg>`;
}

/** Hints when a request carries none: the first two hex colours of the prompt on a broadcast layout. */
function fallbackHints(prompt: string): ProceduralHints {
  const hexes = prompt.match(/#[0-9A-Fa-f]{6}\b/g) ?? [];
  return {
    theme: "BROADCAST_CHEVRON",
    sport: "FOOTBALL",
    colorA: hexes[0] ?? "#C8102E",
    colorA2: "#FFFFFF",
    colorB: hexes[1] ?? "#0A3D91",
    colorB2: "#FFFFFF",
  };
}

export class ProceduralAdapter implements ImageGeneratorAdapter {
  readonly provider = "procedural" as const;
  readonly model = "procedural-svg-2";

  async generate(req: GenerateRequest): Promise<Buffer> {
    const size = PLATE_SIZES[req.aspectRatio].tv;
    const hints = req.hints ?? fallbackHints(req.prompt);
    const svg = renderSvg(hints, size.width, size.height, req.prompt);
    return sharp(Buffer.from(svg)).webp({ quality: 95, effort: 4 }).toBuffer();
  }
}
