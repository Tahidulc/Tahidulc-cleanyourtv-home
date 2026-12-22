/**
 * Settings, as the TV app has them (tvapp SettingsScreen, SettingsPanel, RowList, MoreSettings' pages): one panel in
 * two panes, the sections down its left (Homefield's mark and "Settings", then each section with its icon) and the
 * page chosen beside them: where it is, its name, a line about it, and its rows. A row is a title with its value in
 * grey under it, a switch at the right, or a section's name in the accent; the remote's row is white with dark words.
 *
 * While the remote is on the sections, the page beside them is the section it is on; OK or Right goes into it, Left
 * or Back comes back. OK on a row with a value opens its choices as a page of radio rows (OK keeps one and goes back),
 * OK on a "›" row opens its page (sliding in from the right) or the screen it names (Edit channels), OK on a switch
 * flips it. Back goes back a page. A question (Remove everything, Sign out) comes as a card in the middle. The address
 * is #/settings/<section>/<page>.
 *
 * The sections are the TV's, in its order: General, Playlists, EPG, Appearance, Channels & categories, Playback,
 * Remote control, Parental controls, Profiles, Other, then Data and cache and About. Live TV's (EPG, Channels &
 * categories, Parental controls, Profiles, Other) are live/settings.ts's. SETTINGS_SECTIONS is where a feature adds
 * its section, or a row to one (see web/README.md); the values are shared/settings.ts's, kept by the server.
 */

import { api } from "../data/api";
import { forgetGuide } from "../data/epg";
import { store } from "../data/store";
import { settings as values, shellApi, joinKeys } from "../data/settings";
import * as homeCache from "../data/homecache";
import { live } from "../player/live";
import { h, icon } from "../ui/dom";
import { ask, cardOpen } from "../ui/dialog";
import { focus as focusNav } from "../ui/focus";
import { isTextField, keyName, keysOf, FIXED_KEYS, RemoteKey } from "../ui/keys";
import { LIVE_SECTIONS, liveAppearanceRows, livePlaylistsRow } from "../live/settings";
import { day, time } from "../ui/time";
import { vodOtherRows, vodPlaylistsRows } from "../vod/settings";
import { LATEST, RELEASES } from "../whatsnew";
import { router } from "../router";
import { REMOTE_ACTIONS, RemoteAction } from "../../../shared/settings";
import type { AboutInfo, Status, SyncKind, SyncStatus } from "../../../shared/types";
import type { ScreenDef } from "./screen";

// ---- rows and pages -------------------------------------------------------------------------------------------------

export type RowKind = "item" | "switch" | "pick" | "page" | "link" | "radio" | "header" | "note" | "field";

export interface Row {
  kind: RowKind;
  /** Kept across redraws (where the remote is, words said on it, a field's words); its title when absent. */
  id?: string;
  title: string;
  /** The grey line under the title: a choice's value, what a switch does, what an action did. */
  value?: string;
  /** A switch's or a radio's state. */
  on?: boolean;
  /** Its words in red where the remote is (an action that takes something away). */
  danger?: boolean;
  /** OK on it: a switch flips, an item does its thing. */
  ok?(view: PageHost): void | Promise<void>;
  /** "page" and "pick": the page OK opens. */
  page?: Page;
  /** "link": the screen OK opens (Back there comes back to this row). */
  href?: string;
  /**
   * "field": what is typed, and OK (Enter) on it. A secret (a key, a password) is typed as dots and never kept by the
   * page once the row is drawn again; initial: the words it starts with (never a secret's).
   */
  field?: {
    placeholder: string;
    mode?: "text" | "url" | "numeric" | "secret";
    initial?: string;
    max?: number;
    submit(words: string, view: PageHost): void | Promise<void>;
  };
}

export interface Page {
  /** Its name in the address (#/settings/general/general.sync), unique. */
  id: string;
  title: string;
  /** The line under its name. */
  about?: string;
  rows(): Row[] | Promise<Row[]>;
  /** For a page whose rows change by themselves (the PIN's state): fn is called as they do; returns the way to stop. */
  on?(fn: () => void): () => void;
}

export interface Section {
  id: string;
  name: string;
  /** Its icon: an SVG's inner markup on a 24 x 24 grid, drawn in the current colour. */
  icon: string;
  page: Page;
}

/** What a row's OK can do with the page it is on. */
export interface PageHost {
  /** Words in place of the row's grey line until the page changes. */
  say(id: string, words: string): void;
  redraw(): void;
  open(p: Page): void;
  back(): void;
  /** The next key pressed, for a remote button (Settings › Remote control). */
  capture(action: RemoteAction): void;
}

const item = (title: string, value: string, ok?: Row["ok"], o: Partial<Row> = {}): Row => ({ kind: "item", title, value, ok, ...o });
const info = (title: string, value: string): Row => ({ kind: "item", title, value });
const header = (title: string): Row => ({ kind: "header", title });
const note = (title: string): Row => ({ kind: "note", title });
const pageRow = (title: string, value: string, p: Page): Row => ({ kind: "page", id: p.id, title, value, page: p });

/** A switch for a setting (its words for on and off). */
function toggle(key: string, title: string, words: (on: boolean) => string): Row {
  const on = values.bool(key);
  return { kind: "switch", id: key, title, on, value: words(on), ok: () => values.set(key, !values.bool(key)) };
}

/** A setting with choices: its value under it, OK opens them as radio rows. */
function pick(key: string, title: string, names: Array<[string, string]>, about = ""): Row {
  const now = values.str(key);
  return {
    kind: "pick",
    id: key,
    title,
    value: names.find(([v]) => v === now)?.[1] ?? now,
    page: {
      id: "pick:" + key,
      title,
      about,
      rows: () =>
        names.map(([v, n]) => ({
          kind: "radio" as const,
          id: v,
          title: n,
          on: values.str(key) === v,
          ok: (view: PageHost) => {
            values.set(key, v);
            view.back();
          },
        })),
    },
  };
}

