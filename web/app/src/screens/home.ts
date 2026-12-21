/**
 * Home (the TV app's HomeScreen): rows of cards. Each row comes from a HomeRow provider; the foundation has three
 * (Continue watching: the recent channels; Favourites; On now: what the guide says is on). Later features add theirs
 * to HOME_ROWS (Coming up in sport, Movies and Shows to continue, Recently added...) — see web/README.md.
 */

import type { ChannelInfo } from "../../../shared/types";
import { ALL, FAVOURITES, RECENT, store } from "../data/store";
import { clear, h } from "../ui/dom";
import { focus } from "../ui/focus";
import { minutes } from "../ui/time";
import { bar, empty, loading, logo, progress } from "../ui/widgets";
import { vodHomeRow } from "../vod/home";
import type { ScreenDef } from "./screen";
import { sportsHomeRow } from "../sports/cards";

/** One card on Home. */
export interface HomeCard {
  key: string;
  title: string;
  subtitle: string;
  /** A logo or picture element for the card's top. */
  art: HTMLElement;
  /** 0..1 shown as a bar, or null for none. */
  progress: number | null;
  open(): void;
}

/** A row of Home: its title and its cards now (an empty row isn't shown). */
export interface HomeRow {
  id: string;
  title: string;
  cards(): HomeCard[] | Promise<HomeCard[]>;
}

function channelCard(c: ChannelInfo, group: string): HomeCard {
  const now = store.now(c.key);
  return {
    key: c.key,
    title: c.name,
    subtitle: now ? `${now.title} · ${minutes(now.stop - Date.now())} left` : c.group,
    art: logo(c, "card-logo"),
    progress: now ? progress(now) : null,
    open: () => (location.hash = `#/watch/${encodeURIComponent(c.key)}/${encodeURIComponent(group)}`),
  };
}

export const HOME_ROWS: HomeRow[] = [
  { id: "recent", title: "Continue watching", cards: () => store.list(RECENT).slice(0, 12).map((c) => channelCard(c, RECENT)) },
  { id: "favourites", title: "Favourites", cards: () => store.list(FAVOURITES).slice(0, 30).map((c) => channelCard(c, FAVOURITES)) },
  {
    id: "onnow",
    title: "On now",
    cards: () =>
      store.channels
        .filter((c) => store.now(c.key))
        .slice(0, 30)
        .map((c) => channelCard(c, ALL)),
  },
  vodHomeRow,
  sportsHomeRow,
];

export const home: ScreenDef = {
  tab: "home",
  async mount(root) {
    const page = h("div.home");
    root.append(page);
    page.append(loading());
    await store.ensure().catch(() => undefined);
    const draw = async () => {
      const had = (document.activeElement as HTMLElement)?.dataset?.card;
      const rows: HTMLElement[] = [];
      for (const r of HOME_ROWS) {
        const cards = await r.cards();
        if (!cards.length) continue;
        rows.push(
          h(
            "section.row",
            null,
            h("h2.row-title", null, r.title),
            h(
              "div.cards",
              null,
              cards.map((c) =>
                h(
                  "div.card",
                  { "data-nav": "", "data-card": `${r.id}:${c.key}`, onclick: () => c.open(), title: c.title },
                  h("div.card-art", null, c.art),
                  h("div.card-words", null, h("div.card-title", null, c.title), h("div.card-sub", null, c.subtitle)),
                  c.progress !== null ? bar(c.progress) : null,
                ),
              ),
            ),
          ),
        );
      }
      clear(page);
      page.append(h("h1.home-hello", null, greeting()));
      if (!rows.length) page.append(empty("Welcome to Homefield", store.status?.error ?? "Open the guide to start watching."));
      page.append(...rows);
      const back = had && page.querySelector<HTMLElement>(`[data-card="${CSS.escape(had)}"]`);
      if (back) focus(back);
    };
    const off = store.on(() => {
      draw();
    });
    await draw();
    return { unmount: off };
  },
};

function greeting(): string {
  const h = new Date().getHours();
  return h < 12 ? "Good morning" : h < 18 ? "Good afternoon" : "Good evening";
}
