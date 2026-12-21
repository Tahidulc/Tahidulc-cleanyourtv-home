/**
 * The scoreboard over live TV (the TV's BoardLayer with BoardClock, InStep, PopUps, PreStrip, LineupsBar, MatchGfx and
 * ComingUpCollage): the game on the channel playing, found by the server (/api/sports/channel/<key>), read again every
 * 15 seconds while it matters (/api/sports/game), and shown in step with the picture: every reading kept with when it
 * came (InStep's Line), and the one the picture has reached shown, the channel's delay behind the real game (60 s
 * unless set; "It's just happened" sets it from the last change). The clock counts on a second at a time from ESPN's
 * minute (BoardClock), the minutes added come in their red tag, and what changes between two readings comes out of the
 * board as it happens on screen: a goal (the new figure rolls in, the goal sound and the score's swish), a red card
 * (it drops in beside the name), the minutes added, kick-off, half time and full time with their numbers, the stats
 * twice a game, and once a game Coming up's poster. Before kick-off the board counts down (KICK-OFF IN) with the strip
 * of facts under it and, once the line-ups are in, LINE-UPS IN (OK or a click opens them).
 *
 * Drawn on one canvas over the picture wherever the video is: the player's stage, the mini player, or the Document
 * picture-in-picture window (drawn here and copied there, with that window's frames and timers so it carries on while
 * this one is hidden). The browser's own picture-in-picture (Safari, Firefox) shows the video alone.
 *
 * Kind to playback: nothing is drawn while nothing changes (once a second for the clock); the boards' grounds are made
 * once a size (board.ts); animations ask for frames only while they run.
 */

import type { BoardPrefs, GameState, MatchEvent, Moment, SportsGame, Summary } from "../../../shared/sports";
import { live } from "../player/live";
import type { RemoteKey } from "../ui/keys";
import { boardSettings, sportsApi } from "./api";
import { type BoardData, canvas, ctx2d, isBar, type Painter, painterFor, stripLook, tallOf } from "./board";
import {
  addedWords, calibrated, carry, clampDelay, clockSecs, clockWords, countdown, delayFor, inAddedTime, KICK_IN, Line, minuteOfClock, phase, type Phase,
  pulse, type Reading, Steady,
} from "./clock";
import { hex } from "./colours";
import { pictureBox, popPlace, type PopPlaceName, type Rect, SAFE } from "./geometry";
import {
  type BreakCard, breakSize, drawBreak, drawLineups, drawPoster, drawPreStrip, drawQuick, lineupPages, type LineupsPage, POSTER_RATIO,
  type PosterView, type PreStripView, type Quick, quickWidth, preWidth, type SideView, whenWords,
} from "./gfx";
import { loaded, onPicture, picture, pictures } from "./images";
import * as sfx from "./sfx";
import { loadFaces } from "./text";

/** One reading of the game, as the picture will show it once it gets there. */
interface Snap {
  state: GameState;
  detail: string;
  halftime: boolean;
  clock: number;
  hs: number;
  as: number;
  homeReds: number;
  awayReds: number;
  goals: Moment[];
  reds: Moment[];
  added: number[];
  events: MatchEvent[];
  /** Read with the game's summary (its events, the minutes added). */
  summarised: boolean;
}

type PopKind = "quick" | "break" | "lineups" | "poster";

interface Pop {
  kind: PopKind;
  name: string;
  detailed: boolean;
  holdMs: number;
  quick?: Quick;
  card?: BreakCard;
  pages?: LineupsPage[];
  poster?: PosterView;
  start: number;
  closing: number;
}

const UNFOLD_MS = 420;
const IN_MS = 300;
const OUT_MS = 250;
const HOLD_MS = 6000;
const SLIDE = 0.55;
const PAGE_MS = 4000;
const BENCH_MS = 3500;
const TURN_MS = 380;
const POSTER_SH = 0.37;
const POSTER_SHOW_MS = 16_000;
const RISE = 26;
const GOAL_ROLL_AT = 900;
const GOAL_ROLL_MS = 600;
const RED_IN_MS = 250;
const FACT_MS = 8000;
const FACT_TURN_MS = 420;
const BREATH_MS = 1800;
const POLL_MS = 15_000;
const CHANNEL_MS = 60_000;

function sideOf(g: SportsGame, s: Summary | null, home: boolean): SideView {
  const t = home ? g.home : g.away;
  const kit = home ? s?.homeKit : s?.awayKit;
  return { code: t.abbr || t.name.slice(0, 3).toUpperCase(), name: t.name, full: t.full || t.name, kit: hex(kit || t.color, home ? 0xffc8102e : 0xff1d4fa3), crest: picture(t.logo), score: t.score };
}

function snapOf(g: SportsGame, s: Summary | null): Snap {
  return {
    state: g.state,
    detail: g.detail,
    halftime: g.halftime,
    clock: g.clock,
    hs: Number(g.home.score) || 0,
    as: Number(g.away.score) || 0,
    homeReds: g.reds.filter((r) => r.side === "home").length,
    awayReds: g.reds.filter((r) => r.side === "away").length,
    goals: g.goals,
    reds: g.reds,
    added: s?.added ?? [],
    events: s?.events ?? [],
    summarised: !!s,
  };
}

/** A board's words as a key (its pictures by whether they are there). */
function dataKey(d: BoardData | null): string {
  if (!d) return "";
  const { compLogo, homeCrest, awayCrest, ...rest } = d;
  return JSON.stringify(rest) + `|${!!compLogo}${!!homeCrest}${!!awayCrest}`;
}