const START_NAMES: Array<[string, string]> = [["home", "Home"], ["resume", "Where you left off"], ["channel", "Last channel"], ["guide", "TV guide"]];
const TIMES_NAMES: Array<[string, string]> = [["auto", "As this computer has them"], ["24", "24-hour"], ["12", "12-hour"]];
const MOTION_NAMES: Array<[string, string]> = [["full", "Full"], ["light", "Light"]];
const POSTER_NAMES: Array<[string, string]> = [["portrait", "Portrait"], ["landscape", "Landscape"]];
const INFO_NAMES: Array<[string, string]> = [["3", "3 seconds"], ["5", "5 seconds"], ["8", "8 seconds"], ["12", "12 seconds"]];
export const ACTION_NAMES: Record<RemoteAction, string> = {
  ok: "OK", back: "Back", chup: "Channel up", chdown: "Channel down", info: "Information", last: "Last channel", fav: "Favourite",
  menu: "Menu (OK held)", board: "Scoreboard", guide: "TV guide", search: "Search", pip: "Picture-in-picture", mute: "Mute",
};
const KIND_NAMES: Record<SyncKind, [string, string]> = {
  playlists: ["Playlists", "The family's playlists, to sign in with here"],
  picks: ["Favourites and recent channels", "The same favourites and recent channels on every device"],
  resume: ["Where you're up to", "Films and episodes, where each was left (kept for the family's other devices)"],
  settings: ["Settings", "Posters, programme times and progress bars"],
};

const when = (ms: number) => `${day(ms)} ${time(ms)}`;
const size = (n: number) => (n < 1024 ? `${n} B` : n < 1024 * 1024 ? `${Math.round(n / 1024)} KB` : `${(n / 1024 / 1024).toFixed(1)} MB`);
const LAST_BACKUP = "homefield.lastBackup";

function lastBackup(): number {
  try {
    return Number(localStorage.getItem(LAST_BACKUP)) || 0;
  } catch {
    return 0;
  }
}

function guideLine(s: Status | null): string {
  if (!s) return "";
  const g = s.guide;
  if (g.loading) return "Reading…";
  if (g.error) return g.error;
  if (g.fetchedAt) return `${g.programmes.toLocaleString()} programmes · read ${when(g.fetchedAt)}`;
  return s.source?.hasGuide ? "Not read yet" : "Your playlist names no guide. Sign in again with a guide address.";
}

async function reloadAll(view: PageHost, id: string): Promise<void> {
  view.say(id, "Reading your channels and guide again…");
  try {
    await api.reload();
    forgetGuide();
    await store.load();
    view.say(id, "Up to date");
  } catch (e) {
    view.say(id, (e as Error).message);
  }
}

/** The status until the guide has been read (or a minute has gone). */
async function guideRead(): Promise<Status | null> {
  for (let i = 0; i < 120; i++) {
    const s = await store.refreshStatus().catch(() => null);
    if (!s || !s.guide.loading) return s;
    await new Promise((ok) => setTimeout(ok, 500));
  }
  return store.status;
}

// ---- the sections ---------------------------------------------------------------------------------------------------

const ICONS = {
  list: '<path d="M9 6h11M9 12h11M9 18h11" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"/><circle cx="4.5" cy="6" r="1.5" fill="currentColor"/><circle cx="4.5" cy="12" r="1.5" fill="currentColor"/><circle cx="4.5" cy="18" r="1.5" fill="currentColor"/>',
  star: '<path fill="none" stroke="currentColor" stroke-width="1.9" stroke-linejoin="round" d="m12 3 2.7 5.6 6.1.8-4.5 4.2 1.1 6.1L12 16.8l-5.4 2.9 1.1-6.1-4.5-4.2 6.1-.8z"/>',
  play: '<path fill="none" stroke="currentColor" stroke-width="1.9" stroke-linejoin="round" d="M7.5 4.8v14.4L19 12z"/>',
  remote: '<rect x="7" y="2.5" width="10" height="19" rx="3.2" fill="none" stroke="currentColor" stroke-width="1.9"/><circle cx="12" cy="8.3" r="2.1" fill="none" stroke="currentColor" stroke-width="1.7"/><path d="M10 14.2h4M10 17.4h4" stroke="currentColor" stroke-width="1.7" stroke-linecap="round"/>',
  data: '<ellipse cx="12" cy="5.8" rx="7" ry="2.8" fill="none" stroke="currentColor" stroke-width="1.9"/><path d="M5 5.8v12.4c0 1.6 3.1 2.8 7 2.8s7-1.2 7-2.8V5.8M5 12c0 1.6 3.1 2.8 7 2.8s7-1.2 7-2.8" fill="none" stroke="currentColor" stroke-width="1.9"/>',
  about: '<circle cx="12" cy="12" r="9" fill="none" stroke="currentColor" stroke-width="1.9"/><path d="M12 10.8v6" stroke="currentColor" stroke-width="2.1" stroke-linecap="round"/><circle cx="12" cy="7.4" r="1.25" fill="currentColor"/>',
};

function glyph(markup: string): SVGElement {
  const s = document.createElementNS("http://www.w3.org/2000/svg", "svg");
  s.setAttribute("viewBox", "0 0 24 24");
  s.setAttribute("aria-hidden", "true");
  s.innerHTML = markup;
  return s;
}

const restorePage: Page = {
  id: "general.restore",
  title: "Restore data",
  about: "Put back a backup made by Homefield on a computer.",
  rows: () => [
    item("Choose a backup file", "A file made by Back up data (Homefield backup ….json)", (view) => restoreFrom(view)),
    note(
      "Its favourites, recent channels and settings replace the ones here. Your provider's login is never in a backup, and stays as it is. " +
        "A backup made by Homefield TV is for the TV: restore it there.",
    ),
  ],
};

