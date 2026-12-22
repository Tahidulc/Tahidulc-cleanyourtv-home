/**
 * Home's page as the TV draws it (tvapp LoungeView; sizes in design px of a 1920 x 1080 screen, here units of --u so
 * the proportions hold in any window): a deep dark ground with a big rounded graphite panel on it, under the top bar;
 * in the panel the spotlight, one big wide card (its genres, its name, small pills, score rings) with the cards either
 * side peeking in, dimmed; then rows labelled in small capitals that start under the spotlight's left edge. The
 * remote's card has a violet ring and grows a little (Performance › Light: the ring alone, and nothing glides).
 *
 * The remote: Left and Right along the spotlight or a row (to its ends), Up and Down from row to row (each row keeping
 * its place), Up past the spotlight to the top bar, OK opens the card, M (or F) is OK held. The page rises so the
 * remote's row is whole above the panel's foot; a row slides only once the remote passes the cards in sight. With a
 * mouse: a click opens a card (one of the spotlight's neighbours comes to the middle first), the wheel moves between
 * the rows, and sideways (or with Shift) along the one under the pointer.
 */

import type { HomeCard, HomeShape } from "./home";
import type { RemoteKey } from "../ui/keys";
import { append, h } from "../ui/dom";
import { router } from "../router";
import { focus as focusNav } from "../ui/focus";

export interface LoungeRow {
  id: string;
  title: string;
  shape: HomeShape;
  cards: HomeCard[];
}

/** The spotlight's cards at most; each shape's card width and gap (design px) and the cards in sight before it slides. */
export const SPOT_MAX = 8;
const SPOT_W = 1560, SPOT_GAP = 48, SPOT_LEFT = 50;
const SIZES: Record<HomeShape, { w: number; gap: number; inSight: number }> = {
  spot: { w: SPOT_W, gap: SPOT_GAP, inSight: 1 },
  wide: { w: 376, gap: 48, inSight: 3 },
  live: { w: 376, gap: 48, inSight: 3 },
  resume: { w: 376, gap: 48, inSight: 3 },
  poster: { w: 276, gap: 40, inSight: 4 },
  coming: { w: 380 * (414 / 600), gap: 40, inSight: 4 },
};
/** The page rises so the remote's row's foot is at least this far above the panel's foot. */
const FOOT_ROOM = 26;

/** Pure: a row's slide (design px) with the remote on card i: still while it is among the first in sight. */
export function slide(shape: HomeShape, i: number): number {
  const s = SIZES[shape];
  return Math.max(0, i - (s.inSight - 1)) * (s.w + s.gap);
}

/** Pure: a score ring's colour by its value, as the TV's (good, middling, low), unless it has its own. */
export function ringColour(value: number, own?: string): string {
  if (own) return own;
  return value >= 70 ? "#39D98A" : value >= 50 ? "#FFB547" : "#FF5A6A";
}

/** A design px in CSS px now (as --u in styles.css: the window's share of 1920 x 1080, never below half). */
const unit = () => Math.max(0.5, Math.min(window.innerWidth / 1920, window.innerHeight / 1080));

interface Area {
  id: string;
  shape: HomeShape;
  cards: HomeCard[];
  /** The row (its label and track); the spotlight's is its track. */
  el: HTMLElement;
  track: HTMLElement;
  at: number;
  /** What the row was drawn from (drawn again only when it changes). */
  print: string;
}

export class Lounge {
  readonly el: HTMLElement;
  private panel: HTMLElement;
  private rise: HTMLElement;
  private spotEl: HTMLElement;
  private rowsEl: HTMLElement;
  private noteEl: HTMLElement;
  /** The spotlight's place, plain, while it has no cards (focusable while the page has nothing else). */
  private plain: HTMLElement;
  private areas: Area[] = [];
  private area = 0;
  /** Each area's card by key, kept as the rows are made again. */
  private keep = new Map<string, string>();
  private wheelX = 0;
  private wheelY = 0;
  private wheelAt = 0;
  private wheelLock = 0;
  private pressedCurrent = false;
  /** The remote (or the pointer) has moved on Home: until then the spotlight takes it as soon as it has cards. */
  private moved = false;
  private resize = () => this.place();