const snapKey = (s: Snap) => `${s.state}|${s.halftime}|${s.hs}-${s.as}|${s.homeReds}-${s.awayReds}`;

/** A sample game for the settings' preview when no game is on (made-up clubs, no league named). */
export function sampleData(): BoardData {
  return {
    slug: "", comp: "Sample match", compLogo: null, home: "HOM", away: "AWY", homeName: "Home", awayName: "Away", homeFull: "Home Town", awayFull: "Away United",
    homeKit: 0xffc8102e, awayKit: 0xff1d4fa3, homeCrest: null, awayCrest: null, score: ["1", "0"], clock: "67:23", added: "", stoppage: false,
    homeReds: 0, awayReds: 1, redIn: [1, 1], preOn: false, pre: "", prePulse: 1, move: 0, moveAt: 1, before: null,
  };
}

class Overlay {
  private started = false;
  private prefs: BoardPrefs = boardSettings.value;
  private host: HTMLElement | null = null;
  private layer: HTMLDivElement | null = null;
  private view: HTMLCanvasElement | null = null;
  private hit: HTMLButtonElement | null = null;
  /** Drawn here (the main document's fonts) when the view is in another window's document. */
  private off: HTMLCanvasElement | null = null;
  private painter: Painter = painterFor("cyber_glass");
  private painterStyle = "";
  private tickWin: Window | null = null;
  private tickId = 0;
  private raf = 0;
  private rafWin: Window | null = null;
  private lastKey = "";

  private channelKey = "";
  private gameNow: SportsGame | null = null;
  private whyNow = "";
  private summary: Summary | null = null;
  private line = new Line<Snap>();
  private prev: Snap | null = null;
  private reading: Reading | null = null;
  private steady = new Steady();
  private pollTimer = 0;
  private channelTimer = 0;
  private asked = 0;

  private pops: Pop[] = [];
  private pop: Pop | null = null;
  private goalAt = 0;
  private goalSide: 0 | 1 | 2 = 0;
  private goalBefore: [string, string] | null = null;
  private redAt: [number, number] = [0, 0];
  private htAt = 0;
  private ftAt = 0;
  private preSince = 0;
  private factAt = 0;
  private statsShown = new Set<string>();
  private posterAsked = false;
  private lineupsAuto = false;
  private tab: Rect | null = null;
  private tabFocus = false;
  private lastPhase: Phase = "away";
  private frac = { w: 0.3, h: 0.12 };

  start(): void {
    if (this.started) return;
    this.started = true;
    void loadFaces().then(() => this.redraw());
    void boardSettings.load();
    this.prefs = boardSettings.value;
    boardSettings.on((p) => {
      const was = this.prefs;
      this.prefs = p;
      if (p.style !== was.style) this.painterStyle = "";
      if (p.popSound !== was.popSound) sfx.warm(sfx.popWarm(p.popSound));
      if (p.goalSound !== was.goalSound) sfx.warm([sfx.goalFile(p.goalSound)]);
      this.redraw();
    });
    live.on(() => this.onLive());
    onPicture(() => this.redraw());
    // the picture-in-picture window's timers end with it: this window checks where the video went
    window.setInterval(() => {
      if (live.video.parentElement !== this.host || (this.layer && !this.layer.isConnected)) this.follow();
    }, 1000);
    sfx.warm(sfx.popWarm(this.prefs.popSound));
    this.onLive();
  }

  // ---- what is on ----------------------------------------------------------------------------------------------------

  get game(): SportsGame | null {
    return this.gameNow;
  }
  get why(): string {
    return this.whyNow;
  }
  get channel(): string {
    return this.channelKey;
  }
  get delay(): number {
    return delayFor(this.prefs, this.channelKey);
  }

  private onLive(): void {
    const key = live.current?.key ?? "";
    if (key !== this.channelKey) {
      this.channelKey = key;
      this.reset();
      if (key) void this.findGame();
    }
    this.follow();
    this.redraw();
  }

  private reset(): void {
    this.gameNow = null;
    this.whyNow = "";
    this.summary = null;
    this.line.clear();
    this.prev = null;
    this.reading = null;
    this.steady.reset();
    this.pops = [];
    this.pop = null;
    this.goalAt = 0;
    this.goalSide = 0;
    this.redAt = [0, 0];
    this.htAt = 0;
    this.ftAt = 0;
    this.statsShown.clear();
    this.posterAsked = false;
    this.lineupsAuto = false;
    window.clearTimeout(this.pollTimer);
    window.clearTimeout(this.channelTimer);
  }

  private async findGame(): Promise<void> {
    const key = this.channelKey;
    const ask = ++this.asked;
    window.clearTimeout(this.channelTimer);
    try {
      const r = await sportsApi.channel(key);
      if (key !== this.channelKey || ask !== this.asked) return;
      const was = this.gameNow?.id;
      this.whyNow = r.why;
      if (r.game && r.game.sport === "soccer") {
        if (r.game.id !== was) {
          const keep = this.channelKey;
          this.reset();
          this.channelKey = keep;
          this.whyNow = r.why;
        }
        this.gameNow = r.game;
        this.add(r.game, this.summary);
        void this.poll();
      } else if (!r.game && was) {
        const keep = this.channelKey;
        this.reset();
        this.channelKey = keep;
        this.whyNow = r.why;
      }
    } catch {
      /* asked again in a minute */
    }
    if (key === this.channelKey) this.channelTimer = window.setTimeout(() => void this.findGame(), CHANNEL_MS);
    this.redraw();
  }