function restoreFrom(view: PageHost): void {
  const input = h("input", { type: "file", accept: ".json,application/json", hidden: true }) as HTMLInputElement;
  document.body.append(input);
  const id = "Choose a backup file";
  input.addEventListener(
    "change",
    async () => {
      const f = input.files?.[0];
      input.remove();
      if (!f) return;
      view.say(id, "Reading " + f.name + "…");
      try {
        let file: unknown;
        try {
          file = JSON.parse(await f.text());
        } catch {
          throw new Error("That file isn't a Homefield backup");
        }
        const r = await shellApi.restore(file);
        await values.load().catch(() => undefined);
        store.prefs = await api.prefs();
        store.emit();
        homeCache.forget();
        const some = (n: number, one: string) => `${n} ${one}${n === 1 ? "" : "s"}`;
        view.say(id, `Put back: ${some(r.favourites, "favourite")} and ${some(r.settings, "setting")}, from a backup of ${day(r.made)}`);
      } catch (e) {
        view.say(id, (e as Error).message);
      }
    },
    { once: true },
  );
  input.click();
}

async function backUp(view: PageHost): Promise<void> {
  const id = "backup";
  try {
    const r = await fetch("/api/backup");
    if (!r.ok) throw new Error("The backup couldn't be made");
    const name = /filename="([^"]+)"/.exec(r.headers.get("content-disposition") ?? "")?.[1] ?? "Homefield backup.json";
    const url = URL.createObjectURL(await r.blob());
    const a = h("a", { href: url, download: name, hidden: true });
    document.body.append(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 10_000);
    try {
      localStorage.setItem(LAST_BACKUP, String(Date.now()));
    } catch {
      // not kept: only the line under it
    }
    view.say(id, `Saved as "${name}" in your downloads`);
  } catch (e) {
    view.say(id, (e as Error).message);
  }
}

async function removeEverything(view: PageHost): Promise<void> {
  const yes = await ask({
    title: "Remove everything?",
    body: "Your provider's login, the guide, your favourites and recent channels go from this computer. Your settings stay, and the family's other devices keep theirs.",
    yes: "Remove everything",
    danger: true,
  });
  if (!yes) return;
  try {
    live.stop();
    store.status = await shellApi.removeEverything();
    store.reset();
    forgetGuide();
    homeCache.forget();
    location.hash = "#/signin";
  } catch (e) {
    view.say("remove", (e as Error).message);
  }
}

function syncWords(s: SyncStatus | null): string {
  if (!s) return "";
  if (s.paired) return s.error ? s.error : s.synced ? `With ${s.tv} · synced ${when(s.synced)}` : `With ${s.tv}`;
  if (s.pairing) return `Waiting for the code on ${s.pairing}`;
  return "Pair with Homefield on your TV";
}

const syncPage: Page = {
  id: "general.sync",
  title: "Sync",
  about: "Favourites, recent channels, playlists and settings, the same on your TV and here.",
  async rows() {
    const s = await shellApi.sync().catch(() => null);
    if (!s) return [note("Homefield's server isn't answering.")];
    if (!s.paired) {
      const rows: Row[] = [
        note(
          "Homefield on your TV keeps the family's favourites, recent channels, playlists and settings. Pair this computer with it once: " +
            "the TV must be on, and on the same home network as this computer (or your tailnet).",
        ),
        {
          kind: "field",
          id: "tv",
          title: "Your TV's address",
          value: "On the TV: Settings › General › Sync shows it",
          field: {
            placeholder: "192.168.1.50",
            mode: "url",
            max: 200,
            submit: async (words, view) => {
              view.say("tv", "Asking the TV…");
              try {
                await shellApi.pair(words.trim());
                view.redraw();
              } catch (e) {
                view.say("tv", (e as Error).message);
              }
            },
          },
        },
      ];
      if (s.pairing) {
        rows.push({
          kind: "field",
          id: "code",
          title: `The code on ${s.pairing}`,
          value: "Four digits, shown on the TV for five minutes",
          field: {
            placeholder: "0000",
            mode: "numeric",
            max: 4,
            submit: async (words, view) => {
              view.say("code", "Checking…");
              try {
                await shellApi.confirm(words.trim());
                view.redraw();
                // The first sync runs on the server: its answer comes in a moment.
                setTimeout(() => view.redraw(), 2500);
              } catch (e) {
                view.say("code", (e as Error).message);
              }
            },
          },
        });
      }
      if (s.error) rows.push(note(s.error));
      return rows;
    }
    const rows: Row[] = [
      info("Paired with", s.tv),
      info("Last synced", s.busy ? "Syncing now…" : s.error ? s.error : s.synced ? when(s.synced) : "Not yet"),
      item("Sync now", "Swap what changed with the TV now", async (view) => {
        view.say("Sync now", "Syncing…");
        try {
          const r = await shellApi.syncNow();
          view.say("Sync now", r.error || "Done");
          await afterSync();
          view.redraw();
        } catch (e) {
          view.say("Sync now", (e as Error).message);
        }
      }),
      header("What syncs"),
      ...(Object.keys(KIND_NAMES) as SyncKind[]).map(
        (k): Row => ({
          kind: "switch",
          id: "kind:" + k,
          title: KIND_NAMES[k][0],
          value: KIND_NAMES[k][1],
          on: s.kinds[k],
          ok: async (view) => {
            await shellApi.setKind(k, !s.kinds[k]).catch(() => undefined);
            view.redraw();
          },
        }),
      ),
    ];
    if (s.offByRemove && !s.kinds.playlists) rows.push(note("Playlists was switched off by Remove everything: switch it on to have the family's playlists here again."));
    if (s.kinds.playlists && s.playlists.length) {
      rows.push(header("The family's playlists"));
      for (const p of s.playlists) {
        rows.push(
          item(p.name || p.host, `${p.kind === "xtream" ? "Xtream Codes" : "M3U playlist"} · ${p.host}${p.inUse ? " · in use here" : ""}`, async (view) => {
            if (p.inUse) return;
            const yes = await ask({ title: `Use ${p.name || p.host}?`, body: "Homefield signs in with it on this computer, in place of the playlist it has now.", yes: "Use it" });
            if (!yes) return;
            view.say(p.name || p.host, "Signing in…");
            try {
              live.stop();
              store.status = await shellApi.usePlaylist(p.key);
              store.reset();
              forgetGuide();
              homeCache.forget();
              store.ensure().catch(() => undefined);
              view.redraw();
            } catch (e) {
              view.say(p.name || p.host, (e as Error).message);
            }
          }),
        );
      }
    }
    rows.push(
      item("Forget this TV", "Sync stops; what is here stays", async (view) => {
        const yes = await ask({ title: `Forget ${s.tv}?`, body: "This computer stops syncing with it. Your favourites and settings stay as they are here.", yes: "Forget it", danger: true });
        if (!yes) return;
        await shellApi.unpair().catch(() => undefined);
        view.redraw();
      }, { danger: true }),
    );
    return rows;
  },
};

