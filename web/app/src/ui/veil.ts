/**
 * The veil behind a playing trailer, for a film's or a show's page (tvapp TrailerVeil): everything on the page but the
 * trailer blurred (about 24 design px) and dimmed to 72 %, the trailer's window lifting to 1.06 of its size over a soft
 * shadow, in and out over the trailer's fade (320 ms, quick to start, settling softly), from wherever it was.
 *
 *   const v = veil(behind, trailer)   behind: what blurs (an element or several, never one holding the trailer: a
 *                                     blur takes in all it holds); trailer: what lifts out of it
 *   v.set(true)                       as the trailer starts playing; v.set(false) as it stops or the remote moves on
 *   v.destroy()                       as the page goes
 *
 * Settings › Appearance › Home › Blur behind trailer off: the page stays sharp (the trailer still lifts). Settings ›
 * Appearance › Performance › Light: dimmed, not blurred, and nothing moves (styles.css, "the trailer's veil").
 */

import { settings } from "../data/settings";

export interface Veil {
  set(on: boolean): void;
  destroy(): void;
}

export function veil(behind: HTMLElement | HTMLElement[], trailer?: HTMLElement | null): Veil {
  const els = Array.isArray(behind) ? behind : [behind];
  for (const el of els) el.classList.add("veil-behind");
  trailer?.classList.add("veil-lift");
  const set = (on: boolean) => {
    const blur = on && settings.bool("home.trailerBlur");
    for (const el of els) el.classList.toggle("veiled", blur);
    trailer?.classList.toggle("lifted", on);
  };
  return {
    set,
    destroy() {
      set(false);
      for (const el of els) el.classList.remove("veil-behind", "veiled");
      trailer?.classList.remove("veil-lift", "lifted");
    },
  };
}
