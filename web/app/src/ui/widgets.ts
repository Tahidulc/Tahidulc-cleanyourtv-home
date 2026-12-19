/** Pieces several screens use: a channel's logo (or its initials), a progress bar, the group chips, an empty state. */

import type { ChannelInfo, Programme } from "../../../shared/types";
import { viaProxy } from "../data/api";
import { ALL, FAVOURITES, RECENT, store } from "../data/store";
import { h } from "./dom";

export function initials(name: string): string {
  const words = name.replace(/[^\p{L}\p{N} ]/gu, " ").split(/\s+/).filter(Boolean);
  return (words.length > 1 ? words.slice(0, 3).map((w) => w[0]) : [name.slice(0, 2)]).join("").toUpperCase();
}

/** The channel's logo, through the proxy, its initials when it has none or it doesn't load. */
export function logo(c: ChannelInfo, cls = "logo"): HTMLElement {
  const box = h("div." + cls);
  const fallback = () => {
    box.replaceChildren(h("span.logo-initials", null, initials(c.name)));
    box.classList.add("no-logo");
  };
  if (c.logo) {
    const img = h("img", { src: viaProxy(c.logo), alt: "", loading: "lazy", decoding: "async", draggable: "false" }) as HTMLImageElement;
    img.addEventListener("error", fallback, { once: true });
    box.append(img);
  } else fallback();
  return box;
}

/** How far through a programme now is (0..1). */
export function progress(p: Programme | null, t = Date.now()): number {
  if (!p) return 0;
  return Math.min(1, Math.max(0, (t - p.start) / (p.stop - p.start)));
}

export function bar(fraction: number): HTMLElement {
  return h("div.progress", null, h("div.progress-fill", { style: { width: `${(fraction * 100).toFixed(1)}%` } }));
}

/** The groups as chips: All, Favourites, Recent, then the provider's groups. onPick gets the chosen group. */
export function groupChips(selected: string, onPick: (g: string) => void): HTMLElement {
  const row = h("div.chips", { role: "tablist" });
  const groups = [ALL, FAVOURITES, RECENT, ...store.groups];
  for (const g of groups) {
    const chip = h(
      "button.chip" + (g === selected ? ".on" : ""),
      { "data-nav": "", "data-group": g, onclick: () => onPick(g) },
      store.groupName(g),
    );
    if (g === selected) chip.setAttribute("data-autofocus", "");
    row.append(chip);
  }
  return row;
}

export function empty(title: string, words: string): HTMLElement {
  return h("div.empty", null, h("h2", null, title), h("p", null, words));
}

export function loading(words = "Loading channels…"): HTMLElement {
  return h("div.empty", null, h("div.spinner"), h("p", null, words));
}