/** After a sync changed things here: the settings and favourites read again. */
async function afterSync(): Promise<void> {
  await values.load().catch(() => undefined);
  try {
    store.prefs = await api.prefs();
    store.emit();
  } catch {
    // the server is busy: the next minute's look
  }
}

const homePage: Page = {
  id: "look.home",
  title: "Home",
  about: "Trailers on Home, Movies and TV Shows.",
  rows: () => [
    toggle("home.trailers", "Trailers", () => "Rest on a poster and its trailer plays in it"),
    toggle("home.trailerSound", "Sound", (on) => (on ? "The trailers play with their sound" : "The trailers play muted")),
    toggle("home.trailerBlur", "Blur behind trailer", (on) => (on ? "On a title's page, the page blurs behind its trailer" : "On a title's page, the page stays sharp")),
    note("When the remote rests on a poster for a moment, its trailer plays inside it, and the poster comes back as you move on."),
  ],
};

const whatsNewPage: Page = {
  id: "about.whatsnew",
  title: "What's new",
  about: "Each version's notes, the latest first.",
  rows: () => RELEASES.flatMap((r) => [header(`Homefield ${r.version}`), ...r.notes.map(note)]),
};

function keysHelp(): string {
  const k = (a: RemoteAction) => keysOf(a).filter((x) => !(x in FIXED_KEYS)).map(keyName).join(" or ");
  return (
    `Arrows move · Enter is OK · Esc is Back · ${k("chup")} / ${k("chdown")} change channel · ${k("last")} last channel · ${k("info")} information · ` +
    `${k("fav")} favourite · ${k("menu")} menu · ${k("board")} scoreboard · ${k("pip")} picture-in-picture · ${k("mute")} mute · ${k("guide")} guide · ` +
    `${k("search")} search · digits tune a number`
  );
}

