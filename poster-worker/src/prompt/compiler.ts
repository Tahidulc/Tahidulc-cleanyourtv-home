/**
 * PosterPromptCompiler: theme + fixture art context -> the text an image model gets.
 *
 * Prompts describe an EMPTY scene: colour fields, light, texture, the venue at night, the split sofa, a generic
 * trophy described only by its shape, beams, chevrons, bokeh, shards, and where to leave darker clean space for the
 * real photos the apps composite later. They never contain an athlete, a team, a competition or a venue name, nor
 * any wording about people or what they wear: the compiler reads only colours, the sport, the venue description and
 * the trophy shape from the context. Every prompt ends with the GLOBAL LOCK. Same input, byte-identical output.
 */
import { colorName, normalizeHex } from "../color/lab.js";
import { THEME_SPECS } from "../themes.js";
import type { CompiledPrompt, PosterTheme, ResolvedFixtureArtContext, SportType, Zone } from "../types.js";

export const PROMPT_VERSION = "p1";

export const NEGATIVE_PROMPT = [
  "people", "person", "man", "woman", "child", "face", "head", "body", "hands", "silhouette", "player", "athlete",
  "referee", "fan", "crowd", "portrait", "text", "letters", "words", "numbers", "digits", "typography", "caption",
  "title", "logo", "crest", "badge", "emblem", "watermark", "signature", "sponsor", "trademark", "mock-up", "frame",
  "border", "device screen", "printed poster",
].join(", ");

interface ColourRef {
  name: string;
  hex: string;
  /** "crimson (#C8102E)" */
  text: string;
}

function colour(hex: string, name?: string): ColourRef {
  const h = normalizeHex(hex) ?? "#4A4A4A";
  const n = (name && name.trim()) || colorName(h);
  return { name: n, hex: h, text: `${n} (${h})` };
}

interface Words {
  sport: string;
  venue: string;
  lights: string;
  lowMist: string;
  interior: string;
}

function words(sport: SportType): Words {
  switch (sport) {
    case "FOOTBALL":
      return { sport: "football", venue: "stadium", lights: "stadium floodlights", lowMist: "low turf mist", interior: "tiers of empty stands, a row of floodlights and the edge of the pitch" };
    case "NFL":
      return { sport: "American football", venue: "stadium", lights: "stadium floodlights", lowMist: "low turf mist", interior: "tiers of empty stands, a row of floodlights and the edge of the field" };
    case "NBA":
      return { sport: "basketball", venue: "arena", lights: "arena lights", lowMist: "low court haze", interior: "tiers of empty seats, rigged arena lights and the edge of the hardwood court" };
    case "F1":
      return { sport: "motor-racing", venue: "circuit", lights: "trackside floodlights", lowMist: "low track haze", interior: "empty grandstands, trackside floodlights and the edge of the track" };
    case "MMA":
      return { sport: "fight-night", venue: "arena", lights: "arena lights", lowMist: "low arena haze", interior: "tiers of empty seats, rigged arena lights and the edge of the canvas" };
    case "BOXING":
      return { sport: "fight-night", venue: "arena", lights: "arena lights", lowMist: "low arena haze", interior: "tiers of empty seats, rigged arena lights and the edge of the ring canvas" };
    case "TENNIS":
      return { sport: "tennis", venue: "stadium court", lights: "floodlights", lowMist: "low court haze", interior: "tiers of empty seats, floodlights and the edge of the court" };
  }
}

const pct = (v: number) => Math.round(Math.max(0, Math.min(1, v)) * 100);

function zoneBox(zn: Zone): string {
  const fullWidth = zn.x0 <= 0 && zn.x1 >= 1;
  const fullHeight = zn.y0 <= 0 && zn.y1 >= 1;
  if (fullWidth && !fullHeight) return `y ${pct(zn.y0)}-${pct(zn.y1)}%`;
  if (fullHeight && !fullWidth) return `x ${pct(zn.x0)}-${pct(zn.x1)}%`;
  return `x ${pct(zn.x0)}-${pct(zn.x1)}%, y ${pct(zn.y0)}-${pct(zn.y1)}%`;
}

/** The clean zones' names, as the lock lists them. */
export function safeZoneNames(theme: PosterTheme): string[] {
  return THEME_SPECS[theme].zones.filter((zn) => zn.kind === "clean").map((zn) => `${zn.label} (${zoneBox(zn)})`);
}

