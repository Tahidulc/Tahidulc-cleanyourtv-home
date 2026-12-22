/** dry-run --render: procedural previews of every dry-run plate (git-ignored), to eyeball zones and colours. */
import { mkdir, writeFile } from "node:fs/promises";
import { join } from "node:path";
import type { DryRunOutput } from "./dryrun.js";
import { hintsFor } from "./gen/adapter.js";
import { ProceduralAdapter } from "./gen/procedural.js";
import type { Logger } from "./types.js";

export async function renderDryRun(outs: DryRunOutput[], dir: string, log: Logger): Promise<number> {
  const adapter = new ProceduralAdapter();
  let n = 0;
  for (const o of outs) {
    for (const f of o.fixtures) {
      const ctx = f.context;
      const folder = join(dir, o.bundle);
      await mkdir(folder, { recursive: true });
      const jobs = [...f.themes.map((t) => ({ theme: t.theme, prompt: t.prompt, aspect: t.aspectRatio }))];
      if (f.goalPopup) jobs.push({ theme: "SCOREBOARD_TROPHY_GOAL_POPUP", prompt: f.goalPopup.prompt, aspect: f.goalPopup.aspectRatio });
      for (const j of jobs) {
        const buf = await adapter.generate({
          prompt: j.prompt,
          aspectRatio: j.aspect,
          referenceImagePaths: [],
          outputFormat: "webp",
          hints: hintsFor(j.theme, ctx.sport, ctx.sideA.kit, ctx.sideB.kit),
        });
        await writeFile(join(folder, `${ctx.fixtureId}-${j.theme}.webp`), buf);
        n++;
      }
    }
  }
  log.info(`rendered ${n} procedural preview(s) into ${dir}`);
  return n;
}