export const SETTINGS_SECTIONS: Section[] = [
  {
    id: "general",
    name: "General",
    icon: "",
    page: {
      id: "general",
      title: "General",
      about: "How Homefield starts and sounds, your data, and Sync.",
      async rows() {
        const sync = await shellApi.sync().catch(() => null);
        const last = lastBackup();
        return [
          pick("general.startOn", "Start on", START_NAMES, "The screen Homefield opens on."),
          toggle("general.buttonSounds", "Button sounds", () => "A click as OK is pressed, a sound as Back is"),
          item("Back up data", last ? "Last: " + when(last) : "Your favourites, recent channels and settings, in a file", (view) => backUp(view), { id: "backup" }),
          pageRow("Restore data", "From a file made by Back up data", restorePage),
          pageRow("Sync", syncWords(sync), syncPage),
          item("Remove everything", "Your provider's login, favourites and recent channels, from this computer only", (view) => removeEverything(view), {
            id: "remove",
            danger: true,
          }),
        ];
      },
    },
  },
  {
    id: "playlists",
    name: "Playlists",
    icon: ICONS.list,
    page: {
      id: "playlists",
      title: "Playlists",
      about: "The TV service Homefield is signed in to. Its login stays on this computer.",
      async rows() {
        const s = await store.refreshStatus().catch(() => store.status);
        return [
          info("Signed in to", s?.source?.describe ?? "Nothing yet"),
          info("Channels", s?.error ? s.error : `${(s?.channels ?? 0).toLocaleString()} channels in ${store.groups.length} groups`),
          info("Guide", guideLine(s)),
          livePlaylistsRow(),
          ...(await vodPlaylistsRows()),
          item("Reload channels and guide", "Read your playlist and its guide again now", (view) => reloadAll(view, "reload"), { id: "reload" }),
          item("Change provider", "Sign in with another playlist or Xtream Codes login", () => {
            location.hash = "#/signin";
          }),
          item("Sign out", "Your provider's login goes from this computer", async () => {
            if (!(await ask({ title: "Sign out?", body: "Your provider's login goes from this computer. Favourites and settings stay.", yes: "Sign out", danger: true }))) return;
            live.stop();
            store.status = await api.signOut();
            store.reset();
            forgetGuide();
            homeCache.forget();
            location.hash = "#/signin";
          }, { danger: true }),
        ];
      },
    },
  },
  LIVE_SECTIONS.epg,
  {
    id: "appearance",
    name: "Appearance",
    icon: ICONS.star,
    page: {
      id: "appearance",
      title: "Appearance",
      about: "How Homefield looks, and how much it moves.",
      rows: async () => [
        pick("look.times", "Programme times", TIMES_NAMES),
        toggle("look.clock", "Clock", (on) => (on ? "The time at the top right" : "Not shown")),
        toggle("look.progress", "Progress bars", (on) => (on ? "How far through a programme is, on Home and in the guide" : "Not shown")),
        pick("look.motion", "Performance", MOTION_NAMES, "Light: nothing glides or grows, for a slower computer."),
        pick("look.posters", "Posters", POSTER_NAMES, "How films and shows are shown. Shared with your TV when Sync is on."),
        toggle("look.whatsNew", "What's new after updates", (on) => (on ? "A card with the new version's notes, once" : "Not shown")),
        pageRow("Home", !values.bool("home.trailers") ? "Trailers off" : values.bool("home.trailerSound") ? "Trailers on, with sound" : "Trailers on, muted", homePage),
        ...(await liveAppearanceRows()),
      ],
    },
  },
  LIVE_SECTIONS.channels,
  {
    id: "playback",
    name: "Playback",
    icon: ICONS.play,
    page: {
      id: "playback",
      title: "Playback",
      about: "How channels play.",
      rows: () => [
        {
          kind: "switch",
          id: "hls",
          title: "Play HLS first",
          value: "When a channel offers both, its HLS stream before MPEG-TS",
          on: store.prefs.preferHls,
          ok: async (view) => {
            store.prefs = await api.savePrefs({ preferHls: !store.prefs.preferHls });
            view.redraw();
          },
        },
        pick("play.infoStays", "Information panel stays for", INFO_NAMES, "How long the channel's banner stays when you change channel."),
      ],
    },
  },
  {
    id: "remote",
    name: "Remote control",
    icon: ICONS.remote,
    page: {
      id: "remote",
      title: "Remote control",
      about: "The keyboard's keys for the remote's buttons.",
      rows: () => [
        toggle("remote.reverse", "Channel up and down reversed", (on) => (on ? "Channel up goes down the list" : "Channel up goes up the list")),
        header("Keys"),
        ...REMOTE_ACTIONS.map(
          (a): Row => ({ kind: "item", id: "key:" + a, title: ACTION_NAMES[a], value: keysOf(a).map(keyName).join(", "), ok: (view) => view.capture(a) }),
        ),
        item("Reset keys", "Every button back to the keys it comes with", async (view) => {
          for (const a of REMOTE_ACTIONS) await values.set(`remote.key.${a}`, "");
          view.say("Reset keys", "Done");
        }),
        note("OK on a button, then press the key for it. The arrows, Enter and Esc always move, press OK and go back, so the remote can't be lost; digits tune a channel's number."),
      ],
    },
  },
  LIVE_SECTIONS.parental,
  LIVE_SECTIONS.profiles,
  // Other: Live TV's (Reminders ›, Recording ›), then Movies and TV Shows' (VOD ›, Subtitles ›), as the TV has them.
  {
    ...LIVE_SECTIONS.other,
    page: {
      ...LIVE_SECTIONS.other.page,
      about: "Reminders, recording, films and subtitles.",
      rows: async () => [...(await LIVE_SECTIONS.other.page.rows()), ...(await vodOtherRows())],
    },
  },
  {
    id: "data",
    name: "Data and cache",
    icon: ICONS.data,
    page: {
      id: "data",
      title: "Data and cache",
      about: "What Homefield keeps on this computer.",
      async rows() {
        const a: AboutInfo | null = await shellApi.about().catch(() => null);
        const files = a ? Object.entries(a.files).map(([n, b]) => `${n} ${size(b)}`).join(" · ") : "";
        return [
          info("Data folder", a?.dataDir ?? ""),
          info("Kept there", files || "Nothing yet"),
          item("Clear guide cache and read again", "The guide read from your provider again", async (view) => {
            view.say("guide", "Reading the guide again…");
            try {
              await shellApi.clearGuide();
              forgetGuide();
              const s = await guideRead();
              await store.refreshNowNext();
              view.say("guide", s?.guide.error || `Read again: ${(s?.guide.programmes ?? 0).toLocaleString()} programmes`);
            } catch (e) {
              view.say("guide", (e as Error).message);
            }
          }, { id: "guide" }),
          item("Reload channels and guide", "Read your playlist and its guide again now", (view) => reloadAll(view, "reload"), { id: "reload" }),
          item("Forget Home's saved copy", "Home is kept in this browser so it opens at once", (view) => {
            homeCache.forget();
            view.say("home", "Forgotten: Home starts from the server next time");
          }, { id: "home" }),
          note("Your provider's login is in the data folder's config.json, which only you can read. It is never shown here, put in a backup or sent to the page."),
        ];
      },
    },
  },
  {
    id: "about",
    name: "About",
    icon: ICONS.about,
    page: {
      id: "about",
      title: "About",
      about: "Homefield for web browsers and the Mac.",
      async rows() {
        const a = await shellApi.about().catch(() => null);
        return [
          info("Version", `Homefield ${a?.version || LATEST}`),
          pageRow("What's new", `The notes of each version, ${LATEST} first`, whatsNewPage),
          header("Keys"),
          note(keysHelp()),
          header("Privacy"),
          note(
            "Your provider's login stays on this computer, in Homefield's own folder: never in a backup, never sent to the page. " +
              "Sync talks only to the TV you paired, on your home network. Nothing is sent anywhere else.",
          ),
        ];
      },
    },
  },
];

// ---- the panel ------------------------------------------------------------------------------------------------------

/** Every page by its id, sub-pages found from their rows as they are drawn. */
const known = new Map<string, Page>();
/** The row a link left from (another screen opened from Settings): Back from that screen comes back onto it. */
let leftFrom: { section: string; page: string; row: string } | null = null;

