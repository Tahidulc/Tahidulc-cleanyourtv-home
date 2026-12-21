/**
 * The family's reminders, set in the guide (the TV app's engine/Reminders.java): a programme on a channel, its card
 * coming a minute before it starts and offering to switch to the channel. Kept in reminders.json (mode 600) with the
 * channel's key, name and logo and the programme's title and times, soonest first; one whose card can no longer come
 * (three minutes after its start, or after Remind again) is let go. The cards themselves are the UI's
 * (app/src/live/reminders.ts: an in-app card, and a browser or Mac notification).
 */

import type { DataDir } from "../config";
import type { Reminder } from "../../../shared/live";
import { REMIND_AGAIN_MS, REMIND_LATE_MS } from "../../../shared/live";

export const MAX = 500;

export function reminderId(key: string, start: number): string {
  return `${key}@${start}`;
}

/** The last moment its card is still shown. */
export function lastMoment(r: Reminder): number {
  return Math.max(r.start + REMIND_LATE_MS, r.again + REMIND_LATE_MS);
}

/** The ones whose card can still come, soonest first. */
export function prune(list: Reminder[], now: number): Reminder[] {
  return list.filter((r) => lastMoment(r) > now).sort((a, b) => a.start - b.start || a.key.localeCompare(b.key));
}

export class Reminders {
  private list: Reminder[];

  constructor(readonly data: DataDir, private readonly now: () => number = Date.now) {
    const raw = data.readJson<Reminder[]>("reminders.json");
    this.list = Array.isArray(raw)
      ? raw
          .filter((r) => r && typeof r.key === "string" && Number.isFinite(r.start))
          .map((r) => ({
            id: reminderId(r.key, Number(r.start)),
            key: r.key,
            channel: String(r.channel ?? ""),
            logo: String(r.logo ?? ""),
            title: String(r.title ?? ""),
            start: Number(r.start),
            end: Number(r.end) || Number(r.start),
            again: Number(r.again) || 0,
          }))
      : [];
  }

  all(): Reminder[] {
    const kept = prune(this.list, this.now());
    if (kept.length !== this.list.length) {
      this.list = kept;
      this.save();
    }
    return kept.map((r) => ({ ...r }));
  }

  private save(): void {
    this.data.writeJson("reminders.json", this.list);
  }

  add(r: Omit<Reminder, "id" | "again">): Reminder {
    if (!r.key || !Number.isFinite(r.start)) throw new Error("Choose a programme");
    if (r.start + REMIND_LATE_MS <= this.now()) throw new Error("That programme has started");
    const made: Reminder = { ...r, id: reminderId(r.key, r.start), again: 0, title: r.title.slice(0, 200) };
    this.list = prune([...this.list.filter((x) => x.id !== made.id), made], this.now()).slice(0, MAX);
    this.save();
    return made;
  }

  remove(id: string): boolean {
    const before = this.list.length;
    this.list = this.list.filter((r) => r.id !== id);
    if (this.list.length === before) return false;
    this.save();
    return true;
  }

  /** Remind again in five minutes (the card's choice). */
  again(id: string): Reminder | null {
    const r = this.list.find((x) => x.id === id);
    if (!r) return null;
    r.again = this.now() + REMIND_AGAIN_MS;
    this.save();
    return { ...r };
  }
}