  /** The game and its summary again (fresh), while it is near or on. */
  private async poll(): Promise<void> {
    window.clearTimeout(this.pollTimer);
    const g = this.gameNow;
    if (!g) return;
    const id = g.id;
    try {
      const r = await sportsApi.game(g.league, g.id);
      if (this.gameNow?.id !== id) return;
      this.gameNow = { ...r.game, channels: r.game.channels?.length ? r.game.channels : g.channels };
      this.summary = r.summary;
      this.add(this.gameNow, r.summary);
      this.warmPictures();
    } catch {
      /* the next poll */
    }
    const now = Date.now();
    const near = g.state === "in" || (g.state === "pre" && g.kickoff - now < 45 * 60_000) || (g.state === "post" && now - this.ftSeen() < 15 * 60_000);
    this.pollTimer = window.setTimeout(() => void this.poll(), near ? POLL_MS : CHANNEL_MS);
  }

  private ftSeen(): number {
    return this.ftAt || Date.now();
  }

  private add(g: SportsGame, s: Summary | null): void {
    const snap = snapOf(g, s);
    this.line.add(Date.now(), snap, snapKey(snap));
    this.redraw();
  }

  private warmPictures(): void {
    const s = this.summary;
    if (!s) return;
    for (const p of [...s.home, ...s.away]) if (p.photo && p.starter) picture(p.photo);
  }

  /** The board's size as a share of the picture, as last drawn (the settings' corners). */
  fraction(): { w: number; h: number } {
    return this.frac;
  }

  /** The board's words now, for the settings' preview; null with no game. */
  previewData(): BoardData | null {
    if (!this.gameNow) return null;
    const now = Date.now();
    const ph = this.lastPhase === "pre" ? "pre" : "up";
    return this.boardData(now, ph, this.line.shown(now, this.delay));
  }

  // ---- the delay (InStep) ----------------------------------------------------------------------------------------------

  setDelay(s: number): void {
    if (!this.channelKey) return;
    const d = clampDelay(s);
    boardSettings.set({ delays: { ...this.prefs.delays, [this.channelKey]: d }, usualDelay: d });
  }

  /** "It's just happened": the delay from the last change to now; -1 when nothing changed in the last five minutes. */
  justHappened(): number {
    const d = calibrated(this.line.lastChange, Date.now());
    if (d >= 0) this.setDelay(d);
    return d;
  }

  // ---- where it draws --------------------------------------------------------------------------------------------------

  /** Follows the video into the player, the mini player or the picture-in-picture window. */
  private follow(): void {
    const host = live.video.parentElement;
    const usable = host && host.id !== "video-dock" ? host : null;
    if (usable === this.host && this.layer?.isConnected) return;
    this.host = usable;
    this.layer?.remove();
    this.layer = null;
    this.view = null;
    this.hit = null;
    this.lastKey = "";
    if (this.tickWin && this.tickId) this.tickWin.clearInterval(this.tickId);
    this.tickId = 0;
    if (!usable) return;
    const doc = usable.ownerDocument;
    const win = doc.defaultView ?? window;
    const layer = doc.createElement("div");
    layer.className = "sb-layer";
    layer.setAttribute("aria-hidden", "true");
    // Part of the picture, as a broadcaster's graphics are: just after the video, so the host's own controls and
    // banner (positioned later in the page) stay on top of it.
    Object.assign(layer.style, { position: "absolute", inset: "0", pointerEvents: "none", overflow: "hidden" });
    const view = doc.createElement("canvas");
    Object.assign(view.style, { position: "absolute", left: "0", top: "0", width: "100%", height: "100%" });
    const hit = doc.createElement("button");
    hit.type = "button";
    hit.title = "Line-ups";
    hit.setAttribute("aria-label", "Show the line-ups");
    Object.assign(hit.style, { position: "absolute", display: "none", pointerEvents: "auto", background: "transparent", border: "0", cursor: "pointer", padding: "0" });
    hit.addEventListener("click", (e) => {
      e.stopPropagation();
      this.openLineups();
    });
    layer.append(view, hit);
    if (win.getComputedStyle(usable).position === "static") usable.style.position = "relative";
    live.video.after(layer);
    this.layer = layer;
    this.view = view;
    this.hit = hit;
    this.tickWin = win;
    this.tickId = win.setInterval(() => this.tick(), 250);
    this.redraw();
  }

  private tick(): void {
    if (!this.layer?.isConnected || live.video.parentElement !== this.host) this.follow();
    this.redraw();
  }

  redraw(): void {
    if (!this.host || !this.view) {
      this.follow();
      if (!this.host || !this.view) return;
    }
    if (this.raf) return;
    const win = this.host.ownerDocument.defaultView ?? window;
    this.rafWin = win;
    this.raf = win.requestAnimationFrame(() => {
      this.raf = 0;
      this.frame();
    });
  }

  // ---- keys ------------------------------------------------------------------------------------------------------------

  /** The player's keys first: OK on LINE-UPS IN opens the line-ups, Back closes them. */
  key(k: RemoteKey): boolean {
    if (this.pop?.kind === "lineups" && k === "back") {
      this.close();
      return true;
    }
    if (this.tab && k === "ok") {
      this.openLineups();
      return true;
    }
    return false;
  }

