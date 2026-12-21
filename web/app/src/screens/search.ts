/**
 * Search: channels by name and by what is on now. Films and shows (and sports teams) join the results as those
 * features arrive: add a SearchSource to SOURCES (see web/README.md).
 */

import type { ChannelInfo } from "../../../shared/types";
import { ALL, store } from "../data/store";
import { clear, h } from "../ui/dom";
import { bar, logo, progress } from "../ui/widgets";
import { vodSearch } from "../vod/search";
import type { ScreenDef } from "./screen";
import { sportsSearch } from "../sports/cards";

export interface SearchResult {
  title: string;
  subtitle: string;
  art: HTMLElement;
  progress: number | null;
  open(): void;
}

export interface SearchSource {
  name: string;
  search(q: string): SearchResult[] | Promise<SearchResult[]>;
}

const fold = (s: string) => s.normalize("NFKD").replace(/[\u0300-\u036f]/g, "").toLowerCase();

const channelsSource: SearchSource = {
  name: "Channels",
  search(q) {
    const f = fold(q);
    const hits: ChannelInfo[] = [];
    for (const c of store.channels) {
      if (fold(c.name).includes(f) || fold(store.now(c.key)?.title ?? "").includes(f)) hits.push(c);
      if (hits.length >= 60) break;
    }
    return hits.map((c) => {
      const now = store.now(c.key);
      return {
        title: `${c.number}  ${c.name}`,
        subtitle: now?.title ?? c.group,
        art: logo(c, "row-logo"),
        progress: now ? progress(now) : null,
        open: () => (location.hash = `#/watch/${encodeURIComponent(c.key)}/${encodeURIComponent(ALL)}`),
      };
    });
  },
};

export const SOURCES: SearchSource[] = [channelsSource, vodSearch, sportsSearch];

export const search: ScreenDef = {
  tab: "search",
  async mount(root) {
    await store.ensure().catch(() => undefined);
    const input = h("input.search-input", { "data-nav": "", "data-autofocus": "", placeholder: "Search channels and programmes", spellcheck: false }) as HTMLInputElement;
    const results = h("div.results");
    root.append(h("div.search", null, input, results));
    let token = 0;
    const run = async () => {
      const q = input.value.trim();
      const t = ++token;
      clear(results);
      if (q.length < 2) return;
      for (const s of SOURCES) {
        const hits = await s.search(q);
        if (t !== token) return;
        if (!hits.length) continue;
        results.append(
          h("h2.row-title", null, s.name),
          ...hits.map((r) =>
            h(
              "div.channel-row",
              { "data-nav": "", onclick: () => r.open() },
              r.art,
              h("div.row-words", null, h("div.row-name", null, r.title), h("div.row-now", null, r.subtitle), r.progress !== null ? bar(r.progress) : null),
            ),
          ),
        );
      }
      if (!results.childElementCount) results.append(h("p.muted", null, `Nothing found for “${q}”.`));
    };
    input.addEventListener("input", run);
    return {};
  },
};
