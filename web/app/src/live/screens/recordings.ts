/**
 * Recordings (the TV app's RecordingsScreen, #/recordings): those being made, those set for later, and those made,
 * newest first. OK plays one (while it is still being made too), or offers to call off one set for later; M offers
 * the rest (stop, delete). Recordings are made by the server into its data folder (server/src/live/recorder.ts), so
 * they go on while no screen is open, as long as Homefield is running.
 */

import type { Recording } from "../../../../shared/live";
import type { ScreenDef } from "../../screens/screen";
import { viewSwitch } from "../../screens/channels";
import { h } from "../../ui/dom";
import { focus } from "../../ui/focus";
import { day, minutes, range } from "../../ui/time";
import { empty } from "../../ui/widgets";
import { liveApi, liveData } from "../api";
import { ask, liveIcon, menu, MenuItem, toast } from "../layer";

const STATE: Record<Recording["state"], string> = { recording: "Recording", scheduled: "Set", ready: "Recorded", failed: "Didn't record" };

export const recordingsScreen: ScreenDef = {
  tab: "guide",
  async mount(root) {
    const page = h("div.live-list");
    root.append(viewSwitch("recordings"), page);
    let timer = 0;

    const play = (r: Recording) => (location.hash = `#/replay/r/${encodeURIComponent(r.id)}`);
    const set = (list: Recording[]) => liveData.set({ recordings: list });
    const actions = (r: Recording) => {
      const items: MenuItem[] = [];
      if (r.state === "ready" || r.state === "recording" || (r.state === "failed" && r.bytes)) items.push({ label: "Play", run: () => play(r) });
      if (r.state === "recording") items.push({ label: "Stop recording", run: async () => (set(await liveApi.stopRecording(r.id)), toast("Recording stopped")) });
      if (r.state === "scheduled") items.push({ label: "Call it off", danger: true, run: async () => (set(await liveApi.deleteRecording(r.id)), toast("Recording called off")) });
      else
        items.push({
          label: "Delete",
          danger: true,
          run: async () => {
            if (await ask(`Delete ${r.title}?`, "Its file goes from this computer.", "Delete", true)) set(await liveApi.deleteRecording(r.id));
          },
        });
      menu(r.title, items, `${r.channel} · ${day(r.start)} · ${range(r.start, r.end)}`);
    };

    const row = (r: Recording) =>
      h(
        "button.live-row.rec-" + r.state,
        {
          "data-nav": "",
          "data-id": r.id,
          onclick: () => (r.state === "ready" || r.state === "recording" ? play(r) : actions(r)),
        },
        h("span.live-state", null, r.state === "recording" ? liveIcon("rec", 12) : null, STATE[r.state]),
        h(
          "span.live-words",
          null,
          h("span.live-title", null, r.title),
          h("span.live-sub", null, `${r.channel} · ${day(r.start)} · ${range(r.start, r.end)}`),
          r.error && r.state === "failed" ? h("span.live-error", null, r.error) : null,
        ),
        h("span.live-size", null, r.seconds ? minutes(r.seconds * 1000) : "", r.bytes ? ` · ${size(r.bytes)}` : ""),
      );

    const draw = () => {
      const had = (document.activeElement as HTMLElement | null)?.dataset?.id;
      const list = liveData.recordings;
      const parts: HTMLElement[] = [h("h1", null, "Recordings")];
      const sections: Array<[string, Recording[]]> = [
        ["Recording now", list.filter((r) => r.state === "recording")],
        ["Set to record", list.filter((r) => r.state === "scheduled").sort((a, b) => a.start - b.start)],
        ["Recorded", list.filter((r) => r.state === "ready" || r.state === "failed")],
      ];
      for (const [name, rs] of sections) if (rs.length) parts.push(h("section.live-section", null, h("h2.row-title", null, name), ...rs.map(row)));
      if (!list.length) parts.push(empty("Nothing recorded yet", "In the guide, press M on a programme (or OK on one still to come) and choose Record."));
      parts.push(h("p.muted.live-note", null, "Recordings are made while Homefield is running, into its own folder on this computer. Some providers allow one stream at a time: a recording may stop a channel you watch."));
      page.replaceChildren(...parts);
      const back = had && page.querySelector<HTMLElement>(`[data-id="${CSS.escape(had)}"]`);
      if (back) focus(back);
      else if (!page.contains(document.activeElement)) focus(page.querySelector<HTMLElement>(".live-row"));
    };

    const refresh = async () => {
      window.clearTimeout(timer);
      try {
        set(await liveApi.recordings());
      } catch {
        // The server restarting: tried again below.
      }
      const busy = liveData.recordings.some((r) => r.state === "recording" || (r.state === "scheduled" && r.start - Date.now() < 15 * 60_000));
      timer = window.setTimeout(refresh, busy ? 4000 : 30_000);
    };
    const off = liveData.on(draw);
    draw();
    await refresh();

    return {
      unmount() {
        off();
        window.clearTimeout(timer);
      },
      onKey(k) {
        if (k !== "menu") return false;
        const id = (document.activeElement as HTMLElement | null)?.dataset?.id;
        const r = liveData.recordings.find((x) => x.id === id);
        if (r) actions(r);
        return !!r;
      },
    };
  },
};

function size(bytes: number): string {
  if (bytes >= 1e9) return `${(bytes / 1e9).toFixed(1)} GB`;
  if (bytes >= 1e6) return `${Math.round(bytes / 1e6)} MB`;
  return `${Math.max(1, Math.round(bytes / 1e3))} KB`;
}
