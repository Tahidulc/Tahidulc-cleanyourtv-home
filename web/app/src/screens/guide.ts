/**
 * The guide grid (the TV app's GuideScreen and GuideGrid): the programme the remote is on in a band across the top
 * (title, time, how long is left, description), the half-hours along a ruler, the channels down the left and their
 * programmes across, with a line at now. Left and Right go programme by programme (the grid scrolls by time as they
 * pass its edges), Up and Down channel by channel, CH+ and CH− a page at a time; OK on what is on now plays the
 * channel, on a past one the provider's archive keeps plays it from there (catch-up), on one to come offers to remind
 * or record (M offers everything for any programme: live/actions.ts). Marks show reminders, recordings and what the
 * archive keeps; the band shows the programme's picture. The grid goes back as far as the channels' archives (a week
 * at most). The groups' chips are above, as on the channel list.
 *
 * The rows on screen are the only ones drawn, so a playlist of tens of thousands of channels scrolls as quickly as one
 * of ten. Their programmes come from the server (POST /api/epg) for the channels and hours on screen.
 */

import type { ChannelInfo, Programme } from "../../../shared/types";
import { programmes } from "../data/epg";
import { ALL, store } from "../data/store";
import { clear, h } from "../ui/dom";
import { focus } from "../ui/focus";
import { day, floorHalfHour, HALF_HOUR, minutes, range, time } from "../ui/time";
import { empty, groupChips, loading, logo, progress, bar } from "../ui/widgets";
import { viewSwitch } from "./channels";
import type { ScreenDef } from "./screen";
import { liveData } from "../live/api";
import { inArchive, programmeMenu, replay } from "../live/actions";
import { liveIcon } from "../live/layer";
import { pictureInto } from "../live/pictures";

const SPAN = 3 * 3600_000;
const ROW_H = 76;
let lastGroup = ALL;

