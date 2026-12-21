/**
 * A game's page, the match centre (the TV's GameScreen): the score or the kick-off with the competition and the venue,
 * the family's channels showing it (OK watches, a 4K one first), and in tabs what happened (goals, cards and
 * substitutions in order, half time between), the numbers (possession, shots, corners…), the line-ups with ESPN's
 * photos of the players (their numbers, the captain, goals, cards and who came on), and the table. A club's name opens
 * its page. Read again every 20 seconds while the game is on.
 *
 * Route: #/game/<league>/<id>.
 */

import type { GameResponse, LineupPlayer, MatchEvent, Summary, TableRow } from "../../../shared/sports";
import { canGoBack } from "../router";
import { viaProxy } from "../data/api";
import { clear, h } from "../ui/dom";
import { focus } from "../ui/focus";
import type { RemoteKey } from "../ui/keys";
import { empty, initials, loading } from "../ui/widgets";
import { sportsApi } from "../sports/api";
import { channelChip, crest, hm, stateWords, watch } from "../sports/cards";
import { hex, css, inkOn, MIN, mix } from "../sports/colours";
import type { ScreenDef } from "./screen";

const TABS = ["Summary", "Stats", "Line-ups", "Table"] as const;
type Tab = (typeof TABS)[number];

function teamLink(league: string, t: GameResponse["game"]["home"], align: "left" | "right"): HTMLElement {
  return h(
    "a.gp-team.gp-" + align,
    { href: `#/team/${encodeURIComponent(league)}/${encodeURIComponent(t.id)}`, "data-nav": "", title: `${t.full || t.name}: the club's page` },
    crest(t.logo, t.name, "gp-crest"),
    h("span.gp-team-name", null, t.full || t.name),
    t.form ? h("span.gp-form", null, [...t.form].map((c) => h("i.f-" + c.toLowerCase(), null, c))) : null,
  );
}

function icon(e: MatchEvent): HTMLElement {
  const w = e.what.toLowerCase();
  if (w.includes("own goal")) return h("span.ev-icon.ev-goal.og", { title: "Own goal" }, "OG");
  if (w.includes("goal") || w.includes("penalty - scored")) return h("span.ev-icon.ev-goal", { title: e.what }, "");
  if (w.includes("red")) return h("span.ev-icon.ev-red", { title: e.what });
  if (w.includes("yellow")) return h("span.ev-icon.ev-yellow", { title: e.what });
  if (w.includes("substitution")) return h("span.ev-icon.ev-sub", { title: e.what }, "⇄");
  return h("span.ev-icon", { title: e.what }, "•");
}

function events(s: Summary): HTMLElement {
  if (!s.events.length) return empty("Nothing yet", "Goals, cards and substitutions come here as they happen.");
  const list = h("div.gp-events");
  s.events.forEach((e, i) => {
    if (i === s.halfTimeAt) list.append(h("div.gp-ht", null, "Half time"));
    const words = h(
      "div.ev-words",
      null,
      h("b", null, e.player || e.what),
      e.second ? h("span", null, /substitution/i.test(e.what) ? `for ${e.second}` : `assist ${e.second}`) : null,
    );
    list.append(
      h(
        "div.gp-event.ev-" + (e.side || "home"),
        null,
        h("span.ev-minute", null, e.minute),
        icon(e),
        words,
      ),
    );
  });
  return list;
}

function stats(s: Summary, homeKit: number, awayKit: number): HTMLElement {
  if (!s.stats.length) return empty("No numbers yet", "The match's numbers come once it has started.");
  return h(
    "div.gp-stats",
    null,
    s.stats.map(([label, a, b]) => {
      const x = parseFloat(a);
      const y = parseFloat(b);
      const k = Number.isFinite(x) && Number.isFinite(y) && x + y > 0 ? x / (x + y) : 0.5;
      return h(
        "div.gp-stat",
        null,
        h("div.gp-stat-words", null, h("b", null, a), h("span", null, label), h("b", null, b)),
        h(
          "div.gp-stat-bar",
          null,
          h("i", { style: { width: `${(k * 100).toFixed(1)}%`, background: css(homeKit) } }),
          h("i", { style: { width: `${((1 - k) * 100).toFixed(1)}%`, background: css(awayKit) } }),
        ),
      );
    }),
  );
}

