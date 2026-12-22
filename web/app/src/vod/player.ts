/**
 * The film player (the TV app's VodActivity): one <video> of its own for films and episodes, kept playing while the
 * screens change so picture-in-picture carries on (as the live player's does). The live player stops when a film
 * starts, and a film stops (its place kept) when a channel starts.
 *
 *   engines      a file (MP4, WebM, and MKV where the browser reads it) by the <video> itself; HLS through hls.js
 *                (or the browser's own, in Safari), with its sound tracks and subtitles; MPEG-TS through mpegts.js
 *   resume       where it is, sent to the server every 10 s while it plays, on pause, on leaving and as the page goes
 *                (the server keeps it per film and episode, and an episode watched to the end leaves the next waiting)
 *   sources      another copy carries on from the same moment; a copy that fails gives way to the next with a note
 *   subtitles    the stream's own tracks, or OpenSubtitles' (by the title's IMDb or TMDB id, its season and episode, in
 *                the family's languages) as WebVTT through the server; their timing nudged half a second at a time;
 *                the language chosen is kept for the title (this browser), so the next episode has them too. The page
 *                draws them (clear of the overlay, which lifts them over its buttons); in a picture-in-picture window
 *                the browser draws them itself
 *   sound        hls.js's tracks, or the browser's own (Safari); speed 0.75× to 2×
 *   PiP          Document Picture-in-Picture (the very video moves to a small window with our own buttons), else the
 *                video's own; Media Session for the system's controls (play, pause, ±10 s, seek, next episode)
 */

import type { VodPlay, VodSubtitle } from "../../../shared/vod";
import { live } from "../player/live";
import { exitPip as exitLivePip, inPip as liveInPip } from "../player/pip";
import { vodApi } from "./api";
import { sized } from "./art";

type Engine = { destroy(): void };
export type VodState = "idle" | "loading" | "playing" | "paused" | "ended" | "error";
type HlsPlayer = InstanceType<typeof import("hls.js").default>;

const SAVE_MS = 10_000;
const SUBS_KEEP = "homefield.vod.subs";

function dock(): HTMLElement {
  let d = document.getElementById("vod-dock");
  if (!d) {
    d = document.createElement("div");
    d.id = "vod-dock";
    document.body.append(d);
  }
  return d;
}

/** The subtitles' language chosen for each title ("off" too), kept in this browser. */
function keptSubs(): Record<string, string> {
  try {
    return JSON.parse(localStorage.getItem(SUBS_KEEP) || "{}") as Record<string, string>;
  } catch {
    return {};
  }
}

function keepSubs(key: string, lang: string): void {
  try {
    const all = keptSubs();
    delete all[key];
    all[key] = lang;
    const keys = Object.keys(all);
    for (const k of keys.slice(0, Math.max(0, keys.length - 200))) delete all[k];
    localStorage.setItem(SUBS_KEEP, JSON.stringify(all));
  } catch {
    // private browsing
  }
}

export interface Choice {
  id: string;
  name: string;
  on: boolean;
}

class VodPlayer {
  readonly video: HTMLVideoElement;
  info: VodPlay | null = null;
  key = "";
  ep = "";
  state: VodState = "idle";
  error = "";
  /** A short word at the top (a copy that stopped and the next one playing). */
  note = "";
  inPip = false;
  /** The OpenSubtitles file showing ("" none), and how far its timing is moved (s). */
  subId = "";
  subLang = "";
  subShift = 0;
  private engine: Engine | null = null;
  private hls: HlsPlayer | null = null;
  private listeners = new Set<() => void>();
  private token = 0;
  private lastSave = 0;
  private failed = new Set<string>();
  private subTrack: HTMLTrackElement | null = null;
  /** The subtitles chosen: a text track, hls.js's (which picks its own text track), or none. */
  private chosen: TextTrack | "hls" | null = null;
  /** Where the page draws them (the player screen's), and the track drawn from. */
  private cueBox: HTMLElement | null = null;
  private cueTrack: TextTrack | null = null;
  private readonly onCue = () => this.drawCues();
  private home: HTMLElement | null = null;
  private pipWindow: Window | null = null;

