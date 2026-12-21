/**
 * What's new (tvapp WhatsNewScreen): the screen dimmed, a card of the panel's colour in the middle with "What's new" in
 * the accent, "Homefield 0.2.0", the notes in grey under it, and OK across its foot. It shows once over the screen
 * Homefield opens on after an update (atStart), and as its own page at #/whatsnew; OK or Back closes it. Every
 * version's notes are in Settings › About › What's new.
 */

import { h } from "../ui/dom";
import { tell } from "../ui/dialog";
import { LATEST, Release, RELEASES, showAtStart } from "../whatsnew";
import { settings } from "../data/settings";
import { canGoBack } from "../router";
import type { ScreenDef } from "./screen";

/** A version's notes as the card's body. */
export function notesOf(r: Release): HTMLElement {
  return h("ul.dialog-notes", null, r.notes.map((n) => h("li", null, n)));
}

const words = (r: Release) => ({ kicker: "What's new", title: `Homefield ${r.version}`, body: notesOf(r) });

/** At start, once the settings are read: the card if this is the first start after an update (the version noted). */
export async function atStart(used: boolean): Promise<void> {
  const seen = settings.str("shell.seenVersion");
  if (seen === LATEST) return;
  const show = showAtStart(seen, used, settings.bool("look.whatsNew"));
  await settings.set("shell.seenVersion", LATEST);
  if (show) await tell(words(RELEASES[0]));
}

export const whatsNew: ScreenDef = {
  tab: null,
  mount(root) {
    const leave = () => {
      if (canGoBack()) history.back();
      else location.hash = "#/home";
    };
    const ok = h("button.card-button.card-ok", { type: "button", "data-nav": "", "data-autofocus": "", onclick: leave }, "OK");
    const w = words(RELEASES[0]);
    root.append(
      h(
        "div.shell-ground",
        null,
        h("div.shell-frame"),
        h(
          "div.dialog.in-page",
          null,
          h(
            "div.dialog-card.tell",
            { role: "dialog", "aria-label": "What's new" },
            h("div.dialog-kicker", null, w.kicker),
            h("h1.dialog-title", null, w.title),
            w.body,
            h("div.dialog-buttons.one", null, ok),
          ),
        ),
      ),
    );
    return {
      onKey(k) {
        if (k === "ok" || k === "back") {
          leave();
          return true;
        }
        // Nothing else on the page: the arrows stay on OK.
        return k === "up" || k === "down" || k === "left" || k === "right";
      },
    };
  },
};