class SettingsView implements PageHost {
  readonly el: HTMLElement;
  private sectionsEl: HTMLElement;
  private sectionEls: HTMLElement[] = [];
  private pageEl: HTMLElement;
  private whereEl: HTMLElement;
  private titleEl: HTMLElement;
  private aboutEl: HTMLElement;
  private rowsEl: HTMLElement;
  private section = 0;
  /** The pages beside the sections: the section's, then those opened from it. */
  private stack: Page[] = [];
  private rows: Row[] = [];
  private rowEls: HTMLElement[] = [];
  /** Where the remote was on each page (its row's id), and words said on rows. */
  private at = new Map<string, string>();
  private said = new Map<string, string>();
  private typed = new Map<string, string>();
  private drawing = 0;
  private capturing: ((e: KeyboardEvent) => void) | null = null;
  private off: () => void;
  /** The page on top's own changes listened to (Page.on). */
  private listening: Page | null = null;
  private stopListening: (() => void) | null = null;

  constructor(root: HTMLElement) {
    const nav = h("nav.st-sections", { "aria-label": "Settings" });
    this.sectionsEl = nav;
    nav.append(h("div.st-brand", null, h("span.brand-mark", null, "H"), h("span", null, "Settings")));
    SETTINGS_SECTIONS.forEach((s, i) => {
      const b = h(
        "button.st-section" + (s.name.length > 18 ? ".long" : ""),
        { type: "button", "data-nav": "", "data-section": s.id, onclick: () => this.pickSection(i, true) },
        s.icon ? glyph(s.icon) : icon("cog", 24),
        h("span", null, s.name),
      );
      b.addEventListener("focus", () => this.pickSection(i, false));
      this.sectionEls.push(b);
      nav.append(b);
    });
    this.whereEl = h("div.st-where");
    this.titleEl = h("h1.st-title");
    this.aboutEl = h("p.st-about");
    // Focusable itself for a page with nothing to choose (notes only): the remote is on the page, Up and Down scroll it.
    this.rowsEl = h("div.st-rows", { role: "list", tabindex: -1 });
    this.pageEl = h("section.st-page", null, h("div.st-head", null, this.whereEl, this.titleEl, this.aboutEl), this.rowsEl);
    this.el = h("div.shell-ground.st", null, h("div.shell-frame"), h("div.st-panel", null, nav, this.pageEl));
    root.append(this.el);
    // A setting changed (here, by a restore or a sync): the page's values drawn again (not for the shell's own notes).
    this.off = values.on((k) => {
      if (!k?.startsWith("shell.")) this.redraw();
    });
  }

  unmount(): void {
    this.off();
    this.stopListening?.();
    this.stopCapture();
  }

  /** Opens on a section (and a page under it, by its id). */
  async start(sectionId: string | undefined, pageId: string | undefined): Promise<void> {
    const i = Math.max(0, SETTINGS_SECTIONS.findIndex((s) => s.id === sectionId));
    this.section = i;
    this.stack = [SETTINGS_SECTIONS[i].page];
    this.sectionEls.forEach((el, j) => el.classList.toggle("on", j === i));
    // Back from a screen a link opened: onto the link's row again.
    const back = leftFrom && leftFrom.section === SETTINGS_SECTIONS[i].id && (leftFrom.page === (pageId ?? SETTINGS_SECTIONS[i].page.id)) ? leftFrom : null;
    leftFrom = null;
    await this.draw();
    const sub = pageId && (known.get(pageId) ?? this.rows.find((r) => r.page?.id === pageId)?.page);
    if (sub) {
      this.stack.push(sub);
      await this.draw("in");
    }
    if (sub || back) {
      // The remote on the page (never on the sections: that would show the section's own page).
      const named = back ? this.rowEls.find((el) => el.dataset.rowId === back.row) : undefined;
      const first = (named && this.target(named)) ?? this.rowEls.map((el) => this.target(el)).find((x) => x) ?? this.rowsEl;
      first.setAttribute("data-autofocus", "");
    } else this.sectionEls[i].setAttribute("data-autofocus", "");
  }

  private address(): void {
    const parts = ["#/settings", SETTINGS_SECTIONS[this.section].id];
    if (this.stack.length > 1) parts.push(encodeURIComponent(this.stack[this.stack.length - 1].id));
    const hash = parts.join("/");
    if (location.hash !== hash) history.replaceState(history.state, "", hash);
  }

  /** The remote on a section (focusIt: put it there): its page beside the sections. */
  private pickSection(i: number, focusIt: boolean): void {
    if (focusIt) this.sectionEls[i].focus({ preventScroll: true });
    // In a short window the column scrolls to the section the remote is on.
    this.sectionEls[i].scrollIntoView({ block: "nearest" });
    if (i === this.section && this.stack.length === 1) return;
    this.section = i;
    this.sectionEls.forEach((el, j) => el.classList.toggle("on", j === i));
    this.stack = [SETTINGS_SECTIONS[i].page];
    this.said.clear();
    this.draw();
  }

