/**
 * Hash routes (#/guide, #/watch/<key>) to screens, one on at a time, and the remote's keys: the screen first, then
 * spatial navigation, then Back's default (to the top bar, then Home). The table below is where a new screen is added.
 */

import { focus, focusFirst, move } from "./ui/focus";
import { remoteKey, RemoteKey } from "./ui/keys";
import type { Screen, ScreenDef } from "./screens/screen";
import { TopBar } from "./ui/topbar";
import { signIn } from "./screens/signin";
import { home } from "./screens/home";
import { guide } from "./screens/guide";
import { channels } from "./screens/channels";
import { player } from "./screens/player";
import { settings } from "./screens/settings";
import { search } from "./screens/search";
import { whatsNew } from "./screens/whatsnew";
import { browse } from "./screens/browse";
import { titleScreen } from "./screens/title";
import { myList } from "./screens/mylist";
import { vodPlayer } from "./screens/vodplayer";
import { sports } from "./screens/sports";
import { game } from "./screens/game";
import { team } from "./screens/team";
import { store } from "./data/store";
import { inMini } from "./player/mini";
import { LIVE_SCREENS, liveGuard } from "./live";

const SCREENS: Record<string, ScreenDef> = {
  signin: signIn,
  home,
  guide,
  channels,
  watch: player,
  settings,
  search,
  whatsnew: whatsNew,
  movies: browse(false),
  shows: browse(true),
  sports,
  game,
  team,
  mylist: myList,
  // Movies and TV Shows: a title's page (#/film/<key>, #/show/<key>[/<episode>]) and the film player (#/play/...).
  film: titleScreen("movies"),
  show: titleScreen("shows"),
  play: vodPlayer,
  // Live TV's own: archive, replay, recordings, reminders, edit, playlists, profiles, kids (live/index.ts).
  ...LIVE_SCREENS,
};

export class Router {
  readonly bar = new TopBar();
  readonly page: HTMLElement;
  /** Told after each screen opens (the shell: the window's title, the page Homefield was on). */
  readonly opened = new Set<(name: string) => void>();
  private screen: Screen | null = null;
  private name = "";
  private mounting = 0;
  /** A screen opened from another (Settings' Edit channels ›): Back on its page goes back there (openFrom). */
  private backTo: { from: string; to: string } | null = null;

  constructor(private root: HTMLElement) {
    this.page = document.createElement("main");
    this.page.className = "page";
    // Where the live video waits, still playing, when no screen shows it (left the player while in PiP).
    const dock = document.createElement("div");
    dock.id = "video-dock";
    root.append(this.bar.el, this.page, dock);
    window.addEventListener("hashchange", () => this.route());
    window.addEventListener("keydown", (e) => this.key(e));
    // A click on something focusable focuses it, so the keys carry on from there.
    root.addEventListener("pointerdown", (e) => {
      const t = (e.target as HTMLElement).closest<HTMLElement>("[data-nav]");
      if (t) focus(t);
    });
  }

  go(hash: string): void {
    if (location.hash === hash) this.route();
    else location.hash = hash;
  }

  /** Opens a screen from this one, as the TV's Settings opens one: Back on its page comes back here. */
  openFrom(hash: string): void {
    this.backTo = { from: location.hash, to: hash };
    this.go(hash);
  }

  current(): string {
    return this.name;
  }

  async route(): Promise<void> {
    if (this.backTo && location.hash !== this.backTo.to) this.backTo = null;
    const parts = location.hash.replace(/^#\/?/, "").split("/").map(decodeURIComponent);
    let name = parts[0] || "home";
    if (!store.status?.configured && name !== "signin") name = "signin";
    // Who's watching?, Kids, Settings locked (live/index.ts): another route instead, or on.
    const hash = location.hash;
    const instead = await liveGuard(name);
    if (location.hash !== hash) return; // moved on meanwhile: that route() has it
    if (instead && instead !== hash) {
      history.replaceState(null, "", instead);
      return this.route();
    }
    const def = SCREENS[name] ?? SCREENS.home;
    const token = ++this.mounting;
    routed++;
    this.screen?.unmount?.();
    this.screen = null;
    this.page.replaceChildren();
    this.page.className = "page page-" + name;
    this.name = name;
    this.bar.set(def.tab);
    const s = await def.mount(this.page, parts.slice(1));
    if (token !== this.mounting) {
      s.unmount?.();
      return;
    }
    this.screen = s;
    // The remote onto the new screen, unless a card over it (What's new, a question) has it.
    const at = document.activeElement;
    if (!this.page.contains(at) && !at?.closest("[data-nav-scope]")) focusFirst(this.page) || focusFirst(this.bar.el);
    for (const fn of this.opened) fn(name);
  }

  private key(e: KeyboardEvent): void {
    const k = remoteKey(e);
    if (!k) return;
    if (inMini()) return; // the mini player is driven by its own buttons (and the menu keys, mac/main.cjs)
    if (this.screen?.onKey?.(k)) {
      e.preventDefault();
      return;
    }
    if (this.fallback(k)) e.preventDefault();
  }

  private fallback(k: RemoteKey): boolean {
    switch (k) {
      case "up":
      case "down":
      case "left":
      case "right":
        return move(k);
      case "ok": {
        const el = document.activeElement as HTMLElement | null;
        if (el && el.hasAttribute("data-nav") && el.tagName !== "INPUT") {
          el.click();
          return true;
        }
        return false;
      }
      case "back": {
        if (this.name === "signin") return false;
        // On a screen opened from another (openFrom): back to that one.
        if (this.backTo && location.hash === this.backTo.to && !this.bar.has(document.activeElement)) {
          const from = this.backTo.from;
          this.backTo = null;
          this.go(from);
          return true;
        }
        // Back on a page: up to the top bar on its tab; on the bar: to Home.
        if (!this.bar.has(document.activeElement) && !this.bar.el.hidden) {
          const tab = this.bar.el.querySelector<HTMLElement>(".tab.on");
          return focus(tab);
        }
        if (this.name !== "home") {
          this.go("#/home");
          return true;
        }
        return false;
      }
      case "search":
        this.go("#/search");
        return true;
      case "guide":
        this.go("#/guide");
        return true;
      default:
        return false;
    }
  }
}

export let router: Router;

let routed = 0;
/** Whether the page before this one was one of Homefield's own (so Back can go to it). */
export function canGoBack(): boolean {
  return routed > 1;
}

export function startRouter(root: HTMLElement): Router {
  router = new Router(root);
  return router;
}
