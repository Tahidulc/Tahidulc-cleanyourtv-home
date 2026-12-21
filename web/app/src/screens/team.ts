/**
 * A club's page (the TV's TeamScreen): its crest and name in its colour, and in tabs its last results, its next games,
 * the table with it marked, and the squad with ESPN's photo of each player (his number, position, age). A result or a
 * game to come opens its match centre.
 *
 * Route: #/team/<league>/<id>.
 */

import type { ScheduleRow, SquadPlayer, TeamResponse } from "../../../shared/sports";
import { canGoBack } from "../router";
import { viaProxy } from "../data/api";
import { clear, h } from "../ui/dom";
import { focus } from "../ui/focus";
import type { RemoteKey } from "../ui/keys";
import { empty, initials, loading } from "../ui/widgets";
import { sportsApi } from "../sports/api";
import { crest } from "../sports/cards";
import { css, hex, inkOn, mix } from "../sports/colours";
import { tableView } from "./game";
import type { ScreenDef } from "./screen";

const TABS = ["Results", "Fixtures", "Table", "Squad"] as const;
type Tab = (typeof TABS)[number];

function when(iso: string): string {
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return "";
  return d.toLocaleDateString([], { weekday: "short", day: "numeric", month: "short" }) + " · " + d.toLocaleTimeString([], { hour: "2-digit", minute: "2-digit", hour12: false });
}

function games(rows: ScheduleRow[], t: TeamResponse, results: boolean): HTMLElement {
  if (!rows.length) return empty(results ? "No results yet" : "No games to come", results ? "Its games this season come here once played." : "Its next games come here once they are set.");
  return h(
    "div.tp-games",
    null,
    rows.map((r) => {
      const home = r.homeId === t.id;
      const us = home ? Number(r.homeScore) : Number(r.awayScore);
      const them = home ? Number(r.awayScore) : Number(r.homeScore);
      const mark = !results || !Number.isFinite(us) || !Number.isFinite(them) ? "" : us > them ? "W" : us < them ? "L" : "D";
      return h(
        "a.tp-game",
        { href: `#/game/${encodeURIComponent(t.league)}/${encodeURIComponent(r.id)}`, "data-nav": "" },
        h("span.tp-when", null, when(r.date)),
        h("span.tp-side" + (home ? ".us" : ""), null, r.home),
        h("span.tp-mid", null, results ? `${r.homeScore} – ${r.awayScore}` : "v"),
        h("span.tp-side" + (!home ? ".us" : ""), null, r.away),
        mark ? h("i.tp-mark.f-" + mark.toLowerCase(), null, mark) : h("i.tp-mark"),
      );
    }),
  );
}

function squad(players: SquadPlayer[], kit: number): HTMLElement {
  if (!players.length) return empty("No squad", "ESPN lists no squad for this club.");
  const order = ["G", "D", "M", "F"];
  const rank = (p: SquadPlayer) => {
    const i = order.indexOf((p.position || "").toUpperCase().charAt(0));
    return i < 0 ? 9 : i;
  };
  return h(
    "div.tp-squad",
    null,
    [...players].sort((a, b) => rank(a) - rank(b) || Number(a.number || 99) - Number(b.number || 99)).map((p) => {
      const pic = h("span.tp-photo", { style: { background: css(mix(kit, 0xff10131c, 0.5)) } });
      const fallback = () => pic.replaceChildren(h("span.lu-number", { style: { color: css(inkOn(kit, 3)), background: css(kit) } }, p.number || initials(p.name)));
      if (p.photo) {
        const img = h("img", { src: viaProxy(p.photo), alt: "", loading: "lazy", decoding: "async" }) as HTMLImageElement;
        img.addEventListener("error", fallback, { once: true });
        pic.append(img);
      } else fallback();
      return h(
        "div.tp-player",
        { "data-nav": "", tabindex: "0" },
        pic,
        h("div.tp-player-words", null, h("b", null, p.name), h("span", null, [p.number && `#${p.number}`, p.position, p.age && `${p.age} yrs`].filter(Boolean).join(" · "))),
      );
    }),
  );
}

export const team: ScreenDef = {
  tab: "sports",
  async mount(root, params) {
    const league = params[0] ?? "";
    const id = params[1] ?? "";
    const page = h("div.tp");
    root.append(page);
    page.append(loading("Loading the club…"));
    let tab: Tab = "Results";
    let t: TeamResponse;
    try {
      t = await sportsApi.team(league, id);
    } catch (e) {
      clear(page);
      page.append(empty("This club didn't load", e instanceof Error ? e.message : String(e)));
      return {};
    }
    const kit = hex(t.color, 0xff2a2f3a);
    const draw = () => {
      const row = t.table.find((r) => r.teamId === t.id);
      clear(page);
      page.append(
        h(
          "div.tp-hero",
          { style: { background: `linear-gradient(110deg, ${css(mix(kit, 0xff0b0b0f, 0.35))}, #121218 70%)` } },
          crest(t.logo, t.name, "tp-crest"),
          h(
            "div",
            null,
            h("h1", null, t.name),
            h("p", null, [t.leagueName, row ? `${row.rank}${["th", "st", "nd", "rd"][row.rank % 10 > 3 || [11, 12, 13].includes(row.rank % 100) ? 0 : row.rank % 10]} in the table, ${row.points} points` : ""].filter(Boolean).join(" · ")),
          ),
        ),
        h(
          "div.chips.gp-tabs",
          { role: "tablist" },
          TABS.map((x) =>
            h("button.chip" + (x === tab ? ".on" : ""), { "data-nav": "", "data-tab": x, role: "tab", onclick: () => { tab = x; draw(); focus(page.querySelector<HTMLElement>(`[data-tab="${x}"]`)); } }, x),
          ),
        ),
        h(
          "div.gp-body",
          null,
          tab === "Results" ? games(t.results, t, true) : tab === "Fixtures" ? games(t.fixtures, t, false) : tab === "Table" ? tableView(t.table, [t.id], t.league) : squad(t.squad, kit),
        ),
      );
    };
    draw();
    focus(page.querySelector<HTMLElement>(".gp-tabs .chip.on"));
    return {
      onKey(k: RemoteKey) {
        if (k === "back") {
          if (canGoBack()) history.back();
          else location.hash = "#/sports";
          return true;
        }
        return false;
      },
    };
  },
};