  constructor(root: HTMLElement) {
    this.plain = h("div.lc.lc-spot.lc-plain", { tabindex: -1, "aria-label": "Home" });
    this.spotEl = h("section.lounge-spot", { "aria-label": "Spotlight" }, this.plain);
    this.rowsEl = h("div.lounge-rows");
    this.noteEl = h("div.lounge-note", { hidden: true });
    this.rise = h("div.lounge-rise", null, this.spotEl, this.rowsEl);
    this.panel = h("div.lounge-panel", null, h("div.lounge-clip", null, this.rise, h("div.lounge-topfade")), this.noteEl);
    this.el = h("div.lounge.shell-ground", null, h("div.shell-frame"), this.panel);
    root.append(this.el);
    this.el.addEventListener("focusin", (e) => this.focusIn(e));
    this.el.addEventListener("pointerdown", (e) => this.pointer(e));
    this.el.addEventListener("click", (e) => this.click(e));
    this.el.addEventListener("wheel", (e) => this.wheel(e), { passive: true });
    window.addEventListener("resize", this.resize);
    this.place();
  }

  unmount(): void {
    window.removeEventListener("resize", this.resize);
  }

  /** Waiting for its first rows: the spotlight's place, plain, and a word. */
  waiting(): void {
    this.note("", "Loading your channels…");
  }

  /** Words over the spotlight's place for an empty page ("" and "" for none). */
  note(head: string, why: string): void {
    this.noteEl.hidden = !head && !why;
    this.noteEl.replaceChildren(head ? h("b", null, head) : "", why ? h("span", null, why) : "");
  }

  /** The rows (the spotlight's merged from the "spot" rows), the remote kept on the same card where it still is. */
  show(rows: LoungeRow[]): void {
    const hadFocus = this.el.contains(document.activeElement);
    const spotCards = rows.filter((r) => r.shape === "spot").flatMap((r) => r.cards).slice(0, SPOT_MAX);
    const wanted: LoungeRow[] = [];
    if (spotCards.length) wanted.push({ id: "spot", title: "", shape: "spot", cards: spotCards });
    for (const r of rows) if (r.shape !== "spot" && r.cards.length) wanted.push(r);
    const was = this.areas[this.area]?.id;
    const old = new Map(this.areas.map((a) => [a.id, a]));
    const next: Area[] = [];
    for (const w of wanted) {
      const print = JSON.stringify([w.title, w.shape, w.cards.map(printOf)]);
      let a = old.get(w.id);
      if (!a || a.print !== print) a = this.build(w, print);
      // the same words and pictures: the old elements kept, the new cards' actions with them
      else a.cards = w.cards;
      const k = this.keep.get(w.id);
      const i = k === undefined ? -1 : w.cards.findIndex((c) => c.key === k);
      a.at = i >= 0 ? i : Math.max(0, Math.min(a.at, w.cards.length - 1));
      next.push(a);
    }
    this.areas = next;
    const rowEls = next.filter((a) => a.id !== "spot").map((a) => a.el);
    if (rowEls.length !== this.rowsEl.children.length || rowEls.some((el, i) => this.rowsEl.children[i] !== el)) this.rowsEl.replaceChildren(...rowEls);
    const spot = next.find((a) => a.id === "spot");
    const spotChild = spot ? spot.track : this.plain;
    if (this.spotEl.firstChild !== spotChild) this.spotEl.replaceChildren(spotChild);
    const back = was ? next.findIndex((a) => a.id === was) : -1;
    // Home opens on its first part (the spotlight, once it has cards, which can come after the rows under it).
    this.area = !this.moved ? 0 : back >= 0 ? back : Math.min(this.area, Math.max(0, next.length - 1));
    this.place();
    if (hadFocus) {
      const cur = this.current() ?? this.plain;
      const at = document.activeElement;
      if (at !== cur && (!this.moved || at === this.plain || !this.el.contains(at))) cur.focus({ preventScroll: true });
    }
  }

  private build(w: LoungeRow, print: string): Area {
    const cards = w.cards.map((c, i) => card(c, w.shape, i));
    if (w.shape === "spot") {
      const track = h("div.spot-track", null, cards);
      return { id: w.id, shape: w.shape, cards: w.cards, el: track, track, at: 0, print };
    }
    const track = h("div.lr-track", null, cards);
    const el = h("section.lr", { "data-row": w.id, "data-shape": w.shape }, h("h2.lr-label", null, w.title), track);
    return { id: w.id, shape: w.shape, cards: w.cards, el, track, at: 0, print };
  }

  private current(): HTMLElement | null {
    const a = this.areas[this.area];
    return (a?.track.children[a.at] as HTMLElement | undefined) ?? null;
  }

