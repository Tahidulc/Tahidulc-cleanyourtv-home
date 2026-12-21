/**
 * A film or an episode full screen (the TV app's VodActivity, in its Glass look: VodOverlay), playing through
 * vod/player.ts:
 *
 *   the overlay   any key or the mouse brings it up, a few seconds untouched take it away while it plays: the title
 *                 large at the bottom left (an episode's "S1 E3 · Arrival", a film's year and kind small above it), the
 *                 thin bar under it (white to where it is, lighter to what is loaded) with the time gone under the
 *                 playhead and the time left at its end, round buttons at the right (−10 s, play, +10 s, Sources with
 *                 several, Subtitles, Sound, Speed, Next episode, picture-in-picture, full screen) whose menus open
 *                 as frosted cards; at the top Back and the clock, and when it will end
 *   Left, Right   on the bar or the plain picture: back and on (10 s a press, 30 s and a minute as the key is held),
 *                 a bubble with where it will go; it goes there once the remote rests, OK at once, Back stays
 *   OK            plays and pauses (and brings up the overlay); Up on the plain picture opens the sources
 *   Up next       near an episode's end: a card with the next one, counting down; OK plays it now, Back cancels
 *   P, U, Back    picture-in-picture (the film plays on while the family uses other things), mute, and back a step
 *
 *   #/play/<key>/<episode>/<copy>/<resume|start>     (copy "" is the best; episode "" a film)
 */

import type { VodSubtitle } from "../../../shared/vod";
import { canGoBack } from "../router";
import { clear, h } from "../ui/dom";
import { focus } from "../ui/focus";
import { time } from "../ui/time";
import { titleHash, vodApi } from "../vod/api";
import { clock } from "../vod/cards";
import { vicon, VodIcon } from "../vod/icons";
import { Choice, vod } from "../vod/player";
import { sourceRow } from "../vod/sources";
import type { ScreenDef } from "./screen";

const OVERLAY_MS = 4000;
const SEEK_REST_MS = 700;
/** The Up next card shows this long before an episode's end, and counts down this many seconds. */
const UPNEXT_S = 20;
const COUNTDOWN_S = 10;
const SPEEDS = [0.75, 1, 1.25, 1.5, 2];

type MenuKind = "sources" | "subs" | "audio" | "speed";

