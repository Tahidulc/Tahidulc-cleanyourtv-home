/**
 * The boards' faces and words on a canvas. The faces are the TV's own (overlays/src/fonts, OFL): Outfit (a variable
 * font: the boards set it at 620 to 900) and Inter for Swiss Minimalist; Vite bundles them from the repository, so
 * nothing is copied. Words are set as the TV's CompBug.lwords sets them: centred on their capitals' middle, with their
 * letter spacing, set smaller to fit their room (never under MIN_FIT of their size; past that let run), never cut.
 *
 * Everything is drawn into canvases of the main document (the Document PiP window only copies the finished frame), so
 * the faces are added to this document's fonts only.
 */

import outfitUrl from "../../../../overlays/src/fonts/outfit.ttf?url";
import inter500Url from "../../../../overlays/src/fonts/Inter-500.ttf?url";
import inter600Url from "../../../../overlays/src/fonts/Inter-600.ttf?url";
import { css } from "./colours";
import { fit } from "./geometry";

export type Face = "outfit" | "inter";

const FAMILY: Record<Face, string> = { outfit: "HF Outfit", inter: "HF Inter" };
const FALLBACK = 'system-ui, -apple-system, "Segoe UI", Roboto, Arial, sans-serif';

let ready: Promise<void> | null = null;
let loaded = false;

/** The faces loaded (once); resolves even when one doesn't (the fallback face draws then). */
export function loadFaces(): Promise<void> {
  if (!ready) {
    ready = (async () => {
      if (typeof FontFace === "undefined") return;
      const faces = [
        new FontFace(FAMILY.outfit, `url(${outfitUrl})`, { weight: "100 900" }),
        new FontFace(FAMILY.inter, `url(${inter500Url})`, { weight: "400 500" }),
        new FontFace(FAMILY.inter, `url(${inter600Url})`, { weight: "600 900" }),
      ];
      await Promise.all(
        faces.map((f) =>
          f
            .load()
            .then((x) => document.fonts.add(x))
            .catch(() => undefined),
        ),
      );
      loaded = true;
      caps.clear();
    })();
  }
  return ready;
}

export function facesLoaded(): boolean {
  return loaded;
}

/** The canvas font for a face, weight and size (px). */
export function font(face: Face, weight: number, size: number): string {
  return `${Math.round(weight)} ${Math.max(1, size).toFixed(2)}px "${FAMILY[face]}", ${FALLBACK}`;
}

const spacing = (ctx: CanvasRenderingContext2D, px: number) => {
  if ("letterSpacing" in ctx) (ctx as unknown as { letterSpacing: string }).letterSpacing = `${px.toFixed(2)}px`;
};

/** Words' width at size (letter spacing em of the size). */
export function measure(ctx: CanvasRenderingContext2D, s: string, size: number, face: Face, weight: number, em = 0): number {
  if (!s) return 0;
  ctx.font = font(face, weight, size);
  spacing(ctx, em * size);
  return ctx.measureText(s).width;
}

/** The capitals' height as a share of the size, measured once a face and weight. */
const caps = new Map<string, number>();
function capOf(ctx: CanvasRenderingContext2D, face: Face, weight: number): number {
  const k = `${face}|${weight}`;
  let c = caps.get(k);
  if (c === undefined) {
    ctx.font = font(face, weight, 100);
    spacing(ctx, 0);
    const m = ctx.measureText("H");
    c = m.actualBoundingBoxAscent > 0 ? m.actualBoundingBoxAscent / 100 : 0.7;
    caps.set(k, c);
  }
  return c;
}

/** The capitals' height at size. */
export function capHeight(ctx: CanvasRenderingContext2D, size: number, face: Face, weight: number): number {
  return capOf(ctx, face, weight) * size;
}

export interface WordsOpts {
  face?: Face;
  weight?: number;
  /** -1 from x, 0 centred on x, 1 up to x. */
  align?: -1 | 0 | 1;
  em?: number;
  /** A soft dark shadow under the words (0: none), its blur and drop in px. */
  shadow?: number;
  blur?: number;
  drop?: number;
}

/**
 * Words centred on cy (their capitals' middle), set smaller to fit maxW (0: any width); returns the width drawn.
 */
export function words(ctx: CanvasRenderingContext2D, s: string, x: number, cy: number, size: number, maxW: number, ink: number, o: WordsOpts = {}): number {
  if (!s || size <= 0) return 0;
  const face = o.face ?? "outfit";
  const weight = o.weight ?? 800;
  const em = o.em ?? 0;
  // the capitals' height first: measuring it the first time sets the context's font to its own
  const capK = capOf(ctx, face, weight);
  let w = measure(ctx, s, size, face, weight, em);
  if (maxW > 1 && w > maxW) {
    size = fit(size, w, maxW);
    w = measure(ctx, s, size, face, weight, em);
  }
  const cap = capK * size;
  const align = o.align ?? -1;
  const left = align < 0 ? x : align > 0 ? x - w : x - w / 2;
  ctx.textAlign = "left";
  ctx.textBaseline = "alphabetic";
  ctx.fillStyle = css(ink);
  if (o.shadow) {
    ctx.shadowColor = css(o.shadow);
    ctx.shadowBlur = o.blur ?? Math.max(1, size * 0.08);
    ctx.shadowOffsetY = o.drop ?? size * 0.04;
  }
  ctx.fillText(s, left, cy + cap / 2);
  if (o.shadow) {
    ctx.shadowColor = "transparent";
    ctx.shadowBlur = 0;
    ctx.shadowOffsetY = 0;
  }
  return w;
}

/** The size words are set at to fit their room (as words() sets them). */
export function fitted(ctx: CanvasRenderingContext2D, s: string, size: number, maxW: number, face: Face, weight: number, em = 0): number {
  const w = measure(ctx, s, size, face, weight, em);
  return maxW > 1 && w > maxW ? fit(size, w, maxW) : size;
}

/** The longest of several forms that fits room at size (a club's full name, its short name, its code), else the last. */
export function longestFitting(ctx: CanvasRenderingContext2D, forms: string[], size: number, room: number, face: Face, weight: number, em = 0): string {
  for (const f of forms) if (f && measure(ctx, f, size, face, weight, em) <= room) return f;
  return forms[forms.length - 1] ?? "";
}