export const guide: ScreenDef = {
  tab: "guide",
  async mount(root, params) {
    const shell = h("div.guide");
    root.append(viewSwitch("guide"), shell);
    shell.append(loading());
    await store.ensure().catch(() => undefined);
    clear(shell);

    let group = params[0] || lastGroup;
    let items: ChannelInfo[] = [];
    let rowIndex = 0;
    let top = 0;
    let viewStart = floorHalfHour(Date.now());
    let cursorT = Date.now();
    let picked: Programme | null = null;
    let data = new Map<string, Programme[]>();
    let fetching = 0;

    const band = h("section.guide-band");
    const ruler = h("div.ruler");
    const rows = h("div.grid-rows");
    const grid = h("div.grid", { "data-nav": "", tabindex: -1, "aria-label": "Guide" }, h("div.grid-head", null, h("div.grid-day"), ruler), rows);
    const chipsHolder = h("div.chips-holder");
    shell.append(band, chipsHolder, grid);

    const rowsShown = () => Math.max(3, Math.floor((rows.clientHeight || 600) / ROW_H));
    /** How far back the grid goes: two hours, or as far as the archives of the channels listed keep (a week at most). */
    let back = 2 * 3600_000;
    const reach = () => {
      let days = 0;
      for (const c of items) if (c.archiveDays > days) days = c.archiveDays;
      back = Math.max(2 * 3600_000, Math.min(7, days) * 86_400_000);
    };
    const minStart = () => floorHalfHour(Date.now()) - back;
    const picture = h("div.band-picture");

    const drawChips = () => {
      clear(chipsHolder);
      chipsHolder.append(
        groupChips(group, (g) => {
          group = lastGroup = g;
          items = store.list(group);
          reach();
          rowIndex = top = 0;
          draw();
          focus(chipsHolder.querySelector<HTMLElement>(".chip.on"));
        }),
      );
    };

    /** The programme at t on the channel in row i (null: none in the guide). */
    const at = (i: number, t: number): Programme | null => {
      const c = items[i];
      const list = c ? data.get(c.key) : undefined;
      return list?.find((p) => p.start <= t && p.stop > t) ?? null;
    };

    const load = async () => {
      const keys = items.slice(top, top + rowsShown() + 2).map((c) => c.key);
      if (!keys.length) return;
      const token = ++fetching;
      const got = await programmes(keys, viewStart, viewStart + SPAN).catch(() => new Map<string, Programme[]>());
      if (token !== fetching) return;
      for (const [k, v] of got) data.set(k, v);
      draw(false);
    };

    const drawBand = () => {
      clear(band);
      const c = items[rowIndex];
      if (!c) return;
      const p = picked ?? at(rowIndex, cursorT);
      const now = Date.now();
      pictureInto(picture, c.key, p);
      band.append(
        h(
          "div.band-words",
          null,
          h("div.band-channel", null, logo(c, "band-logo"), h("span", null, `${c.number}  ${c.name}`)),
          h("h1.band-title", null, p ? p.title || "No title" : c.name),
          p
            ? h(
                "div.band-meta",
                null,
                day(p.start) === day(now) ? "" : day(p.start) + " · ",
                range(p.start, p.stop),
                p.start <= now && p.stop > now ? ` · ${minutes(p.stop - now)} left` : p.start > now ? ` · in ${minutes(p.start - now)}` : "",
                p.category ? ` · ${p.category.split(" | ")[0]}` : "",
                p.stop <= now && inArchive(c, p, now) ? " · Catch-up: OK plays it" : "",
                p.start > now && liveData.reminder(c.key, p.start) ? " · Reminder set" : "",
                p.stop > now && liveData.recording(c.key, p.start) ? " · Recording" : "",
              )
            : h("div.band-meta", null, store.status?.guide.loading ? "Loading the guide…" : "No guide for this channel"),
          p && p.start <= now && p.stop > now ? bar(progress(p)) : null,
          p?.desc ? h("p.band-desc", null, p.desc) : null,
        ),
        picture,
      );
    };

    /** A programme's marks: a reminder set, being recorded or set to be, kept by the archive. */
    const marks = (c: ChannelInfo, p: Programme, now: number) => {
      const out: SVGElement[] = [];
      if (p.start > now && liveData.reminder(c.key, p.start)) out.push(liveIcon("bell", 13));
      if (p.stop > now && liveData.recording(c.key, p.start)) out.push(liveIcon("rec", 11));
      if (p.stop <= now && inArchive(c, p, now)) out.push(liveIcon("replay", 13));
      return out.length ? h("span.prog-marks", null, out) : null;
    };

    const draw = (fetch = true) => {
      const width = Math.max(300, ruler.clientWidth || 900);
      const px = width / SPAN;
      // The ruler: a mark at each half-hour.
      clear(ruler);
      for (let t = viewStart; t < viewStart + SPAN; t += HALF_HOUR) {
        ruler.append(h("div.tick", { style: { left: `${(t - viewStart) * px}px` } }, time(t)));
      }
      (grid.querySelector(".grid-day") as HTMLElement).textContent = day(viewStart);
      clear(rows);
      if (!items.length) {
        rows.append(empty("No channels here", "Choose another group, or add favourites with F on the channel list."));
        clear(band);
        return;
      }
      const shown = rowsShown();
      if (rowIndex < top) top = rowIndex;
      if (rowIndex >= top + shown) top = rowIndex - shown + 1;
      const now = Date.now();
      const focused = document.activeElement === grid;
      for (let i = top; i < Math.min(items.length, top + shown); i++) {
        const c = items[i];
        const line = h("div.timeline");
        const list = data.get(c.key) ?? [];
        const cur = i === rowIndex ? picked ?? at(i, cursorT) : null;
        let drew = false;
        for (const p of list) {
          if (p.stop <= viewStart || p.start >= viewStart + SPAN) continue;
          const a = Math.max(p.start, viewStart);
          const b = Math.min(p.stop, viewStart + SPAN);
          const cell = h(
            "div.prog" + (p.start <= now && p.stop > now ? ".live" : "") + (p.stop <= now ? ".past" : "") + (cur === p ? ".cursor" : ""),
            {
              style: { left: `${(a - viewStart) * px}px`, width: `${Math.max(2, (b - a) * px - 4)}px` },
              title: `${p.title} · ${range(p.start, p.stop)}`,
              onclick: () => {
                const again = rowIndex === i && cur === p;
                rowIndex = i;
                cursorT = Math.max(p.start, viewStart);
                picked = null;
                focus(grid);
                if (again) ok();
                else draw();
              },
            },
            h("span.prog-title", null, marks(c, p, now), p.start < viewStart ? "‹ " + p.title : p.title),
            h("span.prog-time", null, time(p.start)),
          );
          line.append(cell);
          drew = true;
        }
        if (!drew) {
          line.append(
            h(
              "div.prog.none" + (i === rowIndex ? ".cursor" : ""),
              { style: { left: "0px", width: `${width - 4}px` }, onclick: () => ((rowIndex = i), focus(grid), draw()) },
              h("span.prog-title", null, c.name),
            ),
          );
        }
        if (now >= viewStart && now < viewStart + SPAN) line.append(h("div.now-line", { style: { left: `${(now - viewStart) * px}px` } }));
        rows.append(
          h(
            "div.grid-row" + (i === rowIndex && focused ? ".on" : ""),
            { style: { height: `${ROW_H}px` } },
            h(
              "div.grid-channel",
              { onclick: () => ((rowIndex = i), play(c)), title: `Watch ${c.name}` },
              h("span.num", null, String(c.number)),
              logo(c, "grid-logo"),
              h("span.grid-name", null, c.name),
              c.locked ? liveIcon("lock", 14) : null,
            ),
            line,
          ),
        );
      }
      drawBand();
      if (fetch) load();
    };

    const play = (c: ChannelInfo) => {
      location.hash = `#/watch/${encodeURIComponent(c.key)}/${encodeURIComponent(group)}`;
    };

    const ok = () => {
      const c = items[rowIndex];
      if (!c) return;
      const p = at(rowIndex, cursorT);
      const now = Date.now();
      if (!p || (p.start <= now && p.stop > now)) play(c);
      else if (p.stop <= now && inArchive(c, p, now)) replay(c, p);
      else if (p.start > now) programmeMenu(c, p, { group, changed: () => draw(false) });
      else {
        // Gone, and not in the archive: its details in the band.
        picked = p;
        drawBand();
      }
    };

    /** Keeps t on screen, scrolling by half-hours. */
    const reveal = (t: number) => {
      while (t < viewStart && viewStart > minStart()) viewStart -= HALF_HOUR;
      while (t >= viewStart + SPAN - HALF_HOUR / 2) viewStart += HALF_HOUR;
    };

    const horizontal = (d: 1 | -1) => {
      picked = null;
      const p = at(rowIndex, cursorT);
      const list = data.get(items[rowIndex]?.key ?? "") ?? [];
      if (d > 0) {
        const next = p ? list.find((x) => x.start >= p.stop) : list.find((x) => x.start > cursorT);
        cursorT = next ? next.start : (p ? p.stop : cursorT + HALF_HOUR);
      } else {
        const prev = p ? [...list].reverse().find((x) => x.stop <= p.start) : [...list].reverse().find((x) => x.stop <= cursorT);
        const t = prev ? prev.start : (p ? p.start - HALF_HOUR : cursorT - HALF_HOUR);
        if (t < minStart()) return true;
        cursorT = t;
      }
      reveal(cursorT);
      // The cursor sits at the start of what it is on, or at the left edge for one begun before it.
      cursorT = Math.max(cursorT, viewStart);
      draw();
      return true;
    };

    const vertical = (d: number) => {
      const next = Math.max(0, Math.min(items.length - 1, rowIndex + d));
      if (next === rowIndex) return d < 0 ? false : true;
      rowIndex = next;
      picked = null;
      draw();
      return true;
    };

    grid.addEventListener("focus", () => draw(false));
    grid.addEventListener("blur", () => rows.querySelector(".grid-row.on")?.classList.remove("on"));
    grid.addEventListener(
      "wheel",
      (e) => {
        e.preventDefault();
        if (Math.abs(e.deltaX) > Math.abs(e.deltaY) || e.shiftKey) {
          const d = (e.shiftKey ? e.deltaY : e.deltaX) > 0 ? 1 : -1;
          viewStart = Math.max(minStart(), viewStart + d * HALF_HOUR);
          cursorT = Math.max(cursorT, viewStart);
          draw();
        } else {
          rowIndex = Math.max(0, Math.min(items.length - 1, rowIndex + (e.deltaY > 0 ? 1 : -1)));
          draw();
        }
      },
      { passive: false },
    );
    const onResize = () => draw(true);
    window.addEventListener("resize", onResize);

    items = store.list(group);
    reach();
    drawChips();
    draw();
    focus(grid);
    const offStore = store.on(() => {
      items = store.list(group);
      reach();
      drawChips();
      draw();
    });
    // A reminder or a recording set: its mark.
    const offLive = liveData.on(() => draw(false));
    // The now line and "left" move on.
    const tick = window.setInterval(() => draw(false), 30_000);

    return {
      unmount() {
        offStore();
        offLive();
        window.clearInterval(tick);
        window.removeEventListener("resize", onResize);
      },
      onKey(k) {
        if (document.activeElement !== grid) return false;
        switch (k) {
          case "left":
            return horizontal(-1);
          case "right":
            return horizontal(1);
          case "up":
            return vertical(-1);
          case "down":
            return vertical(1);
          case "chup":
            return vertical(-rowsShown());
          case "chdown":
            return vertical(rowsShown());
          case "ok":
            ok();
            return true;
          case "fav":
            if (items[rowIndex]) store.toggleFavourite(items[rowIndex].key);
            return true;
          case "menu":
            if (items[rowIndex]) programmeMenu(items[rowIndex], picked ?? at(rowIndex, cursorT), { group, changed: () => draw(false) });
            return true;
          case "back":
            if (picked) {
              picked = null;
              drawBand();
              return true;
            }
            if (viewStart !== floorHalfHour(Date.now())) {
              // Back first returns the grid to now, as the TV's guide does.
              viewStart = floorHalfHour(Date.now());
              cursorT = Date.now();
              draw();
              return true;
            }
            return false;
        }
        return false;
      },
    };
  },
};