  constructor() {
    const v = document.createElement("video");
    v.className = "vod-video";
    v.playsInline = true;
    v.preload = "auto";
    v.setAttribute("playsinline", "");
    v.addEventListener("playing", () => this.set("playing"));
    v.addEventListener("pause", () => {
      if (this.state === "playing") this.set("paused");
      this.save();
    });
    v.addEventListener("waiting", () => this.emit());
    v.addEventListener("ended", () => {
      this.save(false, true);
      this.set("ended");
    });
    v.addEventListener("timeupdate", () => {
      if (this.state === "playing" && Date.now() - this.lastSave > SAVE_MS) this.save();
      this.position();
    });
    v.addEventListener("error", () => {
      if (this.engine && !this.hls && v.error) this.fail(v.error.code === 4 ? "This browser can't play this copy (its kind, picture or sound)" : "This copy stopped");
    });
    this.video = v;
    // A channel started: the film stops, its place kept.
    live.on(() => {
      if (live.current && this.info) this.stop();
    });
    window.addEventListener("pagehide", () => this.save(true));
  }

  on(fn: () => void): () => void {
    this.listeners.add(fn);
    return () => this.listeners.delete(fn);
  }

  private emit(): void {
    for (const fn of this.listeners) fn();
  }

  private set(state: VodState, error = ""): void {
    this.state = state;
    this.error = error;
    this.emit();
  }

  /** Shows the video in host (it moves; the film carries on). */
  attach(host: HTMLElement): void {
    if (this.pipWindow) return;
    if (this.video.parentElement !== host) host.prepend(this.video);
  }

  /** Plays a film (ep "") or an episode: from where it was left, or from the start. */
  async open(key: string, ep: string, copy: string, from: "resume" | "start"): Promise<void> {
    if (live.current) {
      if (liveInPip()) await exitLivePip().catch(() => undefined);
      live.stop();
    }
    if (this.info) this.save(true);
    if (this.key !== key || this.ep !== ep) this.clearSubs();
    this.key = key;
    this.ep = ep;
    this.failed.clear();
    this.note = "";
    this.info = null;
    const token = ++this.token;
    this.teardown();
    this.set("loading");
    try {
      const p = await vodApi.play(key, ep, copy);
      if (token !== this.token) return;
      this.info = p;
      this.mediaSession();
      await this.start(p, from === "start" ? 0 : p.resumeAt / 1000, token);
      this.autoSubs(token);
    } catch (e) {
      if (token === this.token) this.set("error", (e as Error).message);
    }
  }

  private async start(p: VodPlay, at: number, token: number): Promise<void> {
    this.teardown();
    this.set("loading");
    const url = new URL(p.url, location.href).toString();
    const v = this.video;
    const seek = () => {
      if (token !== this.token) return;
      if (at > 1 && isFinite(v.duration) && v.duration > 0) v.currentTime = Math.min(at, Math.max(0, v.duration - 5));
    };
    v.addEventListener("loadedmetadata", seek, { once: true });
    if (p.kind === "hls") await this.playHls(url, token);
    else if (p.kind === "ts") await this.playTs(url, token);
    else {
      v.src = url;
      this.engine = { destroy: () => this.clearSrc() };
    }
    if (token !== this.token) return;
    v.play().catch(() => {
      // Autoplay refused (no gesture yet): it waits for OK.
      if (token === this.token && this.state === "loading" && v.readyState >= 1) this.set("paused");
    });
  }

