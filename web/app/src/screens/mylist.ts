/**
 * My List (the TV app's MyListScreen, in the 07 look): its lists down a glass column, each with how many, and the list
 * the remote is on beside it as cards:
 *
 *   Continue watching   where each film or episode was left, how far in; OK opens its page with Resume on
 *   My movies           the films kept on My List (a title page's My List button), the one added last first
 *   My TV shows         the series kept
 *
 * Up and Down go along the lists (each shown at once), Right goes into one; M (Menu) on a card takes it off (Continue
 * watching: forgets where it was left). Back from the cards comes to the lists, then the tab bar.
 *
 * More lists join from other parts of the app by adding a MyListSection to MYLIST_SECTIONS (the TV app also has My TV
 * programmes, reminders and recordings here).
 */

import type { VodCard } from "../../../shared/vod";
import { clear, h } from "../ui/dom";
import { focus } from "../ui/focus";
import { empty, loading } from "../ui/widgets";
import { vodApi } from "../vod/api";
import { continueCard, posterCard } from "../vod/cards";
import type { ScreenDef } from "./screen";

export interface MyListItem {
  key: string;
  el: HTMLElement;
  /** Takes it off the list (M / Menu on it). */
  remove?(): Promise<void>;
}

export interface MyListSection {
  id: string;
  name: string;
  /** Said when the list is empty. */
  none: string;
  /** Cards drawn wide (16:9) rather than as posters. */
  wide?: boolean;
  items(): Promise<MyListItem[]>;
}

// One answer from the server serves the three lists of a draw.
let mine: Promise<{ items: VodCard[]; continue: VodCard[] }> | null = null;
const fresh = () => (mine ??= vodApi.mylist().finally(() => window.setTimeout(() => (mine = null), 500)));

export const MYLIST_SECTIONS: MyListSection[] = [
  {
    id: "continue",
    name: "Continue watching",
    none: "Films and episodes you stop part-way show here, to carry on from where you were.",
    wide: true,
    items: async () => (await fresh()).continue.map((c) => ({ key: c.key, el: continueCard(c), remove: () => vodApi.forgetResume(c.key) })),
  },
  {
    id: "movies",
    name: "My movies",
    none: "Press My List on a film's page to keep it here.",
    items: async () =>
      (await fresh()).items.filter((c) => !c.series).map((c) => ({ key: c.key, el: posterCard(c), remove: () => vodApi.setInList(c.key, false).then(() => undefined) })),
  },
  {
    id: "shows",
    name: "My TV shows",
    none: "Press My List on a show's page to keep it here.",
    items: async () =>
      (await fresh()).items.filter((c) => c.series).map((c) => ({ key: c.key, el: posterCard(c), remove: () => vodApi.setInList(c.key, false).then(() => undefined) })),
  },
];

let shown = "continue";

export const myList: ScreenDef = {
  tab: "mylist",
  async mount(root) {
    root.scrollTop = 0;
    const lists = h("nav.ml-lists", { "aria-label": "Lists" });
    const body = h("div.ml-body");
    root.append(h("div.mylist", null, lists, body));
    body.append(loading("Loading your lists…"));
    let alive = true;
    const got = new Map<string, MyListItem[]>();
    await Promise.all(
      MYLIST_SECTIONS.map(async (s) =>
        got.set(
          s.id,
          await s.items().catch(() => []),
        ),
      ),
    );
    if (!alive) return {};
    if (!MYLIST_SECTIONS.some((s) => s.id === shown)) shown = MYLIST_SECTIONS[0].id;
    // Where something is kept, the first such list (unless one was chosen before).
    if (!got.get(shown)?.length) shown = MYLIST_SECTIONS.find((s) => got.get(s.id)?.length)?.id ?? shown;

    const show = (id: string) => {
      shown = id;
      const s = MYLIST_SECTIONS.find((x) => x.id === id)!;
      for (const b of lists.querySelectorAll<HTMLElement>(".ml-list")) b.classList.toggle("on", b.dataset.list === id);
      clear(body);
      const items = got.get(id) ?? [];
      body.append(h("h1", null, s.name));
      if (!items.length) body.append(empty("Nothing here yet", s.none));
      else {
        body.append(h("div.ml-grid" + (s.wide ? ".wide" : ""), { "data-art-row": "" }, items.map((i) => i.el)));
        if (items.some((i) => i.remove)) body.append(h("p.ml-hint", null, s.id === "continue" ? "M on a card takes it off Continue watching." : "M on a card takes it off My List."));
      }
    };
    for (const s of MYLIST_SECTIONS) {
      const b = h(
        "button.ml-list",
        { "data-nav": "", "data-list": s.id, onclick: () => show(s.id) },
        h("span", null, s.name),
        h("span.ml-count", null, String(got.get(s.id)?.length ?? 0)),
      );
      b.addEventListener("focus", () => shown !== s.id && show(s.id));
      lists.append(b);
    }
    lists.querySelector<HTMLElement>(`[data-list="${shown}"]`)?.setAttribute("data-autofocus", "");
    show(shown);

    const removeFocused = async () => {
      const el = document.activeElement as HTMLElement | null;
      const items = got.get(shown) ?? [];
      const i = items.findIndex((x) => x.el === el);
      if (i < 0 || !items[i].remove) return;
      await items[i].remove!().catch(() => undefined);
      items.splice(i, 1);
      const count = lists.querySelector<HTMLElement>(`[data-list="${shown}"] .ml-count`);
      if (count) count.textContent = String(items.length);
      const next = items[i] ?? items[i - 1];
      show(shown);
      focus(next?.el ?? lists.querySelector<HTMLElement>(`[data-list="${shown}"]`));
    };

    return {
      unmount() {
        alive = false;
      },
      onKey(k) {
        if (k === "menu" && body.contains(document.activeElement)) {
          removeFocused();
          return true;
        }
        if (k === "back" && body.contains(document.activeElement)) return focus(lists.querySelector<HTMLElement>(`[data-list="${shown}"]`));
        return false;
      },
    };
  },
};
