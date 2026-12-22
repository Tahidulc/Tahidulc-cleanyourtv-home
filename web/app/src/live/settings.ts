/**
 * Live TV's part of Settings, in the TV app's sections and with its names (SettingsScreen.SECTIONS, prefs/): screens/
 * settings.ts puts LIVE_SECTIONS among its own, in the TV's order, and the rows below in its Playlists and Appearance.
 *
 *   EPG                    the latest update, the guide's time shift, Update EPG
 *   Channels & categories  One row per channel (a channel's versions as one), Quality, Channels sorting, Edit channels ›
 *   Parental controls      the PIN (set, change, remove), Lock now or Enter the PIN, how locked channels show, the PIN
 *                          for Settings, what is locked (Edit channels ›)
 *   Profiles               who's watching, Switch profile ›, Manage profiles ›, Ask at the start
 *   Other                  Reminders ›, Recording › (the minutes before and after, the recordings ›)
 *
 * and livePlaylistsRow (Playlists: the playlists beside the one signed in with ›), liveAppearanceRows (Appearance:
 * Programme pictures). Each page is read from the server as it is drawn, and drawn again as the PIN's state and the
 * profiles change (Page.on).
 */

import type { LiveSettings, QualityPick, SortKind } from "../../../shared/live";
import type { Page, PageHost, Row, Section } from "../screens/settings";
import { forgetGuide } from "../data/epg";
import { shellApi } from "../data/settings";
import { store } from "../data/store";
import { ask } from "../ui/dialog";
import { time } from "../ui/time";
import { liveApi, liveData, refreshChannels } from "./api";
import { choosePin, unlock, withPin } from "./pin";

const QUALITY: Array<[QualityPick, string]> = [
  ["best", "The best there is"],
  ["uhd", "4K (UHD)"],
  ["fhd", "Full HD"],
  ["hd", "HD"],
  ["sd", "SD"],
];
const SORT: Array<[SortKind, string]> = [
  ["playlist", "As the playlist has them"],
  ["name", "By name"],
  ["number", "By number"],
];
/** The TV's recording margins (OtherPrefs.MARGINS), in minutes. */
const MARGINS = [0, 1, 2, 3, 5, 10, 15, 30];
/** The guide's time shift: −12 h to +12 h in half hours. */
const SHIFTS = Array.from({ length: 49 }, (_, i) => (i - 24) * 30);

/** The sections' icons, an SVG's inner markup on a 24 x 24 grid in the current colour (as screens/settings.ts's). */
const ICONS = {
  grid: '<rect x="3" y="4.5" width="18" height="15" rx="2.6" fill="none" stroke="currentColor" stroke-width="1.9"/><path d="M3 10h18M3 14.75h18M9.5 10v9.5M15 10v9.5" fill="none" stroke="currentColor" stroke-width="1.6"/>',
  tv: '<rect x="2.5" y="5.5" width="19" height="13" rx="2.6" fill="none" stroke="currentColor" stroke-width="1.9"/><path d="M8 21.2h8M8.8 2.6 12 5.5l3.2-2.9" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"/>',
  lock: '<rect x="4.8" y="10.4" width="14.4" height="10.4" rx="2.6" fill="none" stroke="currentColor" stroke-width="1.9"/><path d="M8.3 10.4V7.9a3.7 3.7 0 0 1 7.4 0v2.5" fill="none" stroke="currentColor" stroke-width="1.9"/><circle cx="12" cy="15.6" r="1.5" fill="currentColor"/>',
  eye: '<path d="M2.4 12S5.9 5.6 12 5.6 21.6 12 21.6 12 18.1 18.4 12 18.4 2.4 12 2.4 12z" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linejoin="round"/><circle cx="12" cy="12" r="3.1" fill="none" stroke="currentColor" stroke-width="1.9"/>',
  menu: '<rect x="3" y="3" width="18" height="18" rx="5" fill="none" stroke="currentColor" stroke-width="1.9"/><circle cx="8" cy="12" r="1.45" fill="currentColor"/><circle cx="12" cy="12" r="1.45" fill="currentColor"/><circle cx="16" cy="12" r="1.45" fill="currentColor"/>',
};

const note = (title: string): Row => ({ kind: "note", title });
const header = (title: string): Row => ({ kind: "header", title });
const info = (title: string, value: string): Row => ({ kind: "item", title, value });
const link = (title: string, value: string, href: string): Row => ({ kind: "link", id: "link:" + href, title, value, href });
const some = (n: number, one: string, many = one + "s") => `${n} ${n === 1 ? one : many}`;

