/**
 * The live player: one <video> for the whole app, kept playing while the screens change, so picture-in-picture, the
 * Mac mini player and the full-screen player are all the same stream (switching between them never reconnects).
 *
 * Engines, as the TV app now plays: MPEG-TS through mpegts.js (Media Source Extensions), HLS through hls.js (or the
 * browser's own HLS, as in Safari), a plain file by the <video> itself. A TS channel that fails falls back to the
 * provider's HLS of it (Xtream's .m3u8, /api/stream/<key>?alt=1) when there is one, then to its backups (another
 * playlist's copy of it, a channel merged into it). A channel in several qualities plays its preferred version
 * (ChannelInfo.stream); a channel locked by the parents' PIN waits ("locked") until the player screen opens it.
 *
 * Also here: channel up/down within the list playback started from, the last channel, the recent list, and Media
 * Session (the system's media keys, and the PiP window's next/previous buttons, change channel).
 *
 * <pre>
 *   live.play(channel, list)   play, with up/down going through list
 *   live.step(+1 | -1)         CH+ / CH−        live.last()   the channel before
 *   live.attach(el)            show the video in el (the player screen, the mini player)
 *   live.pip()                 picture-in-picture (pip.ts)        live.stop()
 *   live.on(fn)                told when the channel, state or PiP changes
 * </pre>
 */

import type { ChannelInfo } from "../../../shared/types";
import { streamUrl, viaProxy } from "../data/api";
import { store } from "../data/store";

type Engine = { destroy(): void };
export type PlayState = "idle" | "loading" | "playing" | "error" | "locked";

class LivePlayer {
  readonly video: HTMLVideoElement;
  current: ChannelInfo | null = null;
  previous: ChannelInfo | null = null;
  /** The channels CH+ and CH− go through (the list playback started from). */
  list: ChannelInfo[] = [];
  state: PlayState = "idle";
  error = "";
  /** Which engine is playing: "mpegts", "hls", "native". */
  engineName = "";
  private engine: Engine | null = null;
  private listeners = new Set<() => void>();
  private token = 0;
  /** Set by pip.ts while the video is in a picture-in-picture window. */
  inPip = false;

  constructor() {
    const v = document.createElement("video");
    v.className = "live-video";
    v.autoplay = true;
    v.playsInline = true;
    v.setAttribute("playsinline", "");
    v.addEventListener("playing", () => this.set("playing"));
    v.addEventListener("waiting", () => this.emit());
    this.video = v;
    // The tab in the background keeps playing: nothing here pauses on visibilitychange (browsers keep a playing,
    // audible <video> going), and Media Session keeps the system's controls on it.
  }

  on(fn: () => void): () => void {
    this.listeners.add(fn);
    return () => this.listeners.delete(fn);
  }

  private emit(): void {
    for (const fn of this.listeners) fn();
  }

  /** Tells the listeners something changed (pip.ts and the mini player, when they move the video). */
  changed(): void {
    this.emit();
  }

  private set(state: PlayState, error = ""): void {
    this.state = state;
    this.error = error;
    this.emit();
  }

  /** Shows the video in host (it moves: the stream carries on). */
  attach(host: HTMLElement): void {
    if (this.inPip) return;
    if (this.video.parentElement !== host) host.prepend(this.video);
    if (this.video.paused && this.current) this.video.play().catch(() => undefined);
  }

  async play(c: ChannelInfo, list?: ChannelInfo[]): Promise<void> {
    if (list && list.length) this.list = list;
    else if (!this.list.some((x) => x.key === c.key)) this.list = store.channels;
    const same = this.current?.key === c.key && (this.current.stream ?? this.current.key) === (c.stream ?? c.key);
    if (same && this.engine && this.state !== "error" && this.state !== "locked") {
      this.current = c;
      return;
    }
    if (this.current && this.current.key !== c.key) this.previous = this.current;
    this.current = c;
    if (c.locked) {
      this.token++;
      this.teardown();
      this.set("locked");
      return;
    }
    store.watched(c.key);
    this.mediaSession();
    await this.start(c, store.prefs.preferHls && c.hasAlt);
  }

  /** Plays c's stream (its preferred version), its HLS form (useAlt), or its backup number `backup`. */
  private async start(c: ChannelInfo, useAlt: boolean, backup = -1): Promise<void> {
    const token = ++this.token;
    this.teardown();
    this.set("loading");
    const b = backup >= 0 ? c.backups?.[backup] : undefined;
    const kind = b ? b.kind : useAlt ? "hls" : c.kind;
    const url = b ? streamUrl(b.key) : streamUrl(c.stream ?? c.key, useAlt);
    const fail = (why: string, status = 0) => {
      if (token !== this.token) return;
      // The server's word that the parents' PIN is needed (locked meanwhile): the player screen asks for it.
      if (status === 423) {
        this.teardown();
        this.set("locked");
        return;
      }
      if (!b && !useAlt && c.kind === "ts" && c.hasAlt) {
        this.start(c, true);
        return;
      }
      if (c.backups && backup + 1 < c.backups.length) {
        this.start(c, false, backup + 1);
        return;
      }
      this.teardown();
      this.set("error", why);
    };
    try {
      if (kind === "ts") await this.playTs(url, fail, token);
      else if (kind === "hls") await this.playHls(url, fail, token);
      else {
        this.engineName = "native";
        this.video.src = url;
        this.video.onerror = () => fail("This channel didn't play");
        this.engine = { destroy: () => this.clearSrc() };
      }
      if (token === this.token) this.video.play().catch(() => undefined);
    } catch (e) {
      fail((e as Error).message || "This channel didn't play");
    }
  }

