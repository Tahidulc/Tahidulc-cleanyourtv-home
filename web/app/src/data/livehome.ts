/**
 * Home's live TV rows (tvapp LiveNowRow, LoungePage.showLive, and the day's rows for live TV):
 *
 *   Live now        what is on now on the channels the family watches most (their favourites first, then the channels
 *                   watched last, then the rest in the provider's order: OnNowRank without the TV's watch history),
 *                   15 at most, each the programme's picture (the guide's, else the channel's logo on the violet
 *                   ground), its channel's number and name, what is next, how far through
 *   the spotlight   until the films and shows fill it: those programmes that have a picture, 8 at most
 *   the day's rows  data/dayrows.ts's order over: Up next on your channels (always), a seasonal row while in season
 *                   (Christmas, New Year, Valentine's, Halloween), the row for the part of the day, one mood of the day,
 *                   and a few of "On now in <group>" in turn; each from the guide's next eight hours
 */

import type { ChannelInfo, Programme } from "../../../shared/types";
import type { HomeCard, HomeRow } from "../screens/home";
import { viaProxy } from "./api";
import { dayOrder, DayEntry } from "./dayrows";
import { programmes } from "./epg";
import { ALL, FAVOURITES, RECENT, store } from "./store";
import { minutes, range, time } from "../ui/time";
import { logo, progress } from "../ui/widgets";

export const LIVE_MAX = 15, SPOT_MAX = 8, ROW_MAX = 20;
/** How far ahead the day's rows look, and how many of the channels. */
const AHEAD_MS = 8 * 3600_000, CHANNELS_AHEAD = 150;

/** The channels in Live now's order: favourites, then those watched last, then the provider's order. */
export function ranked(): ChannelInfo[] {
  const seen = new Set<string>();
  const out: ChannelInfo[] = [];
  for (const c of [...store.list(FAVOURITES), ...store.list(RECENT), ...store.channels]) {
    if (seen.has(c.key)) continue;
    seen.add(c.key);
    out.push(c);
  }
  return out;
}

export function watchHref(c: ChannelInfo, group = ALL): string {
  return `#/watch/${encodeURIComponent(c.key)}/${encodeURIComponent(group)}`;
}

/** A programme as a card: on now (LIVE, its bar, what is next) or later (its time). */
export function programmeCard(c: ChannelInfo, p: Programme, now = Date.now(), key = c.key): HomeCard {
  const on = p.start <= now && p.stop > now;
  const next = on ? store.next(c.key) : null;
  const href = on ? watchHref(c) : "#/guide";
  return {
    key,
    title: p.title,
    genre: c.name,
    number: c.number > 0 ? String(c.number) : "",
    picture: p.icon ? viaProxy(p.icon) : "",
    // No picture of its own (or it doesn't come): the channel's logo on the violet ground (ProgrammePictures.ownPicture).
    art: logo(c, "lounge-chlogo"),
    live: on,
    at: on ? undefined : time(p.start),
    next: on ? (next && next.start >= p.stop - 60_000 ? `Next ${time(next.start)}  ${next.title}` : `${minutes(p.stop - now)} left`) : range(p.start, p.stop),
    progress: on ? progress(p, now) : null,
    href,
    open: () => (location.hash = href),
    held: () => store.toggleFavourite(c.key),
  };
}

/** Live now's cards. */
export function liveNow(now = Date.now()): HomeCard[] {
  const out: HomeCard[] = [];
  for (const c of ranked()) {
    if (out.length >= LIVE_MAX) break;
    const p = store.now(c.key);
    if (p) out.push(programmeCard(c, p, now));
  }
  return out;
}

/** The spotlight from live TV: programmes on now with a picture, in Live now's order (else none: the slot's own). */
export function liveSpotlight(now = Date.now()): HomeCard[] {
  const out: HomeCard[] = [];
  for (const c of ranked()) {
    if (out.length >= SPOT_MAX) break;
    const p = store.now(c.key);
    if (!p || !p.icon) continue;
    const card = programmeCard(c, p, now, "spot:" + c.key);
    const cat = (p.category.split("|")[0] ?? "").trim();
    card.genre = [c.name, cat].filter(Boolean).join(" · ");
    card.pills = ["LIVE", range(p.start, p.stop)];
    out.push(card);
  }
  return out;
}

// ---- the day's rows ---------------------------------------------------------------------------------------------

interface Prog {
  c: ChannelInfo;
  p: Programme;
}

interface LiveDay extends DayEntry {
  title: string;
  pick(all: Prog[], now: number): Prog[];
}

const match = (re: RegExp) => (x: Prog) => re.test(`${x.p.title} ${x.p.category} ${x.c.group}`);
const onOrSoon = (x: Prog, now: number, until: number) => x.p.stop > now && x.p.start < until;
const todayAt = (now: number, h: number) => {
  const d = new Date(now);
  d.setHours(h, 0, 0, 0);
  return d.getTime() + (h < 5 && new Date(now).getHours() >= 5 ? 86_400_000 : 0);
};

