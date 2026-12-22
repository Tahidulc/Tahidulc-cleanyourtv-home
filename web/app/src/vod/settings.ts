/**
 * Movies and TV Shows' part of Settings, where the TV app has it (SettingsScreen, MoreSettings, TorBoxSettings,
 * SubtitleSettings): screens/settings.ts puts the rows below in its Playlists and Other sections.
 *
 *   Playlists › TorBox      the TorBox key (the family's own finished files as sources, and the titles only TorBox has),
 *                           whether its copies come first, Check, Remove
 *   Other › VOD             the TMDB key (posters, backdrops, logos, cast, trailers, Top 10 and Trending), whether
 *                           trailers play on title pages (this browser), Read films and shows again
 *   Other › Subtitles       the OpenSubtitles key and account (optional), the subtitles' languages, Check the login
 *
 * A key goes one way, to this computer's Homefield server (vod-keys.json in its data folder, readable by the family's
 * account alone): the page is told only whether each is set, so a field is never filled in with one, and what is typed
 * in one is never kept by the page once it is sent.
 */

import type { VodKeysInput, VodKeysStatus } from "../../../shared/vod";
import type { Page, PageHost, Row } from "../screens/settings";
import { ask } from "../ui/dialog";
import { vodApi } from "./api";
import { setTrailersOn, trailersOn } from "./trailer";

type Service = "tmdb" | "torbox" | "opensubtitles";

const note = (title: string): Row => ({ kind: "note", title });
const header = (title: string): Row => ({ kind: "header", title });

const KEYS_STAY =
  "Keys stay on this computer, in Homefield's own data folder, readable by you alone. They are never shown again, sent to this page, or logged.";

function keys(): Promise<VodKeysStatus | null> {
  return vodApi.keys(true).catch(() => null);
}

/** Keys set (or removed), the page drawn again, then the service asked whether it answers to it. */
async function setKeys(k: VodKeysInput, view: PageHost, id: string, service?: Service): Promise<void> {
  view.say(id, "Saving…");
  try {
    await vodApi.setKeys(k);
  } catch (e) {
    view.say(id, (e as Error).message);
    return;
  }
  view.redraw();
  if (service) await check(service, view, id);
}

async function check(service: Service, view: PageHost, id: string): Promise<void> {
  view.say(id, "Checking…");
  const r = await vodApi.checkKey(service).catch((e: Error) => ({ ok: false, message: e.message }));
  view.say(id, r.message);
}

/** A service's key: typed as dots, sent with OK, never shown again. */
function keyRow(id: string, title: string, set: boolean, notSet: string, send: (words: string) => VodKeysInput, service: Service): Row {
  return {
    kind: "field",
    id,
    title,
    value: set ? "Set · type a new one to replace it" : notSet,
    field: {
      placeholder: set ? "Set" : "Not set",
      mode: "secret",
      max: 400,
      submit: async (words, view) => {
        const v = words.trim();
        if (!v) return view.say(id, "Type the key first");
        await setKeys(send(v), view, id, service);
      },
    },
  };
}

function checkRow(id: string, title: string, service: Service, sayOn: string): Row {
  return { kind: "item", id, title, value: "Asks " + sayOn + " once", ok: (view) => check(service, view, id) };
}

function removeRow(id: string, title: string, what: string, k: VodKeysInput): Row {
  return {
    kind: "item",
    id,
    title,
    value: "From this computer",
    danger: true,
    ok: async (view) => {
      const yes = await ask({ title: `Remove ${what}?`, body: "Homefield forgets it on this computer. You can add it again at any time.", yes: "Remove", danger: true });
      if (yes) await setKeys(k, view, id);
    },
  };
}

// ---- Playlists › TorBox ---------------------------------------------------------------------------------------------

const torboxPage: Page = {
  id: "playlists.torbox",
  title: "TorBox",
  about: "Your own TorBox files as sources for films and episodes, and the titles only your TorBox has.",
  async rows() {
    const s = await keys();
    if (!s) return [note("Homefield's server isn't answering.")];
    const rows: Row[] = [
      keyRow("torbox.key", "TorBox key", s.torbox, "Not set: your API key from torbox.app", (v) => ({ torbox: v }), "torbox"),
      {
        kind: "switch",
        id: "torbox.first",
        title: "TorBox's copies first",
        on: s.torboxFirst,
        value: s.torboxFirst ? "Your TorBox files are offered before the playlist's copies" : "The playlist's copies come first",
        ok: async (view) => {
          await vodApi.setKeys({ torboxFirst: !s.torboxFirst }).catch((e: Error) => view.say("torbox.first", e.message));
          view.redraw();
        },
      },
    ];
    if (s.torbox) rows.push(checkRow("torbox.check", "Check the key", "torbox", "TorBox"), removeRow("torbox.remove", "Remove the key", "the TorBox key", { torbox: "" }));
    rows.push(note("A film's or an episode's own TorBox files are marked green among its sources. " + KEYS_STAY));
    return rows;
  },
};

/** Playlists' row that opens TorBox's page. */
export async function vodPlaylistsRows(): Promise<Row[]> {
  const s = await vodApi.keys().catch(() => null);
  return [{ kind: "page", id: torboxPage.id, title: "TorBox", value: s?.torbox ? "On" : "Off", page: torboxPage }];
}

