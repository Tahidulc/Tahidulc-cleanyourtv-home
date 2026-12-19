/**
 * Picture-in-picture for the live player, so a channel plays on while the family uses other things.
 *
 * Document Picture-in-Picture (Chrome, Edge) first: a small always-on-top window the browser lets the page draw in, so
 * the very <video> is moved into it (it keeps playing, no reconnect) with the channel's name, the programme and our
 * own buttons (CH−, CH+, mute, back to the tab). Elsewhere (Safari, Firefox, Electron) the video's own PiP
 * (requestPictureInPicture), whose next/previous buttons change channel through Media Session (live.ts).
 * Leaving the player screen while in PiP keeps it playing; closing the PiP window puts the video back.
 */

import { viaProxy } from "../data/api";
import { store } from "../data/store";
import { live } from "./live";
import "./mini";

interface DocumentPip {
  requestWindow(o?: { width?: number; height?: number }): Promise<Window>;
  window: Window | null;
}

declare global {
  interface Window {
    documentPictureInPicture?: DocumentPip;
  }
}

let pipWindow: Window | null = null;
let home: HTMLElement | null = null;

export function pipSupported(): boolean {
  return !!window.documentPictureInPicture || (document.pictureInPictureEnabled && !live.video.disablePictureInPicture);
}

export function inPip(): boolean {
  return live.inPip;
}

/** Into picture-in-picture, or out of it when already there. */
export async function togglePip(): Promise<void> {
  if (live.inPip) return exitPip();
  if (!live.current) return;
  home = live.video.parentElement;
  // In the Mac app the mini player (mini.ts) is the floating window with our own controls; PiP there is the video's.
  if (window.documentPictureInPicture && !window.homefieldDesktop) {
    try {
      await openDocumentPip();
      return;
    } catch {
      // Refused (no user gesture, a headless browser): the video's own PiP instead.
    }
  }
  if (document.pictureInPictureEnabled) {
    await live.video.requestPictureInPicture();
    live.inPip = true;
    live.video.addEventListener(
      "leavepictureinpicture",
      () => {
        live.inPip = false;
        // The player screen gone meanwhile: nothing left to show it in, so it stops.
        if (live.video.parentElement?.id === "video-dock") live.stop();
        notify();
      },
      { once: true },
    );
    notify();
  }
}

export async function exitPip(): Promise<void> {
  if (pipWindow) {
    pipWindow.close();
    return;
  }
  if (document.pictureInPictureElement) await document.exitPictureInPicture();
}

function notify(): void {
  // live's listeners redraw (the player screen shows "Playing in picture-in-picture").
  live.changed();
}

async function openDocumentPip(): Promise<void> {
  const w = await window.documentPictureInPicture!.requestWindow({ width: 480, height: 270 });
  pipWindow = w;
  live.inPip = true;
  const d = w.document;
  d.title = "Homefield";
  const style = d.createElement("style");
  style.textContent = PIP_CSS;
  d.head.append(style);
  const stage = d.createElement("div");
  stage.className = "pip";
  stage.append(live.video);
  const bar = d.createElement("div");
  bar.className = "pip-bar";
  const logo = d.createElement("img");
  const words = d.createElement("div");
  words.className = "pip-words";
  const btn = (label: string, title: string, fn: () => void) => {
    const b = d.createElement("button");
    b.textContent = label;
    b.title = title;
    b.addEventListener("click", fn);
    return b;
  };
  const mute = btn("🔊", "Mute (M)", () => live.toggleMute());
  bar.append(
    logo,
    words,
    btn("▼", "Channel down", () => live.step(-1)),
    btn("▲", "Channel up", () => live.step(1)),
    mute,
    btn("⤢", "Back to the tab", () => {
      if (live.current) location.hash = `#/watch/${encodeURIComponent(live.current.key)}`;
      w.close();
    }),
  );
  stage.append(bar);
  d.body.append(stage);
  const draw = () => {
    const c = live.current;
    if (!c) return;
    const now = store.now(c.key);
    logo.src = c.logo ? new URL(viaProxy(c.logo), location.href).toString() : "";
    logo.hidden = !c.logo;
    words.innerHTML = "";
    const n = d.createElement("b");
    n.textContent = `${c.number}  ${c.name}`;
    const t = d.createElement("span");
    t.textContent = now?.title ?? "";
    words.append(n, t);
    mute.textContent = live.muted ? "🔇" : "🔊";
  };
  draw();
  const off = live.on(draw);
  d.addEventListener("keydown", (e) => {
    if (e.key === "PageUp" || e.key === "ArrowUp" || e.key === "+") live.step(1);
    else if (e.key === "PageDown" || e.key === "ArrowDown" || e.key === "-") live.step(-1);
    else if (e.key === "m" || e.key === "M") live.toggleMute();
    else if (e.key === "l" || e.key === "L") live.last();
  });
  w.addEventListener("pagehide", () => {
    off();
    pipWindow = null;
    live.inPip = false;
    // Back where it was; with the player screen gone meanwhile, nothing left to show it in, so it stops.
    const stage = document.querySelector<HTMLElement>(".player-stage");
    const target = home && home.isConnected ? home : stage;
    if (target) {
      target.prepend(live.video);
      live.video.play().catch(() => undefined);
    } else {
      document.getElementById("video-dock")?.prepend(live.video);
      live.stop();
    }
    notify();
  });
  notify();
}

const PIP_CSS = `
html,body{margin:0;height:100%;background:#000;font-family:Inter,system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;color:#fff;overflow:hidden}
.pip{position:relative;width:100%;height:100%}
.pip video{width:100%;height:100%;object-fit:contain;background:#000;display:block}
.pip-bar{position:absolute;left:0;right:0;bottom:0;display:flex;align-items:center;gap:8px;padding:10px 12px;
  background:linear-gradient(transparent,rgba(0,0,0,.85));opacity:0;transition:opacity .2s}
.pip:hover .pip-bar{opacity:1}
.pip-bar img{height:28px;max-width:56px;object-fit:contain}
.pip-words{flex:1;min-width:0;display:flex;flex-direction:column;font-size:13px;line-height:1.25}
.pip-words b,.pip-words span{white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.pip-words span{color:#ffb547}
.pip-bar button{background:rgba(255,255,255,.16);border:0;color:#fff;border-radius:999px;width:32px;height:32px;cursor:pointer;font-size:14px}
.pip-bar button:hover{background:#fff;color:#111}
`;