  openLineups(): void {
    const g = this.gameNow;
    const s = this.summary;
    if (!g || !s || !s.home.length) return;
    if (this.pop?.kind === "lineups") return;
    const home = sideOf(g, s, true);
    const away = sideOf(g, s, false);
    const pages = lineupPages(home, away, s.home, s.away, s.homeFormation, s.awayFormation);
    if (!pages.length) return;
    for (const p of [...s.home, ...s.away]) if (p.photo) picture(p.photo);
    const hold = pages.reduce((a, p) => a + (p.line === 4 ? BENCH_MS : PAGE_MS), 0);
    // shown now, ahead of anything waiting
    if (this.pop) this.close();
    this.pops.unshift({ kind: "lineups", name: "lineups", detailed: true, holdMs: hold, pages, start: 0, closing: 0 });
    this.redraw();
  }

  /** A sample goal pop-out (the settings' preview of the pop-ups' place and sound). */
  previewPop(): void {
    const d = this.gameNow ? this.boardData(Date.now(), "up", null) : sampleData();
    const q: Quick = { kind: "goal", chip: "GOAL", main: "SAMPLE PLAYER", minute: "67'", sub: "", crest: d.homeCrest, kit: d.homeKit, score: `${d.home} 2–0 ${d.away}` };
    this.queue({ kind: "quick", name: "goal", detailed: false, holdMs: 3500, quick: q, start: 0, closing: 0 });
    this.sound(sfx.goalFile(this.prefs.goalSound));
  }

  /** A sound, when they are on and the programme isn't muted. */
  private sound(name: string, delayMs = 0): void {
    if (this.prefs.sounds && !live.muted) sfx.play(name, 1, delayMs);
  }

  private close(): void {
    if (this.pop && !this.pop.closing) {
      this.pop.closing = Date.now();
      this.sound(sfx.popSound(this.prefs.popSound, this.pop.detailed, false));
    }
    this.redraw();
  }

  private queue(p: Pop): void {
    if (this.pops.length < 8) this.pops.push(p);
    this.redraw();
  }

  // ---- what changed between two readings --------------------------------------------------------------------------------

  private changes(prev: Snap, s: Snap, g: SportsGame, now: number): void {
    const p = this.prefs;
    const home = sideOf(g, this.summary, true);
    const away = sideOf(g, this.summary, false);
    const scoreWords = `${home.code} ${s.hs}–${s.as} ${away.code}`;
    for (const [side, before, after] of [[1, prev.hs, s.hs], [2, prev.as, s.as]] as const) {
      if (after <= before) continue;
      const who = side === 1 ? "home" : "away";
      const goal = [...s.goals].reverse().find((x) => x.side === who);
      const t = side === 1 ? home : away;
      this.goalAt = now;
      this.goalSide = side;
      this.goalBefore = [String(prev.hs), String(prev.as)];
      const kind = goal?.kind === "pen" ? "PEN" : goal?.kind === "og" ? "OG" : "";
      this.queue({
        kind: "quick", name: "goal", detailed: false, holdMs: HOLD_MS,
        quick: { kind: "goal", chip: "GOAL", main: (goal?.player || t.name).toUpperCase(), minute: goal?.minute ?? "", sub: kind ? `(${kind})` : "", crest: t.crest, kit: t.kit, score: scoreWords },
        start: 0, closing: 0,
      });
      this.sound(sfx.goalFile(p.goalSound));
      this.sound(sfx.SCORE, GOAL_ROLL_AT + GOAL_ROLL_MS - sfx.SCORE_PEAK_MS);
    }
    for (const [i, before, after] of [[0, prev.homeReds, s.homeReds], [1, prev.awayReds, s.awayReds]] as const) {
      if (after <= before) continue;
      this.redAt[i] = now;
      const who = i === 0 ? "home" : "away";
      const red = [...s.reds].reverse().find((x) => x.side === who);
      const t = i === 0 ? home : away;
      this.queue({
        kind: "quick", name: "red", detailed: false, holdMs: HOLD_MS,
        quick: { kind: "red", chip: "RED CARD", main: (red?.player || t.name).toUpperCase(), minute: red?.minute ?? "", sub: t.name.toUpperCase(), crest: t.crest, kit: t.kit, score: "" },
        start: 0, closing: 0,
      });
    }
    // the rest of what happened, from the summary's events (goals and red cards came above)
    if (prev.summarised && s.events.length > prev.events.length) {
      for (const e of s.events.slice(prev.events.length).slice(-2)) {
        const t = e.side === "away" ? away : home;
        if (/yellow/i.test(e.what) && !/red/i.test(e.what)) {
          this.queue({ kind: "quick", name: "yellow", detailed: false, holdMs: HOLD_MS - 1500, quick: { kind: "yellow", chip: "YELLOW CARD", main: e.player.toUpperCase(), minute: e.minute, sub: "", crest: t.crest, kit: t.kit, score: "" }, start: 0, closing: 0 });
        } else if (/substitution/i.test(e.what)) {
          this.queue({ kind: "quick", name: "sub", detailed: false, holdMs: HOLD_MS - 1500, quick: { kind: "sub", chip: "SUB", main: e.player.toUpperCase(), minute: e.minute, sub: e.second ? `for ${e.second}` : "", crest: t.crest, kit: t.kit, score: "" }, start: 0, closing: 0 });
        }
      }
    }
    const period = s.detail && /^(\d+)/.test(s.detail) && Number(/^(\d+)/.exec(s.detail)![1]) > 45 ? 2 : 1;
    const nowAdded = s.added[period - 1] ?? -1;
    const wasAdded = prev.added[period - 1] ?? -1;
    if (prev.summarised && nowAdded > 0 && !(wasAdded > 0)) {
      this.queue({ kind: "quick", name: "added", detailed: false, holdMs: HOLD_MS - 1000, quick: { kind: "added", chip: `+${nowAdded}`, main: "MINUTES ADDED", minute: "", sub: "", crest: null, kit: 0, score: "" }, start: 0, closing: 0 });
    }
    if (prev.state === "pre" && s.state === "in") {
      this.queue({ kind: "quick", name: "kickoff", detailed: false, holdMs: HOLD_MS - 1500, quick: { kind: "kickoff", chip: "KICK-OFF", main: `${home.name} v ${away.name}`.toUpperCase(), minute: "", sub: "", crest: null, kit: 0, score: "" }, start: 0, closing: 0 });
    }
    if (!prev.halftime && s.halftime) {
      this.htAt = now;
      if (p.breaks) this.queueBreak("HALF-TIME", g, s, 12_000);
    }
    if (prev.halftime && !s.halftime && s.state === "in") {
      this.queue({ kind: "quick", name: "second", detailed: false, holdMs: HOLD_MS - 1500, quick: { kind: "second", chip: "SECOND HALF", main: `${home.code} ${s.hs}–${s.as} ${away.code}`, minute: "", sub: "", crest: null, kit: 0, score: "" }, start: 0, closing: 0 });
    }
    if (prev.state !== "post" && s.state === "post") {
      this.ftAt = now;
      if (p.breaks) this.queueBreak("FULL-TIME", g, s, 15_000);
    }
  }

