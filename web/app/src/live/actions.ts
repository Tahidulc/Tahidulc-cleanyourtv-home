/**
 * What the family can do with a programme or a channel, from the guide, the channel list and the player (the TV
 * app's guide and info menus, M or the context-menu key): watch it, start it over or play it from the archive, be
 * reminded of it, record it, change its picture; a channel's quality, name, lock, hiding and merging.
 */

import type { ChannelInfo, Programme } from "../../../shared/types";
import { store } from "../data/store";
import { live } from "../player/live";
import { day, range, time } from "../ui/time";
import { liveApi, liveData, refreshChannels } from "./api";
import { ask, menu, MenuItem, pick, prompt, toast } from "./layer";
import { changePicture } from "./pictures";
import { withPin } from "./pin";
import { askToNotify } from "./reminders";

const DAY = 86_400_000;
const enc = encodeURIComponent;

interface From {
  /** The group the channel was listed in (CH+ and CH− go through it). */
  group?: string;
  /** Something shown changed (a picture, a mark): redraw. */
  changed?: () => void;
  /** Asked from the player, the channel already on screen (no Watch live). */
  playing?: boolean;
  /** More rows the caller adds at the end (the player's scoreboard settings). */
  extra?: MenuItem[];
}

/** Whether the provider's archive keeps this programme: it has begun, and is no older than the channel's archive. */
export function inArchive(c: ChannelInfo, p: Programme, now = Date.now()): boolean {
  return c.archiveDays > 0 && p.start <= now && p.start >= now - c.archiveDays * DAY;
}

export function watch(c: ChannelInfo, group?: string): void {
  location.hash = `#/watch/${enc(c.key)}${group ? "/" + enc(group) : ""}`;
}

/** The programme from the provider's archive, from its start. */
export function replay(c: ChannelInfo, p: Programme): void {
  location.hash = `#/replay/c/${enc(c.key)}/${p.start}`;
}

export function archive(c: ChannelInfo): void {
  location.hash = `#/archive/${enc(c.key)}`;
}

export async function remind(c: ChannelInfo, p: Programme): Promise<void> {
  liveData.set({ reminders: await liveApi.remind(c.key, p.start) });
  askToNotify();
  toast(`We'll remind you at ${time(p.start - 60_000)}`);
}

export async function record(c: ChannelInfo, p: Programme): Promise<void> {
  liveData.set({ recordings: await liveApi.record({ key: c.key, start: p.start, end: p.stop, title: p.title, desc: p.desc }) });
  toast(p.start <= Date.now() ? `Recording ${p.title || c.name}` : `${p.title || c.name} will be recorded`);
}

/** What is on now recorded (the next hour when the guide has nothing). */
export function recordNow(c: ChannelInfo): Promise<void> {
  const t = Date.now();
  return record(c, store.now(c.key) ?? { start: t, stop: t + 3600_000, title: c.name, desc: "", icon: "", category: "" });
}

async function stopRecording(id: string, scheduled: boolean): Promise<void> {
  liveData.set({ recordings: await liveApi.stopRecording(id) });
  toast(scheduled ? "Recording cancelled" : "Recording stopped");
}

/** A programme's menu (the guide's M, OK on one still to come, the player's menu). */
export function programmeMenu(c: ChannelInfo, p: Programme | null, o: From = {}): void {
  if (!p) return channelMenu(c, o);
  const now = Date.now();
  const onNow = p.start <= now && p.stop > now;
  const items: MenuItem[] = [];
  if (onNow && !o.playing) items.push({ label: "Watch live", run: () => watch(c, o.group) });
  if (inArchive(c, p, now)) items.push({ label: onNow ? "Start over" : "Play from the archive", detail: "Catch-up", run: () => replay(c, p) });
  if (!liveData.kids) {
    if (p.start > now) {
      const r = liveData.reminder(c.key, p.start);
      items.push(
        r
          ? { label: "Cancel the reminder", run: async () => (liveData.set({ reminders: await liveApi.forget(r.id) }), toast("Reminder cancelled")) }
          : { label: "Remind me", detail: `At ${time(p.start - 60_000)}`, run: () => remind(c, p) },
      );
    }
    if (p.stop > now) {
      const rec = liveData.recording(c.key, p.start);
      if (!rec) items.push({ label: "Record", detail: onNow ? "From now to its end" : range(p.start, p.stop), run: () => record(c, p) });
      else if (rec.state === "ready") items.push({ label: "Play the recording", run: () => (location.hash = `#/replay/r/${enc(rec.id)}`) });
      else items.push({ label: rec.state === "recording" ? "Stop recording" : "Cancel the recording", danger: true, run: () => stopRecording(rec.id, rec.state === "scheduled") });
    }
    if (c.archiveDays > 0) items.push({ label: "Programme archive", detail: `${c.archiveDays} day${c.archiveDays === 1 ? "" : "s"}`, run: () => archive(c) });
    items.push({ label: "Change picture", run: () => changePicture(c.key, p, o.changed) });
    items.push({ label: "Channel options", run: () => channelMenu(c, o) });
  }
  if (o.extra) items.push(...o.extra);
  if (!items.length && !o.playing) items.push({ label: "Watch", run: () => watch(c, o.group) });
  if (!items.length) return;
  menu(p.title || c.name, items, `${c.name} · ${day(p.start)} · ${range(p.start, p.stop)}`);
}