  /** The page on top drawn (again), the remote kept on its row (or put on the row focus names, given). */
  private async draw(slide?: "in" | "back", focus?: (rows: Row[]) => string | null): Promise<void> {
    const token = ++this.drawing;
    const p = this.stack[this.stack.length - 1];
    if (this.listening !== p) {
      this.stopListening?.();
      this.listening = p;
      this.stopListening = p.on ? p.on(() => this.redraw()) : null;
    }
    const rows = await (async () => p.rows())().catch((e): Row[] => [note((e as Error).message)]);
    if (token !== this.drawing) return;
    // The remote was on this page and nothing has it now (a PIN pad over it closed while its row was drawn again):
    // it comes back to its row.
    const active = document.activeElement;
    const lost = (!active || active === document.body) && this.at.has(p.id) && !document.querySelector("[data-nav-scope]");
    const hadFocus = this.pageEl.contains(active) || lost;
    const focusedId = hadFocus ? this.rowIdOf(document.activeElement) : null;
    // What was being typed stays.
    for (const el of this.rowsEl.querySelectorAll<HTMLInputElement>("input[data-row]")) if (el.type !== "password") this.typed.set(el.dataset.row!, el.value);
    this.rows = rows;
    for (const r of rows) if (r.page) known.set(r.page.id, r.page);
    this.whereEl.textContent = ["Settings", ...this.stack.slice(0, -1).map((x) => x.title)].join(" › ");
    this.titleEl.textContent = p.title;
    this.aboutEl.textContent = p.about ?? "";
    this.aboutEl.hidden = !p.about;
    this.rowEls = rows.map((r, i) => this.rowEl(r, i));
    this.rowsEl.replaceChildren(...this.rowEls);
    if (slide) {
      this.pageEl.classList.remove("slide-in", "slide-back");
      void this.pageEl.offsetWidth;
      this.pageEl.classList.add(slide === "in" ? "slide-in" : "slide-back");
    }
    this.address();
    if (focus) this.focusRow(focus(rows));
    else if (hadFocus) this.focusRow(focusedId ?? this.at.get(p.id) ?? null);
  }

  redraw(): void {
    this.draw();
  }

  private idOf(r: Row): string {
    return r.id ?? r.title;
  }

  private rowIdOf(el: Element | null): string | null {
    const row = el?.closest<HTMLElement>("[data-row-id]");
    return row?.dataset.rowId ?? null;
  }

  private rowEl(r: Row, i: number): HTMLElement {
    const id = this.idOf(r);
    const value = this.said.get(id) ?? r.value ?? "";
    if (r.kind === "header") return h("h2.st-header", null, r.title);
    if (r.kind === "note") return h("p.st-note", null, r.title);
    if (r.kind === "field") {
      const secret = r.field!.mode === "secret";
      const input = h("input.st-input", {
        "data-nav": "",
        "data-row": id,
        type: secret ? "password" : "text",
        placeholder: r.field!.placeholder,
        inputmode: r.field!.mode === "numeric" ? "numeric" : r.field!.mode === "url" ? "url" : "text",
        maxlength: String(r.field!.max ?? 200),
        // A key is no password of the browser's to offer or keep.
        autocomplete: secret ? "new-password" : "off",
        spellcheck: "false",
        "aria-label": r.title,
      }) as HTMLInputElement;
      input.value = secret ? "" : (this.typed.get(id) ?? r.field!.initial ?? "");
      input.addEventListener("focus", () => this.at.set(this.stack[this.stack.length - 1].id, id));
      return h(
        "div.st-row.st-field",
        { "data-row-id": id, "data-i": i, onclick: () => input.focus() },
        h("span.st-words", null, h("b", null, r.title), h("span.st-value", null, value)),
        input,
        h("button.st-go", { type: "button", tabindex: -1, onclick: () => this.ok(i) }, "OK"),
      );
    }
    const el = h(
      "div.st-row.is-" + r.kind + (r.danger ? ".danger" : ""),
      {
        "data-nav": "",
        "data-row-id": id,
        "data-i": i,
        tabindex: -1,
        role: r.kind === "switch" ? "switch" : r.kind === "radio" ? "radio" : r.kind === "link" ? "link" : "button",
        "aria-checked": r.kind === "switch" || r.kind === "radio" ? String(!!r.on) : undefined,
        onclick: () => {
          el.focus({ preventScroll: true });
          this.ok(i);
        },
      },
      h("span.st-words", null, h("b", null, r.title), value ? h("span.st-value", null, value) : null),
      r.kind === "switch" ? h("span.st-switch" + (r.on ? ".on" : "")) : null,
      r.kind === "radio" && r.on ? h("span.st-tick", { "aria-hidden": "true" }) : null,
      r.kind === "page" || r.kind === "pick" || r.kind === "link" ? h("span.st-more", { "aria-hidden": "true" }, "›") : null,
    );
    el.addEventListener("focus", () => this.at.set(this.stack[this.stack.length - 1].id, id));
    return el;
  }

  /** What takes the remote on a row: its field's input, or the row when it can be chosen (null: a header, a note). */
  private target(row: HTMLElement): HTMLElement | null {
    if (row.classList.contains("st-field")) return row.querySelector<HTMLElement>("input");
    return row.hasAttribute("data-nav") ? row : null;
  }

  /** The row with this id (else the page's first that can be chosen; else the page itself) given the remote. */
  private focusRow(id: string | null): void {
    const named = id ? this.rowEls.find((x) => x.dataset.rowId === id) : undefined;
    const target = (named && this.target(named)) ?? this.rowEls.map((el) => this.target(el)).find((x) => x);
    if (target) this.reveal(target);
    else {
      this.rowsEl.focus({ preventScroll: true });
      this.rowsEl.scrollTop = 0;
    }
  }

  private reveal(target: HTMLElement): void {
    target.focus({ preventScroll: true });
    const row = target.closest<HTMLElement>(".st-row") ?? target;
    // With the section's name over it when it is the first under one.
    const prev = row.previousElementSibling;
    if (prev?.classList.contains("st-header")) prev.scrollIntoView({ block: "nearest" });
    row.scrollIntoView({ block: "nearest" });
  }

  /** Into the page from the sections: the remote on the row it was on, else the first. */
  private enter(): void {
    const p = this.stack[this.stack.length - 1];
    this.focusRow(this.at.get(p.id) ?? null);
  }

  open(p: Page): void {
    this.stack.push(p);
    this.said.clear();
    // Where the remote was on it before; a choice's page on the one in use.
    const was = this.at.get(p.id) ?? null;
    this.draw("in", (rows) => was ?? (p.id.startsWith("pick:") ? rows.find((r) => r.on)?.id ?? null : null));
  }

