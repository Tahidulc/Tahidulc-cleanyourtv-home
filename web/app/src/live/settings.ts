/**
 * Live TV's part of Settings (the TV app's prefs/ pages for channels, the guide, recordings and parental control):
 * the way to Playlists, Edit channels, Profiles, Recordings and Reminders; one row per channel and its quality; the
 * channels' order; the guide's time shift; programme pictures; recording margins; and the parents' PIN, its locks,
 * hide mode and the lock on Settings. screens/settings.ts puts it in its page with liveSettings().
 */

import type { LiveSettings, QualityPick, SortKind } from "../../../shared/live";
import { h } from "../ui/dom";
import { focus } from "../ui/focus";
import { time } from "../ui/time";
import { liveApi, liveData, refreshChannels } from "./api";
import { ask, toast } from "./layer";
import { choosePin, unlock, withPin } from "./pin";

const QUALITY: Array<[QualityPick, string]> = [
  ["best", "The best there is"],
  ["uhd", "4K (UHD)"],
  ["fhd", "Full HD"],
  ["hd", "HD"],
  ["sd", "SD"],
];
const SORT: Array<[SortKind, string]> = [
  ["playlist", "As the playlist has them"],
  ["name", "By name"],
  ["number", "By number"],
];

export function liveSettings(): HTMLElement {
  const box = h("div.live-settings");
  let s: LiveSettings | null = null;

  const save = async (p: Partial<LiveSettings>, guideMoved = false) => {
    try {
      s = await liveApi.saveSettings(p);
      draw();
      await refreshChannels(guideMoved);
    } catch (e) {
      toast((e as Error).message, "error");
    }
  };
  const parental = async (change: Parameters<typeof liveApi.changeParental>[0]) => {
    try {
      const st = await withPin(() => liveApi.changeParental(change));
      if (st) liveData.set({ parental: st });
      await refreshChannels();
    } catch (e) {
      toast((e as Error).message, "error");
    }
  };

  const toggle = (id: string, label: string, words: string, on: boolean, change: (on: boolean) => void) =>
    h(
      "button.settings-toggle" + (on ? ".on" : ""),
      { "data-nav": "", "data-set": id, role: "switch", "aria-checked": String(on), onclick: () => change(!on) },
      h("span.toggle-words", null, h("b", null, label), h("span", null, words)),
      h("span.toggle-knob"),
    );
  /** A setting with a few values: OK goes to the next. */
  const choice = <T extends string | number>(id: string, label: string, words: string, values: Array<[T, string]>, now: T, change: (v: T) => void) => {
    const i = Math.max(0, values.findIndex(([v]) => v === now));
    return h(
      "button.settings-toggle.settings-choice",
      { "data-nav": "", "data-set": id, onclick: () => change(values[(i + 1) % values.length][0]) },
      h("span.toggle-words", null, h("b", null, label), h("span", null, words)),
      h("span.choice-value", null, values[i][1], " ›"),
    );
  };
  /** A number with − and + beside it. */
  const stepper = (id: string, label: string, words: string, value: string, down: () => void, up: () => void) =>
    h(
      "div.settings-stepper",
      null,
      h("span.toggle-words", null, h("b", null, label), h("span", null, words)),
      h("button.round", { "data-nav": "", "data-set": id + "-", "aria-label": "Less", onclick: down }, "−"),
      h("span.choice-value", null, value),
      h("button.round", { "data-nav": "", "data-set": id + "+", "aria-label": "More", onclick: up }, "+"),
    );

  const shift = (m: number) => (m === 0 ? "None" : `${m > 0 ? "+" : "−"}${Math.abs(m) >= 60 ? `${Math.floor(Math.abs(m) / 60)} h${Math.abs(m) % 60 ? ` ${Math.abs(m) % 60} min` : ""}` : `${Math.abs(m)} min`}`);

  const draw = () => {
    const had = (document.activeElement as HTMLElement | null)?.dataset?.set;
    const p = liveData.parental;
    const links = h(
      "div.settings-actions",
      null,
      ...[
        ["#/playlists", "Playlists"],
        ["#/edit", "Edit channels"],
        ["#/profiles/manage", "Profiles"],
        ["#/recordings", "Recordings"],
        ["#/reminders", "Reminders"],
      ].map(([href, words]) => h("a.button", { href, "data-nav": "", "data-set": "link" + href }, words)),
    );
    const parts: HTMLElement[] = [h("h2", null, "Live TV"), links];
    if (s) {
      const cur = s;
      parts.push(
        toggle("merge", "One row per channel", "A channel's SD, HD, FHD and UHD versions as one row.", cur.mergeVersions, (on) => save({ mergeVersions: on })),
        choice("quality", "Quality", "Which version plays, unless chosen for the channel (its menu, Quality).", QUALITY, cur.quality, (v) => save({ quality: v })),
        choice("sort", "Channel order", "Within each category (one moved by hand keeps its own order).", SORT, cur.sort === "manual" ? "playlist" : cur.sort, (v) => save({ sort: v })),
        stepper(
          "shift",
          "Guide time shift",
          "When the guide's times are off by a time zone.",
          shift(cur.guideShiftMin),
          () => save({ guideShiftMin: Math.max(-720, cur.guideShiftMin - 30) }, true),
          () => save({ guideShiftMin: Math.min(720, cur.guideShiftMin + 30) }, true),
        ),
        toggle("pictures", "Programme pictures", "Look up a picture by the programme's title (TVMaze) when the guide has none.", cur.pictureLookup, (on) => save({ pictureLookup: on })),
        stepper("before", "Record from", "Minutes before a programme starts.", `${cur.recordBefore} min`, () => save({ recordBefore: Math.max(0, cur.recordBefore - 1) }), () => save({ recordBefore: Math.min(30, cur.recordBefore + 1) })),
        stepper("after", "Record until", "Minutes after it ends.", `${cur.recordAfter} min`, () => save({ recordAfter: Math.max(0, cur.recordAfter - 5) }), () => save({ recordAfter: Math.min(60, cur.recordAfter + 5) })),
      );
    }
    const pin: HTMLElement[] = [h("h2", null, "Parental control")];
    if (!p.hasPin) {
      pin.push(
        h("p.muted", null, "A PIN locks channels and categories (Edit channels, or a channel's menu), keeps Kids profiles in, and can lock Settings."),
        h("div.settings-actions", null, h("button.button", { "data-nav": "", "data-set": "pin-set", onclick: () => choosePin().then(draw) }, "Set a PIN")),
      );
    } else {
      const openNow = liveData.open;
      pin.push(
        h(
          "div.settings-item",
          null,
          h("span.settings-label", null, "Now"),
          h("span.settings-value", null, openNow ? `Open until ${time(p.openUntil)}` : "Locked", ` · ${p.channels.length} channel${p.channels.length === 1 ? "" : "s"} and ${p.groups.length} categor${p.groups.length === 1 ? "y" : "ies"} locked`),
        ),
        toggle("hide", "Hide locked channels", "Left out of the lists until the PIN is entered (else they ask for it).", p.hide, (on) => parental({ hide: on })),
        toggle("lock-settings", "Lock Settings", "Settings, Edit channels and Playlists ask for the PIN.", p.settingsLocked, (on) => parental({ settingsLocked: on })),
        h(
          "div.settings-actions",
          null,
          openNow
            ? h("button.button", { "data-nav": "", "data-set": "pin-lock", onclick: async () => (liveData.set({ parental: await liveApi.lock() }), await refreshChannels(), toast("Locked")) }, "Lock now")
            : h("button.button", { "data-nav": "", "data-set": "pin-open", onclick: () => unlock().then(draw) }, "Enter the PIN"),
          h("button.button", { "data-nav": "", "data-set": "pin-change", onclick: () => choosePin().then(draw) }, "Change the PIN"),
          h(
            "button.button.button-danger",
            {
              "data-nav": "",
              "data-set": "pin-remove",
              onclick: async () => {
                if (!(await ask("Remove the PIN?", "Every lock goes with it.", "Remove", true))) return;
                await parental({ newPin: "" });
                toast("The PIN is removed");
              },
            },
            "Remove the PIN",
          ),
        ),
      );
    }
    box.replaceChildren(h("section.settings-group", null, ...parts), h("section.settings-group", null, ...pin));
    const back = had && box.querySelector<HTMLElement>(`[data-set="${CSS.escape(had)}"]`);
    if (back) focus(back);
  };

  draw();
  // Drawn again as the PIN's state changes; once the page is gone, the listener goes at the next change.
  const off = liveData.on(() => (box.isConnected ? draw() : off()));
  Promise.all([liveApi.settings(), liveData.ensure()])
    .then(([got]) => {
      s = got;
      draw();
    })
    .catch(() => undefined);
  return box;
}
