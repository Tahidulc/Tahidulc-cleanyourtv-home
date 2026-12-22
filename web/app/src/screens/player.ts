/**
 * Live TV full screen (the TV app's LiveTv, PlayChannel and InfoCard): the channel playing, and the info banner at the
 * foot on a channel change and on OK or I — the channel's logo, number and name, what is on now with its time and
 * progress, its description, and what is next. Up / CH+ and Down / CH− go through the list playback started from,
 * L swaps to the last channel, digits tune a channel number, F keeps it as a favourite, P is picture-in-picture,
 * U mutes, M (or ⋯) opens the programme's menu (Start over from the archive, Record, Remind, Quality: live/actions.ts),
 * Back leaves (the stream carries on in PiP if it is there). The banner shows the programme's picture; a channel
 * locked by the parents' PIN asks for it before it plays.
 *
 * On the Mac app, "Mini player" makes the window small and always on top (player/mini.ts) without restarting the stream.
 */

import { store } from "../data/store";
import { settings } from "../data/settings";
import { live } from "../player/live";
import { enterMini, inMini, miniSupported } from "../player/mini";
import { inPip, pipSupported, togglePip } from "../player/pip";
import { append, clear, h, icon } from "../ui/dom";
import { minutes, range } from "../ui/time";
import { bar, logo, progress } from "../ui/widgets";
import type { ScreenDef } from "./screen";
import { canGoBack } from "../router";
import { board } from "../sports/overlay";
import { closePanel, openPanel, panelKey, panelOpen } from "../sports/panel";
import { programmeMenu } from "../live/actions";
import { liveIcon } from "../live/layer";
import { pictureInto } from "../live/pictures";
import { unlock } from "../live/pin";
import { focus } from "../ui/focus";

/** How long the channel's banner stays (Settings › Playback › Information panel stays for). */
const bannerMs = () => Number(settings.str("play.infoStays")) * 1000 || 5000;

