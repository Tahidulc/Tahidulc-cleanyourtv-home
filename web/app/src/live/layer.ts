/**
 * Layers over a screen, as the TV app's popups: a menu of actions, a question, a text field, a list to pick from, and
 * the toasts at the foot. Focus stays inside the top layer (data-nav-scope, ui/focus.ts), and its keys are taken
 * before the screen's (a capture listener), so Back closes it and the arrows move within it.
 */

import { h } from "../ui/dom";
import { focus, focusFirst, move } from "../ui/focus";
import { remoteKey, RemoteKey } from "../ui/keys";
import { forKey, play } from "../ui/sounds";

export interface Layer {
  el: HTMLElement;
  close(): void;
}

interface Open {
  el: HTMLElement;
  onKey?: (k: RemoteKey) => boolean;
  close(): void;
}

const stack: Open[] = [];

window.addEventListener(
  "keydown",
  (e) => {
    const top = stack[stack.length - 1];
    if (!top) return;
    const k = remoteKey(e);
    if (!k) return; // typing in a field
    e.stopImmediatePropagation();
    // The button sounds' own listener doesn't hear a key taken here (ui/sounds.ts).
    play(forKey(k, e.repeat));
    if (top.onKey?.(k)) {
      e.preventDefault();
      return;
    }
    switch (k) {
      case "back":
        e.preventDefault();
        top.close();
        return;
      case "up":
      case "down":
      case "left":
      case "right":
        e.preventDefault();
        move(k);
        return;
      case "ok": {
        const el = document.activeElement as HTMLElement | null;
        // Enter in a field is its form's own submit.
        if (el && top.el.contains(el) && el.tagName !== "INPUT") {
          e.preventDefault();
          el.click();
        }
        return;
      }
      default:
        e.preventDefault();
    }
  },
  true,
);

export function layerOpen(): boolean {
  return stack.length > 0;
}

/** Puts content in a layer over everything; Back, a click outside it, or close() takes it away. */
export function openLayer(content: HTMLElement, o: { cls?: string; onKey?: (k: RemoteKey) => boolean; onClose?: () => void; modal?: boolean } = {}): Layer {
  const before = document.activeElement as HTMLElement | null;
  const el = h("div.layer" + (o.cls ? "." + o.cls : ""), { "data-nav-scope": "", role: "dialog", "aria-modal": "true" }, content);
  let closed = false;
  const close = () => {
    if (closed) return;
    closed = true;
    const i = stack.findIndex((x) => x.el === el);
    if (i >= 0) stack.splice(i, 1);
    el.remove();
    o.onClose?.();
    // Focus back where it was: on the screen, or in the layer under this one.
    const under = stack[stack.length - 1]?.el;
    if (before?.isConnected && (!under || under.contains(before))) focus(before);
    else if (under) focusFirst(under);
  };
  if (o.modal !== false) el.addEventListener("pointerdown", (e) => e.target === el && close());
  document.body.append(el);
  stack.push({ el, onKey: o.onKey, close });
  focusFirst(el);
  return { el, close };
}

export interface MenuItem {
  label: string;
  detail?: string;
  danger?: boolean;
  /** Shown with a tick (a choice that is on). */
  on?: boolean;
  run(): unknown;
}

/** A menu: OK runs an item (the menu closes first); an error comes back as a toast. */
export function menu(title: string, items: MenuItem[], sub?: string): Layer {
  let layer: Layer | null = null;
  const buttons = items.map((it, i) =>
    h(
      "button.menu-item" + (it.danger ? ".danger" : "") + (it.on ? ".on" : ""),
      {
        "data-nav": "",
        "data-autofocus": i === 0 ? "" : undefined,
        onclick: async () => {
          layer?.close();
          try {
            await it.run();
          } catch (e) {
            toast((e as Error).message, "error");
          }
        },
      },
      h("span.menu-label", null, it.on ? "✓ " : "", it.label),
      it.detail ? h("span.menu-detail", null, it.detail) : null,
    ),
  );
  layer = openLayer(h("div.menu", null, h("div.menu-head", null, h("h2", null, title), sub ? h("p", null, sub) : null), h("div.menu-items", null, buttons)));
  return layer;
}

/** A question with two answers. */
export function ask(title: string, words: string, yes = "OK", danger = false): Promise<boolean> {
  return new Promise((resolve) => {
    let answered = false;
    const done = (v: boolean) => {
      if (answered) return;
      answered = true;
      layer.close();
      resolve(v);
    };
    const layer = openLayer(
      h(
        "div.menu.ask",
        null,
        h("div.menu-head", null, h("h2", null, title), words ? h("p", null, words) : null),
        h(
          "div.ask-buttons",
          null,
          h("button.button" + (danger ? ".button-danger" : ".button-primary"), { "data-nav": "", "data-autofocus": "", onclick: () => done(true) }, yes),
          h("button.button", { "data-nav": "", onclick: () => done(false) }, "Cancel"),
        ),
      ),
      { onClose: () => done(false) },
    );
  });
}

