/**
 * The competitions the worker knows: our short code, ESPN's league slug and sport path, a display name for the
 * manifest, and a neutral shape description of the trophy for prompts (never a trademarked name).
 */
import type { SportType } from "../types.js";

export type SportPath = "soccer" | "basketball" | "football" | "racing" | "mma" | "tennis";
/** The --sports tokens of the CLI. */
export type SportToken = "football" | "nba" | "nfl" | "f1" | "mma" | "tennis";
/** Prefix of a team key in the kit registry ("soccer/359"). */
export type SportKey = "soccer" | "nba" | "nfl" | "f1" | "mma" | "tennis";

export interface Competition {
  code: string;
  league: string;
  sportPath: SportPath;
  sport: SportType;
  sportToken: SportToken;
  sportKey: SportKey;
  name: string;
  trophy: string;
  /** ESPN publishes a league table for it. */
  hasStandings: boolean;
}

export const GENERIC_TROPHY = "radiant golden trophy cup with two curved handles on a stepped plinth";

const C = (
  code: string,
  league: string,
  sportPath: SportPath,
  sport: SportType,
  sportToken: SportToken,
  sportKey: SportKey,
  name: string,
  trophy: string,
  hasStandings: boolean,
): Competition => ({ code, league, sportPath, sport, sportToken, sportKey, name, trophy, hasStandings });

export const COMPETITIONS: readonly Competition[] = [
  C("PL", "eng.1", "soccer", "FOOTBALL", "football", "soccer", "Premier League", "tall golden trophy with a crown-like top and two sculpted side handles", true),
  C("UCL", "uefa.champions", "soccer", "FOOTBALL", "football", "soccer", "UEFA Champions League", "large silver trophy with big looping handles", true),
  C("UEL", "uefa.europa", "soccer", "FOOTBALL", "football", "soccer", "UEFA Europa League", "tall silver cup with a wide flared bowl on a slender stem", true),
  C("UECL", "uefa.europa.conf", "soccer", "FOOTBALL", "football", "soccer", "UEFA Conference League", "slim silver trophy with a twisting ribbon-like body", true),
  C("LALIGA", "esp.1", "soccer", "FOOTBALL", "football", "soccer", "LaLiga", "tall silver trophy with a rounded bowl on a fluted pedestal", true),
  C("SERIEA", "ita.1", "soccer", "FOOTBALL", "football", "soccer", "Serie A", "silver cup with a broad bowl on a gold-ringed base", true),
  C("BUNDESLIGA", "ger.1", "soccer", "FOOTBALL", "football", "soccer", "Bundesliga", "wide round silver championship plate set with polished inlays", true),
  C("LIGUE1", "fra.1", "soccer", "FOOTBALL", "football", "soccer", "Ligue 1", "tall faceted silver trophy with a hexagonal outline", true),
  C("FACUP", "eng.fa", "soccer", "FOOTBALL", "football", "soccer", "FA Cup", "classic silver cup with a domed lid and two curved handles", false),
  C("EFL", "eng.league_cup", "soccer", "FOOTBALL", "football", "soccer", "EFL Cup", "silver cup with three curved handles on a dark round base", false),
  C("NBA", "nba", "basketball", "NBA", "nba", "nba", "NBA", "golden trophy shaped like a ball poised above a hoop on a tall cylinder", true),
  C("NFL", "nfl", "football", "NFL", "nfl", "nfl", "NFL", "silver trophy shaped like an oval ball poised on a tall tapered stand", true),
  C("F1", "f1", "racing", "F1", "f1", "f1", "Formula 1", "sculpted silver winner's trophy with a sweeping flame-like body", true),
  C("UFC", "ufc", "mma", "MMA", "mma", "mma", "UFC", "heavy golden championship belt with a large blank oval centre plate", false),
  C("ATP", "atp", "tennis", "TENNIS", "tennis", "tennis", "ATP Tour", "tall silver cup with two handles on a dark plinth", false),
  C("WTA", "wta", "tennis", "TENNIS", "tennis", "tennis", "WTA Tour", "polished silver plate-shaped trophy on a slim stand", false),
];

export const FOOTBALL_CODES = COMPETITIONS.filter((c) => c.sport === "FOOTBALL").map((c) => c.code);

/** By our code ("PL") or ESPN's slug ("eng.1"), case-insensitive. */
export function findCompetition(codeOrLeague: string): Competition | undefined {
  const k = codeOrLeague.trim().toLowerCase();
  return COMPETITIONS.find((c) => c.code.toLowerCase() === k || c.league.toLowerCase() === k);
}

export function trophyFor(codeOrLeague: string): string {
  return findCompetition(codeOrLeague)?.trophy ?? GENERIC_TROPHY;
}

/**
 * The competitions a CLI run covers: --leagues picks competitions (any sport); --sports picks whole sports, football
 * meaning every football competition. With both, a competition must satisfy both. With neither, everything.
 */
export function selectCompetitions(sports: SportToken[] | null, leagues: string[] | null): Competition[] {
  let list: Competition[] = [...COMPETITIONS];
  if (leagues && leagues.length) {
    const wanted = leagues.map((l) => {
      const c = findCompetition(l);
      if (!c) throw new Error(`unknown league "${l}" (known: ${COMPETITIONS.map((x) => x.code).join(", ")})`);
      return c;
    });
    list = list.filter((c) => wanted.includes(c));
  }
  if (sports && sports.length) list = list.filter((c) => sports.includes(c.sportToken));
  return list;
}

export const SPORT_TOKENS: readonly SportToken[] = ["football", "nba", "nfl", "f1", "mma", "tennis"];

/** The season label when ESPN gives none: "2026/27" for football and the NBA (July to June), else the year. */
export function fallbackSeason(sport: SportType, now: Date): string {
  const y = now.getUTCFullYear();
  const m = now.getUTCMonth() + 1;
  if (sport === "FOOTBALL" || sport === "NBA") {
    const start = m >= 7 ? y : y - 1;
    return `${start}/${String((start + 1) % 100).padStart(2, "0")}`;
  }
  if (sport === "NFL") return String(m >= 3 ? y : y - 1);
  return String(y);
}
