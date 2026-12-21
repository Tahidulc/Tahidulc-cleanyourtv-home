/**
 * Settings: the TV service signed in to (its kind and host, never the login), its channels and guide, reloading them,
 * changing provider, signing out, and the player's choices. The TV app's many settings pages (tvapp *Settings.java,
 * prefs/) are added here as sections: see web/README.md.
 */

import { api } from "../data/api";
import { forgetGuide } from "../data/epg";
import { store } from "../data/store";
import { live } from "../player/live";
import { liveSettings } from "../live/settings";
import { clear, h } from "../ui/dom";
import { day, time } from "../ui/time";
import { vodSettings } from "../vod/settings";
import type { ScreenDef } from "./screen";

export const settings: ScreenDef = {
  tab: "settings",
  async mount(root) {
    const page = h("div.settings");
    root.append(page);
    const draw = async () => {
      const s = await store.refreshStatus();
      clear(page);
      const g = s.guide;
      const guideLine = g.loading
        ? "Loading…"
        : g.error
          ? g.error
          : g.fetchedAt
            ? `${g.programmes.toLocaleString()} programmes · read ${day(g.fetchedAt)} ${time(g.fetchedAt)}`
            : s.source?.hasGuide
              ? "Not read yet"
              : "Your playlist names no guide. Sign in again with a guide address.";
      const message = h("p.form-message", { role: "status" });
      page.append(
        h("h1", null, "Settings"),
        h(
          "section.settings-group",
          null,
          h("h2", null, "TV service"),
          item("Signed in to", s.source?.describe ?? "Nothing yet"),
          item("Channels", s.error ? s.error : `${s.channels.toLocaleString()} channels in ${store.groups.length} groups`),
          item("Guide", guideLine),
          h(
            "div.settings-actions",
            null,
            h(
              "button.button",
              {
                "data-nav": "",
                "data-autofocus": "",
                onclick: async () => {
                  message.textContent = "Reading your channels and guide again…";
                  try {
                    await api.reload();
                    forgetGuide();
                    await store.load();
                    message.textContent = "Up to date.";
                  } catch (e) {
                    message.textContent = (e as Error).message;
                  }
                  draw();
                },
              },
              "Reload channels and guide",
            ),
            h("a.button", { href: "#/signin", "data-nav": "" }, "Change provider"),
            h(
              "button.button.button-danger",
              {
                "data-nav": "",
                onclick: async () => {
                  live.stop();
                  store.status = await api.signOut();
                  store.reset();
                  forgetGuide();
                  location.hash = "#/signin";
                },
              },
              "Sign out",
            ),
          ),
          message,
        ),
        liveSettings(),
        h(
          "section.settings-group",
          null,
          h("h2", null, "Player"),
          toggle("Play HLS first", "When a channel offers both, play its HLS stream instead of MPEG-TS.", store.prefs.preferHls, async (on) => {
            store.prefs = await api.savePrefs({ preferHls: on });
          }),
        ),
        vodSettings(),
        h(
          "section.settings-group",
          null,
          h("h2", null, "Keys"),
          h(
            "p.muted.keys",
            null,
            "Arrows move · Enter is OK · Esc is Back · Page Up/Down change channel · L last channel · I info · F favourite · P picture-in-picture · U mute · G guide · / search · digits tune a number",
          ),
        ),
      );
    };
    await draw();
    return {};
  },
};

function item(label: string, value: string): HTMLElement {
  return h("div.settings-item", null, h("span.settings-label", null, label), h("span.settings-value", null, value));
}

function toggle(label: string, words: string, on: boolean, change: (on: boolean) => void): HTMLElement {
  const el = h(
    "button.settings-toggle" + (on ? ".on" : ""),
    {
      "data-nav": "",
      role: "switch",
      "aria-checked": String(on),
      onclick: () => {
        on = !on;
        el.classList.toggle("on", on);
        el.setAttribute("aria-checked", String(on));
        change(on);
      },
    },
    h("span.toggle-words", null, h("b", null, label), h("span", null, words)),
    h("span.toggle-knob"),
  );
  return el;
}
