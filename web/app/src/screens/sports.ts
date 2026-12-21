/**
 * Sports (the TV's SportsScreen): today's games across the sports, live first with their scores, then what is still to
 * come, then the results, each with its competition's logo and the family's channels showing it (a 4K version before
 * its HD one). OK on a game watches it on the best of them; Match centre opens its page. Coming up is a row of posters
 * for the games still to come on the family's channels. The scoreboard's settings open from here too.
 *
 * Read every 30 seconds while open (the server keeps ESPN's answers for less than that).
 */

import type { SportsGame, TodayResponse } from "../../../shared/sports";
import { clear, h } from "../ui/dom";
import { focus } from "../ui/focus";
import type { RemoteKey } from "../ui/keys";
import { empty, loading } from "../ui/widgets";
import { gameCard, posterCard, today } from "../sports/cards";
import { closePanel, openPanel, panelKey, panelOpen } from "../sports/panel";
import type { ScreenDef } from "./screen";

const REFRESH_MS = 30_000;

function section(title: string, cls: string, items: HTMLElement[]): HTMLElement | null {
  if (!items.length) return null;
  return h("section.sp-section", null, h("h2.row-title", null, title), h("div." + cls, null, items));
}

export const sports: ScreenDef = {
  tab: "sports",
  async mount(root) {
    const page = h("div.sports");
    root.append(page);
    page.append(loading("Loading today's games…"));
    let timer = 0;
    let gone = false;

    const draw = (t: TodayResponse) => {
      const had = (document.activeElement as HTMLElement | null)?.dataset?.game;
      const live = t.games.filter((g) => g.state === "in");
      const later = t.games.filter((g) => g.state === "pre");
      const done = t.games.filter((g) => g.state === "post");
      const coming = t.comingUp.filter((g: SportsGame) => g.state === "pre").slice(0, 12);
      clear(page);
      page.append(
        h(
          "div.sp-head",
          null,
          h("div", null, h("h1", null, "Sports"), h("p.sp-date", null, new Date(t.at || Date.now()).toLocaleDateString([], { weekday: "long", day: "numeric", month: "long" }))),
          h("button.button", { "data-nav": "", onclick: () => openPanel(page) }, "Scoreboard settings"),
        ),
      );
      if (t.failed.length) page.append(h("p.sp-failed", null, `Not answering just now: ${t.failed.join(", ")}. Their games are kept from before.`));
      const parts = [
        section("Live now", "sp-grid", live.map(gameCard)),
        section("Coming up", "sp-posters", coming.map(posterCard)),
        section("Later today", "sp-grid", later.map(gameCard)),
        section("Results", "sp-grid", done.map(gameCard)),
      ].filter((x): x is HTMLElement => !!x);
      if (!parts.length) page.append(empty("No games today", "There are no games in the competitions Homefield follows today."));
      page.append(...parts);
      const back = had && page.querySelector<HTMLElement>(`[data-game="${CSS.escape(had)}"]`);
      if (back) focus(back);
      else if (!page.contains(document.activeElement)) focus(page.querySelector<HTMLElement>(".sp-game, .sp-poster"));
    };

    const read = async () => {
      try {
        const t = await today(REFRESH_MS - 1000);
        if (!gone && !panelOpen()) draw(t);
      } catch (e) {
        if (!gone && !page.querySelector(".sp-section")) {
          clear(page);
          page.append(empty("Sports didn't load", e instanceof Error ? e.message : String(e)));
        }
      }
      if (!gone) timer = window.setTimeout(read, REFRESH_MS);
    };
    await read();

    return {
      unmount() {
        gone = true;
        window.clearTimeout(timer);
        closePanel();
      },
      onKey(k: RemoteKey) {
        if (panelOpen()) return panelKey(k);
        if (k === "menu") {
          openPanel(page);
          return true;
        }
        return false;
      },
    };
  },
};
