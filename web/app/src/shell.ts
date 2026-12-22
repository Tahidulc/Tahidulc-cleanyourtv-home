/**
 * The shell around the screens (main.ts starts it): the window's title (the page, or the channel while watching; the
 * Mac app's window takes it from the page), where Homefield was (Settings' shell.lastRoute and shell.lastChannel, kept
 * on this computer only), where it opens when no page is asked for (Settings › General › Start on), and a look at the
 * paired TV's sync each half minute, so what a sync changed (favourites, recent channels, settings) shows here.
 */

import { api } from "./data/api";
import { settings, shellApi } from "./data/settings";
import { store } from "./data/store";
import { live } from "./player/live";
import { keptRoute, startRoute, titleFor } from "./where";
import type { Router } from "./router";

/** The page Homefield opens on when the address names none (as this browser kept the settings), else null. */
export function openingRoute(): string | null {
  if (location.hash && location.hash !== "#" && location.hash !== "#/") return null;
  return startRoute(settings.str("general.startOn"), settings.str("shell.lastRoute"), settings.str("shell.lastChannel"));
}

export function startShell(router: Router): void {
  const title = () => {
    const name = router.current();
    document.title = titleFor(name, name === "watch" ? live.current?.name : null);
  };
  router.opened.add(() => {
    title();
    if (keptRoute(location.hash) && settings.str("shell.lastRoute") !== location.hash) settings.set("shell.lastRoute", location.hash);
  });
  live.on(() => {
    const c = live.current;
    if (c && settings.str("shell.lastChannel") !== c.key) settings.set("shell.lastChannel", c.key);
    if (router.current() === "watch") title();
  });
}

/** Each half minute while the page is in sight, and as it comes back into sight: what a sync with the TV changed. */
export function watchSync(everyMs = 30_000): void {
  let rev = -1;
  const look = async () => {
    if (document.hidden) return;
    try {
      const s = await shellApi.sync();
      if (!s.paired) return;
      if (rev >= 0 && s.rev !== rev) {
        await settings.load().catch(() => undefined);
        store.prefs = await api.prefs();
        store.emit();
      }
      rev = s.rev;
    } catch {
      // the server is busy or gone: the next look
    }
  };
  look();
  window.setInterval(look, everyMs);
  document.addEventListener("visibilitychange", () => look());
}
