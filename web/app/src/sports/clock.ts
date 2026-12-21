/**
 * The scoreboard's game as the picture shows it, the TV app's sums (tvapp sports/BoardClock.java, InStep.java,
 * overlays PreKick.java), pure for the tests:
 *
 * - A playlist's stream runs behind the real game (often 30 s to a minute), so every reading of the game is kept with
 *   when it came (Line), and the board shows the one the channel's picture has reached: the latest no later than now
 *   less the channel's delay. The delay is kept per channel ("It's just happened" sets it from the latest change, or
 *   it is nudged by 5 s); a channel never set takes the last one set on any, else a minute.
 * - The clock counts on in minutes and seconds from when its minute was first seen ("67:23"), never stepping back by a
 *   little, through the minutes added ("92:15"), with the minutes the fourth official put up beside it ("+4") from the
 *   half's last minute.
 * - Before kick-off its countdown ("17:42", "1:45 h") with KICK-OFF IN beside Homefield's mark.
 */

import type { BoardPrefs, GameState } from "../../../shared/sports";

// ---- InStep: what came in, held back ----------------------------------------------------------------------------------

export const MAX_DELAY_S = 180;
export const STEP_S = 5;
/** What a channel never lined up waits (InStep.DEFAULT_S). */
export const DEFAULT_S = 60;
/** An event's news is the reference for "It's just happened" for this long. */
export const CALIBRATE_WITHIN = 5 * 60_000;
/** What came in is kept this long (the longest delay, and some). */
export const KEEP_MS = (MAX_DELAY_S + 60) * 1000;

export function clampDelay(s: number): number {
  return Math.max(0, Math.min(MAX_DELAY_S, Math.round(s)));
}

/** A channel's delay behind the real game, seconds: its own, else the last set on any (usualDelay). */
export function delayFor(p: Pick<BoardPrefs, "delays" | "usualDelay">, channelKey: string): number {
  if (!channelKey) return 0;
  const own = p.delays[channelKey];
  return clampDelay(typeof own === "number" ? own : p.usualDelay);
}

/** The delay "It's just happened" sets, pressed at now for an event whose news came at eventAt; -1 none recent enough. */
export function calibrated(eventAt: number, now: number): number {
  if (eventAt <= 0 || now < eventAt || now - eventAt > CALIBRATE_WITHIN) return -1;
  return clampDelay((now - eventAt) / 1000);
}

/** "In step · 45 s behind live", or "Live, no delay". */
export function delayWords(s: number): string {
  return s <= 0 ? "Live, no delay" : `In step · ${s} s behind live`;
}

/**
 * A game's states as they came, each with when it came, so what is shown is the latest the picture has reached
 * (InStep.Line): the one that came no later than now less the delay; the oldest kept when none is that old yet.
 */
export class Line<T> {
  private at: number[] = [];
  private states: T[] = [];
  private keys: string[] = [];
  /** When the latest state that differed from the one before it came (a goal, a card, the kick-off), 0 none. */
  lastChange = 0;

  add(t: number, state: T, key: string): void {
    if (this.at.length && t < this.at[this.at.length - 1]) return;
    if (this.keys.length && this.keys[this.keys.length - 1] !== key) this.lastChange = t;
    this.at.push(t);
    this.states.push(state);
    this.keys.push(key);
    while (this.at.length > 1 && t - this.at[0] > KEEP_MS && t - this.at[1] > KEEP_MS) {
      this.at.shift();
      this.states.shift();
      this.keys.shift();
    }
  }

  private index(now: number, delayS: number): number {
    if (!this.states.length) return -1;
    const until = now - Math.max(0, delayS) * 1000;
    let found = 0;
    for (let i = 0; i < this.at.length; i++) if (this.at[i] <= until) found = i;
    return found;
  }

  /** The state the picture shows at now with delayS of delay; null when none came. */
  shown(now: number, delayS: number): T | null {
    const i = this.index(now, delayS);
    return i < 0 ? null : this.states[i];
  }

  /** When the state shown at now came; 0 when none. */
  cameAt(now: number, delayS: number): number {
    const i = this.index(now, delayS);
    return i < 0 ? 0 : this.at[i];
  }

