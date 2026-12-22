/**
 * Home, as the TV app's Home style New (tvapp LoungePage and LoungeView, the Home the family approved): one big
 * graphite panel under the top bar with the spotlight (one wide card, the ones either side peeking in, dimmed), then
 * rows labelled in small capitals: Continue watching, Live now, Coming up on your channels, Recommended for you, and
 * the day's rows (data/dayrows.ts, as the TV's DayRows picks them). The drawing and the remote are screens/lounge.ts;
 * what is in the rows comes from HOME_ROWS below.
 *
 * HOME_ROWS is where a feature puts its row. A row is a title and a function returning cards (an empty row isn't
 * shown); its `shape` says how its cards are drawn (wide, live, resume, poster, coming, or spot for the spotlight).
 * Four rows are slots another part of the app fills: give your row the same id and it takes the slot's place, title
 * and shape (the first of the same id with cards is shown):
 *
 *   spotlight   the spotlight's cards (films and shows: their backdrops, genres, pills and score rings); live TV's
 *               programmes on now with a picture fill it until then
 *   continue    Continue watching (films and episodes: progress, the time left in `right`, the title's logo in `logo`)
 *   coming      Coming up on your channels (Sports: each game's poster as `art` or `picture`)
 *   recs        Recommended for you (posters)
 *
 * Home is drawn at once from the copy kept at its last visit (data/homecache.ts) and then from the channels and guide
 * as they come, and again each minute for the live bars.
 */

import { store } from "../data/store";
import { liveNow, liveDayRows, liveSpotlight } from "../data/livehome";
import * as homeCache from "../data/homecache";
import { settings } from "../data/settings";
import { vodHomeRow } from "../vod/home";
import { Lounge, LoungeRow } from "./lounge";
import type { ScreenDef } from "./screen";
import { sportsHomeRow } from "../sports/cards";

/** How a row's cards are drawn (LoungeView's areas). */
export type HomeShape = "spot" | "wide" | "live" | "resume" | "poster" | "coming";

/** One card on Home. Only key, title, progress and open are needed; the rest draws it as the TV does where given. */
export interface HomeCard {
  key: string;
  title: string;
  /** A line under the name (a card made before the TV's look: shown as its foot line). */
  subtitle?: string;
  /** An element for the card's picture area (a logo, a poster drawn by the page). */
  art?: HTMLElement;
  /** A picture's address, already through /proxy where it comes from outside (cropped to fill the card). */
  picture?: string;
  /** No landscape picture: the picture (or art) at the card's side on a dark ground, never stretched. */
  posterSide?: boolean;
  /** Continue watching: the title's own logo (its name in spaced capitals when there is none). */
  logo?: string;
  /** The line over the name ("Action · Adventure", a channel's name). */
  genre?: string;
  /** The foot line ("Next 21:00 The News", "38 min left"). */
  next?: string;
  /** Words at the foot's right (Continue watching: the time left, "1hr 12mins"). */
  right?: string;
  /** A channel's number, in the violet chip. */
  number?: string;
  /** LIVE in red at the top right. */
  live?: boolean;
  /** A time in the top right's chip in place of LIVE ("21:00"). */
  at?: string;
  /** The spotlight's pills ("16+", "4K", "LIVE") and score rings (0-100, its label, its colour: else by value). */
  pills?: string[];
  rings?: Array<{ value: number; label: string; colour?: string }>;
  /** 0..1 as the card's bar, or null for none. */
  progress: number | null;
  /** Where OK goes (also lets the copy kept for a fast start be opened before the live data is in). */
  href?: string;
  open(): void;
  /** OK held (M, or F on a channel): My List, a favourite, a reminder. */
  held?(): void;
}

/** A row of Home: its title and its cards now. */
export interface HomeRow {
  id: string;
  title: string;
  shape?: HomeShape;
  cards(): HomeCard[] | Promise<HomeCard[]>;
  /** In place of cards: several rows at once (the day's rows). */
  expand?(): HomeRow[] | Promise<HomeRow[]>;
}

/** The slots and Home's own rows, in the TV's order. Add a row here (or fill a slot by its id). */
export const HOME_ROWS: HomeRow[] = [
  { id: "spotlight", title: "", shape: "spot", cards: () => liveSpotlight() },
  // Filled by Movies and TV Shows: the films and episodes left part-way (vod/home.ts).
  { id: "continue", title: "Continue watching", shape: "resume", cards: () => [] },
  vodHomeRow,
  { id: "live", title: "Live now", shape: "live", cards: () => liveNow() },
  // Filled by Sports: the games on the family's channels, on now and to come, as Coming up's posters (sports/cards.ts).
  { id: "coming", title: "Coming up on your channels", shape: "coming", cards: () => [] },
  sportsHomeRow,
  // Filled by Movies and TV Shows (posters).
  { id: "recs", title: "Recommended for you", shape: "poster", cards: () => [] },
  { id: "day", title: "", shape: "live", cards: () => [], expand: () => liveDayRows() },
];

