/**
 * The Mac app's mini player: the same window made small, frameless-looking, always on top, on every Space and over
 * full-screen apps, resizable at 16:9 and draggable anywhere (mac/main.cjs does the window part). Because it is the
 * same window and the same <video>, the stream carries on without reconnecting. A hover overlay has CH−, CH+, mute,
 * back to the full window, and close (which stops the channel and goes back to the full window).
 *
 * In a browser there is no such window: the PiP button (pip.ts) does the same job there.
 */

import { h, clear } from "../ui/dom";
import { live } from "./live";
import { store } from "../data/store";

interface DesktopBridge {
  platform: string;
  setMini(on: boolean): Promise<void>;
  /** The Mac app's own notifications (live/reminders.ts); a click on one comes back as its id. */
  notify?(n: { id: string; title: string; body: string }): Promise<void>;
  onNotificationClick?(fn: (id: string) => void): void;
}

declare global {
  interface Window {
    homefieldDesktop?: DesktopBridge;
  }
}

export const desktop = (): DesktopBridge | undefined => window.homefieldDesktop;

let layer: HTMLElement | null = null;
let off: (() => void) | null = null;
let back: (() => void) | null = null;

export function miniSupported(): boolean {
  return !!desktop();
}

export function inMini(): boolean {
  return !!layer;
}

/** Into the mini player; onLeave runs when it goes back to the full window (the player screen comes back). */
export async function enterMini(onLeave: () => void): Promise<void> {
  const d = desktop();
  if (!d || layer || !live.current) return;
  back = onLeave;
  layer = h("div.mini", { "data-nav-scope": "" });
  const title = h("div.mini-title");
  const mute = h("button.mini-btn", { title: "Mute (M)", onclick: () => live.toggleMute() });
  const controls = h(
    "div.mini-controls",
    null,
    h("button.mini-btn", { title: "Channel down", onclick: () => live.step(-1) }, "▼"),
    h("button.mini-btn", { title: "Channel up", onclick: () => live.step(1) }, "▲"),
    mute,
    h("button.mini-btn", { title: "Back to the full window", onclick: () => leaveMini() }, "⤢"),
    h("button.mini-btn", { title: "Close", onclick: () => leaveMini(true) }, "✕"),
  );
  const stage = h("div.mini-stage");
  layer.append(stage, h("div.mini-overlay", null, title, controls));
  document.body.append(layer);
  document.body.classList.add("is-mini");
  live.attach(stage);
  const draw = () => {
    const c = live.current;
    clear(title);
    if (c) title.append(h("b", null, `${c.number}  ${c.name}`), h("span", null, store.now(c.key)?.title ?? ""));
    mute.textContent = live.muted ? "🔇" : "🔊";
  };
  draw();
  off = live.on(draw);
  await d.setMini(true);
}

export async function leaveMini(stop = false): Promise<void> {
  if (!layer) return;
  off?.();
  off = null;
  layer.remove();
  layer = null;
  document.body.classList.remove("is-mini");
  await desktop()?.setMini(false);
  if (stop) live.stop();
  const cb = back;
  back = null;
  cb?.();
}
