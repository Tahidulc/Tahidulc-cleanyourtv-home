/**
 * The live channels as the screens list them (GET /api/channels), as the TV app's engine/Lists.java makes them, once
 * per change rather than per request: the playlists' channels with the family's edits applied (live/state.ts):
 *
 *   - one row per channel: a channel's HD/FHD/UHD versions one row (live/versions.ts), its best version the family
 *     didn't hide, the version that plays the one chosen for it (or by the Quality setting);
 *   - another playlist's copy of a channel, and a channel merged by hand into another, out of the lists, kept as that
 *     channel's backups;
 *   - hidden channels and hidden categories out; the family's own names for channels and categories; categories in
 *     their order, channels in each sorted as Channels sorting says (or the category's own manual order);
 *   - a Kids profile in use: only what it may watch; parental control: locked channels marked (or left out in hide
 *     mode) until the PIN is entered.
 *
 * Also the editor's view (every channel, hidden ones too) and the server's own look-ups (a channel's archive source,
 * its stand-ins).
 */

import type { ChannelInfo, ChannelsResponse } from "../../../shared/types";
import type { EditableChannel, EditsResponse, GroupInfo } from "../../../shared/live";
import type { Library } from "../library";
import type { Channel } from "../sources/m3u";
import { streamKind } from "../sources/m3u";
import { kidsAllows, LiveState } from "./state";
import { badge, FHD, group as versionGroups, HD, level, SD, UHD } from "./versions";

export interface Lineup {
  response: ChannelsResponse;
  /** Every channel's row key (a version → the row it shows as; a backup → the channel it backs up). */
  rowOf: Map<string, string>;
  /** Each listed row's channel keys that stand in for it (its versions, other playlists' copies, merged ones). */
  standIns: Map<string, string[]>;
  /** The listed rows by key. */
  listed: Map<string, ChannelInfo>;
  /** Each channel in several versions → its channel's keys, best first (one row per channel on). */
  versions: Map<string, string[]>;
}

const TARGET: Record<string, number> = { uhd: UHD, fhd: FHD, hd: HD, sd: SD };

/** Days of archive a channel keeps: its own, one when its playlist says it has catch-up but not for how long. */
export function archiveDays(c: Channel): number {
  if (!c.catchup && c.archiveDays <= 0) return 0;
  return Math.min(Math.max(c.archiveDays, 1), 31);
}

/** The version that plays for a row: the family's choice for it, else by the Quality setting (best by default). */
export function preferred(versions: string[], levels: Map<string, number>, choice: string | undefined, quality: string): string {
  if (choice && versions.includes(choice)) return choice;
  const target = TARGET[quality];
  if (target === undefined) return versions[0];
  // The best at or below the level asked for, else the lowest above it.
  const atOrBelow = versions.find((k) => (levels.get(k) ?? 1) <= target);
  return atOrBelow ?? versions[versions.length - 1];
}

function sortKey(name: string): string {
  return name.normalize("NFKD").replace(/[\u0300-\u036f]/g, "").toLowerCase();
}

const memo = new WeakMap<Library, { channels: Channel[]; rev: number; logos: Map<string, string>; lineup: Lineup }>();

export function lineup(lib: Library, st: LiveState): Lineup {
  const m = memo.get(lib);
  if (m && m.channels === lib.channels && m.rev === st.rev && m.logos === lib.guideLogos) return m.lineup;
  const made = make(lib, st);
  memo.set(lib, { channels: lib.channels, rev: st.rev, logos: lib.guideLogos, lineup: made });
  return made;
}