type Got = Array<{ r: HomeRow; cards: HomeCard[]; shape: HomeShape }>;

/** A row's cards (a row that expands: each of its rows'). */
async function rowCards(r: HomeRow): Promise<Got> {
  if (r.expand) return Promise.all((await r.expand()).map(async (x) => ({ r: x, cards: await x.cards(), shape: x.shape ?? "wide" })));
  return [{ r, cards: await r.cards(), shape: r.shape ?? "wide" }];
}

/** Each row's cards as last collected (a slow row drawn as it was meanwhile). */
const lastGot = new Map<HomeRow, Got>();

/**
 * HOME_ROWS made into the rows to draw: slots filled, the day's rows expanded, a failing row left out. The rows are
 * asked together; one that hasn't answered within waitMs (a feed read from far away) is drawn as it was last time, or
 * as the kept copy had it (before), and late() is called once it has answered, to draw again.
 */
export async function collect(rows: HomeRow[] = HOME_ROWS, o: { waitMs?: number; late?: () => void; before?: LoungeRow[] | null } = {}): Promise<LoungeRow[]> {
  const got = new Map<HomeRow, Got>();
  const asked = rows.map((r) =>
    rowCards(r).then(
      (g) => void got.set(r, g),
      // one row's trouble never takes Home down
      () => void got.set(r, []),
    ),
  );
  const all = Promise.all(asked);
  let timer: ReturnType<typeof setTimeout> | undefined;
  await Promise.race([all, new Promise<void>((ok) => (timer = setTimeout(ok, o.waitMs ?? 400)))]);
  clearTimeout(timer);
  if (got.size < rows.length) {
    // The late rows kept for the next draw (which late() asks for).
    all.then(() => {
      for (const [r, g] of got) lastGot.set(r, g);
      o.late?.();
    });
  }
  const out: LoungeRow[] = [];
  const at = new Map<string, number>();
  const add = (r: HomeRow, cards: HomeCard[], shape: HomeShape) => {
    const i = at.get(r.id);
    if (i === undefined) {
      at.set(r.id, out.length);
      out.push({ id: r.id, title: r.title, shape, cards });
    } else if (!out[i].cards.length && cards.length) {
      // A slot filled: its place and title, the filler's shape when it says one.
      out[i] = { ...out[i], title: r.title || out[i].title, shape: r.shape ?? out[i].shape, cards };
    }
  };
  for (const r of rows) {
    let g = got.get(r);
    if (g) lastGot.set(r, g);
    else {
      g = lastGot.get(r);
      if (!g) {
        // Not answered yet, never drawn: as the kept copy had its row.
        const kept = o.before?.find((k) => k.id === r.id && k.cards.length);
        g = kept && !r.expand ? [{ r, cards: kept.cards, shape: kept.shape }] : [];
      }
    }
    for (const x of g) add(x.r, x.cards, x.shape);
  }
  return out;
}

export const home: ScreenDef = {
  tab: "home",
  async mount(root) {
    const view = new Lounge(root);
    const kept = homeCache.load();
    if (kept) view.show(kept);
    else view.waiting();
    let alive = true;
    let drawing = false;
    let again = false;
    // Until the channels are read (or couldn't be), the kept copy stays: a draw before then would have less in it.
    let ready = false;
    // late: drawn again for rows that answered after the last draw (which asks for no further draw).
    const draw = async (late = false) => {
      if (!alive || (kept && !ready)) return;
      if (drawing) {
        again = true;
        return;
      }
      drawing = true;
      try {
        const rows = await collect(HOME_ROWS, { before: kept, late: late ? undefined : () => draw(true) });
        if (!alive) return;
        view.show(rows);
        if (!rows.some((r) => r.cards.length)) {
          view.note(store.loaded ? "Homefield" : "Welcome to Homefield", store.status?.error ?? (store.loaded ? "Open the guide to start watching." : "Loading your channels…"));
        } else view.note("", "");
        // Kept once the channels are in (a draw before then has less in it than the copy it would replace).
        if (store.loaded) homeCache.save(rows);
      } finally {
        drawing = false;
        if (again && alive) {
          again = false;
          draw();
        }
      }
    };
    store
      .ensure()
      .catch(() => undefined)
      .then(() => {
        ready = true;
        draw();
      });
    const offStore = store.on(() => draw());
    const offSettings = settings.on((k) => (k === null || k === "look.progress" ? draw() : undefined));
    // Each minute: the live bars, and the day's rows when the part of the day turns.
    const timer = window.setInterval(() => draw(), 60_000);
    return {
      onKey: (k) => view.key(k),
      unmount() {
        alive = false;
        offStore();
        offSettings();
        window.clearInterval(timer);
        view.unmount();
      },
    };
  },
};