  /** Everything put where the remote has it: the spotlight's place, each row's slide, the page's rise. */
  private place(): void {
    const u = unit();
    // With nothing to show, the plain place takes the remote (so Up still reaches the bar).
    if (this.areas.length) this.plain.removeAttribute("data-nav");
    else this.plain.setAttribute("data-nav", "");
    for (const [ai, a] of this.areas.entries()) {
      this.keep.set(a.id, a.cards[a.at]?.key ?? "");
      const s = SIZES[a.shape];
      const step = s.w + s.gap;
      const shift = a.shape === "spot" ? a.at * step : slide(a.shape, a.at);
      a.track.style.transform = `translateX(calc(var(--u) * ${-shift}))`;
      const passed = a.shape === "spot" ? 0 : Math.round(shift / step);
      [...a.track.children].forEach((el, i) => {
        const c = el as HTMLElement;
        const cur = i === a.at;
        // Only the remote's card in each row can be landed on from outside the page (the top bar's Down).
        if (cur) c.setAttribute("data-nav", "");
        else c.removeAttribute("data-nav");
        c.tabIndex = -1;
        c.classList.toggle("cur", cur);
        c.classList.toggle("passed", i < passed);
        if (a.shape === "spot") c.style.setProperty("--away", String(Math.min(1, Math.abs(i - a.at))));
      });
      a.el.classList.toggle("on-row", ai === this.area);
    }
    // The page rises so the remote's row is whole above the panel's foot (the spotlight: not at all).
    const a = this.areas[this.area];
    let up = 0;
    if (a && a.id !== "spot") up = Math.max(0, a.el.offsetTop + a.el.offsetHeight - (this.panel.clientHeight - FOOT_ROOM * u));
    this.rise.style.transform = `translateY(${-Math.round(up)}px)`;
    this.panel.classList.toggle("risen", up > 1);
  }

  // ---- the remote -----------------------------------------------------------------------------------------------

  key(k: RemoteKey): boolean {
    if (!this.el.contains(document.activeElement)) return false;
    if (k === "left" || k === "right" || k === "up" || k === "down") this.moved = true;
    switch (k) {
      case "left":
      case "right":
        this.along(k === "right" ? 1 : -1);
        return true;
      case "up":
        if (this.area > 0 && this.areas.length) this.moveTo(this.area - 1);
        // Past the page's top: up to the top bar, on Home's tab.
        else focusNav(router.bar.item("home"));
        return true;
      case "down":
        if (this.area < this.areas.length - 1) this.moveTo(this.area + 1);
        return true;
      case "ok":
        this.cardOf()?.open();
        return true;
      case "menu":
      case "fav": {
        const c = this.cardOf();
        if (!c?.held) return false;
        c.held();
        return true;
      }
      default:
        return false;
    }
  }

  private cardOf(): HomeCard | undefined {
    if (document.activeElement === this.plain) return undefined;
    const a = this.areas[this.area];
    return a?.cards[a.at];
  }

  private along(dir: number): void {
    const a = this.areas[this.area];
    if (!a) return;
    const n = a.at + dir;
    if (n < 0 || n >= a.cards.length) return;
    a.at = n;
    this.place();
    this.current()?.focus({ preventScroll: true });
  }

  private moveTo(i: number): void {
    if (i < 0 || i >= this.areas.length) return;
    this.area = i;
    this.place();
    this.current()?.focus({ preventScroll: true });
  }

  /** Where a card element is: its area and place, or null. */
  private find(el: Element | null): { ai: number; i: number } | null {
    const c = el?.closest(".lc");
    if (!c) return null;
    for (const [ai, a] of this.areas.entries()) {
      const i = [...a.track.children].indexOf(c);
      if (i >= 0) return { ai, i };
    }
    return null;
  }

  /** The remote came onto a card some other way (the top bar's Down, a click): its row and place taken. */
  private focusIn(e: FocusEvent): void {
    const f = this.find(e.target as Element);
    if (!f || (f.ai === this.area && f.i === this.areas[f.ai].at)) return;
    this.moved = true;
    this.area = f.ai;
    this.areas[f.ai].at = f.i;
    this.place();
  }

  private pointer(e: PointerEvent): void {
    if (e.button !== 0) return;
    const f = this.find(e.target as Element);
    this.pressedCurrent = !!f && f.ai === this.area && f.i === this.areas[f.ai].at;
    if (!f) return;
    this.moved = true;
    this.area = f.ai;
    this.areas[f.ai].at = f.i;
    this.place();
    this.current()?.focus({ preventScroll: true });
  }

