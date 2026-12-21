/**
 * The scoreboard's own short sounds (overlays Sfx): the TV's files from overlays/src/sfx, bundled by Vite and played
 * with Web Audio under the programme at the family's level (0.4, "too loud over the commentary"), never the same one
 * twice within 120 ms. A file the browser can't decode (Safari before 17 reads no Ogg) is played as a swish made here
 * instead, so a pop-up never comes in silent.
 *
 * Mixed (the default): Rush in and out for the pop-ups that stay up to be read (stats, line-ups, Coming up), the tab
 * swish for the quick ones (a goal, a card, a substitution, the minutes added). Or one for all: Rush, Matchday, Whoosh.
 */

import type { GoalSound, PopSound } from "../../../shared/sports";

const FILES = import.meta.glob(
  [
    "../../../../overlays/src/sfx/goal-*.ogg",
    "../../../../overlays/src/sfx/swish-tab.ogg",
    "../../../../overlays/src/sfx/score-swish.ogg",
    "../../../../overlays/src/sfx/rush-in.ogg",
    "../../../../overlays/src/sfx/rush-out.ogg",
    "../../../../overlays/src/sfx/matchday-in.ogg",
    "../../../../overlays/src/sfx/matchday-out.ogg",
    "../../../../overlays/src/sfx/poster-rush.ogg",
  ],
  { query: "?url", import: "default", eager: true },
) as Record<string, string>;

