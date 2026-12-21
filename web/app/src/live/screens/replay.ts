/**
 * Catch-up and recordings, played full screen (the TV app's CatchupScreen and its recordings' player): a programme
 * from the provider's archive (#/replay/c/<key>/<start>: Start over, a past programme in the guide or the archive),
 * or a recording (#/replay/r/<id>), with a bar of its time. OK pauses and plays; Left and Right jump back 10 seconds
 * and on 30, CH− and CH+ five minutes; I shows the bar; Back leaves.
 *
 * A recording moves within its own file (an HLS playlist of byte ranges, still growing while it is being made). The
 * archive is asked again from the new moment when a jump goes past what has come (as the TV app does; an Xtream
 * server's archive starts to the minute). The live channel stops while one plays (out of picture-in-picture too).
 */

import type { CatchupAnswer, Recording } from "../../../../shared/live";
import type { ChannelInfo, Programme, StreamKind } from "../../../../shared/types";
import { programmes } from "../../data/epg";
import { store } from "../../data/store";
import { live } from "../../player/live";
import { exitPip } from "../../player/pip";
import { canGoBack } from "../../router";
import type { ScreenDef } from "../../screens/screen";
import { h, icon } from "../../ui/dom";
import { day, range } from "../../ui/time";
import { empty } from "../../ui/widgets";
import { liveApi, liveData, recordingUrl } from "../api";
import { toast } from "../layer";

type Engine = { destroy(): void };

/** What plays: its words, how long it is and where it is (ms from its beginning), and how to move in it. */
interface Source {
  label: string;
  title: string;
  sub: string;
  length(): number;
  position(): number;
  seek(ms: number): Promise<void>;
  start(): Promise<void>;
  /** On now (Start over): the live channel to go back to. */
  live?: ChannelInfo;
}

const OSD_MS = 4000;

