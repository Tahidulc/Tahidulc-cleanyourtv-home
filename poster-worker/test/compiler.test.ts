import { readdirSync } from "node:fs";
import { join } from "node:path";
import { beforeAll, describe, expect, it } from "vitest";
import { loadBundle, runBundle } from "../src/dryrun.js";
import { compilePrompt, lockFor, NEGATIVE_PROMPT, PROMPT_VERSION } from "../src/prompt/compiler.js";
import { THEME_SPECS } from "../src/themes.js";
import { POSTER_THEMES, type PosterTheme, type ResolvedFixtureArtContext } from "../src/types.js";

const FIXTURES = join(import.meta.dirname, "fixtures");

/** The contract's table, typed in by hand so a drift in themes.ts fails here. */
const CONTRACT_ASPECT: Record<PosterTheme, string> = {
  SPLIT_PANEL_CHIAROSCURO: "4:5",
  SPLIT_GRUNGE_PROFILE: "4:5",
  MONOCHROME_FACEOFF: "2:3",
  EDITORIAL_CHESTERFIELD: "4:5",
  WPAP_POP_ART: "4:5",
  BROADCAST_CHEVRON: "4:5",
  NEON_ENERGY_BEAM: "4:5",
  BOKEH_TIERED_COLLAGE: "4:5",
  DIAGONAL_SIX_SLICE: "4:5",
  ARENA_SPOTLIGHT_DUEL: "4:5",
  MATCHDAY_GLOW_SPLIT: "4:5",
  SCOREBOARD_DIAGONAL_BANNER: "21:9",
  SCOREBOARD_TROPHY_GOAL_POPUP: "16:9",
};

const APPEARANCE = /\b(beard|hair|hairstyle|haircut|skin|tattoo|tattoos|bald|freckles?|moustache|mustache|complexion|ethnic|ethnicity|muscular|wearing|jersey|shirt|shorts|boots|kits?|uniform|player's|athlete's)\b/i;

let contexts: ResolvedFixtureArtContext[] = [];

beforeAll(async () => {
  const files = readdirSync(FIXTURES).filter((f) => f.endsWith(".json"));
  for (const f of files) {
    const out = await runBundle(await loadBundle(join(FIXTURES, f)));
    contexts.push(...out.fixtures.map((x) => x.context));
  }
  expect(contexts.length).toBeGreaterThanOrEqual(4);
});

function forbiddenWords(ctx: ResolvedFixtureArtContext): string[] {
  const words = new Set<string>();
  for (const side of [ctx.sideA, ctx.sideB]) {
    words.add(side.name);
    for (const a of side.athletes) {
      words.add(a.fullName);
      words.add(a.shortName);
      for (const part of a.fullName.split(/[\s-]+/)) if (part.length >= 4) words.add(part);
      if (a.jerseyNumber) words.add(`#${a.jerseyNumber}`);
    }
  }
  if (ctx.venue.name) words.add(ctx.venue.name);
  if (ctx.venue.city) words.add(ctx.venue.city);
  words.add(ctx.competitionName);
  words.add(ctx.fixtureId);
  return [...words].filter((w) => w.trim().length >= 3);
}

describe("PosterPromptCompiler guardrails, all 13 themes", () => {
  it("has 13 themes and the prompt version p1", () => {
    expect(POSTER_THEMES).toHaveLength(13);
    expect(PROMPT_VERSION).toBe("p1");
  });

  for (const theme of POSTER_THEMES) {
    describe(theme, () => {
      it("ends with the global lock and keeps the aspect of the contract", () => {
        for (const ctx of contexts) {
          const c = compilePrompt(theme, ctx);
          expect(c.theme).toBe(theme);
          expect(c.aspectRatio).toBe(CONTRACT_ASPECT[theme]);
          expect(THEME_SPECS[theme].aspectRatio).toBe(CONTRACT_ASPECT[theme]);
          expect(c.prompt.endsWith(lockFor(theme))).toBe(true);
          expect(c.prompt).toContain("GLOBAL LOCK: output pure flat, front-facing, full-bleed artwork only");
          expect(c.prompt).toMatch(/no mock-ups, frames, borders or device screens/);
          expect(c.prompt).toMatch(/ZERO text: no letters, words, numbers, dates, times, team names, scores, competition logos, channel badges, social handles, sponsors/);
          expect(c.prompt).toMatch(/ZERO people: no faces, heads, bodies, hands, silhouettes/);
          expect(c.prompt).toContain("the scene is an empty set; portraits are added later by the app");
          expect(c.prompt).toContain("Keep the named safe zones clean");
          expect(c.prompt).toMatch(/people-free/);
          expect(c.negative).toBe(NEGATIVE_PROMPT);
          expect(c.negative).toMatch(/people/);
          expect(c.negative).toMatch(/text/);
          expect(c.referenceImages).toEqual([]);
          expect(c.zones).toEqual(THEME_SPECS[theme].zones);
        }
      });

      it("never names an athlete, team, venue, city or competition, nor describes a person or a kit", () => {
        for (const ctx of contexts) {
          const { prompt } = compilePrompt(theme, ctx);
          for (const w of forbiddenWords(ctx)) {
            const re = new RegExp(`(^|[^\\p{L}\\p{N}])${w.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")}($|[^\\p{L}\\p{N}])`, "iu");
            expect(re.test(prompt), `${theme}: "${w}"`).toBe(false);
          }
          expect(prompt).not.toMatch(APPEARANCE);
          for (const z of THEME_SPECS[theme].zones) if (z.use) expect(prompt).not.toContain(z.use);
          expect(prompt).not.toMatch(/\b(trophy of the|cup of the)\b/i);
        }
      });

      it("is deterministic and ignores who the athletes are", () => {
        for (const ctx of contexts) {
          const a = compilePrompt(theme, ctx);
          const b = compilePrompt(theme, structuredClone(ctx));
          expect(JSON.stringify(a)).toBe(JSON.stringify(b));
          const other = structuredClone(ctx);
          other.sideA.athletes = other.sideA.athletes.map((x, i) => ({ ...x, id: `espn:9${i}`, fullName: `Someone Else ${i}`, shortName: `S. ${i}` }));
          other.sideB.athletes = [];
          expect(compilePrompt(theme, other).prompt).toBe(a.prompt);
        }
      });
    });
  }

  it("describes the trophy only by shape, from the competition's neutral description", () => {
    const ctx = contexts.find((c) => c.sport === "FOOTBALL")!;
    const p = compilePrompt("SCOREBOARD_TROPHY_GOAL_POPUP", ctx).prompt;
    expect(p).toContain(ctx.trophyDescription);
    expect(p).toMatch(/generic trophy/);
    expect(p).not.toContain(ctx.competitionName);
  });

  it("puts the people-free style references it is given, sorted, and nothing else", () => {
    const c = compilePrompt("NEON_ENERGY_BEAM", contexts[0]!, { referenceImages: ["refs/b.png", "refs/a.png"] });
    expect(c.referenceImages).toEqual(["refs/a.png", "refs/b.png"]);
  });
});