  private async playTs(url: string, fail: (why: string, status?: number) => void, token: number): Promise<void> {
    const mpegts = (await import("mpegts.js")).default;
    if (token !== this.token) return;
    if (!mpegts.getFeatureList().mseLivePlayback) throw new Error("This browser can't play MPEG-TS");
    const p = mpegts.createPlayer(
      { type: "mpegts", isLive: true, url },
      {
        enableWorker: true,
        enableStashBuffer: false,
        stashInitialSize: 128 * 1024,
        liveBufferLatencyChasing: true,
        liveBufferLatencyMaxLatency: 6,
        liveBufferLatencyMinRemain: 1.5,
        lazyLoad: false,
        autoCleanupSourceBuffer: true,
      },
    );
    p.on(mpegts.Events.ERROR, (_type: string, detail: string, info?: { code?: number }) => fail(`The stream stopped (${detail})`, info?.code));
    p.attachMediaElement(this.video);
    p.load();
    this.engineName = "mpegts";
    this.engine = {
      destroy: () => {
        try {
          p.pause();
          p.unload();
          p.detachMediaElement();
          p.destroy();
        } catch {
          // already gone
        }
      },
    };
  }

  private async playHls(url: string, fail: (why: string, status?: number) => void, token: number): Promise<void> {
    const Hls = (await import("hls.js")).default;
    if (token !== this.token) return;
    if (!Hls.isSupported()) {
      if (this.video.canPlayType("application/vnd.apple.mpegurl")) {
        this.engineName = "native";
        this.video.src = url;
        this.video.onerror = () => fail("This channel didn't play");
        this.engine = { destroy: () => this.clearSrc() };
        return;
      }
      throw new Error("This browser can't play HLS");
    }
    const hls = new Hls({ lowLatencyMode: false, liveSyncDurationCount: 3, backBufferLength: 30 });
    hls.on(Hls.Events.ERROR, (_e, data) => {
      if (data.fatal) fail(`The stream stopped (${data.details})`, data.response?.code);
    });
    hls.loadSource(url);
    hls.attachMedia(this.video);
    this.engineName = "hls";
    this.engine = { destroy: () => hls.destroy() };
  }

  private clearSrc(): void {
    this.video.onerror = null;
    this.video.removeAttribute("src");
    this.video.load();
  }

  private teardown(): void {
    this.engine?.destroy();
    this.engine = null;
    this.engineName = "";
  }

  /** CH+ (+1) or CH− (−1) through the list. */
  step(d: 1 | -1): void {
    const list = this.list.length ? this.list : store.channels;
    if (!list.length) return;
    const i = this.current ? list.findIndex((c) => c.key === this.current!.key) : -1;
    const next = list[(i + d + list.length) % list.length];
    this.play(next);
  }

  /** The channel watched before this one. */
  last(): void {
    if (this.previous) this.play(this.previous);
  }

  retry(): void {
    if (this.current) this.start(this.current, false);
  }

  stop(): void {
    this.token++;
    this.teardown();
    this.current = null;
    this.set("idle");
    if ("mediaSession" in navigator) navigator.mediaSession.metadata = null;
  }

  get muted(): boolean {
    return this.video.muted;
  }

  toggleMute(): void {
    this.video.muted = !this.video.muted;
    this.emit();
  }

  /** The system's media controls (and PiP's buttons): channel and programme, CH± as next/previous track. */
  mediaSession(): void {
    if (!("mediaSession" in navigator) || !this.current) return;
    const c = this.current;
    const now = store.now(c.key);
    try {
      navigator.mediaSession.metadata = new MediaMetadata({
        title: now?.title || c.name,
        artist: now ? c.name : c.group,
        album: "Homefield",
        artwork: c.logo ? [{ src: new URL(viaProxy(c.logo), location.href).toString() }] : [],
      });
      navigator.mediaSession.setActionHandler("nexttrack", () => this.step(1));
      navigator.mediaSession.setActionHandler("previoustrack", () => this.step(-1));
      navigator.mediaSession.setActionHandler("play", () => this.video.play());
      navigator.mediaSession.setActionHandler("pause", () => this.video.pause());
    } catch {
      // A browser without some of the actions.
    }
  }
}

export const live = new LivePlayer();
// The programme changes on the hour: the system's controls follow.
store.on(() => live.mediaSession());
