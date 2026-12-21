/**
 * What's new (tvapp Updates.whatsNew, WhatsNewScreen): each version's notes, the latest first. The card with the
 * latest's notes shows once, on the first start after an update (never on the very first start: the server notes a
 * data folder it starts afresh as seen; and not with Settings › Appearance › What's new after updates off); every
 * version's notes stay in Settings › About › What's new.
 *
 * A new version adds its notes at the top of RELEASES; its number is package.json's (app/test checks they agree).
 */

export interface Release {
  version: string;
  notes: string[];
}

export const RELEASES: Release[] = [
  {
    version: "0.2.0",
    notes: [
      "Home is the TV's new Home: the spotlight, Live now, the games coming up on your channels and the day's rows, with Continue watching and Recommended for you as those parts arrive.",
      "Sports: today's games with the channels that show them, a match centre and each club's page, and the TV's scoreboard over live TV (B for its settings).",
      "Live TV: several playlists, a channel's versions as one row, Edit channels, catch-up, reminders, recordings, the parents' PIN, and profiles with Kids.",
      "Settings in two panes, as on the TV: General, Playlists, EPG, Appearance, Channels & categories, Playback, Remote control, Parental controls, Profiles, Other, Data and cache, and About.",
      "Back up your favourites, recent channels and settings to a file, and put them back. Your provider's login never goes in it.",
      "Sync with Homefield on your TV: pair once with the code it shows, and favourites, recent channels, playlists and settings stay the same on both.",
      "Button sounds, your own keys for the remote's buttons, and Homefield opens where you left off.",
    ],
  },
  {
    version: "0.1.0",
    notes: ["Live TV, the guide and the player from your own playlist, in your browser and on your Mac."],
  },
];

export const LATEST = RELEASES[0].version;

/** Pure: whether version a is newer than b ("0.10.0" after "0.9.1"). */
export function newer(a: string, b: string): boolean {
  const pa = a.split(".").map((x) => parseInt(x, 10) || 0);
  const pb = b.split(".").map((x) => parseInt(x, 10) || 0);
  for (let i = 0; i < Math.max(pa.length, pb.length); i++) {
    const d = (pa[i] ?? 0) - (pb[i] ?? 0);
    if (d) return d > 0;
  }
  return false;
}

/**
 * Pure: whether the card shows at this start. seen: the version whose notes were last seen ("" when none was ever
 * noted); used: whether Homefield was in use before (signed in): a start with nothing seen is the very first one,
 * unless it was in use already (an update from 0.1, which noted nothing).
 */
export function showAtStart(seen: string, used: boolean, on: boolean, latest = LATEST): boolean {
  if (!on) return false;
  if (!seen) return used;
  return newer(latest, seen);
}
