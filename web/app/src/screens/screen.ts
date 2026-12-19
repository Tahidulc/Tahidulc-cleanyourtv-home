/**
 * What every screen is. A screen builds its DOM into the root it is given, may handle remote keys before the shared
 * spatial navigation does (onKey returning true), and cleans up in unmount. The router (router.ts) keeps one screen
 * on at a time; the top bar (ui/topbar.ts) shows above screens whose `tab` is set.
 *
 * To add a screen: write screens/<name>.ts exporting a ScreenDef, and add it to the table in router.ts (and a tab in
 * ui/topbar.ts if it is one). See web/README.md, "Adding a feature".
 */

import type { RemoteKey } from "../ui/keys";
import type { Tab } from "../ui/topbar";

export interface Screen {
  /** Handle a key before spatial navigation; true when handled. */
  onKey?(k: RemoteKey): boolean;
  unmount?(): void;
}

export interface ScreenDef {
  /** The tab it belongs to (the top bar is shown and that tab lit), or null for a full-screen page. */
  tab: Tab | null;
  /** Builds the screen in root. params: the route's parts after its name (#/watch/<key> → ["<key>"]). */
  mount(root: HTMLElement, params: string[]): Screen | Promise<Screen>;
}
