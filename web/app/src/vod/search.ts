/**
 * Movies and TV Shows in Search: the playlist's films and series (and TorBox's own) whose names match, the closest
 * first (the server's catalogue answers from memory). A catalogue still being read the first time is left out rather
 * than holding the channels' results up.
 */

import type { SearchSource } from "../screens/search";
import { openTitle, vodApi, within } from "./api";
import { cardArt } from "./art";
import { cssWidth } from "./cards";

export const vodSearch: SearchSource = {
  name: "Movies and TV Shows",
  async search(q) {
    const items = await within(
      vodApi.search(q).catch(() => []),
      2500,
    );
    return (items ?? []).slice(0, 40).map((c) => ({
      title: c.name,
      subtitle: [c.series ? "TV show" : "Film", c.year, c.rating ? `★ ${c.rating}` : "", c.torbox ? "In your TorBox" : c.category].filter(Boolean).join(" · "),
      art: cardArt(c, cssWidth(2.7), { cls: "vsearch-art" }),
      progress: null,
      open: () => openTitle(c),
    }));
  },
};
