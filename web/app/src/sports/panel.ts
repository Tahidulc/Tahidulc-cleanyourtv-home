/**
 * The scoreboard's settings over the player (the TV's BoardMenu, held OK or Menu): the board on or off, its look with a
 * live preview, its height and width, where it sits, where the pop-ups come out, the sounds (on or off, the pop-ups'
 * and the goal's, each heard as it is picked), what shows before kick-off and at the breaks, Coming up's poster, and
 * the channel's delay behind the real game (In step; "It's just happened" sets it from the last goal or card).
 *
 * A row a setting: Left and Right change it, OK steps it on (or does it), Back or Menu closes. Every change is drawn at
 * once on the board and the preview, and kept on the server shortly after (sports.json).
 *
 * The TV menu's cover over the channel's own logo is not here: it would hide the broadcaster's logo on the picture.
 */

import { BOARD_STYLES, type BoardPrefs, type BoardStyle, GOAL_SOUNDS, POP_PLACES, POP_SOUNDS, type PopPlace } from "../../../shared/sports";
import { h } from "../ui/dom";
import { focus, focusFirst } from "../ui/focus";
import type { RemoteKey } from "../ui/keys";
import { boardSettings } from "./api";
import { canvas, ctx2d, painterFor, STYLE_NAMES, tallOf } from "./board";
import { delayWords, STEP_S } from "./clock";
import { board, sampleData } from "./overlay";
import * as sfx from "./sfx";
import { loadFaces } from "./text";
import "./sports.css";

const PLACE_NAMES: Record<PopPlace, string> = {
  board: "Out of the board",
  "lower-third": "Lower third",
  "under-board": "Under the board",
  opposite: "The opposite corner",
  top: "Top of the screen",
};

interface Row {
  id: string;
  label: string;
  value(p: BoardPrefs): string;
  /** Left (-1) or Right (1). */
  step?(d: 1 | -1, p: BoardPrefs): void;
  /** OK: steps on by default. */
  ok?(): void;
  hidden?(): boolean;
}

const round = (v: number, k: number) => Math.round(v / k) * k;
const cycle = <T>(all: readonly T[], v: T, d: number): T => all[(all.indexOf(v) + d + all.length) % all.length];
const onOff = (b: boolean) => (b ? "On" : "Off");
const set = (c: Partial<BoardPrefs>) => boardSettings.set(c);

const CORNERS = ["Top left", "Top right", "Bottom left", "Bottom right"];

function corner(p: BoardPrefs): number {
  return (p.y > 0.5 ? 2 : 0) + (p.x > 0.5 ? 1 : 0);
}

/** A corner's place for a board wf x hf of the picture, the safe area kept (BoardPrefs.Place's corners). */
function cornerPlace(i: number, wf: number, hf: number): Partial<BoardPrefs> {
  const m = 0.045;
  return { x: i % 2 ? Math.max(0, 1 - m - wf) : m, y: i >= 2 ? Math.max(0, 1 - m - hf) : m };
}

let open: { el: HTMLElement; close(): void; key(k: RemoteKey): boolean } | null = null;

export function panelOpen(): boolean {
  return !!open;
}

/** The panel's keys while it is open (everything but Up and Down, which move between its rows). */
export function panelKey(k: RemoteKey): boolean {
  return open ? open.key(k) : false;
}

export function closePanel(): void {
  open?.close();
}