/** Drawn again as the PIN's state, the profiles, the reminders or the recordings change. */
const onLive = (fn: () => void) => liveData.on(fn);

function liveSettings(): Promise<LiveSettings> {
  return liveApi.settings();
}

/** Live TV's settings changed, the channels read again (and the guide when it moved). */
async function save(p: Partial<LiveSettings>, view: PageHost, id: string, guideMoved = false): Promise<boolean> {
  try {
    await liveApi.saveSettings(p);
    await refreshChannels(guideMoved);
    return true;
  } catch (e) {
    view.say(id, (e as Error).message);
    return false;
  }
}

/** A switch for one of Live TV's settings. */
function liveSwitch(s: LiveSettings, key: "mergeVersions" | "pictureLookup", title: string, words: (on: boolean) => string): Row {
  const on = s[key];
  return {
    kind: "switch",
    id: "live." + key,
    title,
    on,
    value: words(on),
    ok: async (view) => {
      if (await save({ [key]: !on }, view, "live." + key)) view.redraw();
    },
  };
}

/** One of Live TV's settings with choices: its value under it, OK opens them as radio rows. */
function livePick<T extends string | number>(
  key: keyof LiveSettings,
  title: string,
  about: string,
  choices: Array<[T, string]>,
  now: T,
  change: (v: T) => Partial<LiveSettings>,
  guideMoved = false,
): Row {
  const id = "live." + key;
  return {
    kind: "pick",
    id,
    title,
    value: choices.find(([v]) => v === now)?.[1] ?? String(now),
    page: {
      id: "pick:" + id,
      title,
      about,
      rows: () =>
        choices.map(([v, name]) => ({
          kind: "radio" as const,
          id: String(v),
          title: name,
          on: v === now,
          ok: async (view: PageHost) => {
            if (await save(change(v), view, String(v), guideMoved)) view.back();
          },
        })),
    },
  };
}

function shiftWords(m: number): string {
  if (m === 0) return "None";
  const a = Math.abs(m);
  const words = a >= 60 ? `${Math.floor(a / 60)} h${a % 60 ? ` ${a % 60} min` : ""}` : `${a} min`;
  return `${m > 0 ? "+" : "−"}${words}`;
}

function guideWords(): string {
  const s = store.status;
  if (!s) return "";
  const g = s.guide;
  if (g.loading) return "Reading…";
  if (g.error) return g.error;
  if (g.fetchedAt) return `${g.programmes.toLocaleString()} programmes · read at ${time(g.fetchedAt)}`;
  return s.source?.hasGuide ? "Not read yet" : "Your playlist names no guide";
}

// ---- EPG ------------------------------------------------------------------------------------------------------------

const epgPage: Page = {
  id: "epg",
  title: "EPG",
  about: "Where the guide comes from, and when it is read.",
  async rows() {
    const [s] = await Promise.all([liveSettings(), store.refreshStatus().catch(() => null)]);
    return [
      info("Latest update", guideWords()),
      livePick("guideShiftMin", "Guide time shift", "When the guide's times are off by a time zone: they are moved by this much.", SHIFTS.map((m) => [m, shiftWords(m)] as [number, string]), s.guideShiftMin, (m) => ({ guideShiftMin: m }), true),
      {
        kind: "item",
        id: "epg.update",
        title: "Update EPG",
        value: "Read the guide from your provider again now",
        ok: async (view) => {
          view.say("epg.update", "Reading the guide again…");
          try {
            await shellApi.clearGuide();
            forgetGuide();
            for (let i = 0; i < 120; i++) {
              const st = await store.refreshStatus().catch(() => null);
              if (!st || !st.guide.loading) break;
              await new Promise((ok) => setTimeout(ok, 500));
            }
            await store.refreshNowNext();
            view.say("epg.update", store.status?.guide.error || "Up to date");
            view.redraw();
          } catch (e) {
            view.say("epg.update", (e as Error).message);
          }
        },
      },
      note("A programme's picture comes from the guide, else from its show on TVMaze by the programme's title (Appearance › Programme pictures)."),
    ];
  },
};

// ---- Channels & categories --------------------------------------------------------------------------------------------

