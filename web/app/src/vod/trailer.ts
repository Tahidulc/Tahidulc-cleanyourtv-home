/**
 * Trailers, through YouTube's own embed only (youtube-nocookie.com, the official player in an iframe; nothing is
 * downloaded or re-hosted):
 *
 *   CardTrailer    the title page's top card (TitleScreen's, TrailerVeil's look): the poster widens into a 16:9 card on
 *                  its own middle, lifted (1.06, a soft shadow and glow), and the trailer plays in it, muted, without
 *                  YouTube's controls; the page behind blurs and dims (the page's .veiled, vod.css) over 320 ms. It
 *                  goes back to the poster when it ends, as the remote goes down the page, or as anything plays.
 *   fullTrailer    the Trailer button: the trailer full screen with its sound and YouTube's controls; Back shuts it.
 *
 * The page's own referrer policy is no-referrer; YouTube's embed wants to know the site it is on, so the iframe says the
 * page's origin (only that: never a path). Whether trailers play by themselves is kept in this browser
 * (Settings, Movies and TV Shows).
 */

import { h } from "../ui/dom";
import { focus } from "../ui/focus";
import { vicon } from "./icons";

const HOST = "https://www.youtube-nocookie.com";
const KEEP = "homefield.vod.trailers";
/** How long the card's trailer may play when YouTube doesn't say it ended. */
const MAX_MS = 4 * 60_000;

export function trailersOn(): boolean {
  try {
    return localStorage.getItem(KEEP) !== "off";
  } catch {
    return true;
  }
}

export function setTrailersOn(on: boolean): void {
  try {
    localStorage.setItem(KEEP, on ? "on" : "off");
  } catch {
    // private browsing: the setting lasts this visit
  }
}

/** A YouTube video id from what a provider or TMDB gives ("dQw4w9WgXcQ", a watch or youtu.be address), else "". */
export function trailerId(s: string): string {
  const t = (s || "").trim();
  if (/^[\w-]{11}$/.test(t)) return t;
  const m = t.match(/(?:youtu\.be\/|[?&]v=|\/embed\/|\/shorts\/)([\w-]{11})/);
  return m ? m[1] : "";
}

function embed(id: string, o: { muted: boolean; controls: boolean }): string {
  const q = new URLSearchParams({
    autoplay: "1",
    mute: o.muted ? "1" : "0",
    controls: o.controls ? "1" : "0",
    rel: "0",
    playsinline: "1",
    iv_load_policy: "3",
    modestbranding: "1",
    enablejsapi: "1",
    origin: location.origin,
  });
  if (!o.controls) q.set("disablekb", "1"), q.set("fs", "0");
  return `${HOST}/embed/${encodeURIComponent(id)}?${q}`;
}

function frame(id: string, o: { muted: boolean; controls: boolean }): HTMLIFrameElement {
  const f = document.createElement("iframe");
  f.src = embed(id, o);
  f.title = "Trailer";
  f.allow = "autoplay; encrypted-media; picture-in-picture";
  f.referrerPolicy = "strict-origin-when-cross-origin";
  f.setAttribute("allowfullscreen", "");
  f.tabIndex = -1;
  return f;
}

/** Told when YouTube's player ends (its embed's messages, asked for once it has loaded). */
function onEnded(f: HTMLIFrameElement, done: () => void): () => void {
  const listen = (e: MessageEvent) => {
    if (e.source !== f.contentWindow || e.origin !== HOST) return;
    try {
      const d = typeof e.data === "string" ? JSON.parse(e.data) : e.data;
      const state = d?.event === "onStateChange" ? d.info : d?.event === "infoDelivery" ? d.info?.playerState : undefined;
      if (state === 0) done();
    } catch {
      // not YouTube's
    }
  };
  window.addEventListener("message", listen);
  f.addEventListener("load", () => f.contentWindow?.postMessage(JSON.stringify({ event: "listening", id: 1, channel: "widget" }), HOST));
  return () => window.removeEventListener("message", listen);
}