// ---- Other › VOD ----------------------------------------------------------------------------------------------------

const vodPage: Page = {
  id: "other.vod",
  title: "VOD",
  about: "Movies and TV Shows: their pictures and trailers, and the films and shows read again.",
  async rows() {
    const s = await keys();
    if (!s) return [note("Homefield's server isn't answering.")];
    const rows: Row[] = [
      header("TMDB"),
      keyRow(
        "tmdb.key",
        "TMDB key",
        s.tmdb,
        "Not set: a free API key (or read access token) from themoviedb.org",
        (v) => ({ tmdb: v }),
        "tmdb",
      ),
    ];
    if (s.tmdb) rows.push(checkRow("tmdb.check", "Check the key", "tmdb", "TMDB"), removeRow("tmdb.remove", "Remove the key", "the TMDB key", { tmdb: "" }));
    rows.push(
      note("TMDB gives every film and show its posters, backdrops, logos, cast, trailers, Top 10 and Trending."),
      header("Title pages"),
      {
        kind: "switch",
        id: "vod.trailers",
        title: "Trailers play on title pages",
        on: trailersOn(),
        value: trailersOn() ? "In the poster's place, without sound, as you rest on a title (this browser)" : "Not played",
        ok: (view) => {
          setTrailersOn(!trailersOn());
          view.redraw();
        },
      },
      {
        kind: "item",
        id: "vod.reload",
        title: "Read films and shows again",
        value: "From your playlist and TorBox, now",
        ok: async (view) => {
          view.say("vod.reload", "Reading your films and shows again…");
          const b = await vodApi.reload(false).catch((e: Error) => ({ error: e.message }));
          view.say("vod.reload", b.error ? b.error : "Up to date");
        },
      },
      note(KEYS_STAY),
    );
    return rows;
  },
};

// ---- Other › Subtitles ----------------------------------------------------------------------------------------------

const subtitlesPage: Page = {
  id: "other.subtitles",
  title: "Subtitles",
  about: "Subtitles for every film and episode, from OpenSubtitles, in your languages.",
  async rows() {
    const s = await keys();
    if (!s) return [note("Homefield's server isn't answering.")];
    const rows: Row[] = [
      keyRow("os.key", "OpenSubtitles key", s.opensubtitles, "Not set: an API key from opensubtitles.com", (v) => ({ opensubtitles: v }), "opensubtitles"),
      {
        kind: "field",
        id: "os.user",
        title: "Username",
        value: s.opensubtitlesAccount ? "Your account is set · type another to replace it" : "Optional: your account allows more downloads a day",
        field: {
          placeholder: s.opensubtitlesAccount ? "Set" : "Username (optional)",
          max: 200,
          submit: async (words, view) => {
            const v = words.trim();
            if (!v) return view.say("os.user", "Type the username first");
            await setKeys({ opensubtitlesUser: v }, view, "os.user");
          },
        },
      },
      {
        kind: "field",
        id: "os.pass",
        title: "Password",
        value: s.opensubtitlesAccount ? "Set · type a new one to replace it" : "With the username, optional",
        field: {
          placeholder: s.opensubtitlesAccount ? "Set" : "Password (optional)",
          mode: "secret",
          max: 200,
          submit: async (words, view) => {
            if (!words) return view.say("os.pass", "Type the password first");
            await setKeys({ opensubtitlesPassword: words }, view, "os.pass", s.opensubtitles ? "opensubtitles" : undefined);
          },
        },
      },
      {
        kind: "field",
        id: "os.langs",
        title: "Languages",
        value: (s.subLanguages.length ? s.subLanguages.join(", ") : "None") + " · two-letter codes, your first choice first",
        field: {
          placeholder: "en, fr, es",
          initial: s.subLanguages.join(", "),
          max: 120,
          submit: async (words, view) => {
            const list = words.split(/[\s,]+/).filter(Boolean);
            await setKeys({ subLanguages: list }, view, "os.langs");
          },
        },
      },
    ];
    if (s.opensubtitles)
      rows.push(
        checkRow("os.check", "Check the login", "opensubtitles", "OpenSubtitles"),
        removeRow("os.remove", "Remove the key and account", "OpenSubtitles' key and account", { opensubtitles: "", opensubtitlesUser: "", opensubtitlesPassword: "" }),
      );
    rows.push(note("OpenSubtitles is asked in these languages, and its results come in this order. " + KEYS_STAY));
    return rows;
  },
};

/** Other's rows that open VOD's and Subtitles' pages. */
export async function vodOtherRows(): Promise<Row[]> {
  const s = await vodApi.keys().catch(() => null);
  const subs = !s ? "" : s.opensubtitles ? `OpenSubtitles ${s.opensubtitlesAccount ? "signed in" : "with your key"} · ${s.subLanguages.join(", ") || "no languages"}` : "Films and episodes: add your OpenSubtitles key";
  return [
    { kind: "page", id: vodPage.id, title: "VOD", value: !s ? "" : s.tmdb ? "TMDB's pictures and trailers" : "Movies and TV Shows: add your TMDB key", page: vodPage },
    { kind: "page", id: subtitlesPage.id, title: "Subtitles", value: subs, page: subtitlesPage },
  ];
}