export const vodPlayer: ScreenDef = {
  tab: null,
  async mount(root, params) {
    const [key = "", ep = "", copy = "", from = "resume"] = params;
    const series = key.startsWith("s:") || key.startsWith("t:s:");

    // ---- the page ----------------------------------------------------------------------------------------------------
    const round = (icon: VodIcon, title: string, onclick: () => void, action = "") =>
      h("button.round.vp-btn", { "data-nav": "", title, "aria-label": title, "data-action": action || undefined, onclick }, vicon(icon, 22));
    const stage = h("div.vp-stage");
    const cues = h("div.vp-cues");
    const status = h("div.vp-status");
    const note = h("div.vp-note", { hidden: true });
    const pipNote = h("div.vp-pipnote", { hidden: true }, "Playing in picture-in-picture");
    const subLine = h("div.vp-sub");
    const nameEl = h("h1.vp-title");
    const playBtn = round("play", "Play or pause (OK)", () => vod.toggle(), "play");
    playBtn.setAttribute("data-autofocus", "");
    const srcBtn = round("sources", "Sources", () => openMenu("sources"), "sources");
    const subBtn = round("subs", "Subtitles", () => openMenu("subs"), "subs");
    const audBtn = round("audio", "Sound", () => openMenu("audio"), "audio");
    const spdBtn = round("speed", "Speed", () => openMenu("speed"), "speed");
    const nextBtn = round("next", "Next episode", () => vod.playNext(), "next");
    const pipBtn = round("pip", "Picture-in-picture (P)", () => vod.pip().catch(() => undefined), "pip");
    const fullBtn = round("full", "Full screen", () => full(), "full");
    pipBtn.hidden = !vod.pipSupported();
    const loaded = h("div.vp-loaded");
    const played = h("div.vp-played");
    const head = h("div.vp-head");
    const gone = h("span.vp-gone");
    const leftEl = h("span.vp-left");
    const bar = h("div.vp-bar", { "data-nav": "", role: "slider", "aria-label": "Where it is", tabindex: "0" }, h("div.vp-track", null, loaded, played, head), gone, leftEl);
    const ends = h("span.vp-ends");
    const clockEl = h("span.vp-clock");
    const bubble = h("div.vp-bubble", { hidden: true });
    const menu = h("div.vp-menu", { hidden: true, "data-nav-scope": "" });
    const upnext = h("div.vp-upnext", { hidden: true, "data-nav-scope": "" });
    const top = h(
      "div.vp-top",
      null,
      h("button.round.vp-btn", { "data-nav": "", title: "Back (Esc)", "aria-label": "Back", onclick: () => leave() }, vicon("back", 22)),
      h("div.spacer"),
      h("div.vp-top-right", null, ends, clockEl),
    );
    const foot = h(
      "div.vp-foot",
      null,
      h(
        "div.vp-headline",
        null,
        h("div.vp-titles", null, subLine, nameEl),
        h("div.vp-buttons", null, round("rewind", "Back 10 seconds (←)", () => vod.skip(-10), "back10"), playBtn, round("forward", "On 10 seconds (→)", () => vod.skip(10), "fwd10"), srcBtn, subBtn, audBtn, spdBtn, nextBtn, pipBtn, fullBtn),
      ),
      bar,
    );
    const page = h("div.vp", null, stage, status, pipNote, note, top, foot, cues, bubble, menu, upnext);
    root.append(page);

    // ---- the overlay coming and going -------------------------------------------------------------------------------
    let chrome = false;
    let hideTimer = 0;
    const showChrome = (ms = OVERLAY_MS) => {
      chrome = true;
      page.classList.add("chrome");
      window.clearTimeout(hideTimer);
      hideTimer = window.setTimeout(() => {
        if (vod.state === "playing" && menu.hidden && pending === null && !dragging) hideChrome();
        else showChrome(ms);
      }, ms);
    };
    const hideChrome = () => {
      chrome = false;
      page.classList.remove("chrome");
      window.clearTimeout(hideTimer);
      if (foot.contains(document.activeElement) || top.contains(document.activeElement)) (document.activeElement as HTMLElement).blur();
    };

    // ---- what it says -----------------------------------------------------------------------------------------------
    let drawn = "";
    const drawInfo = () => {
      const p = vod.info;
      const id = p ? `${p.title}|${p.subtitle}|${p.copy}|${p.sources.length}` : "";
      if (id === drawn) return;
      drawn = id;
      nameEl.textContent = p?.title ?? "";
      subLine.textContent = p?.subtitle ?? "";
      srcBtn.hidden = !p || p.sources.length < 2;
      nextBtn.hidden = !p?.next;
      if (p) document.title = `${p.title} · Homefield`;
    };
    const drawTime = () => {
      const v = vod.video;
      const d = isFinite(v.duration) ? v.duration : 0;
      const t = pending ?? v.currentTime;
      const f = d ? Math.min(1, t / d) : 0;
      let buffered = 0;
      for (let i = 0; i < v.buffered.length; i++) if (v.buffered.start(i) <= v.currentTime + 1) buffered = Math.max(buffered, v.buffered.end(i));
      loaded.style.width = `${d ? Math.min(100, (buffered / d) * 100) : 0}%`;
      played.style.width = `${f * 100}%`;
      head.style.left = `${f * 100}%`;
      gone.textContent = clock(t);
      gone.style.left = `${f * 100}%`;
      leftEl.textContent = d ? "−" + clock(d - t) : "";
      ends.textContent = d && v.playbackRate ? `Ends at ${time(Date.now() + ((d - v.currentTime) / v.playbackRate) * 1000)}` : "";
      clockEl.textContent = time(Date.now());
      playBtn.replaceChildren(vicon(v.paused ? "play" : "pause", 22));
      checkUpNext();
    };
    const drawState = () => {
      drawInfo();
      clear(status);
      if (vod.state === "loading" || (vod.state === "playing" && vod.video.readyState < 3 && !vod.video.paused)) status.append(h("div.spinner"));
      if (vod.state === "error") {
        const others = (vod.info?.sources.length ?? 0) > 1;
        status.append(
          h(
            "div.player-error",
            null,
            h("h2", null, "It didn't play"),
            h("p", null, vod.error),
            h(
              "div.settings-actions",
              null,
              h("button.button", { "data-nav": "", "data-autofocus": "", onclick: () => vod.retry() }, "Try again"),
              others ? h("button.button", { "data-nav": "", onclick: () => openMenu("sources") }, "Other sources") : null,
              h("button.button", { "data-nav": "", onclick: () => leave() }, "Back"),
            ),
          ),
        );
        focus(status.querySelector<HTMLElement>("[data-autofocus]"));
      }
      if (vod.state === "paused") showChrome();
      note.hidden = !vod.note;
      note.textContent = vod.note;
      if (vod.note) window.setTimeout(() => ((vod.note = ""), (note.hidden = true)), 5000);
      pipNote.hidden = !vod.inPip;
      if (vod.state === "ended") ended();
      drawTime();
    };

    // ---- seeking -------------------------------------------------------------------------------------------------------
    let pending: number | null = null;
    let pendTimer = 0;
    let presses = 0;
    let lastPress = 0;
    let dragging = false;
    const bubbleAt = (t: number) => {
      const d = vod.video.duration;
      if (!isFinite(d) || d <= 0) return;
      const delta = t - vod.video.currentTime;
      bubble.hidden = false;
      bubble.replaceChildren(h("b", null, clock(t)), ...(Math.abs(delta) >= 1 ? [h("span", null, `${delta > 0 ? "+" : "−"}${clock(Math.abs(delta))}`)] : []));
      const r = bar.querySelector(".vp-track")!.getBoundingClientRect();
      bubble.style.left = `${r.left + (r.width * t) / d}px`;
      bubble.style.top = `${r.top}px`;
    };
    const commit = () => {
      window.clearTimeout(pendTimer);
      if (pending !== null) vod.seekTo(pending);
      pending = null;
      bubble.hidden = true;
      drawTime();
    };
    const cancelScrub = () => {
      window.clearTimeout(pendTimer);
      pending = null;
      bubble.hidden = true;
      drawTime();
    };
    const scrub = (dir: 1 | -1) => {
      const d = vod.video.duration;
      if (!isFinite(d) || d <= 0) return;
      const now = Date.now();
      presses = now - lastPress < 450 ? presses + 1 : 1;
      lastPress = now;
      const step = presses > 16 ? 60 : presses > 6 ? 30 : 10;
      pending = Math.max(0, Math.min(d - 1, (pending ?? vod.video.currentTime) + dir * step));
      bubbleAt(pending);
      showChrome();
      drawTime();
      window.clearTimeout(pendTimer);
      pendTimer = window.setTimeout(commit, SEEK_REST_MS);
    };
    const fraction = (e: PointerEvent) => {
      const r = bar.querySelector(".vp-track")!.getBoundingClientRect();
      return Math.max(0, Math.min(1, (e.clientX - r.left) / r.width));
    };
    bar.addEventListener("pointerdown", (e) => {
      const d = vod.video.duration;
      if (!isFinite(d)) return;
      dragging = true;
      bar.setPointerCapture(e.pointerId);
      pending = fraction(e) * d;
      bubbleAt(pending);
      drawTime();
    });
    bar.addEventListener("pointermove", (e) => {
      const d = vod.video.duration;
      if (!isFinite(d)) return;
      if (dragging) {
        pending = fraction(e) * d;
        drawTime();
      }
      bubbleAt(dragging && pending !== null ? pending : fraction(e) * d);
    });
    bar.addEventListener("pointerup", () => {
      if (!dragging) return;
      dragging = false;
      commit();
    });
    bar.addEventListener("pointerleave", () => !dragging && pending === null && (bubble.hidden = true));

    // ---- menus ----------------------------------------------------------------------------------------------------------
    let menuKind: MenuKind | null = null;
    let opener: HTMLElement | null = null;
    const subsFound = new Map<string, Promise<{ items: VodSubtitle[]; error?: string }>>();
    const item = (label: string, on: boolean, pick: () => void, sub = "") =>
      h("button.vp-item" + (on ? ".on" : ""), { "data-nav": "", onclick: pick }, h("span.vp-tick", null, on ? vicon("check", 16) : null), h("span.vp-item-words", null, h("b", null, label), sub ? h("span", null, sub) : null));
    const closeMenu = () => {
      menu.hidden = true;
      menuKind = null;
      clear(menu);
      focus(opener ?? bar);
      showChrome();
    };
    const openMenu = async (kind: MenuKind) => {
      if (!vod.info) return;
      if (!menuKind) opener = document.activeElement as HTMLElement | null;
      menuKind = kind;
      showChrome();
      menu.hidden = false;
      const list = h("div.vp-menu-list");
      const names: Record<MenuKind, string> = { sources: "Sources", subs: "Subtitles", audio: "Sound", speed: "Speed" };
      menu.replaceChildren(h("div.vp-menu-head", null, h("b", null, names[kind]), h("button.vp-menu-close", { "data-nav": "", title: "Close (Esc)", onclick: closeMenu }, vicon("close", 16))), list);
      const p = vod.info;
      if (kind === "sources") {
        list.append(
          ...p.sources.map((s, i) =>
            sourceRow(s, {
              best: i === 0,
              playing: s.id === p.copy,
              onPick: () => {
                closeMenu();
                if (s.id !== p.copy) vod.switchTo(s.id);
              },
            }),
          ),
        );
      } else if (kind === "speed") {
        list.append(...SPEEDS.map((r) => item(r === 1 ? "Normal" : `${r}×`, vod.video.playbackRate === r, () => (vod.setSpeed(r), openMenu("speed")))));
      } else if (kind === "audio") {
        const tracks = vod.audioTracks();
        const here = p.sources.find((s) => s.id === p.copy);
        if (tracks.length) list.append(...tracks.map((t: Choice) => item(t.name, t.on, () => (vod.setAudio(t.id), openMenu("audio")))));
        else list.append(h("p.vp-menu-note", null, `This copy has one sound track${here?.sound ? ` (${here.sound})` : ""}.`));
        list.append(item(vod.muted ? "Sound on" : "Mute", false, () => (vod.toggleMute(), openMenu("audio")), "U"));
      } else {
        const own = vod.textTracks();
        list.append(item("Off", !vod.subId && !own.some((t) => t.on), () => (vod.subsOff(), openMenu("subs"))));
        list.append(...own.map((t) => item(t.name, t.on, () => (vod.showTrack(t.id), openMenu("subs")), "In this copy")));
        list.append(h("div.vp-menu-sep", null, "OpenSubtitles"));
        const found = h("div.vp-menu-found", null, h("p.vp-menu-note", null, "Looking…"));
        list.append(found);
        list.append(
          h("div.vp-menu-sep", null, "Timing"),
          h(
            "div.vp-menu-row",
            null,
            item("Earlier", false, () => (vod.shiftSubs(-0.5), openMenu("subs")), "−0.5 s"),
            h("span.vp-shift", null, `${vod.subShift > 0 ? "+" : ""}${vod.subShift.toFixed(1)} s`),
            item("Later", false, () => (vod.shiftSubs(0.5), openMenu("subs")), "+0.5 s"),
          ),
        );
        (async () => {
          const keys = await vodApi.keys().catch(() => null);
          if (!keys?.opensubtitles) {
            found.replaceChildren(h("p.vp-menu-note", null, "Add an OpenSubtitles key in Settings to find subtitles for every film and episode."));
            return;
          }
          const k = `${vod.key}|${vod.ep}`;
          if (!subsFound.has(k)) subsFound.set(k, vodApi.subs(vod.key, vod.ep, p.copy).catch((e: Error) => ({ items: [], error: e.message })));
          const r = await subsFound.get(k)!;
          if (menuKind !== "subs") return;
          const had = document.activeElement && found.contains(document.activeElement);
          found.replaceChildren(
            ...(r.items.length
              ? r.items.slice(0, 30).map((s) => item(s.words, s.id === vod.subId, () => (vod.addSubtitle(s), openMenu("subs")), s.release))
              : [h("p.vp-menu-note", null, r.error || "OpenSubtitles has none in your languages.")]),
          );
          if (had) focus(found.querySelector<HTMLElement>(".vp-item"));
        })();
      }
      focus(list.querySelector<HTMLElement>(".vp-item.on, .src.playing") ?? list.querySelector<HTMLElement>("[data-nav]"));
    };

    // ---- up next ---------------------------------------------------------------------------------------------------------
    let upShown = false;
    let upCancelled = false;
    let upTimer = 0;
    const cancelUpNext = () => {
      upCancelled = true;
      upnext.hidden = true;
      window.clearInterval(upTimer);
      focus(bar);
    };
    const checkUpNext = () => {
      const n = vod.info?.next;
      const v = vod.video;
      if (!n || upShown || upCancelled || !isFinite(v.duration) || v.currentTime <= 0) return;
      if (v.duration - v.currentTime > UPNEXT_S) return;
      upShown = true;
      let left = COUNTDOWN_S;
      const fill = h("div.vp-upnext-fill");
      const go = h("button.vp-upnext-card", { "data-nav": "", onclick: () => vod.playNext() }, h("span.label", null, "Up next"), h("b", null, n.label), h("span.vp-upnext-hint", null, "OK plays it now · Back cancels"), h("div.vp-upnext-bar", null, fill));
      upnext.replaceChildren(go);
      upnext.hidden = false;
      focus(go);
      fill.style.transitionDuration = `${COUNTDOWN_S}s`;
      requestAnimationFrame(() => requestAnimationFrame(() => (fill.style.width = "100%")));
      upTimer = window.setInterval(() => {
        left--;
        if (left <= 0) {
          window.clearInterval(upTimer);
          if (!upCancelled) vod.playNext();
        }
      }, 1000);
    };
    let leaving = 0;
    let done = false;
    const ended = () => {
      if (done) return;
      done = true;
      if (vod.info?.next && !upCancelled) vod.playNext();
      else leaving = window.setTimeout(() => leave(), 1500);
    };

    // ---- leaving, full screen -------------------------------------------------------------------------------------------
    const leave = () => {
      vod.save(true);
      if (canGoBack()) history.back();
      else location.hash = titleHash({ key, series });
    };
    const full = () => {
      if (document.fullscreenElement) document.exitFullscreen().catch(() => undefined);
      else page.requestFullscreen?.().catch(() => undefined);
    };

    // ---- start -------------------------------------------------------------------------------------------------------
    vod.attach(stage);
    vod.showCuesIn(cues);
    const offVod = vod.on(drawState);
    const tick = () => drawTime();
    vod.video.addEventListener("timeupdate", tick);
    vod.video.addEventListener("progress", tick);
    const clockTimer = window.setInterval(() => (clockEl.textContent = time(Date.now())), 10_000);
    if (!(vod.key === key && vod.ep === ep && vod.info)) vod.open(key, ep, copy, from === "start" ? "start" : "resume");
    drawState();
    showChrome();

    page.addEventListener("mousemove", () => showChrome());
    stage.addEventListener("click", () => {
      vod.toggle();
      showChrome();
    });
    stage.addEventListener("dblclick", () => full());

    return {
      unmount() {
        offVod();
        vod.showCuesIn(null);
        vod.video.removeEventListener("timeupdate", tick);
        vod.video.removeEventListener("progress", tick);
        window.clearTimeout(hideTimer);
        window.clearTimeout(pendTimer);
        window.clearInterval(upTimer);
        window.clearInterval(clockTimer);
        window.clearTimeout(leaving);
        document.title = "Homefield";
        if (document.fullscreenElement) document.exitFullscreen().catch(() => undefined);
        if (vod.inPip) vod.park();
        else vod.stop();
      },
      onKey(k) {
        if (!menu.hidden) {
          if (k === "back" || k === "menu") {
            closeMenu();
            return true;
          }
          return false;
        }
        if (!upnext.hidden) {
          if (k === "back") {
            cancelUpNext();
            return true;
          }
          if (k === "ok") return false;
        }
        const onBar = document.activeElement === bar;
        switch (k) {
          case "back":
            if (pending !== null) cancelScrub();
            else if (chrome && vod.state === "playing") hideChrome();
            else leave();
            return true;
          case "ok":
            if (pending !== null) {
              commit();
              return true;
            }
            if (!chrome || onBar || !foot.contains(document.activeElement)) {
              if (vod.state === "error") return false;
              vod.toggle();
              showChrome();
              if (!foot.contains(document.activeElement) && !top.contains(document.activeElement)) focus(bar);
              return true;
            }
            showChrome();
            return false;
          case "left":
          case "right":
            if (!chrome || onBar) {
              scrub(k === "right" ? 1 : -1);
              return true;
            }
            showChrome();
            return false;
          case "up":
            if (!chrome) {
              if ((vod.info?.sources.length ?? 0) > 1) openMenu("sources");
              else (showChrome(), focus(bar));
              return true;
            }
            showChrome();
            return false;
          case "down":
            if (!chrome) {
              showChrome();
              focus(bar);
              return true;
            }
            showChrome();
            return false;
          case "pip":
            vod.pip().catch(() => undefined);
            return true;
          case "mute":
            vod.toggleMute();
            return true;
          case "chup":
            vod.playNext();
            return true;
          case "info":
          case "menu":
            showChrome();
            focus(srcBtn.hidden ? subBtn : srcBtn);
            return true;
        }
        return k.startsWith("digit") || k === "chdown" || k === "guide" || k === "last" || k === "fav";
      },
    };
  },
};