/** A channel's menu (the channel list's M, the guide's on a channel with no guide). */
export function channelMenu(c: ChannelInfo, o: From = {}): void {
  const items: MenuItem[] = [{ label: "Watch", run: () => watch(c, o.group) }];
  if (c.archiveDays > 0) items.push({ label: "Programme archive", detail: `${c.archiveDays} day${c.archiveDays === 1 ? "" : "s"}`, run: () => archive(c) });
  if (!liveData.kids) {
    items.push({ label: store.isFavourite(c.key) ? "Remove from favourites" : "Add to favourites", run: () => store.toggleFavourite(c.key) });
    items.push({ label: "Record now", detail: store.now(c.key) ? "What is on, to its end" : "The next hour", run: () => recordNow(c) });
    if (c.versions && c.versions.length > 1) {
      const playing = c.versions.find((v) => v.key === (c.stream ?? c.key));
      items.push({ label: "Quality", detail: playing?.label, run: () => qualityMenu(c) });
    }
    items.push({ label: "Rename", run: () => renameChannel(c) });
    items.push({ label: "Hide this channel", run: () => hideChannel(c) });
    items.push({ label: "Merge into another channel", detail: "Its stream stands in when the other's drops", run: () => mergeChannel(c) });
    if (liveData.parental.hasPin) {
      const locked = liveData.parental.channels.includes(c.key);
      items.push({ label: locked ? "Unlock this channel" : "Lock with the PIN", run: () => lockChannel(c, !locked) });
    }
    items.push({ label: "Edit channels", run: () => (location.hash = "#/edit") });
  }
  if (o.extra) items.push(...o.extra);
  menu(c.name, items, `${c.number} · ${c.group}`);
}

async function afterEdit(c: ChannelInfo): Promise<void> {
  await refreshChannels();
  // The channel playing changed (its version): it plays as it is now.
  const now = store.byKey.get(c.key);
  if (now && live.current?.key === c.key) live.play(now);
}

export function qualityMenu(c: ChannelInfo): void {
  const playing = c.stream ?? c.key;
  menu(
    "Quality",
    (c.versions ?? []).map((v) => ({
      label: v.label,
      on: v.key === playing,
      run: async () => {
        await liveApi.edit({ op: "quality", row: c.key, key: v.key });
        await afterEdit(c);
        toast(`${c.name} plays in ${v.label} now`);
      },
    })),
    c.name,
  );
}

export async function renameChannel(c: ChannelInfo): Promise<void> {
  const name = await prompt("Rename the channel", { value: c.name, words: "Leave it empty for the playlist's own name." });
  if (name === null) return;
  await liveApi.edit({ op: "channel", key: c.key, name });
  await afterEdit(c);
}

export async function hideChannel(c: ChannelInfo): Promise<void> {
  if (!(await ask(`Hide ${c.name}?`, "It leaves the guide and the lists. Edit channels brings it back.", "Hide"))) return;
  await liveApi.edit({ op: "channel", key: c.key, hidden: true });
  await refreshChannels();
  toast(`${c.name} is hidden`);
}

export async function mergeChannel(c: ChannelInfo): Promise<void> {
  const into = await pick(
    `Merge ${c.name} into…`,
    store.channels.filter((x) => x.key !== c.key).map((x) => ({ label: x.name, detail: `${x.number} · ${x.group}`, value: x })),
    "The channel it is the same as. It leaves the lists, and plays when that one's stream drops.",
  );
  if (!into) return;
  await liveApi.edit({ op: "merge", key: c.key, into: into.key });
  await refreshChannels();
  toast(`${c.name} is merged into ${into.name}`);
}

export async function lockChannel(c: ChannelInfo, on: boolean): Promise<void> {
  const st = await withPin(() => liveApi.changeParental({ lockChannel: { key: c.key, on } }));
  if (!st) return;
  liveData.set({ parental: st });
  await refreshChannels();
  toast(on ? `${c.name} is locked` : `${c.name} is unlocked`);
}