function make(lib: Library, st: LiveState): Lineup {
  const all = lib.channels;
  const e = st.edits;
  const s = e.settings;
  const place = new Map<string, number>();
  all.forEach((c, i) => place.set(c.key, i));
  const rec = (k: string) => e.records[k] ?? {};

  // Versions (one row per channel), among the channels that are no other channel's backup or merged away.
  const merges = e.merges;
  const own = all.filter((c) => !c.backupOf && !merges[c.key]);
  const vg = s.mergeVersions ? versionGroups(own) : new Map<string, string[]>();
  const levels = new Map<string, number>();
  for (const keys of new Set(vg.values())) for (const k of keys) levels.set(k, level(lib.byKey.get(k)?.name ?? ""));

  const rowOf = new Map<string, string>();
  const standIns = new Map<string, string[]>();
  const addStand = (row: string, k: string) => {
    if (row === k) return;
    const l = standIns.get(row);
    if (!l) standIns.set(row, [k]);
    else if (!l.includes(k)) l.push(k);
  };

  // The rows: a channel in one version is its own; a channel in several is its best version not hidden.
  const rows: Channel[] = [];
  const doneGroups = new Set<string[]>();
  for (const c of own) {
    const g = vg.get(c.key);
    if (!g) {
      rowOf.set(c.key, c.key);
      rows.push(c);
      continue;
    }
    if (doneGroups.has(g)) continue;
    doneGroups.add(g);
    const visible = g.find((k) => !rec(k).hidden);
    const row = lib.byKey.get(visible ?? g[0])!;
    for (const k of g) {
      rowOf.set(k, row.key);
      addStand(row.key, k);
    }
    // A row hidden only when every version is (isHidden, below).
    rows.push(row);
  }
  // Backups and channels merged by hand stand in for the row they join.
  const resolve = (k: string): string => {
    let at = k;
    for (let i = 0; i < 8; i++) {
      const into = merges[at];
      if (!into) break;
      at = into;
    }
    return rowOf.get(at) ?? at;
  };
  for (const c of all) {
    if (c.backupOf) {
      const r = resolve(c.backupOf);
      rowOf.set(c.key, r);
      addStand(r, c.key);
    } else if (merges[c.key]) {
      const r = resolve(c.key);
      rowOf.set(c.key, r);
      addStand(r, c.key);
    }
  }

  // Which rows are listed.
  const profile = st.activeProfile();
  const hiddenGroups = new Set(e.groups.hidden);
  const open = st.open();
  const isHidden = (c: Channel) => {
    const g = vg.get(c.key);
    return g ? g.every((k) => rec(k).hidden) : !!rec(c.key).hidden;
  };
  const lockedRow = (c: Channel) => {
    const g = vg.get(c.key) ?? [c.key];
    return g.some((k) => st.isLocked(k, c.group));
  };
  const listedRows = rows.filter((c) => {
    if (isHidden(c) || hiddenGroups.has(c.group)) return false;
    if (profile.kids && !kidsAllows(profile, c.key, c.group)) return false;
    if (!open && st.hideLocked && lockedRow(c)) return false;
    return true;
  });

  // Categories in the family's order (those not placed after, in the playlist's), each sorted.
  const firstSeen: string[] = [];
  const byGroup = new Map<string, Channel[]>();
  for (const c of listedRows) {
    let l = byGroup.get(c.group);
    if (!l) {
      byGroup.set(c.group, (l = []));
      firstSeen.push(c.group);
    }
    l.push(c);
  }
  const placed = e.groups.order.filter((g) => byGroup.has(g));
  const groupOrder = [...placed, ...firstSeen.filter((g) => !placed.includes(g))];
  // A name or logo of the family's own on any of a channel's versions counts: its own first, then the others' best first.
  const ownOrVersions = (c: Channel, f: "name" | "logo") => rec(c.key)[f] || (vg.get(c.key) ?? []).map((k) => rec(k)[f]).find(Boolean) || "";
  const nameOf = (c: Channel) => ownOrVersions(c, "name") || c.name;
  const numberOf = (c: Channel) => (c.number > 0 ? c.number : (place.get(c.key) ?? 0) + 1);

  const channels: ChannelInfo[] = [];
  const listed = new Map<string, ChannelInfo>();
  for (const g of groupOrder) {
    let list = byGroup.get(g)!;
    const manual = e.orders[g];
    if (manual?.length) {
      const at = new Map(manual.map((k, i) => [k, i]));
      const big = Number.MAX_SAFE_INTEGER;
      list = [...list].sort((a, b) => (at.get(a.key) ?? big) - (at.get(b.key) ?? big) || place.get(a.key)! - place.get(b.key)!);
    } else if (s.sort === "name") {
      list = [...list].sort((a, b) => sortKey(nameOf(a)).localeCompare(sortKey(nameOf(b))) || place.get(a.key)! - place.get(b.key)!);
    } else if (s.sort === "number") {
      list = [...list].sort((a, b) => numberOf(a) - numberOf(b) || place.get(a.key)! - place.get(b.key)!);
    }
    for (const c of list) {
      const info = lib.channelInfo(c, place.get(c.key) ?? 0);
      const chosenLogo = ownOrVersions(c, "logo");
      info.name = nameOf(c);
      info.group = e.groups.names[g] || g;
      info.logo = chosenLogo === "-" ? c.logo : chosenLogo || c.logo || lib.guideLogos.get(c.key) || "";
      info.playlist = c.playlist ?? "p0";
      const versions = vg.get(c.key);
      let days = archiveDays(c);
      if (versions) {
        info.versions = versions.map((k) => ({ key: k, label: badge(levels.get(k) ?? 1) || "Standard" }));
        const play = preferred(versions.filter((k) => !rec(k).hidden), levels, e.quality[versions[0]], s.quality) ?? c.key;
        if (play !== c.key) {
          const pc = lib.byKey.get(play);
          info.stream = play;
          if (pc) {
            info.kind = streamKind(pc.url);
            info.hasAlt = !!pc.altUrl;
          }
        }
      }
      const backups = standIns.get(c.key)?.filter((k) => k !== (info.stream ?? c.key));
      if (backups?.length) info.backups = backups.map((k) => ({ key: k, kind: streamKind(lib.byKey.get(k)?.url ?? "") }));
      // Catch-up: the row's own archive, else one of its stand-ins'.
      if (!days) for (const k of standIns.get(c.key) ?? []) days = Math.max(days, archiveDays(lib.byKey.get(k)!));
      info.archiveDays = days;
      if (!open && lockedRow(c)) info.locked = true;
      channels.push(info);
      listed.set(c.key, info);
    }
  }
  const groups: string[] = [];
  for (const c of channels) if (!groups.includes(c.group)) groups.push(c.group);
  return { response: { channels, groups }, rowOf, standIns, listed, versions: vg };
}

