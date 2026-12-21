/**
 * The channel list (the TV app's ChannelListScreen): the groups as chips along the top (All, Favourites, Recent, then
 * the provider's own in its order), the group's channels down the left with logo, number, name and what is on now,
 * and the channel the remote is on in detail on the right (now with its progress and description, and next).
 * OK plays it full screen (CH+ and CH− then go through this group); F or the star keeps it as a favourite.
 */

import type { ChannelInfo } from "../../../shared/types";
import { ALL, store } from "../data/store";
import { append, clear, h, icon } from "../ui/dom";
import { focus } from "../ui/focus";
import { minutes, range } from "../ui/time";
import { bar, empty, groupChips, loading, logo, progress } from "../ui/widgets";
import type { ScreenDef } from "./screen";
import { channelMenu } from "../live/actions";
import { liveIcon } from "../live/layer";

let lastGroup = ALL;

export const channels: ScreenDef = {
  tab: "guide",
  async mount(root, params) {
    const view = h("div.channels");
    root.append(viewSwitch("channels"), view);
    view.append(loading());
    await store.ensure().catch(() => undefined);
    let group = params[0] ? params[0] : lastGroup;
    let focusedKey = "";
    const detail = h("aside.detail");
    const list = h("div.channel-list", { role: "list" });

    const showDetail = (c: ChannelInfo | undefined) => {
      clear(detail);
      if (!c) return;
      const now = store.now(c.key);
      const next = store.next(c.key);
      append(detail, [
        logo(c, "detail-logo"),
        h("div.detail-channel", null, h("span.num", null, String(c.number)), c.name, store.isFavourite(c.key) ? icon("star", 18) : null),
        now
          ? h(
              "div.detail-now",
              null,
              h("div.label", null, "On now"),
              h("h2", null, now.title || "No title"),
              h("div.meta", null, range(now.start, now.stop), " · ", `${minutes(now.stop - Date.now())} left`),
              bar(progress(now)),
              now.desc ? h("p.desc", null, now.desc) : null,
            )
          : h("div.detail-now", null, h("div.label", null, "On now"), h("h2.muted", null, store.status?.guide.loading ? "Loading the guide…" : "No guide for this channel")),
        next ? h("div.detail-next", null, h("div.label", null, "Next"), h("div", null, h("b", null, next.title), " · ", range(next.start, next.stop))) : null,
        h("div.detail-keys", null, "OK  Watch     F  Favourite     M  Options     G  Guide"),
      ]);
    };

    const row = (c: ChannelInfo) => {
      const now = store.now(c.key);
      const el = h(
        "div.channel-row",
        {
          "data-nav": "",
          "data-key": c.key,
          role: "listitem",
          onclick: () => play(c),
          onfocus: () => {
            focusedKey = c.key;
            showDetail(c);
          },
        },
        h("span.num", null, String(c.number)),
        logo(c, "row-logo"),
        h(
          "div.row-words",
          null,
          h("div.row-name", null, c.locked ? liveIcon("lock", 14) : null, c.name),
          h("div.row-now", null, now ? now.title : ""),
          now ? bar(progress(now)) : null,
        ),
        h(
          "button.star" + (store.isFavourite(c.key) ? ".on" : ""),
          {
            title: "Favourite (F)",
            tabindex: -1,
            onclick: (e: Event) => {
              e.stopPropagation();
              store.toggleFavourite(c.key);
            },
          },
          icon(store.isFavourite(c.key) ? "star" : "star-off", 18),
        ),
      );
      return el;
    };

    const play = (c: ChannelInfo) => {
      location.hash = `#/watch/${encodeURIComponent(c.key)}/${encodeURIComponent(group)}`;
    };

    const draw = (keepFocus: boolean) => {
      const had = keepFocus ? focusedKey : "";
      const focusWasChip = (document.activeElement as HTMLElement)?.classList.contains("chip");
      clear(view);
      const items = store.list(group);
      clear(list);
      for (const c of items) list.append(row(c));
      const chips = groupChips(group, (g) => {
        group = lastGroup = g;
        draw(false);
        focus(view.querySelector<HTMLElement>(`.chip.on`));
      });
      view.append(chips, h("div.channels-body", null, list, detail));
      if (!items.length) {
        list.append(
          group === ALL
            ? empty("No channels yet", store.status?.error ?? "Your provider's channels are still loading.")
            : empty("Nothing here yet", "Press F on a channel to add it to your favourites."),
        );
        showDetail(undefined);
      }
      const target = (had && list.querySelector<HTMLElement>(`[data-key="${CSS.escape(had)}"]`)) || list.querySelector<HTMLElement>(".channel-row");
      if (focusWasChip) focus(chips.querySelector<HTMLElement>(".chip.on"));
      else if (target) focus(target);
      else showDetail(undefined);
      chips.querySelector<HTMLElement>(".chip.on")?.scrollIntoView({ inline: "nearest", block: "nearest" });
    };
    draw(false);
    const off = store.on(() => draw(true));
    return {
      unmount: off,
      onKey(k) {
        if (k === "fav" && focusedKey) {
          store.toggleFavourite(focusedKey);
          return true;
        }
        const c = store.byKey.get(focusedKey);
        if (k === "menu" && c) {
          channelMenu(c, { group });
          return true;
        }
        return false;
      },
    };
  },
};

/** The views of the Guide tab: Guide, Channels, and Live TV's Recordings, Reminders and Edit channels. */
export function viewSwitch(on: "guide" | "channels" | "recordings" | "reminders" | "edit"): HTMLElement {
  const views: Array<[typeof on, string]> = [
    ["guide", "Guide"],
    ["channels", "Channels"],
    ["recordings", "Recordings"],
    ["reminders", "Reminders"],
    ["edit", "Edit channels"],
  ];
  return h("div.view-switch", null, views.map(([v, words]) => h("a.switch" + (on === v ? ".on" : ""), { href: "#/" + v, "data-nav": "" }, words)));
}
