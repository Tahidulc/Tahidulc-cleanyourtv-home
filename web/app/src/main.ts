/** Homefield's UI: the styles, the router, and the first look at the server (signed in or not). */

import "./styles.css";
import { store } from "./data/store";
import { startRouter } from "./router";
import { desktop } from "./player/mini";

async function boot(): Promise<void> {
  const root = document.getElementById("app")!;
  if (desktop()) document.body.classList.add("desktop", "platform-" + desktop()!.platform);
  const r = startRouter(root);
  try {
    const s = await store.refreshStatus();
    if (s.configured) store.ensure().catch(() => undefined);
  } catch {
    root.prepend(Object.assign(document.createElement("p"), { className: "fatal", textContent: "Homefield's server isn't answering." }));
  }
  await r.route();
}

boot();