const channelsPage: Page = {
  id: "channels",
  title: "Channels & categories",
  about: "One row a channel, hidden channels, categories and names.",
  async rows() {
    const s = await liveSettings();
    return [
      liveSwitch(s, "mergeVersions", "One row per channel", (on) => (on ? "A channel's SD, HD, FHD and UHD versions as one row" : "Each version of a channel on its own row")),
      livePick("quality", "Quality", "Which version plays, unless one is chosen for the channel (its menu, Quality).", QUALITY, s.quality, (v) => ({ quality: v })),
      livePick("sort", "Channels sorting", "Within each category (a channel moved by hand keeps its place).", SORT, s.sort === "manual" ? "playlist" : s.sort, (v) => ({ sort: v })),
      link("Edit channels", "Rename, hide, move, merge and lock channels; show, hide, rename and order the categories", "#/edit"),
    ];
  },
};

// ---- Parental controls ------------------------------------------------------------------------------------------------

/** A change to the PIN's settings (asking for the PIN when the server wants it), then the lists read again. */
async function parental(change: Parameters<typeof liveApi.changeParental>[0], view: PageHost, id: string): Promise<void> {
  try {
    const st = await withPin(() => liveApi.changeParental(change));
    if (st) liveData.set({ parental: st });
    await refreshChannels();
  } catch (e) {
    view.say(id, (e as Error).message);
  }
  view.redraw();
}

const parentalPage: Page = {
  id: "parental",
  title: "Parental controls",
  about: "A PIN for what the family chooses.",
  on: onLive,
  async rows() {
    await liveData.ensure().catch(() => undefined);
    const p = liveData.parental;
    if (!p.hasPin) {
      return [
        note("A four-digit PIN locks channels and categories (Edit channels, or a channel's menu), keeps a Kids profile in, and can lock Settings."),
        {
          kind: "item",
          id: "pin.set",
          title: "Set a PIN",
          value: "Four digits the children don't know",
          ok: async (view) => {
            await choosePin();
            view.redraw();
          },
        },
      ];
    }
    const open = liveData.open;
    const locked = `${some(p.channels.length, "channel")} and ${some(p.groups.length, "category", "categories")} locked`;
    return [
      info("Now", `${open ? `Open until ${time(p.openUntil)}` : "Locked"} · ${locked}`),
      open
        ? {
            kind: "item",
            id: "pin.lock",
            title: "Lock now",
            value: "What is locked asks for the PIN again",
            ok: async (view) => {
              try {
                const st = await liveApi.lock();
                // The lists read again first (their channels locked), then the page drawn as locked.
                await refreshChannels();
                liveData.set({ parental: st });
              } catch (e) {
                view.say("pin.lock", (e as Error).message);
              }
              view.redraw();
            },
          }
        : {
            kind: "item",
            id: "pin.open",
            title: "Enter the PIN",
            value: "Opens what is locked for a while",
            ok: async (view) => {
              await unlock();
              view.redraw();
            },
          },
      {
        kind: "switch",
        id: "pin.hide",
        title: "Hide locked channels",
        on: p.hide,
        value: p.hide ? "Left out of the lists until the PIN is entered" : "In the lists, asking for the PIN",
        ok: (view) => parental({ hide: !p.hide }, view, "pin.hide"),
      },
      {
        kind: "switch",
        id: "pin.settings",
        title: "Require PIN for Settings",
        on: p.settingsLocked,
        value: p.settingsLocked ? "Settings, Edit channels and Playlists ask for the PIN" : "Settings open without it",
        ok: (view) => parental({ settingsLocked: !p.settingsLocked }, view, "pin.settings"),
      },
      link("What is locked", "Lock channels and categories in Edit channels, or from a channel's menu (M)", "#/edit"),
      {
        kind: "item",
        id: "pin.change",
        title: "Change PIN",
        value: "The PIN you have now, then the new one twice",
        ok: async (view) => {
          await choosePin();
          view.redraw();
        },
      },
      {
        kind: "item",
        id: "pin.remove",
        title: "Remove the PIN",
        value: "Every lock goes with it",
        danger: true,
        ok: async (view) => {
          if (!(await ask({ title: "Remove the PIN?", body: "Every lock goes with it, and Settings open without it.", yes: "Remove the PIN", danger: true }))) return;
          await parental({ newPin: "" }, view, "pin.remove");
        },
      },
    ];
  },
};