export const player: ScreenDef = {
  tab: null,
  async mount(root, params) {
    await store.ensure().catch(() => undefined);
    const key = params[0] ?? "";
    const group = params[1];
    const stage = h("div.player-stage");
    const banner = h("div.banner", { hidden: true });
    const status = h("div.player-status");
    const digits = h("div.digits", { hidden: true });
    const pipNote = h("div.pip-note", { hidden: true }, "Playing in picture-in-picture");
    const pipBtn = h("button.round", { title: "Picture-in-picture (P)", "data-action": "pip", hidden: !pipSupported(), onclick: () => pip() }, "PiP");
    const miniBtn = h("button.round", { title: "Mini player", "data-action": "mini", hidden: !miniSupported(), onclick: () => mini() }, "Mini");
    const muteBtn = h("button.round", { title: "Mute (U)", onclick: () => live.toggleMute() }, "Mute");
    const boardBtn = h("button.round", { title: "Scoreboard (B)", "data-action": "scoreboard", onclick: () => openPanel(page) }, "Board");
    const picture = h("div.banner-picture");
    // M is the remote's menu (as on the TV): the programme's options, with the scoreboard's settings among them
    const options = () => {
      const c = live.current;
      if (c) programmeMenu(c, store.now(c.key), { group, playing: true, extra: [{ label: "Scoreboard and channel logo", run: () => openPanel(page) }] });
    };
    const controls = h(
      "div.player-controls",
      null,
      h("button.round", { title: "Back", onclick: () => leave() }, icon("back", 20)),
      h("div.spacer"),
      h("button.round", { title: "Channel down", onclick: () => live.step(-1) }, "CH−"),
      h("button.round", { title: "Channel up", onclick: () => live.step(1) }, "CH+"),
      muteBtn,
      boardBtn,
      pipBtn,
      miniBtn,
      h("button.round", { title: "Options (M)", "aria-label": "Options", onclick: () => options() }, liveIcon("more", 20)),
    );
    const page = h("div.player", null, stage, status, pipNote, digits, banner, controls);
    root.append(page);

    let hideAt = 0;
    let hideTimer = 0;
    let typed = "";
    let typedTimer = 0;
    let shownKey = "";

    const showBanner = (ms = bannerMs()) => {
      drawBanner();
      banner.hidden = false;
      page.classList.add("chrome");
      hideAt = Date.now() + ms;
      window.clearTimeout(hideTimer);
      hideTimer = window.setTimeout(() => {
        if (Date.now() >= hideAt) {
          banner.hidden = true;
          page.classList.remove("chrome");
        }
      }, ms);
    };

    const drawBanner = () => {
      const c = live.current;
      clear(banner);
      if (!c) return;
      const now = store.now(c.key);
      const next = store.next(c.key);
      pictureInto(picture, c.key, now);
      append(banner, [
        logo(c, "banner-logo"),
        h(
          "div.banner-main",
          null,
          h("div.banner-channel", null, h("span.num", null, String(c.number)), c.name, store.isFavourite(c.key) ? icon("star", 16) : null, h("span.banner-group", null, c.group)),
          h("h2.banner-title", null, now ? now.title || "No title" : "No guide for this channel"),
          now ? h("div.banner-meta", null, range(now.start, now.stop), " · ", `${minutes(now.stop - Date.now())} left`) : null,
          now ? bar(progress(now)) : null,
          now?.desc ? h("p.banner-desc", null, now.desc) : null,
        ),
        picture,
        next ? h("div.banner-next", null, h("div.label", null, "Next"), h("div.banner-next-title", null, next.title), h("div.banner-meta", null, range(next.start, next.stop))) : null,
      ]);
    };

    let lastState = "";
    const openLocked = async () => {
      const c = live.current;
      if (!c || !(await unlock(`${c.name} is locked`, "Enter the parents' PIN to watch it.", true))) return;
      live.play(store.byKey.get(c.key) ?? { ...c, locked: false });
    };
    const drawState = () => {
      const c = live.current;
      if (c && c.key !== shownKey) {
        shownKey = c.key;
        // The address follows the channel (a reload comes back to it), without a new history entry.
        history.replaceState(null, "", `#/watch/${encodeURIComponent(c.key)}${group ? "/" + encodeURIComponent(group) : ""}`);
        showBanner();
      }
      clear(status);
      if (live.state === "loading") status.append(h("div.spinner"));
      if (live.state === "error")
        status.append(
          h(
            "div.player-error",
            null,
            h("h2", null, "This channel didn't play"),
            h("p", null, live.error),
            h("button.button", { "data-nav": "", onclick: () => live.retry() }, "Try again"),
          ),
        );
      if (live.state === "locked" && c) {
        const btn = h("button.button.button-primary", { "data-nav": "", onclick: () => openLocked() }, "Enter the PIN");
        status.append(h("div.player-error", null, liveIcon("lock", 34), h("h2", null, `${c.name} is locked`), h("p", null, "The parents' PIN opens it."), btn));
        if (lastState !== "locked") focus(btn);
      }
      lastState = live.state;
      pipNote.hidden = !inPip();
      muteBtn.textContent = live.muted ? "Unmute" : "Mute";
      if (!banner.hidden) drawBanner();
    };

    const pip = () => {
      togglePip().catch(() => undefined);
    };

    const mini = () => {
      enterMini(() => {
        live.attach(stage);
        if (!live.current) leave();
      });
    };

    const leave = () => {
      if (canGoBack()) history.back();
      else location.hash = "#/guide";
    };

    const tune = (n: number) => {
      const c = store.byNumber.get(n);
      if (c) live.play(c);
      else {
        digits.textContent = `No channel ${n}`;
        window.setTimeout(() => (digits.hidden = true), 1500);
      }
    };

    const c = store.byKey.get(key);
    live.attach(stage);
    // the scoreboard over a match on this channel (sports/overlay.ts follows the video into the mini player and PiP)
    board.start();
    const off = live.on(drawState);
    const offStore = store.on(drawState);
    if (c) live.play(c, group ? store.list(group) : undefined);
    else status.append(h("div.player-error", null, h("h2", null, "That channel isn't in your list"), h("p", null, "It may have been removed by your provider.")));
    drawState();
    if (c) showBanner();

    // The mouse moving shows the controls for a moment.
    let moveTimer = 0;
    page.addEventListener("mousemove", () => {
      page.classList.add("pointer");
      window.clearTimeout(moveTimer);
      moveTimer = window.setTimeout(() => page.classList.remove("pointer"), 2500);
    });
    page.addEventListener("dblclick", (e) => {
      if ((e.target as HTMLElement).closest("button")) return;
      if (document.fullscreenElement) document.exitFullscreen();
      else page.requestFullscreen?.().catch(() => undefined);
    });

    return {
      unmount() {
        off();
        offStore();
        window.clearTimeout(hideTimer);
        closePanel();
        if (inMini()) return;
        if (inPip()) document.getElementById("video-dock")?.prepend(live.video);
        else live.stop();
      },
      onKey(k) {
        if (panelOpen()) return panelKey(k);
        if (k === "board") {
          openPanel(page);
          return true;
        }
        if (board.key(k)) return true;
        if (k.startsWith("digit")) {
          typed = (typed + k.slice(5)).slice(-4);
          digits.textContent = typed;
          digits.hidden = false;
          window.clearTimeout(typedTimer);
          typedTimer = window.setTimeout(() => {
            digits.hidden = true;
            const n = Number(typed);
            typed = "";
            tune(n);
          }, 1300);
          return true;
        }
        switch (k) {
          case "up":
          case "chup":
            live.step(1);
            return true;
          case "down":
          case "chdown":
            live.step(-1);
            return true;
          case "ok":
            if ((document.activeElement as HTMLElement)?.tagName === "BUTTON") return false;
            if (live.state === "locked") {
              openLocked();
              return true;
            }
            if (banner.hidden) showBanner();
            else {
              banner.hidden = true;
              page.classList.remove("chrome");
            }
            return true;
          case "info":
            showBanner(10_000);
            return true;
          case "last":
            live.last();
            return true;
          case "fav":
            if (live.current) store.toggleFavourite(live.current.key).then(() => showBanner());
            return true;
          case "pip":
            pip();
            return true;
          case "menu":
            options();
            return true;
          case "mute":
            live.toggleMute();
            return true;
          case "left":
          case "right":
            page.classList.add("pointer");
            return false;
          case "back":
            if (!banner.hidden) {
              banner.hidden = true;
              page.classList.remove("chrome");
              return true;
            }
            leave();
            return true;
        }
        return false;
      },
    };
  },
};