const DAY: LiveDay[] = [
  {
    id: "next",
    when: "head",
    title: "Up next on your channels",
    pick: (all, now) => all.filter((x) => x.p.start > now && x.p.start <= now + 2 * 3600_000),
  },
  { id: "xmas", when: "season:12-01/12-31", title: "Christmas on TV", pick: (all) => all.filter(match(/christmas|xmas|santa|festive|noel|nativity|snowman|elves|\belf\b/i)) },
  { id: "newyear", when: "season:12-30/01-01", title: "Into the new year", pick: (all) => all.filter(match(/new year|hogmanay|countdown|fireworks/i)) },
  { id: "valentine", when: "season:02-01/02-14", title: "Love stories", pick: (all) => all.filter(match(/love|romance|romantic|wedding|valentine/i)) },
  { id: "halloween", when: "season:10-15/10-31", title: "Halloween frights", pick: (all) => all.filter(match(/halloween|horror|haunted|ghost|zombie|vampire|witch/i)) },
  {
    id: "morning",
    when: "part:morning",
    title: "This morning",
    pick: (all, now) => all.filter((x) => onOrSoon(x, now, todayAt(now, 12)) && match(/news|breakfast|kids|children|cartoon/i)(x)),
  },
  {
    id: "afternoon",
    when: "part:afternoon",
    title: "This afternoon",
    pick: (all, now) => all.filter((x) => onOrSoon(x, now, todayAt(now, 17)) && match(/sport|documentar|nature|history|quiz/i)(x)),
  },
  {
    id: "tonight",
    when: "part:evening",
    title: "Tonight",
    pick: (all, now) => all.filter((x) => onOrSoon(x, Math.max(now, todayAt(now, 17)), todayAt(now, 23)) && match(/film|movie|cinema|drama|entertainment/i)(x)),
  },
  {
    id: "late",
    when: "part:late",
    title: "Late night",
    pick: (all, now) => all.filter((x) => onOrSoon(x, now, now + 4 * 3600_000) && match(/film|movie|cinema|music|comedy|thriller|horror/i)(x)),
  },
  { id: "laugh", when: "pick:mood", title: "Something to laugh at", pick: (all) => all.filter(match(/comedy|sitcom|panel show|stand-?up|funny/i)) },
  { id: "real", when: "pick:mood", title: "Real stories", pick: (all) => all.filter(match(/documentar|history|nature|wildlife|science|real life/i)) },
  { id: "edge", when: "pick:mood", title: "Edge of your seat", pick: (all) => all.filter(match(/thriller|crime|action|mystery|detective/i)) },
  { id: "gameon", when: "pick:mood", title: "Game on", pick: (all) => all.filter(match(/sport|football|soccer|match|racing|cricket|rugby|tennis|golf/i)) },
  { id: "listen", when: "pick:mood", title: "Easy listening", pick: (all) => all.filter(match(/music|concert|hits|acoustic|live lounge/i)) },
];

/** The programmes of the channels ranked first, from now to AHEAD_MS (asked of the server once in a while). */
async function ahead(now: number): Promise<Prog[]> {
  const chans = ranked().slice(0, CHANNELS_AHEAD);
  if (!chans.length) return [];
  const map = await programmes(chans.map((c) => c.key), now, now + AHEAD_MS);
  const out: Prog[] = [];
  for (const c of chans) for (const p of map.get(c.key) ?? []) if (p.stop > now) out.push({ c, p });
  return out;
}

/** A row's programmes as cards: one a channel, those on now first, then the soonest; ROW_MAX at most. */
function cardsOf(list: Prog[], now: number, row: string): HomeCard[] {
  const seen = new Set<string>();
  const sorted = [...list].sort((a, b) => Number(b.p.start <= now) - Number(a.p.start <= now) || a.p.start - b.p.start);
  const out: HomeCard[] = [];
  for (const x of sorted) {
    if (out.length >= ROW_MAX || seen.has(x.c.key)) continue;
    seen.add(x.c.key);
    out.push(programmeCard(x.c, x.p, now, `${row}:${x.c.key}@${x.p.start}`));
  }
  return out;
}

/** The day's rows for live TV, in the day's order (a row with fewer than two cards is left out). */
export async function liveDayRows(now = Date.now()): Promise<HomeRow[]> {
  if (!store.channels.length) return [];
  const all = await ahead(now).catch(() => [] as Prog[]);
  const groups: LiveDay[] = [];
  const onNow = new Map<string, number>();
  for (const x of all) if (x.p.start <= now) onNow.set(x.c.group, (onNow.get(x.c.group) ?? 0) + 1);
  for (const g of store.groups.slice(0, 40)) {
    if ((onNow.get(g) ?? 0) < 2) continue;
    groups.push({ id: "group:" + g, when: "", title: `On now in ${store.groupName(g)}`, pick: (list, t) => list.filter((x) => x.c.group === g && x.p.start <= t) });
  }
  const out: HomeRow[] = [];
  for (const e of dayOrder([...DAY, ...groups], "home", new Date(now))) {
    const cards = cardsOf(e.pick(all, now), now, e.id);
    if (cards.length >= 2) out.push({ id: "day:" + e.id, title: e.title, shape: "live", cards: () => cards });
  }
  return out;
}