/** The channel whose archive plays a row's past programmes: its own, else a stand-in's that keeps one. */
export function archiveSource(lib: Library, st: LiveState, key: string): Channel | null {
  const c = lib.byKey.get(key);
  if (!c) return null;
  if (archiveDays(c) > 0) return c;
  const l = lineup(lib, st);
  const row = l.rowOf.get(key) ?? key;
  for (const k of [row, ...(l.standIns.get(row) ?? [])]) {
    const s = lib.byKey.get(k);
    if (s && archiveDays(s) > 0) return s;
  }
  return null;
}

/** The editor's view: every channel (hidden ones and backups too) and every category. */
export function editable(lib: Library, st: LiveState): EditsResponse {
  const e = st.edits;
  const l = lineup(lib, st);
  const counts = new Map<string, number>();
  const channels: EditableChannel[] = lib.channels
    .filter((c) => !c.backupOf)
    .map((c, i) => {
      counts.set(c.group, (counts.get(c.group) ?? 0) + 1);
      const r = e.records[c.key] ?? {};
      const row = l.rowOf.get(c.key) ?? c.key;
      return {
        key: c.key,
        name: r.name || c.name,
        original: c.name,
        group: c.group,
        logo: r.logo === "-" ? c.logo : r.logo || c.logo || lib.guideLogos.get(c.key) || "",
        number: c.number > 0 ? c.number : i + 1,
        hidden: !!r.hidden,
        locked: st.isLocked(c.key, c.group),
        mergedInto: e.merges[c.key] ?? "",
        quality: l.versions.has(c.key) ? badge(level(c.name)) || "Standard" : "",
        row,
        playlist: c.playlist ?? "p0",
      };
    });
  const seen = new Set<string>();
  for (const c of lib.channels) if (!c.backupOf) seen.add(c.group);
  const placed = new Set(e.groups.order.filter((g) => seen.has(g)));
  const order = [...placed, ...[...seen].filter((g) => !placed.has(g))];
  const hidden = new Set(e.groups.hidden);
  const locked = new Set(st.parentalState().groups);
  const groups: GroupInfo[] = order.map((g) => ({
    name: g,
    shown: e.groups.names[g] || g,
    hidden: hidden.has(g),
    locked: locked.has(g),
    channels: counts.get(g) ?? 0,
    ordered: !!e.orders[g]?.length,
  }));
  return { channels, groups, settings: { ...st.settings }, listed: l.response.channels.map((c) => c.key) };
}
