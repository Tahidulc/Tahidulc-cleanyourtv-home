/**
 * Pictures for the boards and pages: ESPN's crests, competition logos and players' headshots, loaded through the
 * server's /proxy (as every other picture is) once a session and kept, so a frame only draws what is loaded and a
 * picture that arrives later asks for one more frame. Drawn as ESPN serves them, never altered.
 */

import { viaProxy } from "../data/api";

interface Kept {
  img: HTMLImageElement;
  ok: boolean;
  failed: boolean;
  waiters: Array<(img: HTMLImageElement | null) => void>;
}

const kept = new Map<string, Kept>();
const MOST = 500;
const listeners = new Set<() => void>();
let arrived = 0;

/** How many pictures have arrived (a frame's key: one more arrived, draw again). */
export function pictures(): number {
  return arrived;
}

/** Told when any picture arrives (the overlay draws again). */
export function onPicture(fn: () => void): () => void {
  listeners.add(fn);
  return () => listeners.delete(fn);
}

function start(url: string): Kept {
  let k = kept.get(url);
  if (k) return k;
  const img = new Image();
  img.decoding = "async";
  k = { img, ok: false, failed: false, waiters: [] };
  const entry = k;
  img.onload = () => {
    entry.ok = img.naturalWidth > 0;
    entry.failed = !entry.ok;
    if (entry.ok) arrived++;
    for (const w of entry.waiters.splice(0)) w(entry.ok ? img : null);
    if (entry.ok) for (const fn of listeners) fn();
  };
  img.onerror = () => {
    entry.failed = true;
    for (const w of entry.waiters.splice(0)) w(null);
  };
  img.src = viaProxy(url);
  kept.set(url, k);
  while (kept.size > MOST) kept.delete(kept.keys().next().value as string);
  return k;
}

/** The picture when loaded (null meanwhile: it is on its way, or failed). "" is null. */
export function picture(url: string | null | undefined): HTMLImageElement | null {
  if (!url) return null;
  const k = start(url);
  return k.ok ? k.img : null;
}

/** Whether a picture failed (none at that address). */
export function pictureFailed(url: string): boolean {
  return !!kept.get(url)?.failed;
}

/** The picture once loaded, null when it fails or takes longer than ms. */
export function loaded(url: string, ms = 8000): Promise<HTMLImageElement | null> {
  if (!url) return Promise.resolve(null);
  const k = start(url);
  if (k.ok) return Promise.resolve(k.img);
  if (k.failed) return Promise.resolve(null);
  return new Promise((resolve) => {
    const t = window.setTimeout(() => resolve(null), ms);
    k.waiters.push((img) => {
      window.clearTimeout(t);
      resolve(img);
    });
  });
}
