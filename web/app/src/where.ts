/**
 * Pure: the window's title on each screen, the pages Homefield comes back to, and where it opens (Settings › General ›
 * Start on). Used by shell.ts; nothing here touches the page, so app/test checks it as it is.
 */

import { TABS } from "./ui/topbar";

const OWN_NAMES: Record<string, string> = {
  channels: "Channels",
  signin: "Sign in",
  whatsnew: "What's new",
  // Sports' pages (screens/game.ts, team.ts)
  game: "Match centre",
  team: "Club",
  // Live TV's (live/index.ts)
  archive: "Programme archive",
  replay: "Catch-up",
  recordings: "Recordings",
  reminders: "Reminders",
  edit: "Edit channels",
  playlists: "Playlists",
  profiles: "Who's watching?",
  kids: "Kids",
};

/** Pure: the window's title on a screen ("Guide — Homefield"); while watching, the channel's name. */
export function titleFor(screen: string, channel?: string | null): string {
  if (!screen || screen === "home") return "Homefield";
  const what = screen === "watch" ? channel || "" : TABS.find((t) => t.id === screen)?.name ?? OWN_NAMES[screen] ?? "";
  return what ? `${what} — Homefield` : "Homefield";
}

/**
 * Pure: whether a page is one to come back to: not sign in, What's new, Who's watching? (asked at the start when it
 * should be), Kids Home (a Kids profile goes there anyway), a programme from the archive or a recording playing, or no
 * page.
 */
export function keptRoute(hash: string): boolean {
  return /^#\/[a-z]/.test(hash) && !/^#\/(signin|whatsnew|profiles|kids|replay)(\/|$)/.test(hash);
}

/** Pure: where Homefield opens when no page is asked for (Settings › General › Start on). */
export function startRoute(startOn: string, lastRoute: string, lastChannel: string): string {
  if (startOn === "guide") return "#/guide";
  if (startOn === "channel") return lastChannel ? "#/watch/" + encodeURIComponent(lastChannel) : "#/home";
  if (startOn === "resume" && keptRoute(lastRoute)) return lastRoute;
  return "#/home";
}