/** The closing GLOBAL LOCK of a theme's prompts. */
export function lockFor(theme: PosterTheme): string {
  return [
    "GLOBAL LOCK: output pure flat, front-facing, full-bleed artwork only: no mock-ups, frames, borders or device screens, and no photo of a printed poster.",
    "ZERO text: no letters, words, numbers, dates, times, team names, scores, competition logos, channel badges, social handles, sponsors, crests, badges, logos or watermarks anywhere.",
    "ZERO people: no faces, heads, bodies, hands, silhouettes, players, referees, fans or crowds; the scene is an empty set; portraits are added later by the app.",
    `Keep the named safe zones clean: ${[...safeZoneNames(theme), "the photo areas listed above"].join("; ")}.`,
  ].join(" ");
}

function zonesParagraph(theme: PosterTheme): string {
  const photo = THEME_SPECS[theme].zones.filter((zn) => zn.kind === "portrait").map(zoneBox);
  const clean = safeZoneNames(theme);
  const parts: string[] = [];
  if (photo.length) {
    parts.push(
      `Photo areas: keep ${photo.join("; ")} darker, simpler and completely empty, because real photographs are composited there later by the app.`,
    );
  }
  if (clean.length) parts.push(`Keep plain and free of any detail: ${clean.join("; ")}.`);
  return parts.join(" ");
}

interface Palette {
  A: ColourRef;
  A2: ColourRef;
  B: ColourRef;
  B2: ColourRef;
}

function palette(ctx: ResolvedFixtureArtContext): Palette {
  return {
    A: colour(ctx.sideA.kit.primaryHex, ctx.sideA.kit.colorName),
    A2: colour(ctx.sideA.kit.secondaryHex),
    B: colour(ctx.sideB.kit.primaryHex, ctx.sideB.kit.colorName),
    B2: colour(ctx.sideB.kit.secondaryHex),
  };
}

type Builder = (p: Palette, w: Words, ctx: ResolvedFixtureArtContext) => string[];