  private queueBreak(title: string, g: SportsGame, s: Snap, hold: number): void {
    const sum = this.summary;
    const home = { ...sideOf(g, sum, true), score: String(s.hs) };
    const away = { ...sideOf(g, sum, false), score: String(s.as) };
    const stats = (sum?.stats ?? []).slice(0, 5);
    const scorers = (side: "home" | "away") => s.goals.filter((x) => x.side === side).map((x) => `${x.player.split(" ").slice(-1)[0]} ${x.minute}`).join(", ");
    const foot = [scorers("home"), scorers("away")].filter(Boolean).join("   ·   ");
    this.queue({
      kind: "break", name: title.toLowerCase(), detailed: true, holdMs: hold,
      card: { title, comp: g.leagueName, slug: g.league, compLogo: picture(g.leagueLogo), home, away, stats, foot },
      start: 0, closing: 0,
    });
  }

  /** Coming up's poster, once a game, 20 minutes in: the next game on the family's channels with both sides' faces. */
  private async askPoster(g: SportsGame): Promise<void> {
    this.posterAsked = true;
    try {
      const today = await sportsApi.today();
      const next = today.comingUp.find((x) => x.id !== g.id && x.sport === "soccer" && x.kickoff > Date.now());
      if (!next) return;
      const faces = await fetch(`/api/sports/faces?${new URLSearchParams({ league: next.league, home: next.home.id, away: next.away.id })}`).then((r) => r.json()).catch(() => null);
      if (!faces?.home?.photo || !faces?.away?.photo) return;
      const [hf, af] = await Promise.all([loaded(faces.home.photo), loaded(faces.away.photo), loaded(next.home.logo), loaded(next.away.logo), loaded(next.leagueLogo)]);
      if (!hf || !af || this.gameNow?.id !== g.id) return;
      const poster: PosterView = {
        comp: next.leagueName, slug: next.league, compLogo: picture(next.leagueLogo), home: sideOf(next, null, true), away: sideOf(next, null, false),
        homeFace: hf, awayFace: af, when: whenWords(next.kickoff), where: next.channels[0]?.name ?? "",
      };
      this.queue({ kind: "poster", name: "poster", detailed: true, holdMs: POSTER_SHOW_MS, poster, start: 0, closing: 0 });
    } catch {
      /* none this game */
    }
  }

  // ---- the board's words for this frame ------------------------------------------------------------------------------

  private boardData(now: number, ph: Phase, s: Snap | null): BoardData {
    const g = this.gameNow!;
    const sum = this.summary;
    const home = sideOf(g, sum, true);
    const away = sideOf(g, sum, false);
    const snap = s ?? snapOf(g, sum);
    const delayMs = this.delay * 1000;
    let clock = "";
    let added = "";
    let stoppage = false;
    const pre = ph === "pre";
    if (pre) clock = countdown(g.kickoff + delayMs - now);
    else if (snap.state === "post") clock = "FT";
    else if (snap.halftime) clock = "HT";
    else if (snap.state === "in") {
      const secs = clockSecs(this.reading, now - delayMs);
      if (secs < 0) clock = snap.detail;
      else {
        clock = clockWords(this.steady.shown(g.id, snap.detail, secs, now));
        added = addedWords(clock, snap.detail, snap.added);
        stoppage = !!added && inAddedTime(clock, snap.detail);
      }
    }
    const rolling = this.goalAt > 0 && now - this.goalAt < GOAL_ROLL_AT + GOAL_ROLL_MS + 50;
    const moveAt = rolling ? Math.max(0, Math.min(1, (now - this.goalAt - GOAL_ROLL_AT) / GOAL_ROLL_MS)) : 1;
    return {
      slug: g.league, comp: g.leagueName, compLogo: picture(g.leagueLogo),
      home: home.code, away: away.code, homeName: home.name, awayName: away.name, homeFull: home.full, awayFull: away.full,
      homeKit: home.kit, awayKit: away.kit, homeCrest: home.crest, awayCrest: away.crest,
      score: snap.state === "pre" ? null : [String(snap.hs), String(snap.as)],
      clock, added, stoppage,
      homeReds: snap.homeReds, awayReds: snap.awayReds,
      redIn: [this.redAt[0] ? Math.min(1, (now - this.redAt[0]) / RED_IN_MS) : 1, this.redAt[1] ? Math.min(1, (now - this.redAt[1]) / RED_IN_MS) : 1],
      preOn: pre, pre: pre ? KICK_IN : "", prePulse: pre ? Math.round(pulse(now - this.preSince) * 20) / 20 : 1,
      move: rolling ? this.goalSide : 0, moveAt, before: rolling ? this.goalBefore : null,
    };
  }