/** Opens the panel in host (the player page, or the Sports page with only the preview). */
export function openPanel(host: HTMLElement, onClose?: () => void): void {
  if (open) return;
  void loadFaces();
  board.start();
  const note = h("div.sb-note");
  const rows: Row[] = [
    { id: "board", label: "Scoreboard", value: (p) => onOff(p.board), step: (_d, p) => set({ board: !p.board }) },
    {
      id: "style", label: "Look", value: (p) => STYLE_NAMES[p.style],
      step: (d, p) => set({ style: cycle<BoardStyle>(BOARD_STYLES, p.style, d) }),
    },
    { id: "height", label: "Size", value: (p) => `${(p.height * 100).toFixed(1)}%`, step: (d, p) => set({ height: round(p.height + d * 0.005, 0.0005) }) },
    { id: "width", label: "Width", value: (p) => `${Math.round(p.width * 100)}%`, step: (d, p) => set({ width: round(p.width + d * 0.05, 0.01) }) },
    {
      id: "corner", label: "Place", value: (p) => CORNERS[corner(p)],
      step: (d, p) => {
        const f = board.fraction();
        set(cornerPlace((corner(p) + d + 4) % 4, f.w, f.h));
      },
    },
    { id: "x", label: "Across", value: (p) => `${(p.x * 100).toFixed(1)}%`, step: (d, p) => set({ x: round(p.x + d * 0.005, 0.0005) }) },
    { id: "y", label: "Down", value: (p) => `${(p.y * 100).toFixed(1)}%`, step: (d, p) => set({ y: round(p.y + d * 0.005, 0.0005) }) },
    { id: "pops", label: "Pop-ups", value: (p) => PLACE_NAMES[p.pops], step: (d, p) => set({ pops: cycle(POP_PLACES, p.pops, d) }) },
    { id: "try", label: "Try a pop-up", value: () => "OK", ok: () => board.previewPop() },
    { id: "sounds", label: "Sounds", value: (p) => onOff(p.sounds), step: (_d, p) => set({ sounds: !p.sounds }) },
    {
      id: "popSound", label: "Pop-up sound", value: (p) => sfx.POP_SOUND_NAMES[p.popSound],
      step: (d, p) => {
        const v = cycle(POP_SOUNDS, p.popSound, d);
        set({ popSound: v });
        sfx.play(sfx.popSound(v, v === "rush" || v === "matchday", true));
      },
    },
    {
      id: "goalSound", label: "Goal sound", value: (p) => sfx.GOAL_SOUND_NAMES[p.goalSound],
      step: (d, p) => {
        const v = cycle(GOAL_SOUNDS, p.goalSound, d);
        set({ goalSound: v });
        sfx.play(sfx.goalFile(v));
      },
    },
    { id: "preKick", label: "Before kick-off", value: (p) => onOff(p.preKick), step: (_d, p) => set({ preKick: !p.preKick }) },
    { id: "lineups", label: "Line-ups", value: (p) => onOff(p.lineups), step: (_d, p) => set({ lineups: !p.lineups }) },
    { id: "breaks", label: "Half-time, full-time and stats", value: (p) => onOff(p.breaks), step: (_d, p) => set({ breaks: !p.breaks }) },
    { id: "comingUp", label: "Coming up poster", value: (p) => onOff(p.comingUp), step: (_d, p) => set({ comingUp: !p.comingUp }) },
    {
      id: "delay", label: "In step", value: () => (board.channel ? delayWords(board.delay) : "Play a channel first"),
      step: (d) => board.setDelay(board.delay + d * STEP_S), hidden: () => !board.channel,
    },
    {
      id: "now", label: "It's just happened", value: () => "OK", hidden: () => !board.channel,
      ok: () => {
        const d = board.justHappened();
        note.textContent = d >= 0 ? `In step: ${d} s behind live.` : "Nothing has changed in the last five minutes.";
      },
    },
    { id: "lineupsNow", label: "Show the line-ups", value: () => "OK", hidden: () => !board.game, ok: () => { close(); board.openLineups(); } },
  ];

  const preview = canvas(10, 10);
  preview.className = "sb-preview-canvas";
  const painters = new Map<BoardStyle, ReturnType<typeof painterFor>>();
  const matched = h("div.sb-matched");
  const list = h("div.sb-rows");
  const el = h(
    "div.sb-panel",
    { "data-nav-scope": "", role: "dialog", "aria-label": "Scoreboard settings" },
    h("div.sb-head", null, h("h2", null, "Scoreboard"), h("button.sb-close", { title: "Close", onclick: () => close() }, "Done")),
    matched,
    h("div.sb-preview", null, preview),
    list,
    note,
  );
  const buttons = new Map<string, { row: HTMLElement; value: HTMLElement }>();
  for (const r of rows) {
    const value = h("span.sb-value");
    const left = h("span.sb-arrow", { onclick: (e: Event) => { e.stopPropagation(); act(r, -1); } }, "‹");
    const right = h("span.sb-arrow", { onclick: (e: Event) => { e.stopPropagation(); act(r, 1); } }, "›");
    const row = h(
      "button.sb-row",
      { "data-nav": "", "data-row": r.id, onclick: () => (r.ok ? r.ok() : act(r, 1)) },
      h("span.sb-label", null, r.label),
      r.step ? left : null,
      value,
      r.step ? right : null,
    );
    if (r.id === "style") row.setAttribute("data-autofocus", "");
    buttons.set(r.id, { row, value });
    list.append(row);
  }

  function act(r: Row, d: 1 | -1): void {
    if (r.step) r.step(d, boardSettings.value);
    else r.ok?.();
    draw();
  }

  function draw(): void {
    const p = boardSettings.value;
    const g = board.game;
    matched.textContent = g ? `${g.home.name} v ${g.away.name} · ${g.leagueName}${board.why ? " · " + board.why : ""}` : board.channel ? "No game found on this channel now. The preview shows a sample." : "The preview shows a sample game.";
    for (const r of rows) {
      const b = buttons.get(r.id)!;
      b.row.hidden = !!r.hidden?.();
      b.value.textContent = r.value(p);
    }
    // the preview: the look at the panel's width, as the board draws it
    const dpr = window.devicePixelRatio || 1;
    const cssW = Math.max(200, preview.parentElement?.clientWidth ?? 360);
    const cssH = 150;
    const W = Math.round(cssW * dpr);
    const H = Math.round(cssH * dpr);
    if (preview.width !== W || preview.height !== H) {
      preview.width = W;
      preview.height = H;
    }
    const ctx = ctx2d(preview);
    ctx.setTransform(1, 0, 0, 1, 0, 0);
    ctx.clearRect(0, 0, W, H);
    let painter = painters.get(p.style);
    if (!painter) painters.set(p.style, (painter = painterFor(p.style)));
    const d = board.previewData() ?? sampleData();
    const bh = Math.round(Math.min(H * 0.8, (H * 0.55 * tallOf(p.style)) / 2.6) * Math.min(1.4, p.height / 0.045));
    const bw = Math.min(W * 0.94, painter.natural(ctx, d, bh) * p.width);
    ctx.save();
    ctx.translate(Math.round((W - bw) / 2), Math.round((H - bh) / 2));
    painter.draw(ctx, d, bw, bh);
    ctx.restore();
  }

  function close(): void {
    if (open?.el !== el) return;
    open = null;
    window.clearInterval(timer);
    offPrefs();
    el.remove();
    void boardSettings.flush();
    onClose?.();
  }

  const key = (k: RemoteKey): boolean => {
    if (k === "back" || k === "menu" || k === "board") {
      close();
      return true;
    }
    const focused = document.activeElement as HTMLElement | null;
    const id = focused?.closest<HTMLElement>(".sb-row")?.dataset.row;
    const r = rows.find((x) => x.id === id);
    if ((k === "left" || k === "right") && r) {
      act(r, k === "left" ? -1 : 1);
      return true;
    }
    if (k === "up" || k === "down" || k === "ok") return false;
    return true;
  };

  host.append(el);
  open = { el, close, key };
  const offPrefs = boardSettings.on(() => draw());
  const timer = window.setInterval(draw, 1000);
  void boardSettings.load().then(draw);
  draw();
  focusFirst(el) || focus(list.querySelector<HTMLElement>(".sb-row"));
}