function photo(p: LineupPlayer, kit: number): HTMLElement {
  const box = h("span.lu-photo", { style: { background: css(mix(kit, 0xff10131c, 0.45)) } });
  const fallback = () => box.replaceChildren(h("span.lu-number", { style: { color: css(inkOn(kit, 3)), background: css(kit) } }, p.number || initials(p.name)));
  if (p.photo) {
    const img = h("img", { src: viaProxy(p.photo), alt: "", loading: "lazy", decoding: "async" }) as HTMLImageElement;
    img.addEventListener("error", fallback, { once: true });
    box.append(img);
  } else fallback();
  return box;
}

function player(p: LineupPlayer, kit: number): HTMLElement {
  return h(
    "div.lu-player",
    null,
    photo(p, kit),
    h("span.lu-num", null, p.number),
    h(
      "span.lu-name",
      null,
      p.name,
      p.captain ? h("b.lu-captain", { title: "Captain" }, "C") : null,
    ),
    h(
      "span.lu-marks",
      null,
      p.goals > 0 ? h("i.ev-icon.ev-goal", { title: `${p.goals} goal${p.goals > 1 ? "s" : ""}` }) : null,
      p.cards.includes("Y") ? h("i.ev-icon.ev-yellow", { title: "Yellow card" }) : null,
      p.cards.includes("R") ? h("i.ev-icon.ev-red", { title: "Red card" }) : null,
      p.on ? h("i.lu-on", { title: `On ${p.on}` }, `↑${p.on}`) : null,
      p.off ? h("i.lu-off", { title: `Off ${p.off}` }, `↓${p.off}`) : null,
    ),
  );
}

function lineups(r: GameResponse, homeKit: number, awayKit: number): HTMLElement {
  const s = r.summary;
  if (!s.home.length && !s.away.length) return empty("No line-ups yet", "They come about an hour before kick-off.");
  const side = (name: string, formation: string, players: LineupPlayer[], kit: number) =>
    h(
      "div.lu-side",
      null,
      h("h3", null, name, formation ? h("span.lu-formation", null, formation) : null),
      h("div.lu-list", null, players.filter((p) => p.starter).sort((a, b) => a.place - b.place).map((p) => player(p, kit))),
      players.some((p) => !p.starter) ? h("h4", null, "Substitutes") : null,
      h("div.lu-list.lu-bench", null, players.filter((p) => !p.starter).map((p) => player(p, kit))),
    );
  return h("div.gp-lineups", null, side(r.game.home.name, s.homeFormation, s.home, homeKit), side(r.game.away.name, s.awayFormation, s.away, awayKit));
}

export function tableView(rows: TableRow[], mark: string[], league: string): HTMLElement {
  if (!rows.length) return empty("No table", "This competition has no table to show.");
  let group = "";
  const body: HTMLElement[] = [];
  for (const r of rows) {
    if (r.group && r.group !== group) {
      group = r.group;
      body.push(h("tr.tb-group", null, h("td", { colSpan: 7 }, group)));
    }
    body.push(
      h(
        "tr" + (mark.includes(r.teamId) ? ".tb-mark" : ""),
        { title: r.note || undefined },
        h("td.tb-rank", null, String(r.rank)),
        h("td.tb-team", null, h("a", { href: `#/team/${encodeURIComponent(league)}/${encodeURIComponent(r.teamId)}`, "data-nav": "" }, crest(r.logo, r.name, "tb-crest"), r.name)),
        h("td", null, r.played),
        h("td", null, r.won),
        h("td", null, r.drawn),
        h("td", null, r.lost),
        h("td", null, r.gd),
        h("td.tb-pts", null, r.points),
      ),
    );
  }
  return h(
    "table.sp-table",
    null,
    h("thead", null, h("tr", null, h("th", null, "#"), h("th.tb-team", null, "Club"), h("th", null, "P"), h("th", null, "W"), h("th", null, "D"), h("th", null, "L"), h("th", null, "GD"), h("th", null, "Pts"))),
    h("tbody", null, body),
  );
}