  back(): void {
    if (this.stack.length > 1) {
      const left = this.stack.pop()!;
      this.said.clear();
      // Back on the row it was opened from.
      const was = this.at.get(this.stack[this.stack.length - 1].id) ?? null;
      this.draw("back", (rows) => {
        const from = rows.find((r) => r.page?.id === left.id);
        return from ? this.idOf(from) : was;
      });
    } else this.sectionEls[this.section].focus({ preventScroll: true });
  }

  say(id: string, words: string): void {
    this.said.set(id, words);
    const row = this.rowEls.find((el) => el.dataset.rowId === id);
    if (!row) return;
    let v = row.querySelector(".st-value");
    if (!v) {
      v = h("span.st-value");
      row.querySelector(".st-words")?.append(v);
    }
    v.textContent = words;
  }

  /** A page with nothing to choose: Up and Down scroll it. */
  private scroll(dir: number): void {
    this.rowsEl.scrollBy({ top: dir * this.rowsEl.clientHeight * 0.4, behavior: document.body.classList.contains("light") ? "auto" : "smooth" });
  }

  private ok(i: number): void {
    const r = this.rows[i];
    if (!r) return;
    if (r.page) return this.open(r.page);
    if (r.href) {
      leftFrom = { section: SETTINGS_SECTIONS[this.section].id, page: this.stack[this.stack.length - 1].id, row: this.idOf(r) };
      router.openFrom(r.href);
      return;
    }
    if (r.kind === "field") {
      const input = this.rowEls[i].querySelector("input");
      r.field!.submit(input?.value ?? "", this);
      return;
    }
    r.ok?.(this);
  }

  /** The next key pressed becomes the action's own (the arrows, Enter, Esc and digits refused; Esc stops). */
  capture(action: RemoteAction): void {
    this.stopCapture();
    const id = "key:" + action;
    this.say(id, "Press a key for " + ACTION_NAMES[action] + "…  (Esc: keep the keys it has)");
    this.rowEls.find((el) => el.dataset.rowId === id)?.classList.add("capturing");
    const take = (e: KeyboardEvent) => {
      if (["Shift", "Control", "Alt", "Meta", "CapsLock", "Fn"].includes(e.key)) return;
      e.preventDefault();
      e.stopImmediatePropagation();
      if (e.key === "Escape") return this.stopCapture(id, keysOf(action).map(keyName).join(", "));
      if (e.key in FIXED_KEYS || /^[0-9]$/.test(e.key) || e.ctrlKey || e.metaKey || e.altKey) {
        this.say(id, `${keyName(e.key)} stays as it is. Press another key, or Esc`);
        return;
      }
      const k = e.key.length === 1 ? e.key.toLowerCase() : e.key;
      this.stopCapture();
      // The row shows its keys again (drawn as the settings change below).
      this.said.delete(id);
      // The key is this button's now: taken from any other button that had it as its own.
      const sets: Array<Promise<void>> = [];
      for (const a of REMOTE_ACTIONS) {
        if (a === action) continue;
        const own = values.str(`remote.key.${a}`).split("\u0001").filter(Boolean);
        if (own.includes(k)) sets.push(values.set(`remote.key.${a}`, joinKeys(own.filter((x) => x !== k))));
      }
      sets.push(values.set(`remote.key.${action}`, joinKeys([k])));
      Promise.all(sets).then(() => this.focusRow(id));
    };
    this.capturing = take;
    window.addEventListener("keydown", take, true);
  }

  private stopCapture(id?: string, words?: string): void {
    if (this.capturing) window.removeEventListener("keydown", this.capturing, true);
    this.capturing = null;
    for (const el of this.rowEls) el.classList.remove("capturing");
    if (id && words !== undefined) this.say(id, words);
  }

  key(k: RemoteKey): boolean {
    if (cardOpen() || this.capturing) return true;
    const a = document.activeElement;
    if (router.bar.has(a)) {
      // Down from the top bar: onto the sections, on the one shown.
      if (k === "down") {
        this.sectionEls[this.section].focus({ preventScroll: true });
        return true;
      }
      return false;
    }
    if (this.sectionsEl.contains(a)) {
      switch (k) {
        case "up":
          if (this.section > 0) this.pickSection(this.section - 1, true);
          else focusNav(router.bar.item("settings"));
          return true;
        case "down":
          if (this.section < SETTINGS_SECTIONS.length - 1) this.pickSection(this.section + 1, true);
          return true;
        case "right":
        case "ok":
          this.enter();
          return true;
        case "left":
          return true;
        default:
          return false;
      }
    }
    if (this.pageEl.contains(a)) {
      const i = Number((a as HTMLElement).closest<HTMLElement>("[data-i]")?.dataset.i ?? -1);
      switch (k) {
        case "up":
        case "down": {
          const dir = k === "down" ? 1 : -1;
          if (a === this.rowsEl) {
            this.scroll(dir);
            return true;
          }
          for (let j = i + dir; j >= 0 && j < this.rowEls.length; j += dir) {
            const target = this.target(this.rowEls[j]);
            if (target) {
              this.reveal(target);
              break;
            }
          }
          return true;
        }
        case "left":
        case "back":
          this.back();
          return true;
        case "right":
          return !isTextField(a);
        case "ok":
          if (i >= 0) this.ok(i);
          return true;
        default:
          return false;
      }
    }
    return false;
  }
}

export const settings: ScreenDef = {
  tab: "settings",
  async mount(root, params) {
    const view = new SettingsView(root);
    await view.start(params[0], params[1] ? decodeURIComponent(params[1]) : undefined);
    return { onKey: (k) => view.key(k), unmount: () => view.unmount() };
  },
};