  latest(): T | null {
    return this.states.length ? this.states[this.states.length - 1] : null;
  }

  get size(): number {
    return this.states.length;
  }

  clear(): void {
    this.at = [];
    this.states = [];
    this.keys = [];
    this.lastChange = 0;
  }
}

// ---- the clock (BoardClock) -------------------------------------------------------------------------------------------

/** One reading of a game's clock, and when that clock was first seen (ESPN's moves a minute at a time). */
export interface Reading {
  seen: number;
  state: GameState;
  halftime: boolean;
  /** ESPN's clock in seconds (the start of the minute being played), 0 none. */
  clockSec: number;
  /** ESPN's minute in words ("67'", "45'+2'"). */
  detail: string;
  since: number;
}

/** A reading's since carried on from the one before while its clock has not moved. */
export function carry(prev: Reading | null, r: Reading): Reading {
  if (prev && prev.state === r.state && prev.halftime === r.halftime && prev.clockSec === r.clockSec && minuteOf(prev.detail) === minuteOf(r.detail)) {
    return { ...r, since: prev.since };
  }
  return r;
}

/** The minute in ESPN's words, the minutes added counted ("45'+2'": 47); 0 none. */
export function minuteOf(detail: string): number {
  const m = /(\d+)'?\s*(?:\+\s*(\d+))?/.exec(detail ?? "");
  return m ? Number(m[1]) + (m[2] ? Number(m[2]) : 0) : 0;
}

/** The minute before any minutes added ("45'+2'": 45); 0 none. */
export function firstMinute(detail: string): number {
  const m = /(\d+)/.exec(detail ?? "");
  return m ? Number(m[1]) : 0;
}

/** The minute a clock shows ("67:23": 67); -1 none ("HT", ""). */
export function minuteOfClock(clock: string): number {
  const i = (clock ?? "").indexOf(":");
  if (i <= 0) return -1;
  const n = Number(clock.slice(0, i).trim());
  return Number.isFinite(n) ? n : -1;
}

/** The clock's seconds from a reading at screenNow (-1 none), counted on from when it was first seen. */
export function clockSecs(r: Reading | null, screenNow: number): number {
  if (!r || r.state !== "in" || r.halftime) return -1;
  const secs = Math.max(r.clockSec, (minuteOf(r.detail) - 1) * 60);
  if (secs <= 0) return -1;
  return secs + Math.max(0, Math.floor((screenNow - r.since) / 1000));
}

/** The clock to show: the later of what is said and the one running on, unless the running one is 30 s or more ahead. */
export function steadied(said: number, running: number): number {
  if (running < 0 || said >= running || running - said >= 30) return said;
  return running;
}

/** The clock as last shown, so it counts on from there and never steps back by a little in the same half. */
export class Steady {
  private key: string | null = null;
  private secs = 0;
  private at = 0;

  shown(id: string, detail: string, said: number, now: number): number {
    const first = firstMinute(detail);
    const period = first > 0 ? (first <= 45 ? 1 : first <= 90 ? 2 : first <= 105 ? 3 : 4) : periodOfSecs(said);
    const k = `${id}|${period}`;
    const running = k === this.key ? this.secs + (now - this.at) / 1000 : -1;
    const out = steadied(said, running);
    this.key = k;
    this.secs = out;
    this.at = now;
    return out;
  }

  reset(): void {
    this.key = null;
  }
}

/** "67:23", running on through the minutes added ("92:15"). */
export function clockWords(total: number): string {
  const whole = Math.max(0, Math.floor(total));
  return `${String(Math.floor(whole / 60)).padStart(2, "0")}:${String(whole % 60).padStart(2, "0")}`;
}

export function periodOfSecs(secs: number): number {
  return secs < 45 * 60 ? 1 : secs < 90 * 60 ? 2 : secs < 105 * 60 ? 3 : 4;
}

/** The most a half's added time is taken to run on; minutes past it still taken as that half's (a referee playing on). */
const MOST_ADDED = 10;
const LATE = 5;