export const replay: ScreenDef = {
  tab: null,
  async mount(root, params) {
    await Promise.all([store.ensure(), liveData.ensure()]).catch(() => undefined);
    if (live.inPip) await exitPip().catch(() => undefined);
    live.stop();

    const video = h("video.live-video", { autoplay: true, playsInline: true }) as HTMLVideoElement;
    const status = h("div.player-status");
    const fill = h("div.progress-fill");
    const bar = h("div.progress.replay-bar", { title: "Move to here" }, fill);
    const clock = h("div.replay-clock");
    const label = h("div.label");
    const title = h("h2.replay-title");
    const sub = h("div.replay-sub");
    const playBtn = h("button.round", { "data-nav": "", title: "Pause / play (OK)", onclick: () => toggle() }, "Pause");
    const liveBtn = h("button.round", { "data-nav": "", hidden: true, onclick: () => goLive() }, "Live");
    const osd = h(
      "div.replay-osd",
      null,
      h("div.replay-words", null, label, title, sub),
      bar,
      h(
        "div.replay-row",
        null,
        clock,
        h("div.spacer"),
        h("button.round", { "data-nav": "", title: "Back 10 seconds (Left)", onclick: () => jump(-10_000) }, "−10s"),
        playBtn,
        h("button.round", { "data-nav": "", title: "On 30 seconds (Right)", onclick: () => jump(30_000) }, "+30s"),
        liveBtn,
      ),
    );
    const top = h("div.player-controls", null, h("button.round", { title: "Back", onclick: () => leave() }, icon("back", 20)));
    const page = h("div.player.replay", null, h("div.player-stage", null, video), status, osd, top);
    root.append(page);

    let engine: Engine | null = null;
    let token = 0;
    let src: Source | null = null;
    let hideTimer = 0;
    let gone = false;

    const leave = () => {
      if (canGoBack()) history.back();
      else location.hash = params[0] === "r" ? "#/recordings" : "#/guide";
    };
    const goLive = () => {
      if (src?.live) location.hash = `#/watch/${encodeURIComponent(src.live.key)}`;
    };
    const showOsd = (ms = OSD_MS) => {
      page.classList.add("chrome");
      window.clearTimeout(hideTimer);
      hideTimer = window.setTimeout(() => !video.paused && page.classList.remove("chrome"), ms);
    };
    const problem = (words: string) => {
      status.replaceChildren(h("div.player-error", null, h("h2", null, "This didn't play"), h("p", null, words), h("button.button", { "data-nav": "", onclick: () => src?.start() }, "Try again")));
    };

    /** Plays url in the video; a failure shows the problem. */
    const play = async (url: string, kind: StreamKind) => {
      const t = ++token;
      engine?.destroy();
      engine = null;
      status.replaceChildren(h("div.spinner"));
      const fail = (why: string) => t === token && !gone && problem(why);
      try {
        // In full: mpegts.js fetches from a worker, where an address from the server's root means nothing.
        engine = await makeEngine(video, new URL(url, location.href).toString(), kind, fail, () => t !== token);
        video.play().catch(() => undefined);
      } catch (e) {
        fail((e as Error).message);
      }
    };

    const toggle = () => {
      if (video.paused) video.play().catch(() => undefined);
      else video.pause();
      showOsd();
    };
    const jump = async (d: number) => {
      if (!src) return;
      showOsd();
      await src.seek(src.position() + d).catch((e) => toast((e as Error).message, "error"));
    };

    const tick = () => {
      if (!src) return;
      const len = src.length();
      const at = Math.max(0, Math.min(src.position(), len || Infinity));
      fill.style.width = len > 0 ? `${((at / len) * 100).toFixed(2)}%` : "0%";
      clock.textContent = `${hms(at)} / ${len > 0 ? hms(len) : "…"}`;
      playBtn.textContent = video.paused ? "Play" : "Pause";
      if (video.paused) page.classList.add("chrome");
    };
    video.addEventListener("playing", () => {
      status.replaceChildren();
      showOsd();
    });
    video.addEventListener("waiting", () => status.replaceChildren(h("div.spinner")));
    video.addEventListener("ended", () => status.replaceChildren(h("div.player-error", null, h("h2", null, "The end"), h("button.button", { "data-nav": "", "data-autofocus": "", onclick: () => leave() }, "Back"))));
    bar.addEventListener("click", (e) => {
      if (!src) return;
      const r = bar.getBoundingClientRect();
      src.seek(((e.clientX - r.left) / r.width) * src.length()).catch((err) => toast((err as Error).message, "error"));
    });
    page.addEventListener("mousemove", () => showOsd());
    const timer = window.setInterval(tick, 500);

    try {
      src = params[0] === "r" ? await recordingSource(params[1] ?? "", video, play) : await catchupSource(params[1] ?? "", Number(params[2]), video, play);
    } catch (e) {
      page.replaceChildren(h("div.replay-missing", null, empty("This can't be played", (e as Error).message), h("button.button", { "data-nav": "", "data-autofocus": "", onclick: () => leave() }, "Back")));
    }
    if (src) {
      label.textContent = src.label;
      title.textContent = src.title;
      sub.textContent = src.sub;
      liveBtn.hidden = !src.live;
      await src.start();
      showOsd(6000);
    }

    return {
      unmount() {
        gone = true;
        token++;
        window.clearInterval(timer);
        window.clearTimeout(hideTimer);
        engine?.destroy();
        engine = null;
      },
      onKey(k) {
        const onButton = (document.activeElement as HTMLElement)?.tagName === "BUTTON";
        switch (k) {
          case "ok":
            if (onButton) return false;
            toggle();
            return true;
          case "left":
            if (onButton && page.classList.contains("chrome")) return false;
            jump(-10_000);
            return true;
          case "right":
            if (onButton && page.classList.contains("chrome")) return false;
            jump(30_000);
            return true;
          case "chdown":
            jump(-5 * 60_000);
            return true;
          case "chup":
            jump(5 * 60_000);
            return true;
          case "up":
          case "down":
          case "info":
            showOsd(8000);
            return k === "info";
          case "mute":
            video.muted = !video.muted;
            return true;
          case "back":
            leave();
            return true;
        }
        return false;
      },
    };
  },
};