  private facts(g: SportsGame): string[] {
    const s = this.summary;
    const out: string[] = [];
    if (g.venue) out.push(g.venue);
    if (g.home.form || g.away.form) out.push(`Form  ${g.home.abbr} ${g.home.form || "–"}   ${g.away.abbr} ${g.away.form || "–"}`);
    const t = s?.table ?? [];
    const rh = t.find((r) => r.teamId === g.home.id);
    const ra = t.find((r) => r.teamId === g.away.id);
    const nth = (n: number) => `${n}${n % 100 >= 11 && n % 100 <= 13 ? "th" : ["th", "st", "nd", "rd"][n % 10] ?? "th"}`;
    if (rh && ra) out.push(`${g.home.name} ${nth(rh.rank)} · ${g.away.name} ${nth(ra.rank)} in the table`);
    const m = s?.meetings?.[0];
    if (m) out.push(`Last met: ${m.home} ${m.homeScore}–${m.awayScore} ${m.away}`);
    if (s?.referee) out.push(`Referee: ${s.referee}`);
    if (!out.length) out.push(`${g.leagueName} · ${g.home.name} v ${g.away.name}`);
    return out.slice(0, 5);
  }

  // ---- a frame ---------------------------------------------------------------------------------------------------------

  private frame(): void {
    const host = this.host;
    const view = this.view;
    if (!host || !view || !this.layer) return;
    const win = host.ownerDocument.defaultView ?? window;
    const dpr = win.devicePixelRatio || 1;
    const W = Math.max(1, Math.round(host.clientWidth * dpr));
    const H = Math.max(1, Math.round(host.clientHeight * dpr));
    const now = Date.now();
    const p = this.prefs;
    const g = this.gameNow;
    const delayS = this.delay;
    let animating = false;
    // the reading the picture has reached, and what changed since the last one shown
    let s: Snap | null = null;
    if (g) {
      s = this.line.shown(now, delayS);
      if (s) {
        if (this.prev && this.prev !== s) this.changes(this.prev, s, g, now);
        this.prev = s;
        const came = this.line.cameAt(now, delayS);
        this.reading = carry(this.reading, { seen: came, state: s.state, halftime: s.halftime, clockSec: s.clock, detail: s.detail, since: came });
        if (s.halftime && !this.htAt) this.htAt = now;
        if (s.state === "post" && !this.ftAt) this.ftAt = now;
      }
    }
    const busy = !!this.pop || this.pops.length > 0;
    const ph: Phase = g && s ? phase(s.state === "pre" ? null : this.reading, g.kickoff + delayS * 1000, now, this.htAt ? now - this.htAt : -1, this.ftAt ? now - this.ftAt : -1, busy) : "away";
    if (ph === "pre" && !this.preSince) this.preSince = now;
    this.lastPhase = ph;
    const playing = live.state === "playing" || live.state === "loading";
    const vw = live.video.videoWidth || 16;
    const vh = live.video.videoHeight || 9;
    const pic = pictureBox(W, H, vw, vh);
    // the next pop-up when none is up
    if (!this.pop && this.pops.length && playing) {
      this.pop = this.pops.shift()!;
      this.pop.start = now;
      this.sound(this.pop.kind === "poster" ? sfx.POSTER : sfx.popSound(p.popSound, this.pop.detailed, true));
    }
    if (this.pop) {
      const q = this.pop;
      if (!q.closing && now - q.start > this.inMs(q) + q.holdMs) this.close();
      if (q.closing && now - q.closing > this.outMs(q)) {
        this.pop = null;
        animating = true;
      }
    }
    // the stats twice a game, the poster once 20 minutes in
    if (g && s && s.state === "in" && !s.halftime && ph === "up") {
      const minute = minuteOfClock(this.reading ? clockWords(Math.max(0, clockSecs(this.reading, now - delayS * 1000))) : "");
      for (const at of [30, 75]) {
        const k = `${g.id}|${at}`;
        if (p.breaks && minute >= at && minute < at + 5 && !this.statsShown.has(k) && (this.summary?.stats.length ?? 0) > 0) {
          this.statsShown.add(k);
          this.queueBreak("MATCH STATS", g, s, 10_000);
        } else if (minute >= at + 5) this.statsShown.add(k);
      }
      if (p.comingUp && !this.posterAsked && minute >= 20) void this.askPoster(g);
    }
    const lineupsIn = !!(this.summary && this.summary.home.filter((x) => x.starter).length >= 11 && this.summary.away.filter((x) => x.starter).length >= 11);
    if (ph === "pre" && lineupsIn && p.lineups && !this.lineupsAuto && playing) {
      this.lineupsAuto = true;
      this.openLineups();
    }
    // the board
    const style = p.style;
    if (this.painterStyle !== style) {
      this.painter = painterFor(style);
      this.painterStyle = style;
      this.lastKey = "";
    }
    const showBoard = !!(g && s && playing && p.board && (ph === "up" || (ph === "pre" && p.preKick)));
    const showPops = !!(g && playing);
    const tall = tallOf(style);
    const unit = pic.h * p.height;
    const bh = Math.max(24, Math.round(unit * tall));
    // what is drawn this frame, as words: nothing is drawn while it doesn't change
    const data = g ? this.boardData(now, ph, s) : null;
    if (data && (data.move || data.redIn[0] < 1 || data.redIn[1] < 1 || data.preOn)) animating = true;
    const preView: PreStripView | null =
      showBoard && ph === "pre" && g
        ? (() => {
            const facts = this.facts(g);
            if (!this.factAt) this.factAt = now;
            const since = now - this.factAt;
            const n = Math.floor(since / FACT_MS);
            const into = since % FACT_MS;
            const turn = facts.length > 1 && into > FACT_MS - FACT_TURN_MS ? (into - (FACT_MS - FACT_TURN_MS)) / FACT_TURN_MS : 0;
            const breath = 0.5 + 0.5 * Math.cos((2 * Math.PI * (now % BREATH_MS)) / BREATH_MS);
            return { facts, index: n % facts.length, turn, lineupsIn, breath: lineupsIn ? breath : 0, focused: this.tabFocus };
          })()
        : null;
    if (preView) animating = true;
    const popKey = this.pop ? this.popKey(this.pop, now) : "";
    if (popKey.startsWith("~")) animating = true;
    const key = [
      W, H, style, p.x, p.y, p.height, p.width, p.pops, showBoard, showPops, dataKey(data), pictures(),
      preView ? `${preView.index}|${preView.turn.toFixed(2)}|${preView.breath.toFixed(1)}|${preView.focused}|${preView.lineupsIn}` : "", popKey, Math.round(pic.w),
    ].join("§");
    if (key !== this.lastKey) {
      this.lastKey = key;
      const inOwnDoc = host.ownerDocument === document;
      if (view.width !== W || view.height !== H) {
        view.width = W;
        view.height = H;
      }
      let target = view;
      if (!inOwnDoc) {
        if (!this.off) this.off = canvas(W, H);
        if (this.off.width !== W || this.off.height !== H) {
          this.off.width = W;
          this.off.height = H;
        }
        target = this.off;
      }
      const ctx = ctx2d(target);
      ctx.setTransform(1, 0, 0, 1, 0, 0);
      ctx.clearRect(0, 0, W, H);
      let boardRect: Rect = { x: pic.x + p.x * pic.w, y: pic.y + p.y * pic.h, w: 0, h: bh };
      this.tab = null;
      if (data && showBoard) {
        const bw = Math.round(this.painter.natural(ctx, data, bh) * p.width);
        const bx = Math.round(Math.max(pic.x, Math.min(pic.x + pic.w - bw, pic.x + p.x * pic.w)));
        const by = Math.round(Math.max(pic.y, Math.min(pic.y + pic.h - bh, pic.y + p.y * pic.h)));
        boardRect = { x: bx, y: by, w: bw, h: bh };
        this.frac = { w: bw / pic.w, h: bh / pic.h };
        ctx.save();
        ctx.translate(bx, by);
        this.painter.draw(ctx, data, bw, bh);
        ctx.restore();
        if (preView) {
          const look = stripLook(style, data.slug);
          const sh = Math.round(unit * (isBar(style) ? 0.78 : 0.88));
          const sw = Math.round(Math.min(pic.w * 0.62, Math.max(bw, preWidth(ctx, look, preView, sh))));
          const r = popPlace("board", pic, boardRect, sw, sh);
          this.tab = drawPreStrip(ctx, look, preView, r.x, r.y, sw, sh);
          boardRect = { x: boardRect.x, y: Math.min(boardRect.y, r.y), w: Math.max(bw, sw), h: Math.max(boardRect.y + bh, r.y + sh) - Math.min(boardRect.y, r.y) };
        }
      }
      if (this.pop && showPops) this.drawPop(ctx, this.pop, pic, boardRect, unit, now, data?.slug ?? "");
      if (target !== view) {
        const vc = view.getContext("2d")!;
        vc.clearRect(0, 0, W, H);
        vc.drawImage(target, 0, 0);
      }
      this.placeHit(dpr);
      if (this.layer) {
        this.layer.dataset.board = showBoard ? style : "";
        this.layer.dataset.pop = this.pop && showPops ? this.pop.name : "";
        this.layer.dataset.phase = ph;
      }
    }
    if (animating) this.redraw();
  }

