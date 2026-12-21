/**
 * Movies, or TV Shows (the TV app's BrowseScreen, Classic): the playlist's lists as pills (All movies, Recently added,
 * Your TorBox, then each category) with the sort at the right (as listed, A–Z, newest first, best rated); the title the
 * remote is on in a big card (its backdrop, logo, facts, story and cast: TMDB's when its key is set, else the
 * provider's page); then the chosen list as a shelf of posters ending in a card that opens all of it, Continue Watching
 * with how far in, Top 10 today, My List and Trending this week.
 *
 *   #/movies, #/shows                    the page
 *   #/movies/<list>[/<sort>]             a list's every title as a grid of posters (PosterGrid), a page at a time
 *
 * OK on a poster opens its title's page; on a Continue watching card, the page with Resume on. Back from the shelves
 * goes to the pills, then the tab bar. Coming back to the page lands on the card it was left from.
 */

import type { VodBrowse, VodCard, VodRow, VodSort } from "../../../shared/vod";
import { canGoBack } from "../router";
import { append, clear, h } from "../ui/dom";
import { focus } from "../ui/focus";
import { empty, loading } from "../ui/widgets";
import { tmdbOn, vodApi } from "../vod/api";
import { picture } from "../vod/art";
import { allCard, continueCard, cssWidth, length, posterCard, shelf, topCard } from "../vod/cards";
import { vicon } from "../vod/icons";
import type { Screen, ScreenDef } from "./screen";

const SORTS: Array<{ id: VodSort; name: string }> = [
  { id: "playlist", name: "As listed" },
  { id: "name", name: "A–Z" },
  { id: "newest", name: "Newest" },
  { id: "rating", name: "Top rated" },
];
/** How many of the chosen list the shelf shows before its "See all" card. */
const SHELF = 30;
/** A grid's page. */
const PAGE = 120;

interface Memory {
  list: string;
  sort: VodSort;
  focus: string;
}
const memory: Record<"films" | "series", Memory> = {
  films: { list: "all", sort: "playlist", focus: "" },
  series: { list: "all", sort: "playlist", focus: "" },
};

export function browse(series: boolean): ScreenDef {
  return {
    tab: series ? "shows" : "movies",
    mount(root, params) {
      return params[0] ? grid(root, series, params[0], (params[1] as VodSort) || "playlist") : page(root, series);
    },
  };
}

/** Polls a catalogue still being read; draw() once it is there. */
function waitForCatalogue(host: HTMLElement, series: boolean, b: VodBrowse, draw: () => void): () => void {
  let timer = 0;
  const show = (x: VodBrowse) => {
    clear(host);
    if (x.loading || (!x.ready && !x.error)) {
      host.append(loading(series ? "Reading your playlist's TV shows… the first time takes a little while." : "Reading your playlist's films… the first time takes a little while."));
      timer = window.setTimeout(async () => {
        const y = await vodApi.browse(series).catch(() => x);
        if (y.ready) draw();
        else show(y);
      }, 2500);
    } else {
      host.append(
        h(
          "div.empty",
          null,
          h("h2", null, series ? "Your TV shows didn't load" : "Your films didn't load"),
          h("p", null, x.error ?? "Your provider didn't answer."),
          h(
            "button.button",
            {
              "data-nav": "",
              "data-autofocus": "",
              onclick: async () => {
                clear(host);
                host.append(loading("Asking your provider again…"));
                const y = await vodApi.reload(series).catch(() => x);
                if (y.ready) draw();
                else show(y);
              },
            },
            "Try again",
          ),
        ),
      );
      focus(host.querySelector<HTMLElement>("[data-autofocus]"));
    }
  };
  show(b);
  return () => window.clearTimeout(timer);
}

// ---- the big card -------------------------------------------------------------------------------------------------

class Hero {
  readonly el: HTMLElement;
  private back = h("div.vhero-back");
  private words = h("div.vhero-words");
  private shown = "";
  private timer = 0;

  constructor() {
    this.el = h("div.vhero", null, this.back, this.words);
  }