  private click(e: MouseEvent): void {
    const f = this.find(e.target as Element);
    if (!f) return;
    const a = this.areas[f.ai];
    // A neighbour of the spotlight's comes to the middle first; a card in the middle, or in a row, opens.
    if (a.shape === "spot" && !this.pressedCurrent) return;
    a.cards[f.i]?.open();
  }

  /** The wheel: up and down between the rows, sideways along the row under the pointer; one step a notch. */
  private wheel(e: WheelEvent): void {
    const now = performance.now();
    if (now < this.wheelLock) return;
    if (now - this.wheelAt > 300) this.wheelX = this.wheelY = 0;
    this.wheelAt = now;
    const dx = e.shiftKey && !e.deltaX ? e.deltaY : e.deltaX;
    const dy = e.shiftKey ? 0 : e.deltaY;
    if (Math.abs(dx) > Math.abs(dy)) this.wheelX += dx;
    else this.wheelY += dy;
    const focused = this.el.contains(document.activeElement);
    if (Math.abs(this.wheelY) >= 50 || Math.abs(this.wheelX) >= 50) this.moved = true;
    if (Math.abs(this.wheelY) >= 50) {
      const to = this.area + Math.sign(this.wheelY);
      this.wheelX = this.wheelY = 0;
      this.wheelLock = now + 180;
      if (to >= 0 && to < this.areas.length) {
        this.area = to;
        this.place();
        if (focused) this.current()?.focus({ preventScroll: true });
      }
    } else if (Math.abs(this.wheelX) >= 50) {
      const dir = Math.sign(this.wheelX);
      this.wheelX = this.wheelY = 0;
      this.wheelLock = now + 180;
      const under = (e.target as Element).closest(".lr, .lounge-spot");
      const ai = this.areas.findIndex((a) => (a.id === "spot" ? under === this.spotEl : under === a.el));
      if (ai < 0) return;
      this.area = ai;
      const a = this.areas[ai];
      const n = a.at + dir;
      if (n >= 0 && n < a.cards.length) a.at = n;
      this.place();
      if (focused) this.current()?.focus({ preventScroll: true });
    }
  }
}

/** What a card is drawn from (its row is drawn again only when this changes). */
function printOf(c: HomeCard): unknown {
  return [c.key, c.title, c.subtitle, c.picture, c.posterSide, c.logo, c.genre, c.next, c.right, c.number, c.live, c.at, c.pills, c.rings,
    c.progress === null ? null : Math.round(c.progress * 400), c.art?.outerHTML];
}

// ---- the cards ----------------------------------------------------------------------------------------------------

/**
 * The card's picture, cropped to fill it: an image through its address (the card's own element in its place if it
 * doesn't come), else the card's own element on the violet ground (a channel's logo: the TV's ownPicture), else null.
 */
function picture(c: HomeCard, cls: string): HTMLElement | null {
  const own = () => (c.art ? h("div.lc-art.lc-own", null, c.art) : null);
  if (c.picture) {
    const img = h("img." + cls, { src: c.picture, alt: "", loading: "lazy", decoding: "async", draggable: "false" }) as HTMLImageElement;
    img.addEventListener(
      "error",
      () => {
        const o = own();
        if (o) img.replaceWith(o);
        else img.remove();
      },
      { once: true },
    );
    return img;
  }
  return own();
}

/** A wide card's picture: cropped to fill it, or (posterSide: a poster and no landscape picture) whole and upright at
 *  the card's right on a dark ground. */
function pictureArea(c: HomeCard): HTMLElement[] {
  if (c.posterSide && c.picture) return [h("div.lc-ground"), h("div.lc-side", null, picture(c, "lc-side-pic"))];
  const p = picture(c, "lc-pic");
  return p ? [p] : [];
}

function bar(fraction: number | null): HTMLElement | null {
  if (fraction === null || !(fraction >= 0)) return null;
  return h("div.lc-bar", null, h("div", { style: { width: `${(Math.min(1, fraction) * 100).toFixed(1)}%` } }));
}

function ringSvg(value: number, colour: string): SVGElement {
  const v = Math.max(0, Math.min(100, Math.round(value)));
  const r = 23, len = 2 * Math.PI * r;
  const s = document.createElementNS("http://www.w3.org/2000/svg", "svg");
  s.setAttribute("viewBox", "0 0 54 54");
  s.setAttribute("aria-hidden", "true");
  s.innerHTML =
    `<circle cx="27" cy="27" r="27" fill="rgba(0,0,0,.7)"/>` +
    `<circle cx="27" cy="27" r="${r}" fill="none" stroke="rgba(255,255,255,.18)" stroke-width="4"/>` +
    `<circle cx="27" cy="27" r="${r}" fill="none" stroke="${/^#[0-9a-f]{3,8}$/i.test(colour) ? colour : "#FFB547"}" stroke-width="4" ` +
    `stroke-linecap="round" stroke-dasharray="${((len * v) / 100).toFixed(2)} ${len.toFixed(2)}" transform="rotate(-90 27 27)"/>`;
  return s;
}

