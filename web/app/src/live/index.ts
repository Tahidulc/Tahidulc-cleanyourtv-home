/**
 * Live TV's own screens, and the router's guard (router.ts puts LIVE_SCREENS in its table and asks liveGuard before
 * each screen): Who's watching? when Homefield opens (Ask at the start), a Kids profile kept to Kids Home and the
 * player, Settings behind the PIN when the parents locked it. Starts the reminders' cards once signed in.
 *
 *   #/archive/<key>            a channel's programme archive (catch-up)
 *   #/replay/c/<key>/<start>   a programme from the archive (Start over, a past programme)
 *   #/replay/r/<id>            a recording
 *   #/recordings, #/reminders  their lists (views of the Guide tab, as Channels is)
 *   #/edit                     Edit channels: rename, hide, move, merge, lock, categories
 *   #/playlists                several playlists
 *   #/profiles[/manage]        Who's watching?, and the profiles' editor
 *   #/kids                     Kids Home
 */

import "./live.css";
import { store } from "../data/store";
import type { ScreenDef } from "../screens/screen";
import { liveData } from "./api";
import { unlock } from "./pin";
import { startReminders } from "./reminders";
import { archiveScreen } from "./screens/archive";
import { editScreen } from "./screens/edit";
import { playlistsScreen } from "./screens/playlists";
import { CHOSEN, kidsScreen, profilesScreen } from "./screens/profiles";
import { recordingsScreen } from "./screens/recordings";
import { remindersScreen } from "./screens/reminders";
import { replay } from "./screens/replay";

export const LIVE_SCREENS: Record<string, ScreenDef> = {
  archive: archiveScreen,
  replay,
  recordings: recordingsScreen,
  reminders: remindersScreen,
  edit: editScreen,
  playlists: playlistsScreen,
  profiles: profilesScreen,
  kids: kidsScreen,
};

/** Where a Kids profile may go. */
const KIDS_ROUTES = new Set(["kids", "watch", "profiles"]);
/** What Lock Settings locks. */
const LOCKED_ROUTES = new Set(["settings", "edit", "playlists"]);

let first = true;
let lastAllowed = "";

/** Before a screen: null to go on, or the route to go to instead. */
export async function liveGuard(name: string): Promise<string | null> {
  if (!store.status?.configured || name === "signin") return null;
  startReminders();
  await liveData.ensure().catch(() => undefined);
  if (first) {
    first = false;
    const p = liveData.profiles;
    let chosen = false;
    try {
      chosen = sessionStorage.getItem(CHOSEN) === "1";
    } catch {
      chosen = false;
    }
    if (!chosen && p.ask && p.list.length > 1 && name !== "profiles") return "#/profiles";
  }
  if (liveData.kids && !KIDS_ROUTES.has(name)) return "#/kids";
  if (LOCKED_ROUTES.has(name) && liveData.parental.settingsLocked && !liveData.open) {
    if (!(await unlock("Settings are locked", "Enter the parents' PIN to open them."))) return lastAllowed || "#/home";
  }
  lastAllowed = location.hash;
  return null;
}
