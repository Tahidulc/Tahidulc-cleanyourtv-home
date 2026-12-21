/**
 * Reminders (#/reminders): the programmes the family asked to be reminded of, soonest first. OK offers to watch the
 * channel or to let the reminder go. A card comes up a minute before each (live/reminders.ts).
 */

import type { Reminder } from "../../../../shared/live";
import { store } from "../../data/store";
import type { ScreenDef } from "../../screens/screen";
import { viewSwitch } from "../../screens/channels";
import { h } from "../../ui/dom";
import { focus } from "../../ui/focus";
import { day, range } from "../../ui/time";
import { empty } from "../../ui/widgets";
import { liveApi, liveData } from "../api";
import { menu, toast } from "../layer";
import { askToNotify } from "../reminders";

export const remindersScreen: ScreenDef = {
  tab: "guide",
  async mount(root) {
    const page = h("div.live-list");
    root.append(viewSwitch("reminders"), page);

    const open = (r: Reminder) =>
      menu(r.title, [
        { label: "Watch the channel", run: () => (location.hash = `#/watch/${encodeURIComponent(r.key)}`) },
        { label: "Remove the reminder", danger: true, run: async () => (liveData.set({ reminders: await liveApi.forget(r.id) }), toast("Reminder removed")) },
      ], `${r.channel} · ${day(r.start)} · ${range(r.start, r.end)}`);

    const draw = () => {
      const had = (document.activeElement as HTMLElement | null)?.dataset?.id;
      const notify =
        "Notification" in window && Notification.permission === "default" && !window.homefieldDesktop
          ? h("button.button", { "data-nav": "", onclick: () => askToNotify() }, "Allow notifications")
          : null;
      page.replaceChildren(
        h("h1", null, "Reminders"),
        h("p.muted.live-note", null, "A card comes up a minute before each, to switch to its channel; a notification too when Homefield is in the background.", notify ? " " : "", notify),
        ...liveData.reminders.map((r) => {
          const c = store.byKey.get(r.key);
          return h(
            "button.live-row",
            { "data-nav": "", "data-id": r.id, onclick: () => open(r) },
            h("span.live-state", null, day(r.start) === day(Date.now()) ? "Today" : day(r.start)),
            h("span.live-words", null, h("span.live-title", null, r.title), h("span.live-sub", null, `${c?.name ?? r.channel} · ${range(r.start, r.end)}`)),
          );
        }),
      );
      if (!liveData.reminders.length) page.append(empty("No reminders", "In the guide, press OK on a programme still to come and choose Remind me."));
      const back = had && page.querySelector<HTMLElement>(`[data-id="${CSS.escape(had)}"]`);
      if (back) focus(back);
      else if (!page.contains(document.activeElement)) focus(page.querySelector<HTMLElement>(".live-row"));
    };
    const off = liveData.on(draw);
    draw();
    liveApi.reminders().then((reminders) => liveData.set({ reminders }), () => undefined);
    return { unmount: off };
  },
};