  show(c: VodCard): void {
    if (c.key === this.shown) return;
    this.shown = c.key;
    this.backdrop(c.backdrop || c.poster, !!c.backdrop);
    clear(this.words);
    this.words.append(
      h("h1.vhero-title", null, c.name),
      h("div.vhero-facts", null, this.facts([c.rating ? `★ ${c.rating}` : "", c.year, c.category, c.picture === "4K" ? "4K" : ""])),
    );
    window.clearTimeout(this.timer);
    this.timer = window.setTimeout(() => this.more(c), 350);
  }

  private facts(bits: string[]): HTMLElement[] {
    return bits.filter(Boolean).map((b) => h("span" + (b.startsWith("★") ? ".vhero-star" : b === "4K" ? ".vhero-badge" : ""), null, b));
  }

  private backdrop(url: string, wide: boolean): void {
    const old = [...this.back.children];
    if (!url) {
      for (const o of old) o.remove();
      return;
    }
    const pic = picture(url, window.innerWidth * 0.62, wide ? "backdrop" : "poster", { eager: true, cls: "vhero-pic" + (wide ? "" : " vhero-pic-poster") });
    pic.addEventListener("transitionend", () => old.forEach((o) => o.remove()), { once: true });
    this.back.append(pic);
    window.setTimeout(() => old.forEach((o) => o.remove()), 700);
  }

  /** What comes after the card: TMDB's logo, story and cast, or the provider's page without TMDB. */
  private async more(c: VodCard): Promise<void> {
    if (tmdbOn) {
      const x = await vodApi.extras(c.key);
      if (this.shown !== c.key || !x) return this.provider(c);
      if (!c.backdrop && x.backdrop) this.backdrop(x.backdrop, true);
      clear(this.words);
      const title = x.logo
        ? picture(x.logo, cssWidth(22), "logo", { eager: true, cls: "vhero-logo" })
        : h("h1.vhero-title", null, c.name);
      if (x.logo) title.setAttribute("aria-label", c.name);
      append(this.words, [
        title,
        h("div.vhero-facts", null, this.facts([x.rating || c.rating ? `★ ${x.rating || c.rating}` : "", x.years || c.year, length(x.minutes), x.age, x.genre])),
        x.plot ? h("p.vhero-plot", null, x.plot) : null,
        x.cast.length ? h("p.vhero-people", null, h("span", null, "With "), x.cast.slice(0, 4).map((p) => p.name).join(", ")) : null,
      ]);
      return;
    }
    await this.provider(c);
  }

  private async provider(c: VodCard): Promise<void> {
    const t = await vodApi.title(c.key).catch(() => null);
    const d = t?.details;
    if (this.shown !== c.key || !d) return;
    if (!c.backdrop && d.backdrop) this.backdrop(d.backdrop, true);
    clear(this.words);
    append(this.words, [
      h("h1.vhero-title", null, c.name),
      h("div.vhero-facts", null, this.facts([d.rating || c.rating ? `★ ${d.rating || c.rating}` : "", c.year, length(d.minutes), d.age, d.genre])),
      d.plot ? h("p.vhero-plot", null, d.plot) : null,
      d.cast || d.director
        ? h("p.vhero-people", null, d.cast ? [h("span", null, "With "), d.cast.split(",").slice(0, 4).join(",")] : null, d.director ? [d.cast ? " · " : "", h("span", null, "Directed by "), d.director] : null)
        : null,
    ]);
  }

  stop(): void {
    window.clearTimeout(this.timer);
  }
}

// ---- the page -------------------------------------------------------------------------------------------------------