/** A programme from the archive: asked of the server (POST /api/live/catchup), from its start or a moment in it. */
async function catchupSource(key: string, start: number, video: HTMLVideoElement, play: (url: string, kind: StreamKind) => Promise<void>): Promise<Source> {
  const c = store.byKey.get(key);
  if (!c) throw new Error("That channel isn't in your list now.");
  if (!Number.isFinite(start)) throw new Error("No programme was chosen.");
  const list = (await programmes([key], start - 60_000, start + 60_000).catch(() => new Map<string, Programme[]>())).get(key) ?? [];
  const p: Programme = list.find((x) => x.start === start) ??
    list.find((x) => x.start <= start && x.stop > start) ?? { start, stop: start + 3600_000, title: c.name, desc: "", icon: "", category: "" };
  /** Where the stream playing began, ms from the programme's start. */
  let base = 0;
  let answer: CatchupAnswer | null = null;
  const open = async (offset: number) => {
    answer = await liveApi.catchup(key, p.start + offset, p.stop + 5 * 60_000);
    base = answer.start - p.start;
    await play(answer.url, answer.kind);
  };
  const latest = () => Date.now() - p.start - 15_000;
  const onNow = p.stop > Date.now();
  return {
    label: onNow ? "Start over" : "Catch-up",
    title: p.title || c.name,
    sub: `${c.name} · ${day(p.start)} · ${range(p.start, p.stop)}`,
    live: onNow ? c : undefined,
    length: () => p.stop - p.start,
    position: () => base + video.currentTime * 1000,
    async seek(ms) {
      const target = Math.max(0, Math.min(ms, p.stop - p.start - 1000, latest()));
      // Within what has come: moved to; beyond it, the archive asked again from there.
      const inStream = (target - base) / 1000;
      const b = video.buffered;
      if (answer && b.length && inStream >= b.start(0) && inStream <= b.end(b.length - 1)) {
        video.currentTime = inStream;
        return;
      }
      await open(target);
    },
    start: () => open(0),
  };
}

/** A recording: its HLS playlist of byte ranges, played from its start. */
async function recordingSource(id: string, video: HTMLVideoElement, play: (url: string, kind: StreamKind) => Promise<void>): Promise<Source> {
  const list = await liveApi.recordings();
  liveData.set({ recordings: list });
  const r: Recording | undefined = list.find((x) => x.id === id);
  if (!r) throw new Error("That recording isn't kept any more.");
  if (r.state === "scheduled" || (r.state === "failed" && !r.bytes)) throw new Error(r.error || "Nothing is recorded yet.");
  const seekable = () => (video.seekable.length ? video.seekable.end(video.seekable.length - 1) * 1000 : 0);
  return {
    label: r.state === "recording" ? "Recording now" : "Recording",
    title: r.title,
    sub: `${r.channel} · ${day(r.start)} · ${range(r.start, r.end)}`,
    length: () => (Number.isFinite(video.duration) && video.duration > 0 ? video.duration * 1000 : Math.max(seekable(), r.seconds * 1000)),
    position: () => video.currentTime * 1000,
    async seek(ms) {
      const end = Number.isFinite(video.duration) ? video.duration * 1000 : seekable();
      video.currentTime = Math.max(0, Math.min(ms, end - 500)) / 1000;
    },
    start: () => play(recordingUrl(id), "hls"),
  };
}

/** One of the engines live.ts uses, set for a programme that has a beginning (not chasing the live edge). */
async function makeEngine(video: HTMLVideoElement, url: string, kind: StreamKind, fail: (why: string) => void, stale: () => boolean): Promise<Engine | null> {
  const clearSrc = () => {
    video.removeAttribute("src");
    video.load();
  };
  if (kind === "hls") {
    const Hls = (await import("hls.js")).default;
    if (stale()) return null;
    if (Hls.isSupported()) {
      const hls = new Hls({ startPosition: 0, backBufferLength: 90 });
      hls.on(Hls.Events.ERROR, (_e, data) => data.fatal && fail(`It stopped (${data.details})`));
      hls.loadSource(url);
      hls.attachMedia(video);
      return { destroy: () => hls.destroy() };
    }
    if (!video.canPlayType("application/vnd.apple.mpegurl")) throw new Error("This browser can't play HLS");
  } else if (kind === "ts") {
    const mpegts = (await import("mpegts.js")).default;
    if (stale()) return null;
    if (!mpegts.getFeatureList().mseLivePlayback) throw new Error("This browser can't play MPEG-TS");
    const p = mpegts.createPlayer(
      { type: "mpegts", isLive: true, url },
      { enableWorker: true, enableStashBuffer: true, liveBufferLatencyChasing: false, lazyLoad: false, autoCleanupSourceBuffer: true },
    );
    p.on(mpegts.Events.ERROR, (_type: string, detail: string) => fail(`The archive stopped (${detail})`));
    p.attachMediaElement(video);
    p.load();
    return {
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
  video.src = url;
  video.onerror = () => fail("It didn't play");
  return {
    destroy: () => {
      video.onerror = null;
      clearSrc();
    },
  };
}

/** 1:02:03, 4:05 */
function hms(ms: number): string {
  const s = Math.floor(ms / 1000);
  const hh = Math.floor(s / 3600);
  const mm = Math.floor((s % 3600) / 60);
  const ss = String(s % 60).padStart(2, "0");
  return hh ? `${hh}:${String(mm).padStart(2, "0")}:${ss}` : `${mm}:${ss}`;
}
