/**
 * Button sounds (Settings › General › Button sounds, on as Homefield comes), as the TV app's ButtonSound: the family's
 * own click (public/sfx/button-click, from overlays/assets/broadcast/sfx) as OK is pressed or something is clicked,
 * and their back sound as Back is. Only as a key goes down, never while it is held; the same sound twice within 80 ms
 * is one press, and a click straight after Back (or the other way) is the same press. Played through Web Audio at the
 * TV's gain, decoded once at the first press (Ogg, or AAC where the browser can't decode Ogg), so a playing channel is
 * never paused under them.
 */

import { settings } from "../data/settings";
import { isTextField, remoteKey, RemoteKey } from "./keys";

export const NONE = 0, CLICK = 1, BACK = 2;
const FILES = ["", "button-click", "button-back"];
const GAIN = 0.6;
const AGAIN_MS = 80;

let ctx: AudioContext | null = null;
const buffers: Array<AudioBuffer | null> = [null, null, null];
const loading: Array<Promise<void> | null> = [null, null, null];
const lastAt = [0, 0, 0];

/** Pure: what a remote key sounds as it goes down (repeat: held). OK clicks, Back has its own; the rest are silent. */
export function forKey(key: RemoteKey | null, repeat: boolean): number {
  if (repeat || !key) return NONE;
  return key === "ok" ? CLICK : key === "back" ? BACK : NONE;
}

async function load(which: number): Promise<void> {
  if (!ctx) return;
  for (const ext of ["ogg", "m4a"]) {
    try {
      const r = await fetch(`./sfx/${FILES[which]}.${ext}`);
      if (!r.ok) continue;
      buffers[which] = await ctx.decodeAudioData(await r.arrayBuffer());
      return;
    } catch {
      // this browser can't decode it: the next kind
    }
  }
}

/** CLICK or BACK now (nothing with the sounds off, or the same press again). */
export function play(which: number): void {
  if (which <= NONE || !settings.bool("general.buttonSounds")) return;
  const now = performance.now();
  if (now - lastAt[which] < AGAIN_MS) return;
  lastAt[which] = now;
  if (now - lastAt[which === CLICK ? BACK : CLICK] < AGAIN_MS) return;
  try {
    ctx ??= new AudioContext();
    if (ctx.state === "suspended") ctx.resume().catch(() => undefined);
  } catch {
    return;
  }
  const go = () => {
    const b = buffers[which];
    if (!b || !ctx) return;
    const src = ctx.createBufferSource();
    const g = ctx.createGain();
    g.gain.value = GAIN;
    src.buffer = b;
    src.connect(g).connect(ctx.destination);
    src.start();
  };
  if (buffers[which]) go();
  else {
    loading[which] ??= load(which);
    const asked = now;
    // One asked for while it loads still plays, if it comes soon (the TV's PENDING_MS).
    loading[which]!.then(() => performance.now() - asked < 600 && go());
  }
}

/** Every key and click of the page heard, before the screens have them. */
export function installSounds(): void {
  window.addEventListener(
    "keydown",
    // Through the key map, so a key given to OK or Back in Settings sounds as they do.
    (e) => play(forKey(remoteKey(e), e.repeat)),
    true,
  );
  window.addEventListener(
    "pointerdown",
    (e) => {
      if (e.button !== 0) return;
      const t = (e.target as HTMLElement).closest("button, a, [data-nav], [role=switch]");
      if (t && !isTextField(t)) play(CLICK);
    },
    true,
  );
}