  private inMs(q: Pop): number {
    return q.kind === "quick" && this.prefs.pops === "board" ? UNFOLD_MS : q.kind === "lineups" || q.kind === "poster" ? 380 : IN_MS;
  }

  private outMs(q: Pop): number {
    return q.kind === "poster" ? 280 : OUT_MS;
  }

  /** A pop-up's state as words: "~" first while it moves (a frame each), else its still state. */
  private popKey(q: Pop, now: number): string {
    const t = now - q.start;
    if (q.closing) return `~out|${q.name}|${now - q.closing}`;
    if (t < this.inMs(q)) return `~in|${q.name}|${t}`;
    if (q.kind === "lineups" && q.pages) {
      let left = t - this.inMs(q);
      let i = 0;
      for (; i < q.pages.length - 1; i++) {
        const d = q.pages[i].line === 4 ? BENCH_MS : PAGE_MS;
        if (left < d) break;
        left -= d;
      }
      return left < TURN_MS + 50 ? `~page|${i}|${left}` : `page|${i}`;
    }
    return `hold|${q.name}`;
  }

  private placeHit(dpr: number): void {
    const hit = this.hit;
    if (!hit) return;
    const t = this.tab;
    if (!t) {
      hit.style.display = "none";
      return;
    }
    Object.assign(hit.style, { display: "block", left: `${t.x / dpr}px`, top: `${t.y / dpr}px`, width: `${t.w / dpr}px`, height: `${t.h / dpr}px` });
  }

