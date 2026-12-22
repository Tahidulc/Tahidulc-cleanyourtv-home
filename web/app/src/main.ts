/**
 * Homefield's UI: the styles, the router, and the first look at the server (signed in or not).
 *
 * A fast start: the settings this browser kept are applied before anything is drawn, and when Homefield was signed in
 * last time (Home's copy is kept) the page opens at once, Home drawn from that copy, while the server is asked how it
 * is and reads the channels in the background. The page it opens on is Settings › General › Start on's when the
 * address names none; What's new's card shows once after an update.
 */

import "./styles.css";
import { store } from "./data/store";
import { settings } from "./data/settings";
import * as homeCache from "./data/homecache";
import { startRouter } from "./router";
import { desktop } from "./player/mini";
import { installSounds } from "./ui/sounds";
import { openingRoute, startShell, watchSync } from "./shell";
import { atStart } from "./screens/whatsnew";
import type { Status } from "../../shared/types";

/** Signed in, as far as this browser knows, until the server says how it is. */
const KEPT: Status = { configured: true, source: null, channels: 0, error: null, guide: { programmes: 0, fetchedAt: 0, loading: true, error: null } };

async function boot(): Promise<void> {
  const root = document.getElementById("app")!;
  if (desktop()) document.body.classList.add("desktop", "platform-" + desktop()!.platform);
  settings.applyNow();
  installSounds();
  const r = startRouter(root);
  startShell(r);
  const opening = openingRoute();
  if (opening) history.replaceState(history.state, "", opening);
  const quick = homeCache.load() !== null;
  let opened: Promise<void> = Promise.resolve();
  if (quick) {
    store.status = KEPT;
    opened = r.route();
  }
  try {
    const s = await store.refreshStatus();
    if (s.configured) store.ensure().catch(() => undefined);
    // Opened at once on what was kept, but signed out since: the sign-in page.
    if (!quick || !s.configured) await r.route();
    else await opened;
  } catch {
    root.prepend(Object.assign(document.createElement("p"), { className: "fatal", textContent: "Homefield's server isn't answering." }));
    if (!quick) await r.route();
    return;
  }
  // The server's settings (they may differ from this browser's copy), then What's new if Homefield was updated.
  settings
    .load()
    .then(() => atStart(!!store.status?.configured))
    .catch(() => undefined);
  watchSync();
}

boot();
