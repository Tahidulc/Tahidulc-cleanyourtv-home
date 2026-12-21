/**
 * Movies and TV Shows on Home: the films and episodes left part-way, the newest first, each opening its title's page
 * with Resume on (an episode's page on that episode). A catalogue still being read the first time doesn't hold Home up:
 * the row waits a moment at most and is left out until the next time Home draws.
 */

import type { HomeRow } from "../screens/home";
import { openTitle, vodApi, within } from "./api";
import { cardArt } from "./art";
import { cssWidth } from "./cards";

export const vodHomeRow: HomeRow = {
  id: "vod-continue",
  title: "Continue watching films and shows",
  async cards() {
    const m = await within(
      vodApi.mylist().catch(() => null),
      1500,
    );
    return (m?.continue ?? []).slice(0, 20).map((c) => ({
      key: c.key,
      title: c.name,
      subtitle: c.sub || c.year,
      art: cardArt(c, cssWidth(13.2), { wide: true, cls: "vhome-art" }),
      progress: typeof c.progress === "number" ? c.progress : null,
      open: () => openTitle(c, c.episode ?? ""),
    }));
  },
};