// ---- Profiles -----------------------------------------------------------------------------------------------------------

const profilesPage: Page = {
  id: "profiles",
  title: "Profiles",
  about: "Who's watching, and a Kids profile.",
  on: onLive,
  async rows() {
    await liveData.ensure().catch(() => undefined);
    const pr = liveData.profiles;
    const me = liveData.profile;
    return [
      info("Who's watching", me ? me.name + (me.kids ? " (Kids)" : "") : "Family"),
      link("Switch profile", some(Math.max(1, pr.list.length), "profile"), "#/profiles"),
      link("Manage profiles", "Add, rename, recolour or remove them; a Kids profile", "#/profiles/manage"),
      {
        kind: "switch",
        id: "profiles.ask",
        title: "Ask at the start",
        on: pr.ask,
        value: pr.ask ? "Who's watching? each time Homefield opens (with more than one profile)" : "Homefield opens on the profile used last",
        ok: async (view) => {
          try {
            liveData.set({ profiles: await liveApi.setAsk(!pr.ask) });
          } catch (e) {
            view.say("profiles.ask", (e as Error).message);
          }
          view.redraw();
        },
      },
      note("Up to five profiles, each with its own favourites and recent channels. A Kids profile sees only the children's categories, and leaving it takes the parents' PIN."),
    ];
  },
};

// ---- Other ----------------------------------------------------------------------------------------------------------------

const recordingPage: Page = {
  id: "other.recording",
  title: "Recording",
  about: "How much of a programme is recorded.",
  async rows() {
    const s = await liveSettings();
    const minutes = (now: number, most: number) =>
      [...new Set([...MARGINS.filter((m) => m <= most), now])].sort((a, b) => a - b).map((m) => [m, m === 0 ? "None" : `${m} min`] as [number, string]);
    return [
      livePick("recordBefore", "Start recording before program start, min", "Minutes recorded before the guide's start.", minutes(s.recordBefore, 30), s.recordBefore, (m) => ({ recordBefore: m })),
      livePick("recordAfter", "Stop recording after program end, min", "Minutes recorded after the guide's end.", minutes(s.recordAfter, 60), s.recordAfter, (m) => ({ recordAfter: m })),
      link("Recordings", some(liveData.recordings.length, "recording"), "#/recordings"),
      note("Homefield records a programme on this computer while it is running (the Mac app: while it is open), into its data folder."),
    ];
  },
};

const otherPage: Page = {
  id: "other",
  title: "Other",
  about: "Reminders and recording.",
  on: onLive,
  async rows() {
    await liveData.ensure().catch(() => undefined);
    const s = await liveSettings();
    return [
      link("Reminders", some(liveData.reminders.length, "reminder") + " set", "#/reminders"),
      {
        kind: "page",
        id: recordingPage.id,
        title: "Recording",
        value: `${s.recordBefore} min before, ${s.recordAfter} min after · ${some(liveData.recordings.length, "recording")}`,
        page: recordingPage,
      },
    ];
  },
};

// ---- what screens/settings.ts puts in its sections ------------------------------------------------------------------------

export const LIVE_SECTIONS: Record<"epg" | "channels" | "parental" | "profiles" | "other", Section> = {
  epg: { id: "epg", name: "EPG", icon: ICONS.grid, page: epgPage },
  channels: { id: "channels", name: "Channels & categories", icon: ICONS.tv, page: channelsPage },
  parental: { id: "parental", name: "Parental controls", icon: ICONS.lock, page: parentalPage },
  profiles: { id: "profiles", name: "Profiles", icon: ICONS.eye, page: profilesPage },
  other: { id: "other", name: "Other", icon: ICONS.menu, page: otherPage },
};

/** Playlists: the playlists beside the one signed in with (screens: live/screens/playlists.ts). */
export function livePlaylistsRow(): Row {
  return link("Your playlists", "Add more playlists, and show them all together or one at a time", "#/playlists");
}

/** Appearance: programme pictures (TVMaze, by the programme's title) where the guide has none. */
export async function liveAppearanceRows(): Promise<Row[]> {
  const s = await liveSettings().catch(() => null);
  if (!s) return [];
  return [header("Programme pictures"), liveSwitch(s, "pictureLookup", "Look up pictures", (on) => (on ? "A programme's picture from TVMaze by its title, when the guide has none (only the title is sent)" : "Only the guide's own pictures"))];
}
