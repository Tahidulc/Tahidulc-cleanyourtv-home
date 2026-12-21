/**
 * Reminders' cards (the TV app's ReminderScreen): a minute before a programme the family asked to be reminded of, a
 * card comes up over whatever is on screen, offering to switch to its channel (Watch now), to remind again in five
 * minutes, or to let it go. While Homefield is in the background, hidden, or the Mac app's mini player, a system
 * notification comes too (the browser's, once allowed; the Mac app's own through mac/preload.cjs), and a click on it
 * switches channel. The reminders themselves are kept by the server (server/src/live/reminders.ts).
 */

import type { Reminder } from "../../../shared/live";
import { REMIND_AHEAD_MS, REMIND_LATE_MS } from "../../../shared/live";
import { viaProxy } from "../data/api";
import { store } from "../data/store";
import { live } from "../player/live";
import { desktop, inMini } from "../player/mini";
import { h } from "../ui/dom";
import { time } from "../ui/time";
import { liveApi, liveData } from "./api";
import { Layer, openLayer, toast } from "./layer";

/** Each reminder's card shown, by the moment it was due (Remind again makes it due again). */
const shown = new Map<string, number>();
let card: Layer | null = null;
let started = false;

function dueAt(r: Reminder): number {
  return r.again > 0 ? r.again : r.start - REMIND_AHEAD_MS;
}

export function startReminders(): void {
  if (started) return;
  started = true;
  window.setInterval(check, 15_000);
  // Set on another device or in another tab: read again now and then.
  window.setInterval(() => {
    if (store.status?.configured) liveApi.reminders().then((reminders) => liveData.set({ reminders }), () => undefined);
  }, 5 * 60_000);
  liveData.on(check);
  desktop()?.onNotificationClick?.((id) => {
    const r = liveData.reminders.find((x) => x.id === id);
    if (r) watchNow(r);
  });
}

function check(): void {
  if (card || !liveData.loaded) return;
  const t = Date.now();
  for (const r of liveData.reminders) {
    const due = dueAt(r);
    if (t < due || t > Math.max(r.start, r.again) + REMIND_LATE_MS || shown.get(r.id) === due) continue;
    shown.set(r.id, due);
    show(r);
    return;
  }
}

function show(r: Reminder): void {
  const away = document.visibilityState !== "visible" || !document.hasFocus() || inMini();
  if (away) notify(r);
  if (inMini()) return;
  const begun = r.start <= Date.now();
  const logo = r.logo ? h("img", { src: viaProxy(r.logo), alt: "", decoding: "async" }) : h("span.logo-initials", null, r.channel.slice(0, 2).toUpperCase());
  card = openLayer(
    h(
      "div.reminder-card",
      null,
      h("div.reminder-logo", null, logo),
      h(
        "div.reminder-words",
        null,
        h("div.label", null, begun ? "Started" : "Starting soon"),
        h("h2", null, r.title),
        h("p", null, `${r.channel} · ${begun ? "started at" : "at"} ${time(r.start)}`),
        h(
          "div.reminder-buttons",
          null,
          h("button.button.button-primary", { "data-nav": "", "data-autofocus": "", onclick: () => watchNow(r) }, "Watch now"),
          h("button.button", { "data-nav": "", onclick: () => later(r) }, "In 5 min"),
          h("button.button", { "data-nav": "", onclick: () => dismiss(r) }, "Dismiss"),
        ),
      ),
    ),
    { cls: "layer-corner", modal: false, onClose: () => (card = null) },
  );
}

function closeCard(): void {
  const c = card;
  card = null;
  c?.close();
}

function forget(r: Reminder): void {
  liveApi.forget(r.id).then((reminders) => liveData.set({ reminders }), () => undefined);
}

/** Switches to the reminder's channel (and lets the reminder go). */
export function watchNow(r: Reminder): void {
  closeCard();
  forget(r);
  const c = store.byKey.get(r.key);
  if (!c) {
    toast(`${r.channel} isn't in your channels now`, "error");
    return;
  }
  if (inMini()) live.play(c);
  else location.hash = `#/watch/${encodeURIComponent(c.key)}`;
}

function later(r: Reminder): void {
  closeCard();
  liveApi.remindAgain(r.id).then(
    (reminders) => {
      liveData.set({ reminders });
      toast("We'll remind you again in 5 minutes");
    },
    (e: Error) => toast(e.message, "error"),
  );
}

function dismiss(r: Reminder): void {
  closeCard();
  forget(r);
}

function notify(r: Reminder): void {
  const title = r.title || r.channel;
  const body = `${r.channel} · ${r.start <= Date.now() ? "started at" : "starts at"} ${time(r.start)}`;
  const d = desktop();
  if (d?.notify) {
    d.notify({ id: r.id, title, body }).catch(() => undefined);
    return;
  }
  if (!("Notification" in window) || Notification.permission !== "granted") return;
  try {
    const n = new Notification(title, { body, tag: r.id, icon: r.logo ? new URL(viaProxy(r.logo), location.href).toString() : undefined });
    n.onclick = () => {
      window.focus();
      n.close();
      watchNow(r);
    };
  } catch {
    // A browser that only notifies from a service worker.
  }
}

/** The browser asked, once, whether Homefield may notify (when the family sets a reminder: a click to answer). */
export function askToNotify(): void {
  if (desktop() || !("Notification" in window) || Notification.permission !== "default") return;
  Notification.requestPermission().catch(() => undefined);
}