async function page(root: HTMLElement, series: boolean): Promise<Screen> {
  const mem = memory[series ? "series" : "films"];
  const host = h("div.browse");
  root.append(host);
  host.append(loading(series ? "Loading TV shows…" : "Loading films…"));
  let stopWaiting = () => {};
  let hero: Hero | null = null;
  let alive = true;
  let moved = false;
  let pills: HTMLElement | null = null;
  let rowsHost: HTMLElement | null = null;

  const draw = async (): Promise<void> => {
    const b = await vodApi.browse(series).catch((e: Error) => ({ ready: false, loading: false, error: e.message }) as VodBrowse);
    if (!alive) return;
    if (!b.ready) {
      stopWaiting = waitForCatalogue(host, series, b, () => draw());
      return;
    }
    clear(host);
    if (!b.categories.some((c) => c.count > 0)) {
      host.append(
        empty(
          series ? "No TV shows here yet" : "No films here yet",
          b.torbox ? "Your playlist has none, and your TorBox has none ready." : "Your playlist has none. Films and series in your TorBox show here once its key is in Settings.",
        ),
      );
      return;
    }
    if (!b.categories.some((c) => c.id === mem.list)) mem.list = "all";
    const h0 = new Hero();
    hero = h0;
    const onFocus = (c: VodCard) => {
      h0.show(c);
      mem.focus = c.key;
    };
    // The lists, with the sort at the right.
    pills = h(
      "div.vpills",
      null,
      h(
        "div.chips.vpills-lists",
        { role: "tablist" },
        b.categories.map((c) =>
          h(
            "button.chip" + (c.id === mem.list ? ".on" : ""),
            { "data-nav": "", "data-list": c.id, title: `${c.count.toLocaleString()} titles`, onclick: () => pick(c.id) },
            c.id === "torbox" ? [vicon("cloud", 15), " "] : null,
            c.name,
          ),
        ),
      ),
      h(
        "div.chips.vpills-sort",
        null,
        SORTS.map((s) => h("button.chip.chip-sort" + (s.id === mem.sort ? ".on" : ""), { "data-nav": "", "data-sort": s.id, onclick: () => sortBy(s.id) }, s.name)),
      ),
    );
    const listShelf = h("div.vlist-shelf");
    const rows = h("div.vrows-extra");
    rowsHost = h("div.browse-rows", null, listShelf, rows);
    host.append(pills, h0.el, rowsHost);

    const drawList = async (): Promise<void> => {
      const l = await vodApi.list(series, mem.list, mem.sort, 0, SHELF).catch(() => null);
      if (!alive) return;
      clear(listShelf);
      if (!l) {
        listShelf.append(h("p.muted.vrow-note", null, "This list didn't load."));
        return;
      }
      const cards = l.items.map((c) => posterCard(c, { onFocus }));
      if (l.total > l.items.length) cards.push(allCard(l.total, `#/${series ? "shows" : "movies"}/${encodeURIComponent(mem.list)}/${mem.sort}`));
      listShelf.append(shelf(l.name, cards, { id: "list", count: `${l.total.toLocaleString()} ${l.total === 1 ? "title" : "titles"}` }));
      if (!moved && l.items[0]) h0.show(l.items[0]);
    };

    const pick = async (id: string) => {
      mem.list = id;
      for (const p of pills!.querySelectorAll<HTMLElement>("[data-list]")) p.classList.toggle("on", p.dataset.list === id);
      await drawList();
    };
    const sortBy = async (s: VodSort) => {
      mem.sort = s;
      for (const p of pills!.querySelectorAll<HTMLElement>("[data-sort]")) p.classList.toggle("on", p.dataset.sort === s);
      await drawList();
    };

    // The list first (it is in memory on the server), the rows behind it (TMDB's trending may take a moment).
    await drawList();
    const back = mem.focus && listShelf.querySelector<HTMLElement>(`[data-key="${CSS.escape(mem.focus)}"]`);
    (back || listShelf.querySelector<HTMLElement>(".vcard"))?.setAttribute("data-autofocus", "");
    vodApi
      .rows(series)
      .then((list) => {
        if (!alive) return;
        drawRows(rows, list, onFocus);
        if (!moved && mem.focus && !listShelf.querySelector(`[data-key="${CSS.escape(mem.focus)}"]`)) {
          focus(rows.querySelector<HTMLElement>(`[data-key="${CSS.escape(mem.focus)}"]`));
        }
      })
      .catch(() => undefined);
  };

  const onMove = () => (moved = true);
  window.addEventListener("keydown", onMove, { once: true });
  await draw();
  return {
    unmount() {
      alive = false;
      stopWaiting();
      hero?.stop();
      window.removeEventListener("keydown", onMove);
    },
    onKey(k) {
      if (k === "back" && rowsHost?.contains(document.activeElement)) {
        return focus(pills?.querySelector<HTMLElement>(".vpills-lists .chip.on"));
      }
      return false;
    },
  };
}

