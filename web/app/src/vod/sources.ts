/**
 * Where a film or an episode can play from, as the TV app's SourcePicker and its cover's PLAY FROM rows: TorBox's copies
 * on a green tile with a cloud and the playlist's on a blue one with a television, so the two can't be mistaken; beside
 * the tile the picture, its HDR, its sound and the file's kind, where it is from, the file's name and its size; the best
 * first, marked BEST (or, in the player, the one playing ticked).
 *
 * SourceList asks the server for them and shows each kind as it answers (the playlist's at once, TorBox's when its
 * library has been read), TorBox's first or last as Settings say.
 */

import type { VodSource, VodSourcesChunk } from "../../../shared/vod";
import { h } from "../ui/dom";
import { streamSources, vodApi } from "./api";
import { bytes } from "./cards";
import { vicon } from "./icons";

export function sourceRow(s: VodSource, o: { best?: boolean; playing?: boolean; onPick: (s: VodSource) => void }): HTMLElement {
  const tags = [s.picture, s.hdr, s.sound, s.kind].filter(Boolean);
  return h(
    "button.src" + (s.torbox ? ".src-torbox" : ".src-playlist") + (o.best ? ".best" : "") + (o.playing ? ".playing" : ""),
    { "data-nav": "", "data-src": s.id, onclick: () => o.onPick(s), title: s.name },
    h("span.src-tile", null, vicon(s.torbox ? "cloud" : "tv", 26)),
    h(
      "span.src-words",
      null,
      h("span.src-line", null, tags.map((t, i) => h("span.src-tag" + (i === 0 && /4K|1080|720/.test(t) ? ".src-tag-pic" : ""), null, t)), h("span.src-from", null, s.label)),
      h("span.src-name", null, s.name),
    ),
    h("span.src-end", null, o.playing ? h("span.src-flag.src-flag-on", null, vicon("check", 14), "Playing") : o.best ? h("span.src-flag", null, "BEST") : null, h("span.src-size", null, bytes(s.size))),
  );
}

export class SourceList {
  readonly el: HTMLElement;
  /** Every source known now, in the order offered. */
  sources: VodSource[] = [];
  done = false;
  private groups: Record<"torbox" | "playlist", HTMLElement>;
  private got: Record<"torbox" | "playlist", VodSource[] | null> = { torbox: null, playlist: null };
  private stop = new AbortController();
  private note: HTMLElement;

  constructor(
    private key: string,
    private ep: string,
    private o: { onPick: (s: VodSource) => void; onChange?: (list: SourceList) => void; label?: string },
  ) {
    this.groups = { torbox: h("div.src-group"), playlist: h("div.src-group") };
    this.note = h("p.src-note");
    this.el = h("div.sources", null, h("div.label.sources-label", null, o.label ?? "Play from"), this.groups.torbox, this.groups.playlist, this.note);
  }

  async start(): Promise<void> {
    const keys = await vodApi.keys().catch(() => null);
    // TorBox's copies first unless Settings put them last.
    if (keys && !keys.torboxFirst) this.groups.playlist.after(this.groups.torbox);
    const order: Array<"torbox" | "playlist"> = keys && !keys.torboxFirst ? ["playlist", "torbox"] : ["torbox", "playlist"];
    if (keys?.torbox) this.groups.torbox.replaceChildren(h("div.src-wait", null, h("span.src-tile.src-tile-wait", null, vicon("cloud", 22)), "Looking in your TorBox…"));
    this.groups.playlist.replaceChildren(h("div.src-wait", null, h("span.src-tile.src-tile-wait.src-playlist", null, vicon("tv", 22)), "Looking in your playlist…"));
    try {
      await streamSources(this.key, this.ep, (c) => this.chunk(c, order), this.stop.signal);
    } catch (e) {
      if (this.stop.signal.aborted) return;
      this.note.textContent = (e as Error).message;
    }
    if (!this.done) this.chunk({ from: "end", sources: [] }, order);
  }

  private chunk(c: VodSourcesChunk, order: Array<"torbox" | "playlist">): void {
    if (c.from === "end") {
      this.done = true;
      for (const g of ["torbox", "playlist"] as const) if (!this.got[g]) this.groups[g].replaceChildren();
      if (!this.sources.length && !this.note.textContent) this.note.textContent = "There's nowhere to play this from now.";
      this.o.onChange?.(this);
      return;
    }
    this.got[c.from] = c.sources;
    this.sources = order.flatMap((g) => this.got[g] ?? []);
    const best = this.sources[0]?.id;
    this.groups[c.from].replaceChildren(...c.sources.map((s) => sourceRow(s, { best: s.id === best, onPick: this.o.onPick })));
    // The BEST mark is the first of them all, whichever kind answered first.
    for (const el of this.el.querySelectorAll<HTMLElement>(".src")) {
      const on = el.dataset.src === best;
      el.classList.toggle("best", on);
      const flag = el.querySelector(".src-flag");
      if (on && !flag) el.querySelector(".src-end")?.prepend(h("span.src-flag", null, "BEST"));
      if (!on && flag) flag.remove();
    }
    if (c.error) this.note.textContent = c.from === "torbox" ? `TorBox: ${c.error}` : c.error;
    this.o.onChange?.(this);
  }

  first(): HTMLElement | null {
    return this.el.querySelector<HTMLElement>(".src");
  }

  close(): void {
    this.stop.abort();
  }
}