/** Children put in a card, the absent (null) left out. */
function put(el: HTMLElement, ...children: Parameters<typeof append>[1]): void {
  append(el, children);
}

function card(c: HomeCard, shape: HomeShape, i: number): HTMLElement {
  const el = h("div.lc.lc-" + shape, {
    "data-key": c.key,
    role: "link",
    "aria-label": [c.title, c.genre, c.next ?? c.subtitle].filter(Boolean).join(", "),
    tabindex: -1,
  });
  if (!c.picture && !c.art) el.classList.add("no-pic");
  switch (shape) {
    case "spot":
      el.style.left = `calc(var(--u) * ${SPOT_LEFT + i * (SPOT_W + SPOT_GAP)})`;
      put(el, 
        ...pictureArea(c),
        h("div.lc-shade"),
        h(
          "div.spot-foot",
          null,
          h("div.spot-words", null, c.genre ? h("div.spot-genre", null, c.genre) : null, h("div.spot-name", null, c.title)),
          c.pills?.length ? h("div.spot-pills", null, c.pills.map((p) => h("span.spot-pill", null, p))) : null,
        ),
        c.rings?.length
          ? h(
              "div.spot-rings",
              null,
              c.rings.map((r) =>
                h(
                  "div.spot-ring",
                  null,
                  ringSvg(r.value, ringColour(r.value, r.colour)),
                  h("b", null, String(Math.round(r.value)), h("small", null, "%")),
                  h("span", null, r.label),
                ),
              ),
            )
          : null,
        h("div.lc-dim"),
      );
      break;
    case "resume":
      put(el, 
        ...pictureArea(c),
        h("div.lc-corner"),
        h(
          "div.resume-foot",
          null,
          c.logo ? h("img.resume-logo", { src: c.logo, alt: c.title, draggable: "false" }) : h("div.resume-name", null, c.title),
          h(
            "div.resume-line",
            null,
            h("span.resume-play", { "aria-hidden": "true" }),
            h("span.resume-bar", null, h("span", { style: { width: `${Math.max(0, Math.min(1, c.progress ?? 0)) * 100}%` } })),
            c.right ? h("span.resume-left", null, c.right) : null,
          ),
        ),
        h("div.lc-rim"),
        h("div.lc-dim"),
      );
      break;
    case "poster":
    case "coming": {
      const p = picture(c, "lc-pic");
      put(el, ...(p ? [p] : []), p ? null : h("div.poster-name", null, c.title), h("div.lc-dim"));
      break;
    }
    case "live":
      // The channel's number in a violet chip and its name, LIVE in red (or the time it starts); the programme, what
      // is next, and how far through it is along the foot.
      put(el, 
        ...pictureArea(c),
        h("div.lc-wash"),
        h("div.lc-foot"),
        h(
          "div.live-top",
          null,
          c.number ? h("span.live-num", null, c.number) : null,
          h("span.live-channel", null, c.genre ?? ""),
          c.live ? h("span.live-chip", null, "LIVE") : c.at ? h("span.live-at", null, c.at) : null,
        ),
        h("div.wide-words", null, h("div.wide-name", null, c.title), c.next || c.subtitle ? h("div.wide-next", null, c.next ?? c.subtitle) : null),
        bar(c.progress),
        h("div.lc-dim"),
      );
      break;
    default:
      // A wide card: its genre over its name at the foot, the words at the right (and a line under, for cards made
      // before the TV's look).
      put(el, 
        ...pictureArea(c),
        h("div.lc-wash"),
        h("div.lc-foot"),
        h(
          "div.wide-words",
          null,
          c.genre ? h("div.wide-genre", null, c.genre) : null,
          h("div.wide-line", null, h("div.wide-name", null, c.title), c.right ? h("div.wide-right", null, c.right) : null),
          c.next || c.subtitle ? h("div.wide-next", null, c.next ?? c.subtitle) : null,
        ),
        bar(c.progress),
        h("div.lc-dim"),
      );
  }
  return el;
}