  private async playHls(url: string, token: number): Promise<void> {
    const Hls = (await import("hls.js")).default;
    if (token !== this.token) return;
    if (!Hls.isSupported()) {
      if (this.video.canPlayType("application/vnd.apple.mpegurl")) {
        this.video.src = url;
        this.engine = { destroy: () => this.clearSrc() };
        return;
      }
      throw new Error("This browser can't play HLS");
    }
    const hls = new Hls({ backBufferLength: 60, maxBufferLength: 60 });
    hls.on(Hls.Events.ERROR, (_e, d) => {
      if (d.fatal) this.fail(`This copy stopped (${d.details})`);
    });
    hls.on(Hls.Events.AUDIO_TRACKS_UPDATED, () => this.emit());
    hls.on(Hls.Events.SUBTITLE_TRACKS_UPDATED, () => this.emit());
    hls.on(Hls.Events.SUBTITLE_TRACK_SWITCH, () => this.syncCues());
    hls.loadSource(url);
    hls.attachMedia(this.video);
    this.hls = hls;
    this.engine = {
      destroy: () => {
        hls.destroy();
        this.hls = null;
      },
    };
  }

  private async playTs(url: string, token: number): Promise<void> {
    const mpegts = (await import("mpegts.js")).default;
    if (token !== this.token) return;
    if (!mpegts.getFeatureList().mseLivePlayback) throw new Error("This browser can't play MPEG-TS");
    const p = mpegts.createPlayer({ type: "mpegts", isLive: false, url }, { enableWorker: true, lazyLoad: true, seekType: "range", accurateSeek: true });
    p.on(mpegts.Events.ERROR, (_t: string, detail: string) => this.fail(`This copy stopped (${detail})`));
    p.attachMediaElement(this.video);
    p.load();
    this.engine = {
      destroy: () => {
        try {
          p.pause();
          p.unload();
          p.detachMediaElement();
          p.destroy();
        } catch {
          // gone already
        }
      },
    };
  }

  /** A copy failed: the next one carries on from the same moment, else it says so. */
  private fail(why: string): void {
    const p = this.info;
    if (!p) return this.set("error", why);
    this.failed.add(p.copy);
    const next = p.sources.find((s) => !this.failed.has(s.id));
    if (!next) {
      this.teardown();
      this.set("error", why);
      return;
    }
    this.note = "That copy stopped · playing the next one";
    this.switchTo(next.id, true);
  }

