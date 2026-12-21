/**
 * A card in the middle of the screen, the screen dimmed behind it (tvapp DialogCard, WhatsNewScreen): a question with
 * its answers under it as rows, yes then no, the remote starting on no as on the TV (ask), or words with OK across
 * the card's foot (tell: What's new's card). While it is open it has the keys: Up and Down (or Left and Right) move
 * between the answers, OK presses the one lit, Back answers no; a click outside it is Back too. Focus goes back where
 * it was when it closes.
 */

import { h } from "./dom";
import { focusFirst } from "./focus";
import { remoteKey } from "./keys";

export interface CardWords {
  /** A small line over the title, in the accent ("What's new"). */
  kicker?: string;
  title: string;
  /** Plain words, or the card's own body. */
  body?: string | HTMLElement;
}

let open = 0;

/** Whether a card is open now (screens leave the keys alone while it is). */
export function cardOpen(): boolean {
  return open > 0;
}

function show(
  words: CardWords,
  buttons: Array<{ name: string; value: boolean; kind?: "primary" | "danger" | "ok" }>,
  start: number,
  look = "",
): Promise<boolean> {
  return new Promise((done) => {
    const was = document.activeElement as HTMLElement | null;
    const titleId = "card-title-" + Math.random().toString(36).slice(2);
    const els = buttons.map((b) =>
      h("button.card-button" + (b.kind ? ".card-" + b.kind : ""), { type: "button", "data-nav": "", onclick: () => close(b.value) }, b.name),
    );
    const card = h(
      "div.dialog-card" + look,
      { role: "alertdialog", "aria-modal": "true", "aria-labelledby": titleId },
      words.kicker ? h("div.dialog-kicker", null, words.kicker) : null,
      h("h2.dialog-title", { id: titleId }, words.title),
      typeof words.body === "string" ? h("p.dialog-words", null, words.body) : words.body ?? null,
      h("div.dialog-buttons" + (els.length === 1 ? ".one" : ""), null, els),
    );
    const layer = h("div.dialog", { "data-nav-scope": "" }, card);
    const key = (e: KeyboardEvent) => {
      const k = remoteKey(e);
      if (!k) return;
      e.preventDefault();
      e.stopImmediatePropagation();
      const at = els.indexOf(document.activeElement as HTMLElement);
      if (k === "back") close(false);
      else if (k === "ok") (at >= 0 ? els[at] : els[start]).click();
      else if (k === "left" || k === "up") els[Math.max(0, at - 1)]?.focus();
      else if (k === "right" || k === "down") els[Math.min(els.length - 1, at + 1)]?.focus();
    };
    const close = (v: boolean) => {
      window.removeEventListener("keydown", key, true);
      layer.remove();
      open--;
      if (was && was !== document.body && document.contains(was)) was.focus({ preventScroll: true });
      // The row it was opened from has gone (the page drew again): the remote onto the page, never lost.
      else {
        const page = document.querySelector<HTMLElement>("main.page");
        if (page) focusFirst(page);
      }
      done(v);
    };
    layer.addEventListener("click", (e) => e.target === layer && close(false));
    open++;
    window.addEventListener("keydown", key, true);
    document.body.append(layer);
    els[start]?.focus({ preventScroll: true });
  });
}

/** A question: true for yes. The remote starts on no (Cancel), so OK alone never does it; a danger's yes is red. */
export function ask(words: CardWords & { yes: string; no?: string; danger?: boolean }): Promise<boolean> {
  return show(
    words,
    [
      { name: words.yes, value: true, kind: words.danger ? "danger" : "primary" },
      { name: words.no ?? "Cancel", value: false },
    ],
    1,
  );
}

/** Words with OK across the card's foot, on What's new's card. */
export function tell(words: CardWords): Promise<void> {
  return show(words, [{ name: "OK", value: true, kind: "ok" }], 0, ".tell").then(() => undefined);
}