const URLS: Record<string, string> = {};
for (const [path, url] of Object.entries(FILES)) URLS[path.replace(/^.*\//, "").replace(/\.ogg$/, "")] = url;

export const SWISH = "swish-tab";
export const RUSH_IN = "rush-in";
export const RUSH_OUT = "rush-out";
export const MATCHDAY_IN = "matchday-in";
export const MATCHDAY_OUT = "matchday-out";
export const SCORE = "score-swish";
export const POSTER = "poster-rush";
/** The new score's swish's loudest moment (put on the new figure's pop), and the goal sounds' (on the GOAL band's). */
export const SCORE_PEAK_MS = 500;
export const GOAL_PEAK_MS = 650;
/** Every sound's level under the programme. */
export const LEVEL = 0.4;
const AGAIN_MS = 120;

/** The sound a pop-up plays as it comes in or goes out (Sfx.popSound): detailed, one that stays up to be read. */
export function popSound(setting: PopSound, detailed: boolean, comingIn: boolean): string {
  switch (setting) {
    case "whoosh": return SWISH;
    case "matchday": return comingIn ? MATCHDAY_IN : MATCHDAY_OUT;
    case "rush": return comingIn ? RUSH_IN : RUSH_OUT;
    default: return detailed ? (comingIn ? RUSH_IN : RUSH_OUT) : SWISH;
  }
}

/** The sounds a setting can play, to warm ahead of their first moment (Sfx.popWarm). */
export function popWarm(setting: PopSound): string[] {
  if (setting === "whoosh") return [SWISH];
  if (setting === "matchday") return [SWISH, MATCHDAY_IN, MATCHDAY_OUT];
  return [SWISH, RUSH_IN, RUSH_OUT];
}

export const POP_SOUND_NAMES: Record<PopSound, string> = { mixed: "Mixed", rush: "Rush for all", matchday: "Matchday for all", whoosh: "Whoosh for all" };
export const GOAL_SOUND_NAMES: Record<GoalSound, string> = {
  off: "Off", swoosh: "Your swoosh", roar: "Stadium roar", hit: "Broadcast hit", horn: "Goal horn", swish: "Swish and chime",
  drums: "Drum hit", stab: "Synth stab", boom: "Broadcast boom", rumble: "Swipe and rumble", sting: "Score sting",
};

/** A goal sound's file ("" for off). */
export function goalFile(key: GoalSound): string {
  return key === "off" ? "" : `goal-${key}`;
}

let ac: AudioContext | null = null;
const buffers = new Map<string, Promise<AudioBuffer | null>>();
const lastAt = new Map<string, number>();
/** Played sounds, newest last (the screenshots' and tests' check that a swish was heard). */
export const played: string[] = [];

function audio(): AudioContext | null {
  if (ac) return ac;
  const C = window.AudioContext ?? (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
  if (!C) return null;
  try {
    ac = new C();
  } catch {
    return null;
  }
  return ac;
}

/** A swish made here, for a file the browser can't read: noise swept through a resonant band, rising in or falling out. */
function madeSwish(c: BaseAudioContext, name: string): AudioBuffer {
  const out = /out$/.test(name);
  const long = /^goal-|^rush|^matchday|poster/.test(name);
  const dur = long ? 0.9 : 0.5;
  const sr = c.sampleRate;
  const n = Math.floor(dur * sr);
  const b = c.createBuffer(2, n, sr);
  const L = b.getChannelData(0);
  const R = b.getChannelData(1);
  let low = 0;
  let band = 0;
  let seed = 12345;
  const rnd = () => ((seed = (seed * 1103515245 + 12345) >>> 0) / 4294967296) * 2 - 1;
  for (let i = 0; i < n; i++) {
    const t = i / n;
    const sweep = out ? 1 - t : t;
    const f = 300 * Math.pow(7000 / 300, sweep);
    const k = 2 * Math.sin((Math.PI * Math.min(f, sr / 6)) / sr);
    const q = 0.35;
    const x = rnd();
    low += k * band;
    const high = x - low - q * band;
    band += k * high;
    const env = out ? Math.pow(1 - t, 1.6) * Math.min(1, t * 30) : Math.pow(t, 1.4) * Math.min(1, (1 - t) * 14);
    const v = band * env * 0.5;
    const pan = (out ? 1 - t : t) * 0.6 - 0.3;
    L[i] = v * (1 - pan);
    R[i] = v * (1 + pan);
  }
  return b;
}

function buffer(name: string): Promise<AudioBuffer | null> {
  let p = buffers.get(name);
  if (p) return p;
  const c = audio();
  if (!c) return Promise.resolve(null);
  const url = URLS[name];
  p = (async () => {
    if (url) {
      try {
        const r = await fetch(url);
        if (r.ok) {
          const data = await r.arrayBuffer();
          return await new Promise<AudioBuffer>((resolve, reject) => c.decodeAudioData(data, resolve, reject));
        }
      } catch {
        /* the made one below */
      }
    }
    return madeSwish(c, name);
  })();
  buffers.set(name, p);
  return p;
}

/** Fetch and decode sounds ahead of their first moment. */
export function warm(names: string[]): void {
  for (const n of names) if (n) void buffer(n);
}

/**
 * Plays a sound (by name) at gain (0 to 1) under the level, after delay ms, panned -1 left to 1 right. Asked for again
 * within 120 ms, the second is dropped.
 */
export function play(name: string, gain = 1, delayMs = 0, pan = 0): void {
  if (!name) return;
  const now = performance.now();
  if (now - (lastAt.get(name) ?? -1e9) < AGAIN_MS) return;
  lastAt.set(name, now);
  played.push(name);
  if (played.length > 50) played.shift();
  const c = audio();
  if (!c) return;
  if (c.state === "suspended") void c.resume().catch(() => undefined);
  const at = c.currentTime + Math.max(0, delayMs) / 1000;
  void buffer(name).then((b) => {
    if (!b) return;
    const src = c.createBufferSource();
    src.buffer = b;
    const g = c.createGain();
    g.gain.value = Math.max(0, Math.min(1, gain)) * LEVEL;
    let node: AudioNode = src.connect(g);
    if (pan && typeof c.createStereoPanner === "function") {
      const p = c.createStereoPanner();
      p.pan.value = Math.max(-1, Math.min(1, pan));
      node = node.connect(p);
    }
    node.connect(c.destination);
    src.start(Math.max(at, c.currentTime));
  });
}

/** Whether a sound's own file is bundled (else the made swish plays). */
export function bundled(name: string): boolean {
  return !!URLS[name];
}