export const game: ScreenDef = {
  tab: "sports",
  async mount(root, params) {
    const league = params[0] ?? "";
    const id = params[1] ?? "";
    const page = h("div.gp");
    root.append(page);
    page.append(loading("Loading the match…"));
    let tab: Tab = "Summary";
    let last: GameResponse | null = null;
    let timer = 0;
    let gone = false;

    const draw = (r: GameResponse) => {
      last = r;
      const had = (document.activeElement as HTMLElement | null)?.dataset?.focusId;
      const g = r.game;
      const s = r.summary;
      const homeKit = hex(s.homeKit || g.home.color, 0xffc8102e);
      const awayKit = hex(s.awayKit || g.away.color, 0xff1d4fa3);
      const live = g.state === "in";
      const middle =
        g.state === "pre"
          ? h("div.gp-middle", null, h("div.gp-kick", null, hm(g.kickoff)), h("div.gp-when", null, new Date(g.kickoff).toLocaleDateString([], { weekday: "long", day: "numeric", month: "long" })))
          : h(
              "div.gp-middle",
              null,
              h("div.gp-score", null, `${g.home.score || "0"} – ${g.away.score || "0"}`),
              h("div.gp-status" + (live ? ".live" : ""), null, stateWords(g)),
            );
      const hero = h(
        "div.gp-hero",
        { style: { background: `linear-gradient(100deg, ${css(mix(homeKit, 0xff0b0b0f, 0.55))} 0%, #14141a 45%, #14141a 55%, ${css(mix(awayKit, 0xff0b0b0f, 0.55))} 100%)` } },
        h(
          "div.gp-comp",
          null,
          g.leagueLogo ? crest(g.leagueLogo, g.tag, "gp-league") : null,
          h("span", null, g.leagueName),
          g.venue ? h("span.gp-venue", null, g.venue) : null,
          s.referee ? h("span.gp-venue", null, `Referee ${s.referee}`) : null,
        ),
        h("div.gp-teams", null, teamLink(league, g.home, "left"), middle, teamLink(league, g.away, "right")),
        h(
          "div.gp-watch",
          null,
          g.channels.length
            ? g.channels.slice(0, 6).map((c, i) => {
                const b = channelChip(c, () => watch(c));
                b.dataset.focusId = `ch-${c.key}`;
                if (i === 0) b.classList.add("primary");
                return b;
              })
            : h("span.sp-none", null, "Not on your channels"),
        ),
      );
      const chips = h(
        "div.chips.gp-tabs",
        { role: "tablist" },
        TABS.map((t) =>
          h(
            "button.chip" + (t === tab ? ".on" : ""),
            {
              "data-nav": "", "data-focus-id": `tab-${t}`, role: "tab",
              onclick: () => {
                tab = t;
                if (last) draw(last);
              },
            },
            t,
          ),
        ),
      );
      const body =
        tab === "Summary" ? events(s) : tab === "Stats" ? stats(s, homeKit, awayKit) : tab === "Line-ups" ? lineups(r, homeKit, awayKit) : tableView(s.table, [g.home.id, g.away.id], league);
      clear(page);
      page.append(hero, chips, h("div.gp-body", null, body));
      const back = had && page.querySelector<HTMLElement>(`[data-focus-id="${CSS.escape(had)}"]`);
      if (back) focus(back);
      else if (!page.contains(document.activeElement)) focus(page.querySelector<HTMLElement>(".gp-watch [data-nav]") ?? page.querySelector<HTMLElement>(".gp-tabs .chip.on"));
    };

    const read = async () => {
      try {
        const r = await sportsApi.game(league, id);
        if (gone) return;
        draw(r);
        if (r.game.state === "in" || (r.game.state === "pre" && r.game.kickoff - Date.now() < 2 * 3600_000)) timer = window.setTimeout(read, 20_000);
      } catch (e) {
        if (gone) return;
        if (!last) {
          clear(page);
          page.append(empty("This match didn't load", e instanceof Error ? e.message : String(e)));
        }
        timer = window.setTimeout(read, 30_000);
      }
    };
    await read();

    return {
      unmount() {
        gone = true;
        window.clearTimeout(timer);
      },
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