/** A line of text (null: cancelled). */
export function prompt(title: string, o: { value?: string; placeholder?: string; words?: string; ok?: string; type?: string } = {}): Promise<string | null> {
  return new Promise((resolve) => {
    let answered = false;
    const input = h("input.field-input", { value: o.value ?? "", placeholder: o.placeholder ?? "", "data-nav": "", "data-autofocus": "", autocomplete: "off", spellcheck: false, type: o.type ?? "text" }) as HTMLInputElement;
    const done = (v: string | null) => {
      if (answered) return;
      answered = true;
      layer.close();
      resolve(v);
    };
    const form = h(
      "form.menu.ask",
      { onsubmit: (e: Event) => (e.preventDefault(), done(input.value)) },
      h("div.menu-head", null, h("h2", null, title), o.words ? h("p", null, o.words) : null),
      input,
      h("div.ask-buttons", null, h("button.button.button-primary", { type: "submit", "data-nav": "" }, o.ok ?? "Save"), h("button.button", { type: "button", "data-nav": "", onclick: () => done(null) }, "Cancel")),
    );
    const layer = openLayer(form, { onClose: () => done(null) });
    input.select();
  });
}

export interface PickItem<T> {
  label: string;
  detail?: string;
  value: T;
}

/** One of many, with a filter field above the list (the first 80 that match are shown). */
export function pick<T>(title: string, items: PickItem<T>[], words?: string): Promise<T | null> {
  return new Promise((resolve) => {
    let answered = false;
    const list = h("div.menu-items.pick-list");
    const filter = h("input.field-input", { placeholder: "Type to find", "data-nav": "", "data-autofocus": "", autocomplete: "off", spellcheck: false }) as HTMLInputElement;
    const done = (v: T | null) => {
      if (answered) return;
      answered = true;
      layer.close();
      resolve(v);
    };
    const draw = () => {
      const q = filter.value.trim().toLowerCase();
      const shown = (q ? items.filter((i) => i.label.toLowerCase().includes(q) || i.detail?.toLowerCase().includes(q)) : items).slice(0, 80);
      list.replaceChildren(
        ...shown.map((i) => h("button.menu-item", { "data-nav": "", onclick: () => done(i.value) }, h("span.menu-label", null, i.label), i.detail ? h("span.menu-detail", null, i.detail) : null)),
      );
      if (!shown.length) list.append(h("p.muted.pick-none", null, "Nothing matches"));
    };
    filter.addEventListener("input", draw);
    draw();
    const form = h(
      "form.menu.pick",
      { onsubmit: (e: Event) => (e.preventDefault(), focus(list.querySelector<HTMLElement>(".menu-item"))) },
      h("div.menu-head", null, h("h2", null, title), words ? h("p", null, words) : null),
      filter,
      list,
    );
    const layer = openLayer(form, { onClose: () => done(null) });
  });
}

let toasts: HTMLElement | null = null;

/** A few words at the foot of the screen for a moment. */
export function toast(words: string, kind: "info" | "error" = "info", ms = 3500): void {
  if (!toasts) {
    toasts = h("div.toasts", { role: "status", "aria-live": "polite" });
    document.body.append(toasts);
  }
  const t = h("div.toast" + (kind === "error" ? ".error" : ""), null, words);
  toasts.append(t);
  window.setTimeout(() => {
    t.classList.add("gone");
    window.setTimeout(() => t.remove(), 300);
  }, ms);
}

/** The few icons Live TV's own screens use (ui/dom.ts has the shell's). */
export function liveIcon(name: "bell" | "rec" | "replay" | "lock" | "more", size = 16): SVGElement {
  const paths: Record<string, string> = {
    bell: '<path fill="currentColor" d="M12 22a2.5 2.5 0 0 0 2.45-2h-4.9A2.5 2.5 0 0 0 12 22zm7-6V11a7 7 0 0 0-5.5-6.84V3.5a1.5 1.5 0 0 0-3 0v.66A7 7 0 0 0 5 11v5l-2 2v1h18v-1z"/>',
    rec: '<circle cx="12" cy="12" r="7" fill="currentColor"/>',
    replay: '<path fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" d="M4.5 12a7.5 7.5 0 1 0 2.2-5.3M4.5 4v4.5H9"/>',
    lock: '<path fill="currentColor" d="M17 10V8A5 5 0 0 0 7 8v2H5v11h14V10zm-8 0V8a3 3 0 0 1 6 0v2z"/>',
    more: '<circle cx="5" cy="12" r="2.2" fill="currentColor"/><circle cx="12" cy="12" r="2.2" fill="currentColor"/><circle cx="19" cy="12" r="2.2" fill="currentColor"/>',
  };
  const s = document.createElementNS("http://www.w3.org/2000/svg", "svg");
  s.setAttribute("viewBox", "0 0 24 24");
  s.setAttribute("width", String(size));
  s.setAttribute("height", String(size));
  s.setAttribute("aria-hidden", "true");
  s.setAttribute("class", "live-icon icon-" + name);
  s.innerHTML = paths[name];
  return s;
}