const BUILDERS: Record<PosterTheme, Builder> = {
  SPLIT_PANEL_CHIAROSCURO: (p, w, ctx) => [
    `Vertical 4:5 poster background plate: an empty, people-free set for a ${w.sport} matchup.`,
    `Divide the frame into five equal vertical columns. Columns one and two (the left 40%) are a rich ${p.A.text} colour field cut by dark angular streaks and torn shadow edges, with faint ${p.A2.text} glints.`,
    "Column three, the central spine (40-60% across), is an empty smooth midnight-navy (#0B1530) gradient with nothing in it.",
    `Columns four and five (the right 40%) are a rich ${p.B.text} colour field cut by the same dark angular streaks, with faint ${p.B2.text} glints.`,
    "Deep chiaroscuro lighting: one strong light from above, heavy shadow pooling at the column edges and corners, glowing highlights on the colour fields.",
    "A luminous soft mist band glows across the full width between 64% and 73% of the height, blending the columns together.",
    `Below it, from 72% down to the bottom edge: ${ctx.venue.nightAerialDescription}, rendered moody and slightly desaturated so it reads as a distant backdrop.`,
    "Fine film grain over everything. The top edge stays clean and dark.",
  ],
  SPLIT_GRUNGE_PROFILE: (p, w) => [
    `Vertical 4:5 poster background plate: an empty, people-free set for a ${w.sport} matchup.`,
    `Split exactly 50/50 down the middle. The left half is a distressed, peeling concrete wall tinted ${p.A.text}: flaking paint layers, scuffs, stains and hairline cracks, lit from the upper left.`,
    `The right half is the same distressed, peeling concrete tinted ${p.B.text}, lit from the upper right.`,
    "The halves meet at a jagged, cracked vertical seam down the centre, its chipped edges catching a thin rim of light.",
    "Around the centre (40-60% across, 30-56% down) the wall stays smooth and calm with no marks.",
    "The bottom 22% falls into a heavy dark vignette; the four corners stay simple and clean.",
  ],
  MONOCHROME_FACEOFF: (p, w) => [
    `Tall 2:3 poster background plate: an empty, people-free set for a ${w.sport} matchup.`,
    "Desaturated charcoal monochrome throughout. A burnt-amber rim haze glows along the far left and far right edges as if lit from behind, and a sepia-amber mist drifts through the upper two thirds.",
    `Only the faintest hint of ${p.A.text} lives in the left haze and of ${p.B.text} in the right haze, both kept very muted.`,
    "The outer edges are a torn, ragged charcoal vignette with paper-tear texture.",
    "A narrow dark corridor runs down the exact centre (48-52% across), the darkest vertical strip of the frame.",
    "The lower 30% is deep shadowed negative space, smooth and nearly black, with a faint warm ground haze.",
    "Fine grain, soft cinematic contrast.",
  ],
  EDITORIAL_CHESTERFIELD: (p, w) => [
    `Vertical 4:5 editorial studio photograph of an empty, people-free set for a ${w.sport} matchup.`,
    "Background: an off-white cracked plaster wall (#F2F0EC) with fine hairline cracks and soft daylight; the top 48% of the frame is empty plain plaster wall with nothing on it.",
    "Floor: pale polished concrete with a soft contact shadow.",
    `In the lower part of the frame (58-96% down) one long deep-buttoned tufted Chesterfield sofa stands straight on, centred, split exactly 50/50: the left half upholstered in distressed ${p.A.text} leather with worn creases, the right half in distressed ${p.B.text} leather, meeting at a clean vertical seam at the centre.`,
    "Rolled arms and nailhead trim; the sofa is completely empty.",
    "The wall directly above each half of the sofa stays clear: no pictures, lamps, plants or objects.",
    "Soft overhead gallery lighting, gentle shadows, quiet minimal composition, fine photographic grain.",
  ],
  WPAP_POP_ART: (p, w, ctx) => [
    `Vertical 4:5 pop-art poster background plate in the faceted WPAP style (flat colour polygons with hard geometric edges): an empty, people-free composition for a ${w.sport} matchup.`,
    `On the left, a burst of faceted polygon shards in ${p.A.text} tones from light to deep shadow with ${p.A2.text} accents; on the right, a matching burst in ${p.B.text} tones with ${p.B2.text} accents.`,
    "Crisp white diagonal lightning-bolt dividers zig-zag between the two bursts.",
    `At the centre (38-62% across, 30-76% down) stands a faceted geometric trophy-like centrepiece: a ${ctx.trophyDescription}, built from flat gold and silver facets, completely unmarked.`,
    "A plain dark navy wedge points down from the top centre (the top 16%).",
    "The bottom band (86-100% down) is a clean flat dark strip.",
    "The left and right stacks (0-40% and 60-100% across, 16-84% down) use larger, calmer facets.",
  ],
  BROADCAST_CHEVRON: (p, w) => [
    `Vertical 4:5 sports-broadcast poster background plate: an empty, people-free set for a ${w.sport} matchup.`,
    `A single tall vertical light beam runs down the exact centre, white-hot at its core, fringed with ${p.A.text} on its left edge and ${p.B.text} on its right edge.`,
    `Stacked glowing diagonal chevrons point inward toward the beam: ${p.A.text} chevrons layered on the left half, ${p.B.text} chevrons on the right half, with depth, soft bloom and light streaks.`,
    `Low in the frame, distant ${w.lights} and ${w.lowMist}; the lower 30% (70-100% down) darkens into smooth deep shadow.`,
    "Glossy broadcast-graphics finish, subtle grain.",
  ],
  NEON_ENERGY_BEAM: (p, w) => [
    `Vertical 4:5 poster background plate: a dark obsidian studio with a glossy black floor, an empty, people-free set for a ${w.sport} matchup.`,
    `A crackling electric neon energy beam runs down the centre, shifting from ${p.A.text} on its left side to ${p.B.text} on its right side, throwing electric sparks and tiny flying embers.`,
    `Angled brushed-metal border accents frame the left and right edges, rim-lit with ${p.A.text} light on the left and ${p.B.text} light on the right.`,
    "The top 12% and the bottom 22% stay dark and clean. Nothing else is in the room.",
  ],
  BOKEH_TIERED_COLLAGE: (p, w) => [
    `Vertical 4:5 poster background plate: a dreamy night ${w.venue} floodlight bokeh scene, an empty, people-free set for a ${w.sport} matchup.`,
    `Large soft out-of-focus floodlight discs and circular bokeh in ${p.A.text} tones fill the left half; the same bokeh in ${p.B.text} tones fills the right half; they blend through soft atmospheric haze in the middle.`,
    "Layered depth like three tiers of light, the largest and softest discs nearest the viewer.",
    "The bottom 22% falls into a dark vignette.",
  ],
  DIAGONAL_SIX_SLICE: (p, w) => [
    `Vertical 4:5 poster background plate: six slanted vertical studio panels across the width, each leaning the same way, separated by crisp narrow white diagonal strips; an empty, people-free set for a ${w.sport} matchup.`,
    `Panels one to three (the left half) are dark studio backdrops washed with ${p.A.text} accent light; panels four to six (the right half) are washed with ${p.B.text} accent light.`,
    "Each panel has its own soft spotlight gradient and subtle studio texture, darker toward its lower edge.",
    "Below the panels, a small clean dark area at the bottom centre (84-94% down) stays plain.",
  ],
  ARENA_SPOTLIGHT_DUEL: (p, w) => [
    `Vertical 4:5 poster background plate: a dark, smoky indoor arena, an empty, people-free set for a ${w.sport} matchup.`,
    "Two volumetric white-gold spotlight beams fall from above onto a glossy reflective floor, one centred at 28% across and one at 72% across, each forming a bright pool of light.",
    `Haze and drifting smoke catch the beams; a faint ${p.A.text} glow lives in the left haze and a faint ${p.B.text} glow in the right haze.`,
    "The top 15% stays dark; the floor reflection (bottom 18%) stays clean and smooth.",
  ],
  MATCHDAY_GLOW_SPLIT: (p, w) => [
    `Vertical 4:5 matchday poster background plate: an empty, people-free set for a ${w.sport} matchup.`,
    `Dark ground with a soft, slightly out-of-focus night ${w.venue} interior across the middle band (25-80% down): ${w.interior}, all empty.`,
    `A ${p.A.text} colour glow pours in from the left edge and a ${p.B.text} glow from the right edge, meeting softly in the middle.`,
    "The very top is darker; the top 30% stays clean and calm for the header.",
    "A small central area (42-58% across, 33-62% down) stays clean.",
    "The large lower-left and lower-right areas stay darker and uncluttered.",
  ],
  SCOREBOARD_DIAGONAL_BANNER: (p, w) => [
    `Ultra-wide 21:9 scoreboard banner background plate: an empty, people-free graphic for a ${w.sport} matchup.`,
    `Split 50/50: the left half a smooth ${p.A.text} colour field, the right half a smooth ${p.B.text} colour field.`,
    "The outer wings (the leftmost and rightmost 10%) are slanted panels angled inward, slightly darker.",
    "A subtle rim light traces the slanted edges.",
    "The centre (35-65% across) is a clean, smooth gradient blending the two colours with gentle darkening and no shapes.",
  ],
  SCOREBOARD_TROPHY_GOAL_POPUP: (_p, w, ctx) => [
    `Wide 16:9 background plate: a pitch-black smoky studio, an empty, people-free set for a ${w.sport} competition.`,
    `On the right, a warm golden spotlight beam falls from above onto a radiant generic trophy, a ${ctx.trophyDescription}, standing at 60-90% across and 4-44% down, glowing, with embers drifting upward and a soft lens flare.`,
    "The left 48% is empty matte black, completely plain.",
    "Below the trophy, the lower right (50-99% across, 40-100% down) is darker smoky space.",
  ],
};

export interface CompileOptions {
  /** People-free style references (textures, lighting studies). Never athlete photos. */
  referenceImages?: string[];
}

export function compilePrompt(theme: PosterTheme, ctx: ResolvedFixtureArtContext, opts: CompileOptions = {}): CompiledPrompt {
  const spec = THEME_SPECS[theme];
  const body = BUILDERS[theme](palette(ctx), words(ctx.sport), ctx);
  const prompt = [...body, zonesParagraph(theme), lockFor(theme)].join("\n");
  return {
    theme,
    aspectRatio: spec.aspectRatio,
    prompt,
    negative: NEGATIVE_PROMPT,
    zones: spec.zones.map((zn) => ({ ...zn })),
    referenceImages: [...(opts.referenceImages ?? [])].sort(),
  };
}
