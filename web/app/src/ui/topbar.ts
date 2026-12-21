/**
 * The bar across the top, as the TV app's tab bar (tvapp TabBar.java): Homefield's amber mark and name on the left,
 * the glass bar of tabs in the middle — the search glass, Home, Guide, Movies, TV Shows, Sports, My List and the
 * Settings cog — with the white pill on the page on screen, and the clock on the right. Up from the top of a page
 * comes onto the bar (spatial navigation); Left and Right go along it; OK opens the tab.
 */

import { h, icon } from "./dom";
import { time } from "./time";

export type Tab = "search" | "home" | "guide" | "movies" | "shows" | "sports" | "mylist" | "settings";

export const TABS: Array<{ id: Tab; name: string; route: string }> = [
  { id: "search", name: "Search", route: "#/search" },
  { id: "home", name: "Home", route: "#/home" },
  { id: "guide", name: "Guide", route: "#/guide" },
  { id: "movies", name: "Movies", route: "#/movies" },
  { id: "shows", name: "TV Shows", route: "#/shows" },
  { id: "sports", name: "Sports", route: "#/sports" },
  { id: "mylist", name: "My List", route: "#/mylist" },
  { id: "settings", name: "Settings", route: "#/settings" },
];

export class TopBar {
  readonly el: HTMLElement;
  private items = new Map<Tab, HTMLElement>();
  private clock: HTMLElement;

  constructor() {
    const tabs = h("nav.tabs", { "aria-label": "Sections" });
    for (const t of TABS) {
      const iconOnly = t.id === "search" || t.id === "settings";
      const b = h(
        "a.tab" + (iconOnly ? ".tab-icon" : ""),
        { href: t.route, "data-nav": "", "data-tab": t.id, "aria-label": t.name, title: t.name, draggable: "false" },
        iconOnly ? icon(t.id === "search" ? "search" : "cog", 22) : t.name,
      );
      this.items.set(t.id, b);
      tabs.append(b);
    }
    this.clock = h("div.clock");
    this.el = h(
      "header.topbar",
      null,
      h("div.brand", null, h("span.brand-mark", null, "H"), h("span.brand-name", null, "HOMEFIELD")),
      tabs,
      this.clock,
    );
    const tick = () => (this.clock.textContent = time(Date.now()));
    tick();
    window.setInterval(tick, 10_000);
    // Where the bar ends in this window (--bar-h), for the panels drawn under it (Home's, Settings').
    if ("ResizeObserver" in window) new ResizeObserver(() => this.foot()).observe(this.el);
    window.addEventListener("resize", () => this.foot());
  }

  private foot(): void {
    const bottom = this.el.hidden ? 0 : Math.round(this.el.getBoundingClientRect().bottom);
    document.documentElement.style.setProperty("--bar-h", `${bottom}px`);
  }

  set(tab: Tab | null): void {
    this.el.hidden = tab === null;
    for (const [id, el] of this.items) el.classList.toggle("on", id === tab);
    this.foot();
  }

  item(tab: Tab): HTMLElement | undefined {
    return this.items.get(tab);
  }

  has(el: Element | null): boolean {
    return !!el && this.el.contains(el);
  }
}
