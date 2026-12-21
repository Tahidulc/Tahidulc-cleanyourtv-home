/**
 * A channel's programme archive (the TV app's ArchiveScreen, #/archive/<key>): the days its provider keeps (catch-up),
 * as chips, and each day's programmes that have begun, the latest at the remote; OK plays one from the archive.
 */

import type { Programme } from "../../../../shared/types";
import { programmes } from "../../data/epg";
import { store } from "../../data/store";
import type { ScreenDef } from "../../screens/screen";
import { clear, h } from "../../ui/dom";
import { focus } from "../../ui/focus";
import { day, minutes, range } from "../../ui/time";
import { empty, loading, logo } from "../../ui/widgets";
import { inArchive, programmeMenu, replay } from "../actions";
import { liveIcon } from "../layer";

const DAY = 86_400_000;
/** The guide keeps a week behind at most (server/src/library.ts behindMs). */
const MOST_DAYS = 7;

export const archiveScreen: ScreenDef = {
  tab: "guide",
  async mount(root, params) {
    const page = h("div.archive");
    root.append(page);
    page.append(loading());
    await store.ensure().catch(() => undefined);
    clear(page);
    const c = store.byKey.get(params[0] ?? "");
    if (!c) {
      page.append(empty("That channel isn't in your list", "It may have been hidden, or your provider removed it."));
      return {};
    }
    if (!c.archiveDays) {
      page.append(empty(`${c.name} keeps no archive`, "Your provider doesn't offer catch-up for this channel."));
      return {};
    }
    const midnight = new Date();
    midnight.setHours(0, 0, 0, 0);
    const days = Array.from({ length: Math.min(c.archiveDays, MOST_DAYS) + 1 }, (_, i) => midnight.getTime() - i * DAY).filter(
      (d) => d + DAY > Date.now() - c.archiveDays * DAY,
    );
    let chosen = days[0];
    const chips = h("div.chips");
    const list = h("div.archive-list", { role: "list" });
    page.append(
      h(
        "header.archive-head",
        null,
        logo(c, "band-logo"),
        h("div", null, h("div.label", null, "Programme archive"), h("h1", null, c.name), h("p.muted", null, `Catch-up keeps ${c.archiveDays} day${c.archiveDays === 1 ? "" : "s"}`)),
      ),
      chips,
      list,
    );

    const dayName = (d: number) => (d === days[0] ? "Today" : d === days[1] ? "Yesterday" : day(d));
    const drawChips = () =>
      chips.replaceChildren(
        ...days.map((d) => h("button.chip" + (d === chosen ? ".on" : ""), { "data-nav": "", onclick: () => ((chosen = d), drawChips(), drawDay(true)) }, dayName(d))),
      );

    const row = (p: Programme) => {
      const now = Date.now();
      const onNow = p.stop > now;
      return h(
        "button.archive-row",
        { "data-nav": "", "data-start": String(p.start), role: "listitem", onclick: () => replay(c, p) },
        h("span.archive-time", null, range(p.start, p.stop)),
        h(
          "span.archive-words",
          null,
          h("span.archive-title", null, p.title || "No title", onNow ? h("span.archive-now", null, "On now") : null),
          p.desc ? h("span.archive-desc", null, p.desc) : null,
        ),
        h("span.archive-length", null, minutes(p.stop - p.start)),
        liveIcon("replay", 18),
      );
    };

    let token = 0;
    const drawDay = async (focusRow: boolean) => {
      const t = ++token;
      list.replaceChildren(h("div.spinner"));
      const now = Date.now();
      const got = await programmes([c.key], chosen, Math.min(chosen + DAY, now)).catch(() => new Map<string, Programme[]>());
      if (t !== token) return;
      const shown = (got.get(c.key) ?? []).filter((p) => p.start >= chosen && inArchive(c, p, now));
      list.replaceChildren(...shown.map(row));
      if (!shown.length) list.append(empty("Nothing in the archive that day", store.status?.guide.loading ? "The guide is still loading." : "The guide has no programmes for it."));
      // The latest at the remote.
      const last = list.querySelector<HTMLElement>(".archive-row:last-of-type");
      if (focusRow && last) focus(last);
    };
    drawChips();
    await drawDay(true);
    if (!list.querySelector(".archive-row")) focus(chips.querySelector<HTMLElement>(".chip.on"));

    return {
      onKey(k) {
        if (k !== "menu") return false;
        const el = document.activeElement as HTMLElement | null;
        const start = Number(el?.dataset.start);
        if (!Number.isFinite(start)) return false;
        programmes([c.key], start, start + 1).then((m) => {
          const p = m.get(c.key)?.find((x) => x.start === start);
          if (p) programmeMenu(c, p);
        });
        return true;
      },
    };
  },
};