  private drawPop(ctx: CanvasRenderingContext2D, q: Pop, pic: Rect, board: Rect, unit: number, now: number, slug: string): void {
    const p = this.prefs;
    const look = stripLook(p.style, slug);
    const fromBoard = p.pops === "board" && board.w > 0;
    const inMs = this.inMs(q);
    const outMs = this.outMs(q);
    const t = now - q.start;
    let k = t < inMs ? t / inMs : 1;
    if (q.closing) k = Math.min(k, Math.max(0, 1 - (now - q.closing) / outMs));
    const e = 1 - Math.pow(1 - Math.max(0, Math.min(1, k)), 3);
    const place: PopPlaceName = board.w > 0 ? p.pops : "lower-third";
    if (q.kind === "quick" && q.quick) {
      const h = Math.round(unit * (fromBoard ? 0.95 : 1.4));
      const w = Math.round(Math.min(pic.w * 0.9, Math.max(fromBoard ? board.w : 0, quickWidth(ctx, look, q.quick, h))));
      const r = popPlace(place, pic, board, w, h);
      this.reveal(ctx, r, e, fromBoard, board, () => drawQuick(ctx, look, q.quick!, r.x, r.y, w, h));
    } else if (q.kind === "break" && q.card) {
      const line = Math.round(unit * (fromBoard ? 0.85 : 1.05));
      const [w, h] = breakSize(q.card, line);
      const r = popPlace(place === "board" ? "board" : place, pic, board, Math.round(Math.min(w, pic.w * 0.8)), Math.round(h));
      this.reveal(ctx, r, e, fromBoard, board, () => drawBreak(ctx, look, q.card!, r.x, r.y, r.w, r.h, line));
    } else if (q.kind === "lineups" && q.pages) {
      const w = Math.round(pic.w * 0.66);
      const h = Math.round(pic.h * 0.17);
      const r = { x: Math.round(pic.x + (pic.w - w) / 2), y: Math.round(pic.y + pic.h * (1 - SAFE) - h), w, h };
      // the page now, and its turn
      let left = Math.max(0, t - inMs);
      let i = 0;
      for (; i < q.pages.length - 1; i++) {
        const d = q.pages[i].line === 4 ? BENCH_MS : PAGE_MS;
        if (left < d) break;
        left -= d;
      }
      const page = q.pages[i];
      const turn = Math.min(1, left / TURN_MS);
      const g = this.gameNow;
      const kick = g ? `Kick-off ${new Date(g.kickoff).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit", hour12: false })}` : "";
      ctx.save();
      ctx.globalAlpha = e;
      ctx.translate(0, (1 - e) * h * 0.3);
      drawLineups(ctx, look, page, g?.leagueName ?? "", g && g.state === "pre" ? kick : "", r.x, r.y, r.w, r.h, i === 0 ? Math.min(1, t / (inMs + TURN_MS)) : turn, (pl) => picture(pl.photo));
      ctx.restore();
    } else if (q.kind === "poster" && q.poster) {
      const h = Math.round(pic.h * POSTER_SH);
      const w = Math.round(h * POSTER_RATIO);
      const r = popPlace("opposite", pic, board.w > 0 ? board : { x: pic.x, y: pic.y, w: 1, h: 1 }, w, h);
      ctx.save();
      ctx.globalAlpha = e;
      ctx.translate(0, (1 - e) * RISE * (pic.h / 1080) * 2);
      drawPoster(ctx, q.poster, r.x, r.y, w, h);
      ctx.restore();
    }
  }

  /** Out of the board, unfolding from its edge; elsewhere sliding up into place. */
  private reveal(ctx: CanvasRenderingContext2D, r: Rect, e: number, fromBoard: boolean, board: Rect, draw: () => void): void {
    ctx.save();
    if (fromBoard) {
      const below = r.y >= board.y;
      const shown = r.h * e;
      ctx.beginPath();
      if (below) ctx.rect(r.x - r.h, r.y - 2, r.w + r.h * 2, shown + r.h * 0.4);
      else ctx.rect(r.x - r.h, r.y + r.h - shown - r.h * 0.4, r.w + r.h * 2, shown + r.h * 0.4 + 2);
      ctx.clip();
      ctx.translate(0, (below ? -1 : 1) * (1 - e) * r.h * 0.5);
    } else {
      ctx.globalAlpha = e;
      ctx.translate(0, (1 - e) * r.h * SLIDE);
    }
    draw();
    ctx.restore();
  }
}

export const board = new Overlay();
