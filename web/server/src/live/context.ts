/**
 * Live TV's server-side parts for one Library: the family's choices (state.ts), the recorder, the reminders and the
 * programme pictures, made once (attachLive, from startServer) and found again by the routes (live(lib)).
 */

import type { Library } from "../library";
import { Pictures } from "./pictures";
import { Recorder } from "./recorder";
import { Reminders } from "./reminders";
import { LiveState } from "./state";

export interface LiveContext {
  state: LiveState;
  recorder: Recorder;
  reminders: Reminders;
  pictures: Pictures;
  stop(): Promise<void>;
}

const byLib = new WeakMap<Library, LiveContext>();

export function attachLive(lib: Library, o: { tvmaze?: string } = {}): LiveContext {
  const had = byLib.get(lib);
  if (had) return had;
  const now = () => lib.now();
  const state = new LiveState(lib.data, now);
  const recorder = new Recorder(lib.data, (k) => lib.byKey.get(k) ?? null, now);
  const ctx: LiveContext = {
    state,
    recorder,
    reminders: new Reminders(lib.data, now),
    pictures: new Pictures(lib.data, o.tvmaze),
    async stop() {
      off();
      await recorder.stopAll();
      ctx.pictures.flush();
    },
  };
  // The guide's time shift follows the setting.
  const shift = () => lib.setGuideShift(state.settings.guideShiftMin * 60_000);
  shift();
  const off = state.on(shift);
  recorder.start();
  byLib.set(lib, ctx);
  return ctx;
}

export function live(lib: Library): LiveContext {
  return byLib.get(lib) ?? attachLive(lib);
}
