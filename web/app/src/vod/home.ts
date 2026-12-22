/**
 * Movies and TV Shows on Home: the films and episodes left part-way, the newest first, each opening its title's page
 * with Resume on (an episode's page on that episode). They fill Home's Continue watching slot (its id), drawn as the
 * TV's resume cards: the backdrop, the name, how far through, and the time left (or the episode) at the foot's right.
 * A catalogue still being read the first time doesn't hold Home up: the row waits a moment at most and is left out
 * until the next time Home draws.
 */

import type { HomeRow } from "../screens/home";
import { openTitle, vodApi, within } from "./api";
import { cardArt } from "./art";
import { cssWidth } from "./cards";

export const vodHomeRow: HomeRow = {
  id: "continue",
  title: "Continue watching",
  shape: "resume",
  async cards() {
    const m = await within(
      vodApi.mylist().catch(() => null),
      1500,
    );
    return (m?.continue ?? []).slice(0, 20).map((c) => {
      const art = cardArt(c, cssWidth(13.2), { wide: true, cls: "vhome-art" });
      // The whole card's picture, not a logo in its middle (screens/lounge.ts).
      art.classList.add("lc-fill");
      return {
        key: c.key,
        title: c.name,
        subtitle: c.sub || c.year,
        right: c.sub || undefined,
        art,
        progress: typeof c.progress === "number" ? c.progress : null,
        open: () => openTitle(c, c.episode ?? ""),
      };
    });
  },
};