export class CardTrailer {
  readonly el: HTMLElement;
  playing = false;
  private off: (() => void) | null = null;
  private timer = 0;

  /**
   * host: the cover the card is drawn in; spot(): the poster's rectangle in host's terms (where the card grows from);
   * picture: the backdrop shown while YouTube loads.
   */
  constructor(
    private host: HTMLElement,
    private spot: () => { x: number; y: number; w: number; h: number },
    private picture: string,
    private onEnd: () => void,
  ) {
    this.el = h("div.ttrailer", { "aria-hidden": "true" });
  }

  show(id: string): void {
    if (this.playing) return;
    this.playing = true;
    const p = this.spot();
    // As the TV app's card: 16:9, about a fifth wider than the poster, on the poster's middle, short of the words beside it.
    const words = this.host.querySelector<HTMLElement>(".twords");
    const mid = p.x + p.w / 2;
    const room = words ? 2 * (words.getBoundingClientRect().left - this.host.getBoundingClientRect().left - mid - 24) : Infinity;
    const w = Math.max(p.w, Math.min(p.w * 1.23, room));
    const ht = (w * 9) / 16;
    // It may grow into the page's margin, never off the window.
    const x = Math.max(8 - this.host.getBoundingClientRect().left, mid - w / 2);
    const y = p.y + p.h / 2 - ht / 2;
    const el = this.el;
    el.replaceChildren();
    el.style.cssText = `left:${p.x}px;top:${p.y}px;width:${p.w}px;height:${p.h}px`;
    if (this.picture) el.style.backgroundImage = `url("${this.picture}")`;
    const f = frame(id, { muted: true, controls: false });
    f.addEventListener("load", () => window.setTimeout(() => el.classList.add("ready"), 600), { once: true });
    el.append(h("div.ttrailer-crop", null, f));
    this.host.append(el);
    this.off = onEnded(f, () => this.end());
    this.timer = window.setTimeout(() => this.end(), MAX_MS);
    // From the poster's place to the card's, lifted.
    requestAnimationFrame(() =>
      requestAnimationFrame(() => {
        el.classList.add("on");
        el.style.cssText += `;left:${x}px;top:${y}px;width:${w}px;height:${ht}px`;
      }),
    );
  }

  private end(): void {
    if (!this.playing) return;
    this.hide();
    this.onEnd();
  }

  hide(): void {
    if (!this.playing) return;
    this.playing = false;
    window.clearTimeout(this.timer);
    this.off?.();
    this.off = null;
    const el = this.el;
    const p = this.spot();
    el.classList.remove("on", "ready");
    el.style.left = `${p.x}px`;
    el.style.top = `${p.y}px`;
    el.style.width = `${p.w}px`;
    el.style.height = `${p.h}px`;
    // The video stops at once; the card shrinks back and goes.
    el.querySelector("iframe")?.remove();
    window.setTimeout(() => !this.playing && el.remove(), 340);
  }
}

/** The trailer full screen with its sound; Back (or the button) shuts it. Returns its closer. */
export function fullTrailer(id: string, onClose: () => void): () => void {
  const had = document.activeElement as HTMLElement | null;
  let open = true;
  const close = () => {
    if (!open) return;
    open = false;
    layer.remove();
    window.removeEventListener("keydown", key, true);
    focus(had);
    onClose();
  };
  const shut = h("button.round.tfull-close", { "data-nav": "", title: "Close (Esc)", onclick: close }, vicon("close", 20));
  const layer = h("div.tfull", { "data-nav-scope": "" }, frame(id, { muted: false, controls: true }), shut);
  const key = (e: KeyboardEvent) => {
    if (e.key === "Escape" || e.key === "Backspace" || e.key === "GoBack" || e.key === "BrowserBack") {
      e.preventDefault();
      e.stopPropagation();
      close();
    }
  };
  window.addEventListener("keydown", key, true);
  document.body.append(layer);
  focus(shut);
  return close;
}