  /** Another source, from the same moment. */
  async switchTo(copy: string, quiet = false): Promise<void> {
    if (!this.info) return;
    const at = this.video.currentTime || this.info.resumeAt / 1000;
    if (!quiet) this.note = "";
    const token = ++this.token;
    this.teardown();
    this.set("loading");
    try {
      const p = await vodApi.play(this.key, this.ep, copy);
      if (token !== this.token) return;
      this.info = p;
      await this.start(p, at, token);
      history.replaceState(null, "", location.hash.replace(/^(#\/play\/[^/]*\/[^/]*\/)[^/]*/, `$1${encodeURIComponent(p.copy)}`));
    } catch (e) {
      if (token === this.token) this.set("error", (e as Error).message);
    }
  }

  retry(): void {
    if (!this.info) return;
    this.failed.clear();
    const token = ++this.token;
    this.start(this.info, this.video.currentTime || this.info.resumeAt / 1000, token).catch((e: Error) => this.set("error", e.message));
  }

  toggle(): void {
    if (!this.info) return;
    if (this.video.paused || this.video.ended) this.video.play().catch(() => undefined);
    else this.video.pause();
  }

  seekTo(s: number): void {
    const d = this.video.duration;
    if (!isFinite(d) || d <= 0) return;
    this.video.currentTime = Math.max(0, Math.min(d - 0.5, s));
    this.position();
  }

  skip(s: number): void {
    this.seekTo(this.video.currentTime + s);
  }

  /** Where it is, for the server (final: as the page or the player goes, sent even then). */
  save(final = false, ended = false): void {
    const v = this.video;
    const p = this.info;
    if (!p || !this.key || !isFinite(v.duration) || v.duration <= 0) return;
    this.lastSave = Date.now();
    const duration = Math.round(v.duration * 1000);
    vodApi.resume({ key: this.key, episode: this.ep, position: ended ? duration : Math.round(v.currentTime * 1000), duration, copy: p.copy }, final);
  }

  stop(): void {
    this.save(true);
    this.token++;
    if (this.pipWindow) this.pipWindow.close();
    else if (document.pictureInPictureElement === this.video) document.exitPictureInPicture().catch(() => undefined);
    this.teardown();
    this.clearSubs();
    this.info = null;
    this.key = "";
    this.ep = "";
    this.set("idle");
    if ("mediaSession" in navigator) {
      navigator.mediaSession.metadata = null;
      for (const a of ["seekbackward", "seekforward", "seekto"] as MediaSessionAction[]) {
        try {
          navigator.mediaSession.setActionHandler(a, null);
        } catch {
          // not offered here
        }
      }
    }
  }

  private clearSrc(): void {
    this.video.removeAttribute("src");
    this.video.load();
  }

  private teardown(): void {
    this.engine?.destroy();
    this.engine = null;
    this.hls = null;
    // A copy's own subtitle tracks go with it (OpenSubtitles' file stays: it is the film's).
    if (this.chosen && this.chosen !== this.subTrack?.track) {
      this.chosen = null;
      this.syncCues();
    }
  }

  // ---- sound --------------------------------------------------------------------------------------------------------

  audioTracks(): Choice[] {
    const h = this.hls;
    if (h && h.audioTracks.length) return h.audioTracks.map((t, i) => ({ id: String(i), name: [t.name, t.lang].filter(Boolean).join(" · ") || `Track ${i + 1}`, on: i === h.audioTrack }));
    const list = (this.video as HTMLVideoElement & { audioTracks?: ArrayLike<{ label: string; language: string; enabled: boolean }> }).audioTracks;
    if (!list || list.length < 1) return [];
    return Array.from(list).map((t, i) => ({ id: String(i), name: [t.label, t.language].filter(Boolean).join(" · ") || `Track ${i + 1}`, on: t.enabled }));
  }

  setAudio(id: string): void {
    const i = Number(id);
    if (this.hls) this.hls.audioTrack = i;
    else {
      const list = (this.video as HTMLVideoElement & { audioTracks?: ArrayLike<{ enabled: boolean }> }).audioTracks;
      if (list) Array.from(list).forEach((t, k) => (t.enabled = k === i));
    }
    this.emit();
  }

  get muted(): boolean {
    return this.video.muted;
  }

  toggleMute(): void {
    this.video.muted = !this.video.muted;
    this.emit();
  }

  setSpeed(r: number): void {
    this.video.playbackRate = r;
    this.emit();
  }

  // ---- subtitles ----------------------------------------------------------------------------------------------------

  /** The stream's own text tracks (HLS's, or the file's where the browser reads them). */
  textTracks(): Choice[] {
    const h = this.hls;
    if (h && h.subtitleTracks.length) return h.subtitleTracks.map((t, i) => ({ id: "hls:" + i, name: [t.name, t.lang].filter(Boolean).join(" · ") || `Track ${i + 1}`, on: h.subtitleTrack === i && !this.subId }));
    const out: Choice[] = [];
    const tracks = this.video.textTracks;
    for (let i = 0; i < tracks.length; i++) {
      const t = tracks[i];
      if (this.subTrack && t === this.subTrack.track) continue;
      if (t.kind !== "subtitles" && t.kind !== "captions") continue;
      out.push({ id: "own:" + i, name: [t.label, t.language].filter(Boolean).join(" · ") || `Track ${i + 1}`, on: t === this.chosen });
    }
    return out;
  }

  subsOff(): void {
    if (this.hls) this.hls.subtitleTrack = -1;
    for (const t of Array.from(this.video.textTracks)) t.mode = "disabled";
    this.chosen = null;
    this.subId = "";
    this.subLang = "";
    if (this.key) keepSubs(this.key, "off");
    this.syncCues();
    this.emit();
  }

  showTrack(id: string): void {
    this.removeSubTrack();
    if (id.startsWith("hls:") && this.hls) {
      this.chosen = "hls";
      this.hls.subtitleDisplay = this.nativeCues();
      this.hls.subtitleTrack = Number(id.slice(4));
    } else {
      const i = Number(id.slice(4));
      const tracks = Array.from(this.video.textTracks);
      tracks.forEach((t, k) => k !== i && (t.mode = "disabled"));
      this.chosen = tracks[i] ?? null;
    }
    this.syncCues();
    this.emit();
  }

  /** An OpenSubtitles file, as WebVTT through the server. */
  addSubtitle(s: VodSubtitle, remember = true): void {
    this.removeSubTrack();
    if (this.hls) this.hls.subtitleTrack = -1;
    for (const t of Array.from(this.video.textTracks)) t.mode = "disabled";
    const tr = document.createElement("track");
    tr.kind = "subtitles";
    tr.srclang = s.lang;
    tr.label = s.words.split(" · ")[0] || s.lang;
    tr.src = vodApi.subFile(s.id);
    tr.addEventListener("load", () => {
      if (this.subShift) this.moveCues(tr.track, this.subShift);
      this.syncCues();
      this.emit();
    });
    tr.addEventListener("error", () => {
      this.note = "Those subtitles didn't load";
      this.removeSubTrack();
      this.emit();
    });
    this.video.append(tr);
    this.subTrack = tr;
    this.chosen = tr.track;
    this.subId = s.id;
    this.subLang = s.lang;
    if (remember && this.key) keepSubs(this.key, s.lang);
    this.syncCues();
    this.emit();
  }

  /** Where the page draws the subtitles (null: nowhere, the browser draws them). */
  showCuesIn(box: HTMLElement | null): void {
    this.cueBox?.replaceChildren();
    this.cueBox = box;
    this.syncCues();
  }

  /** The browser draws the subtitles itself while the page can't: in a picture-in-picture window, or no page. */
  private nativeCues(): boolean {
    return !!this.pipWindow || !this.cueBox;
  }

  private syncCues(): void {
    const native = this.nativeCues();
    let t: TextTrack | null = null;
    if (this.chosen === "hls") {
      if (this.hls && this.hls.subtitleDisplay !== native) this.hls.subtitleDisplay = native;
      t = Array.from(this.video.textTracks).find((x) => x.kind === "subtitles" && x.mode !== "disabled") ?? null;
    } else if (this.chosen) {
      t = this.chosen;
      const want = native ? "showing" : "hidden";
      if (t.mode !== want) t.mode = want;
    }
    if (t !== this.cueTrack) {
      this.cueTrack?.removeEventListener("cuechange", this.onCue);
      t?.addEventListener("cuechange", this.onCue);
      this.cueTrack = t;
    }
    this.drawCues();
  }

  /** The lines showing now, in the page's own type (a cue's italics and bold kept: the browser's safe reading of it). */
  private drawCues(): void {
    const box = this.cueBox;
    if (!box) return;
    const t = this.cueTrack;
    const active = t && t.mode === "hidden" ? t.activeCues : null;
    const lines: HTMLElement[] = [];
    for (let i = 0; active && i < active.length; i++) {
      const c = active[i] as VTTCue;
      const line = document.createElement("span");
      line.className = "vp-cue";
      if (typeof c.getCueAsHTML === "function") line.append(c.getCueAsHTML());
      else line.textContent = c.text;
      lines.push(line);
    }
    box.replaceChildren(...lines);
  }

  /** Subtitles earlier (−) or later (+), half a second at a time. */
  shiftSubs(d: number): void {
    this.subShift = Math.round((this.subShift + d) * 10) / 10;
    if (this.subTrack) this.moveCues(this.subTrack.track, d);
    this.emit();
  }

  private moveCues(t: TextTrack, d: number): void {
    const cues = t.cues;
    if (!cues) return;
    for (let i = 0; i < cues.length; i++) {
      const c = cues[i];
      c.startTime = Math.max(0, c.startTime + d);
      c.endTime = Math.max(c.startTime, c.endTime + d);
    }
  }

  private removeSubTrack(): void {
    if (this.subTrack && this.chosen === this.subTrack.track) this.chosen = null;
    this.subTrack?.remove();
    this.subTrack = null;
    this.subId = "";
    this.syncCues();
  }

  private clearSubs(): void {
    this.removeSubTrack();
    this.chosen = null;
    this.subShift = 0;
    this.subLang = "";
    this.syncCues();
  }

  /** The language chosen for this title before: its best file found and shown again. */
  private async autoSubs(token: number): Promise<void> {
    const lang = keptSubs()[this.key];
    if (!lang || lang === "off" || this.subId) return;
    const keys = await vodApi.keys().catch(() => null);
    if (!keys?.opensubtitles || token !== this.token || !this.info) return;
    const r = await vodApi.subs(this.key, this.ep, this.info.copy).catch(() => null);
    const best = r?.items.find((s) => s.lang === lang);
    if (best && token === this.token && !this.subId) this.addSubtitle(best, false);
  }

  // ---- the system's controls -------------------------------------------------------------------------------------------

  private position(): void {
    const v = this.video;
    if (!("mediaSession" in navigator) || !isFinite(v.duration) || v.duration <= 0) return;
    try {
      navigator.mediaSession.setPositionState({ duration: v.duration, position: Math.min(v.currentTime, v.duration), playbackRate: v.playbackRate || 1 });
    } catch {
      // some browsers have no position state
    }
  }

  private mediaSession(): void {
    const p = this.info;
    if (!("mediaSession" in navigator) || !p) return;
    const ms = navigator.mediaSession;
    try {
      ms.metadata = new MediaMetadata({
        title: p.subtitle && p.season ? `${p.title} · ${p.subtitle}` : p.title,
        artist: p.season ? `Season ${p.season}` : p.year,
        album: "Homefield",
        artwork: p.poster ? [{ src: new URL(sized(p.poster, 300), location.href).toString() }] : [],
      });
      ms.setActionHandler("play", () => this.video.play());
      ms.setActionHandler("pause", () => this.video.pause());
      ms.setActionHandler("seekbackward", (d) => this.skip(-(d.seekOffset || 10)));
      ms.setActionHandler("seekforward", (d) => this.skip(d.seekOffset || 10));
      ms.setActionHandler("seekto", (d) => d.seekTime !== undefined && this.seekTo(d.seekTime));
      ms.setActionHandler("previoustrack", null);
      ms.setActionHandler("nexttrack", p.next ? () => this.playNext() : null);
    } catch {
      // a browser without some of the actions
    }
  }

  /** The next episode, from its start and its best copy, in this history entry's place. */
  playNext(): void {
    const n = this.info?.next;
    if (!n) return;
    const hash = ["#/play", this.key, n.episode, "", "start"].map((x, i) => (i ? encodeURIComponent(x) : x)).join("/");
    if (location.hash.startsWith("#/play/")) location.replace(hash);
    else this.open(this.key, n.episode, "", "start");
  }

  // ---- picture-in-picture ------------------------------------------------------------------------------------------

  pipSupported(): boolean {
    return !!window.documentPictureInPicture || (document.pictureInPictureEnabled && !this.video.disablePictureInPicture);
  }

  async pip(): Promise<void> {
    if (this.inPip) return this.exitPip();
    if (!this.info) return;
    this.home = this.video.parentElement;
    if (window.documentPictureInPicture && !window.homefieldDesktop) {
      try {
        await this.documentPip();
        return;
      } catch {
        // refused (no gesture, a headless browser): the video's own
      }
    }
    if (document.pictureInPictureEnabled) {
      await this.video.requestPictureInPicture();
      this.inPip = true;
      this.video.addEventListener(
        "leavepictureinpicture",
        () => {
          this.inPip = false;
          // The player screen gone meanwhile: nothing left to show it in, so it stops (its place kept).
          if (this.video.parentElement?.id === "vod-dock") this.stop();
          this.emit();
        },
        { once: true },
      );
      this.emit();
    }
  }

  async exitPip(): Promise<void> {
    if (this.pipWindow) {
      this.pipWindow.close();
      return;
    }
    if (document.pictureInPictureElement) await document.exitPictureInPicture();
  }

  /** Leaving the player while in PiP: the video waits (playing) off the page. */
  park(): void {
    if (!this.pipWindow && this.inPip) dock().prepend(this.video);
  }

  private async documentPip(): Promise<void> {
    const w = await window.documentPictureInPicture!.requestWindow({ width: 512, height: 288 });
    this.pipWindow = w;
    this.inPip = true;
    const d = w.document;
    d.title = "Homefield";
    const style = d.createElement("style");
    style.textContent = PIP_CSS;
    d.head.append(style);
    const stage = d.createElement("div");
    stage.className = "pip";
    stage.append(this.video);
    this.syncCues();
    const bar = d.createElement("div");
    bar.className = "pip-bar";
    const words = d.createElement("div");
    words.className = "pip-words";
    const btn = (label: string, title: string, fn: () => void) => {
      const b = d.createElement("button");
      b.textContent = label;
      b.title = title;
      b.addEventListener("click", fn);
      return b;
    };
    const playBtn = btn("❚❚", "Play or pause (Space)", () => this.toggle());
    bar.append(
      words,
      btn("−10", "Back 10 seconds (←)", () => this.skip(-10)),
      playBtn,
      btn("+10", "On 10 seconds (→)", () => this.skip(10)),
      btn("⤢", "Back to the tab", () => {
        if (this.key) location.hash = ["#/play", this.key, this.ep, this.info?.copy ?? "", "resume"].map((x, i) => (i ? encodeURIComponent(x) : x)).join("/");
        w.close();
      }),
    );
    stage.append(bar);
    d.body.append(stage);
    const draw = () => {
      const p = this.info;
      words.replaceChildren();
      if (p) {
        const b = d.createElement("b");
        b.textContent = p.title;
        const s = d.createElement("span");
        s.textContent = p.subtitle;
        words.append(b, s);
      }
      playBtn.textContent = this.video.paused ? "▶" : "❚❚";
    };
    draw();
    const off = this.on(draw);
    d.addEventListener("keydown", (e) => {
      if (e.key === " " || e.key === "k") this.toggle();
      else if (e.key === "ArrowLeft") this.skip(-10);
      else if (e.key === "ArrowRight") this.skip(10);
      else return;
      e.preventDefault();
    });
    w.addEventListener("pagehide", () => {
      off();
      this.pipWindow = null;
      this.inPip = false;
      this.syncCues();
      const stageNow = document.querySelector<HTMLElement>(".vp-stage");
      const target = this.home && this.home.isConnected ? this.home : stageNow;
      if (target && this.info) {
        target.prepend(this.video);
        this.video.play().catch(() => undefined);
      } else {
        dock().prepend(this.video);
        this.stop();
      }
      this.emit();
    });
    this.emit();
  }
}

export const vod = new VodPlayer();

const PIP_CSS = `
html,body{margin:0;height:100%;background:#000;font-family:Inter,system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;color:#fff;overflow:hidden}
.pip{position:relative;width:100%;height:100%}
.pip video{width:100%;height:100%;object-fit:contain;background:#000;display:block}
.pip-bar{position:absolute;left:0;right:0;bottom:0;display:flex;align-items:center;gap:8px;padding:10px 12px;
  background:linear-gradient(transparent,rgba(0,0,0,.85));opacity:0;transition:opacity .2s}
.pip:hover .pip-bar{opacity:1}
.pip-words{flex:1;min-width:0;display:flex;flex-direction:column;font-size:13px;line-height:1.25}
.pip-words b,.pip-words span{white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.pip-words span{color:#ffb547}
.pip-bar button{background:rgba(255,255,255,.16);border:0;color:#fff;border-radius:999px;min-width:34px;height:32px;padding:0 8px;cursor:pointer;font-size:13px;font-weight:700}
.pip-bar button:hover{background:#fff;color:#111}
`;