function drawRows(host: HTMLElement, rows: VodRow[], onFocus: (c: VodCard) => void): void {
  clear(host);
  for (const r of rows) {
    if (!r.items.length) continue;
    if (r.kind === "continue") host.append(shelf(r.title, r.items.map((c) => continueCard(c, { onFocus })), { id: r.id, cls: "vrow-wide" }));
    else if (r.kind === "top10") host.append(shelf(r.title, r.items.map((c, i) => topCard(c, i + 1, { onFocus })), { id: r.id, cls: "vrow-top" }));
    else host.append(shelf(r.title, r.items.map((c) => posterCard(c, { onFocus })), { id: r.id }));
  }
}

// ---- a list's every title ---------------------------------------------------------------------------------------------

async function grid(root: HTMLElement, series: boolean, list: string, sort: VodSort): Promise<Screen> {
  const mem = memory[series ? "series" : "films"];
  const home = series ? "#/shows" : "#/movies";
  const where = h("span.vgrid-where");
  const name = h("h1.vgrid-name", null, " ");
  const cards = h("div.vgrid", { "data-art-row": "" });
  const more = h("div.vgrid-more");
  const scroller = h("div.vgrid-scroll", null, cards, more);
  const head = h(
    "div.vgrid-head",
    null,
    h("a.vback", { href: home, "data-nav": "", onclick: (e: Event) => (e.preventDefault(), leave()) }, vicon("back", 18), series ? "TV Shows" : "Movies"),
    name,
    where,
    h(
      "div.chips.vpills-sort",
      null,
      SORTS.map((s) =>
        h("a.chip.chip-sort" + (s.id === sort ? ".on" : ""), { "data-nav": "", href: `${home}/${encodeURIComponent(list)}/${s.id}`, onclick: () => (mem.sort = s.id) }, s.name),
      ),
    ),
  );
  root.append(h("div.vgrid-page", null, head, scroller));
  let total = 0;
  let next = 0;
  let busy = false;
  let alive = true;
  const leave = () => {
    if (canGoBack()) history.back();
    else location.hash = home;
  };
  const count = () => {
    const i = [...cards.children].indexOf(document.activeElement as HTMLElement);
    where.textContent = total ? `${i >= 0 ? (i + 1).toLocaleString() + " / " : ""}${total.toLocaleString()}` : "";
  };
  const loadMore = async () => {
    if (busy || (next >= total && next > 0)) return;
    busy = true;
    const l = await vodApi.list(series, list, sort, next, PAGE).catch(() => null);
    busy = false;
    if (!alive || !l) return;
    name.textContent = l.name;
    total = l.total;
    next = l.from + l.items.length;
    cards.append(...l.items.map((c) => posterCard(c, { onFocus: () => ((mem.focus = c.key), count()) })));
    if (!l.total) cards.append(empty("Nothing here", "This list is empty."));
    count();
  };
  await loadMore();
  cards.querySelector<HTMLElement>(".vcard")?.setAttribute("data-autofocus", "");
  // The next page as the last row comes into sight.
  const io = new IntersectionObserver((e) => e.some((x) => x.isIntersecting) && loadMore(), { root: scroller, rootMargin: "0px 0px 900px 0px" });
  io.observe(more);
  return {
    unmount() {
      alive = false;
      io.disconnect();
    },
    onKey(k) {
      if (k === "back") {
        leave();
        return true;
      }
      return false;
    },
  };
}
