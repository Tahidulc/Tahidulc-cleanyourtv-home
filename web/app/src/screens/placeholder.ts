/**
 * A tab whose page is still to be ported from the TV app (Movies, TV Shows, Sports, My List). It says what will be
 * there; the screen that replaces it goes in router.ts's table under the same name (see web/README.md).
 */

import { h } from "../ui/dom";
import type { Tab } from "../ui/topbar";
import type { ScreenDef } from "./screen";

export function comingSoon(tab: Tab, title: string, words: string): ScreenDef {
  return {
    tab,
    mount(root) {
      root.append(
        h(
          "div.coming",
          null,
          h("h1", null, title),
          h("p", null, words),
          h("p.muted", null, "Coming to Homefield on the web soon. Live TV and the guide work now."),
          h("a.button", { href: "#/guide", "data-nav": "", "data-autofocus": "" }, "Open the guide"),
        ),
      );
      return {};
    },
  };
}