/** The half a clock is in (1, 2, extra time's 3 and 4), by ESPN's minute unless the clock is well past that half. */
export function periodOf(clock: string, detail: string): number {
  const m = minuteOfClock(clock);
  const first = firstMinute(detail);
  const byClock = m < 0 || m < 45 ? 1 : m < 90 ? 2 : m < 105 ? 3 : 4;
  if (first <= 0) return byClock;
  const byDetail = first <= 45 ? 1 : first <= 90 ? 2 : first <= 105 ? 3 : 4;
  const end = [45, 90, 105, 120][byDetail - 1];
  return m >= 0 && byClock > byDetail && m > end + MOST_ADDED ? byClock : byDetail;
}

/** "+4" beside the clock from the half's last minute, once put up (announced: each half's, -1 not yet); "" none. */
export function addedWords(clock: string, detail: string, announced: number[]): string {
  const m = minuteOfClock(clock);
  if (m < 0) return "";
  const period = periodOf(clock, detail);
  const end = [45, 90, 105, 120][period - 1];
  if (m < end - 1 || period > announced.length) return "";
  const n = announced[period - 1];
  if (!(n > 0) || m > end + n + LATE) return "";
  return `+${n}`;
}

/** Whether a clock is in its half's added time (Sky Ribbon's clock cap goes red). */
export function inAddedTime(clock: string, detail: string): boolean {
  const m = minuteOfClock(clock);
  if (m < 0) return false;
  const end = [45, 90, 105, 120][periodOf(clock, detail) - 1];
  return m >= end && m <= end + MOST_ADDED;
}

// ---- when the board is up -------------------------------------------------------------------------------------------

/** Up before kick-off, half time shown before it rests, full time shown, and the game let go after full time. */
export const PRE_MS = 20 * 60_000;
export const HT_SHOWN_MS = 20_000;
export const FT_SHOWN_MS = 50_000;
export const AFTER_FT_MS = 10 * 60_000;
export const LATE_MS = 15 * 60_000;

export type Phase = "away" | "pre" | "up" | "rest";

/** What the board does for a game (BoardClock.phase); sinceHt/sinceFt how long the screen has shown them (-1 not). */
export function phase(r: Reading | null, kickoff: number, now: number, sinceHt: number, sinceFt: number, busy: boolean): Phase {
  if (!r || r.state === "pre") return kickoff > 0 && kickoff - now <= PRE_MS && now - kickoff <= LATE_MS ? "pre" : "away";
  if (r.state === "post") {
    if (sinceFt >= 0 && sinceFt > AFTER_FT_MS) return "away";
    return sinceFt >= 0 && sinceFt > FT_SHOWN_MS && !busy ? "rest" : "up";
  }
  if (r.halftime) return sinceHt >= 0 && sinceHt > HT_SHOWN_MS && !busy ? "rest" : "up";
  return "up";
}

// ---- before kick-off (PreKick) -----------------------------------------------------------------------------------------

export const KICK_IN = "KICK-OFF IN";
export const KICK = "KICK-OFF";

/** The time to kick-off: "12:34", "0:05", "1:45 h"; "0:00" at or past nought (rounded up). */
export function countdown(ms: number): string {
  if (ms <= 0) return "0:00";
  const s = Math.ceil(ms / 1000);
  if (s >= 3600) {
    const m = Math.ceil(s / 60);
    return `${Math.floor(m / 60)}:${String(m % 60).padStart(2, "0")} h`;
  }
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, "0")}`;
}

const BEAT_MS = 1200;

/** KICK-OFF's brightness since its pulse began (1 bright, down to 0.55 and back each beat). */
export function pulse(since: number): number {
  if (since < 0) return 1;
  return 0.775 + 0.225 * Math.cos((2 * Math.PI * (since % BEAT_MS)) / BEAT_MS);
}

/** Which side scored between two scores ("1–0" to "1–1": "away"), "" neither. */
export function goalSide(beforeHome: number, beforeAway: number, home: number, away: number): "home" | "away" | "" {
  return home > beforeHome ? "home" : away > beforeAway ? "away" : "";
}
