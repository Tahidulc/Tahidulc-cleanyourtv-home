package com.gathin.homefieldtv.sports;

import android.content.Context;

import com.gathin.homefieldtv.breaks.Promo;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * The facts of a break's stats (Promo.Facts), gathered ahead of the break, off the main thread and at the app's quiet
 * priority (BreakPrep): before kick-off from ESPN (the game's summary, the competition's table, each club's roster and
 * games in it) and FotMob (its match details' meetings on record, the squads' managers and pictures, a manager's record);
 * at half time and full time from what the scoreboard read already (its last summary of the game, FotMob's shared
 * once-a-minute read: its xG and its best-rated players). Every number is as the source gives it; anything a source
 * doesn't give is left out, and so is a page that needs it (Promo.pages).
 */
public final class PromoFacts {
    private PromoFacts() {}

    /** A player's ESPN head and shoulders by his id (the picture tried when his squad has none better). */
    static String espnHead(String id) {
        return id == null || id.isEmpty() ? "" : "https://a.espncdn.com/i/headshots/soccer/players/full/" + id + ".png";
    }

    // ---- before kick-off --------------------------------------------------------------------------------------------------

    /**
     * Before kick-off: the whole set's facts for g (shades: the competition's colours; s: the board's last summary of g,
     * or null to read it). Off the main thread; null without the game.
     */
    public static Promo.Facts pre(Context c, Game g, int[] shades, Espn.Summary s) {
        if (g == null || g.id == null) return null;
        Promo.Facts f = base(g, shades, Promo.PRE);
        if (s == null) s = Espn.summary(g.slug, g.id, 10 * 60_000L);
        if (s != null) {
            if (!s.homeId.isEmpty()) f.home.id = s.homeId;
            if (!s.awayId.isEmpty()) f.away.id = s.awayId;
            form(f.home, s.homeLast);
            form(f.away, s.awayLast);
            f.win = s.win;
            meetings(f, s.meetings);
        }
        List<String[]> table = Espn.table(g.slug);
        season(f.home, table);
        season(f.away, table);
        // kept for full time's table (the result added to it then)
        f.tableBefore.clear();
        f.tableBefore.addAll(table);
        cleanSheets(f.home, Espn.schedule(g.slug, f.home.id, false));
        cleanSheets(f.away, Espn.schedule(g.slug, f.away.id, false));
        List<Promo.Person> hp = players(Espn.roster(g.slug, f.home.id), f.home.shown());
        List<Promo.Person> ap = players(Espn.roster(g.slug, f.away.id), f.away.shown());
        // the squads: the managers, and each player's best picture (the league's cut-out, ESPN's, FotMob's face)
        Squad hs = null, as = null;
        try {
            hs = Squad.read(c, Squad.Club.of(g, false));
            as = Squad.read(c, Squad.Club.of(g, true));
        } catch (RuntimeException ignored) {
            // the rosters' pictures alone
        }
        pictures(hp, hs);
        pictures(ap, as);
        f.home.keyMan = keyMan(hp);
        f.away.keyMan = keyMan(ap);
        duels(f, hp, ap);
        f.home.manager = manager(hs, f.home.shown());
        f.away.manager = manager(as, f.away.shown());
        FotMob.Match m = null;
        try {
            m = FotMob.forGame(g.id, g.homeName, g.awayName, g.kickoff);
        } catch (RuntimeException ignored) {
            m = null;
        }
        if (m != null && m.h2h != null) {
            h2h(f, m.h2h, String.valueOf(m.homeTeamId), String.valueOf(m.awayTeamId));
            scorers(f);
        }
        return f;
    }

    /** The facts every set starts from: the sides, the competition, the kick-off, the ground. */
    static Promo.Facts base(Game g, int[] shades, int when) {
        Promo.Facts f = new Promo.Facts();
        f.when = when;
        f.gameId = nz(g.id);
        f.slug = nz(g.slug);
        f.comp = nz(g.leagueName);
        f.compLogo = nz(g.leagueLogo);
        f.venue = nz(g.venue);
        f.kickoff = g.kickoff;
        if (shades != null && shades.length == 2) f.shades = shades;
        side(f.home, g.homeId, g.homeName, g.home, g.homeFull, g.homeLogo, g.homeOwn.isEmpty() ? g.homeColor : g.homeOwn);
        side(f.away, g.awayId, g.awayName, g.away, g.awayFull, g.awayLogo, g.awayOwn.isEmpty() ? g.awayColor : g.awayOwn);
        f.homeScore = g.state == Game.PRE ? -1 : g.homeScore;
        f.awayScore = g.state == Game.PRE ? -1 : g.awayScore;
        return f;
    }

    private static void side(Promo.Side s, String id, String name, String code, String full, String crest, String colour) {
        s.id = nz(id);
        s.shortName = nz(name);
        s.name = full != null && !full.isEmpty() ? full : nz(name);
        s.code = nz(code);
        s.crest = crest == null || crest.isEmpty() ? (s.id.isEmpty() ? "" : Espn.crest(s.id)) : crest;
        int c = Squad.colour(colour);
        if (c != 0) s.colour = c;
    }

    /** Pure: a side's last games from the summary's {W/D/L, for, against, opponent, "@"/"vs", competition}, oldest first. */
    static void form(Promo.Side s, List<String[]> last) {
        s.form.clear();
        if (last == null) return;
        int from = Math.max(0, last.size() - 5);
        for (int i = from; i < last.size(); i++) {
            String[] r = last.get(i);
            if (r == null || r.length < 6) continue;
            s.form.add(new Promo.Result(r[0], r[3], r[1] + "-" + r[2], r[5], "@".equals(r[4]) ? "A" : "H"));
        }
    }

    /** Pure: a side's place, points and record from the table's rows (Espn.table), by its id. */
    static void season(Promo.Side s, List<String[]> table) {
        if (table == null) return;
        for (String[] r : table) {
            if (r.length < 11 || !r[1].equals(s.id)) continue;
            s.rank = num(r[0]);
            s.played = num(r[4]);
            s.points = num(r[6]);
            s.won = num(r[8]);
            s.drawn = num(r[9]);
            s.lost = num(r[10]);
            return;
        }
    }

    /** Pure: goals for and against and clean sheets over a side's games played in the competition (Espn.schedule's rows). */
    static void cleanSheets(Promo.Side s, List<String[]> games) {
        if (games == null || games.isEmpty()) return;
        int gf = 0, ga = 0, cs = 0, n = 0;
        for (String[] r : games) {
            if (!"post".equals(r[Espn.S_STATE])) continue;
            boolean home = s.id.equals(r[Espn.S_HOME]);
            if (!home && !s.id.equals(r[Espn.S_AWAY])) continue;
            int hg = num(r[Espn.S_HOME_GOALS]), ag = num(r[Espn.S_AWAY_GOALS]);
            if (hg < 0 || ag < 0) continue;
            int f = home ? hg : ag, a = home ? ag : hg;
            gf += f;
            ga += a;
            if (a == 0) cs++;
            n++;
        }
        if (n == 0) return;
        s.goalsFor = gf;
        s.goalsAgainst = ga;
        s.cleanSheets = cs;
        if (s.played <= 0) s.played = n;
    }

    /** Pure: the meetings the summary lists (newest first), as the last ones, when FotMob gives none. */
    static void meetings(Promo.Facts f, List<String[]> espn) {
        if (espn == null || !f.last.isEmpty()) return;
        for (String[] r : espn) {
            if (r.length < 9 || f.last.size() >= 5) continue;
            int hg = num(r[2]), ag = num(r[4]);
            if (hg < 0 || ag < 0) continue;
            Promo.Meeting m = new Promo.Meeting(date(r[5]), "", r[1], hg, r[3], ag);
            m.homeId = r[7];
            m.awayId = r[8];
            f.last.add(m);
        }
    }

    // ---- the players ------------------------------------------------------------------------------------------------------

    /** Pure: a roster's players (ESPN's), each with his season in the competition; empty without one. */
    static List<Promo.Person> players(JSONObject roster, String club) {
        List<Promo.Person> out = new ArrayList<>();
        JSONArray all = roster == null ? null : roster.optJSONArray("athletes");
        for (int i = 0; all != null && i < all.length(); i++) {
            JSONObject a = all.optJSONObject(i);
            if (a == null) continue;
            JSONArray items = a.optJSONArray("items");
            if (items != null) {
                for (int k = 0; k < items.length(); k++) add(out, items.optJSONObject(k), club);
            } else {
                add(out, a, club);
            }
        }
        return out;
    }

    private static void add(List<Promo.Person> out, JSONObject a, String club) {
        if (a == null) return;
        Promo.Person p = new Promo.Person();
        p.name = a.optString("displayName", a.optString("fullName", ""));
        if (p.name.isEmpty()) return;
        p.first = a.optString("firstName", "");
        p.last = a.optString("lastName", "");
        if (p.last.isEmpty()) p.last = p.name;
        p.club = club;
        p.number = num(a.optString("jersey", ""));
        JSONObject pos = a.optJSONObject("position");
        p.position = pos == null ? "" : pos.optString("displayName", pos.optString("name", ""));
        JSONObject flag = a.optJSONObject("flag");
        p.nation = flag == null ? a.optString("citizenship", "") : flag.optString("alt", "");
        p.age = a.optInt("age", -1);
        JSONObject head = a.optJSONObject("headshot");
        String shot = head == null ? "" : head.optString("href", "");
        if (!shot.isEmpty()) p.photoTries.add(shot);
        java.util.Map<String, Integer> st = rosterStats(a);
        p.apps = st.getOrDefault("appearances", -1);
        p.goals = st.getOrDefault("totalGoals", -1);
        p.assists = st.getOrDefault("goalAssists", -1);
        p.shots = st.getOrDefault("totalShots", -1);
        p.onTarget = st.getOrDefault("shotsOnTarget", -1);
        p.saves = st.getOrDefault("saves", -1);
        p.conceded = st.getOrDefault("goalsConceded", -1);
        p.cleanSheets = st.getOrDefault("cleanSheet", -1);
        out.add(p);
    }

    /** Pure: a roster player's season figures by ESPN's names (statistics.splits.categories[].stats[]), whole numbers. */
    static java.util.Map<String, Integer> rosterStats(JSONObject a) {
        java.util.Map<String, Integer> out = new java.util.HashMap<>();
        JSONObject st = a.optJSONObject("statistics");
        JSONObject splits = st == null ? null : st.optJSONObject("splits");
        JSONArray cats = splits == null ? null : splits.optJSONArray("categories");
        for (int i = 0; cats != null && i < cats.length(); i++) {
            JSONObject cat = cats.optJSONObject(i);
            JSONArray list = cat == null ? null : cat.optJSONArray("stats");
            for (int k = 0; list != null && k < list.length(); k++) {
                JSONObject x = list.optJSONObject(k);
                if (x == null || x.optString("name").isEmpty()) continue;
                double v = x.optDouble("value", Double.NaN);
                if (Double.isNaN(v)) v = Promo.number(x.optString("displayValue", ""));
                if (!Double.isNaN(v) && !out.containsKey(x.optString("name"))) out.put(x.optString("name"), (int) Math.round(v));
            }
        }
        return out;
    }

    /** Each player's pictures to try, best first: his squad's (matched by name), then ESPN's from the roster. */
    static void pictures(List<Promo.Person> players, Squad squad) {
        for (Promo.Person p : players) {
            Squad.Person s = squad == null ? null : find(squad.players, p.name);
            List<String> tries = new ArrayList<>();
            if (s != null) for (String u : Squad.photos(s)) if (!tries.contains(u)) tries.add(u);
            for (String u : p.photoTries) if (!tries.contains(u)) tries.add(u);
            p.photoTries.clear();
            p.photoTries.addAll(tries);
            p.photo = tries.isEmpty() ? "" : tries.get(0);
            if (s != null && p.nation.isEmpty()) p.nation = s.country;
            if (s != null && p.age < 0) p.age = s.age;
        }
    }

    /** Pure: a squad's person by name (the same words, or the same surname and first letter). */
    static Squad.Person find(List<Squad.Person> people, String name) {
        String n = plain(name);
        if (n.isEmpty() || people == null) return null;
        for (Squad.Person p : people) if (plain(p.name).equals(n)) return p;
        String[] w = n.split(" ");
        String last = w[w.length - 1], first = w[0];
        for (Squad.Person p : people) {
            String[] v = plain(p.name).split(" ");
            if (v.length > 0 && v[v.length - 1].equals(last) && !v[0].isEmpty() && v[0].charAt(0) == first.charAt(0)) return p;
        }
        return null;
    }

    /** Pure: a side's key man: the most goals and assists in the competition (three games at least), goals the tie-break. */
    static Promo.Person keyMan(List<Promo.Person> players) {
        Promo.Person best = null;
        for (Promo.Person p : players) {
            if (p.apps < 3 || p.goals < 0) continue;
            int v = p.goals + Math.max(0, p.assists), b = best == null ? -1 : best.goals + Math.max(0, best.assists);
            if (v > b || v == b && best != null && p.goals > best.goals) best = p;
        }
        if (best != null && best.goals + Math.max(0, best.assists) == 0) return null;
        return best;
    }

    /** Pure: player v player: each side's top forward, playmaker and goalkeeper (by goals, assists, games), paired. */
    static void duels(Promo.Facts f, List<Promo.Person> home, List<Promo.Person> away) {
        f.duels.clear();
        String[][] roles = {{"Forwards", "F"}, {"Playmakers", "M"}, {"Goalkeepers", "G"}};
        for (String[] r : roles) {
            Promo.Person h = best(home, r[1]), a = best(away, r[1]);
            if (h == null || a == null) continue;
            h.role = r[0];
            a.role = r[0];
            f.duels.add(new Promo.Person[]{h, a});
        }
    }

    private static Promo.Person best(List<Promo.Person> players, String line) {
        Promo.Person best = null;
        for (Promo.Person p : players) {
            if (p.apps < 3 || !line.equals(line(p.position))) continue;
            if (best == null || score(p, line) > score(best, line)) best = p;
        }
        return best;
    }

    private static int score(Promo.Person p, String line) {
        switch (line) {
            case "F": return p.goals * 100 + Math.max(0, p.onTarget);
            case "M": return Math.max(0, p.assists) * 100 + Math.max(0, p.goals) * 10 + Math.max(0, p.apps);
            default: return p.apps * 100 + Math.max(0, p.saves);
        }
    }

    /** Pure: a position's line: G, D, M or F ("" for none). */
    static String line(String position) {
        String p = position == null ? "" : position.toLowerCase(Locale.ROOT);
        if (p.contains("goal")) return "G";
        if (p.contains("forward") || p.contains("striker") || p.contains("wing")) return "F";
        if (p.contains("midfield")) return "M";
        if (p.contains("defen") || p.contains("back")) return "D";
        return "";
    }

    /** A side's manager from its squad's staff (with his picture, and his record in charge when FotMob gives it). */
    static Promo.Person manager(Squad squad, String club) {
        if (squad == null) return null;
        Squad.Person boss = null;
        for (Squad.Person p : squad.staff) {
            String pos = p.position.toLowerCase(Locale.ROOT);
            if (boss == null || pos.contains("manager") || pos.contains("head coach")) boss = p;
            if (pos.contains("manager") || pos.contains("head coach")) break;
        }
        if (boss == null) return null;
        Promo.Person m = new Promo.Person();
        m.name = boss.name;
        m.first = boss.first;
        m.last = boss.last.isEmpty() ? boss.name : boss.last;
        m.club = club;
        m.nation = boss.country;
        m.age = boss.age;
        m.position = "Manager";
        for (String u : Squad.photos(boss)) if (!m.photoTries.contains(u)) m.photoTries.add(u);
        m.photo = m.photoTries.isEmpty() ? "" : m.photoTries.get(0);
        Squad.Season s = null;
        try {
            s = boss.fotmob && !boss.id.isEmpty() ? Squad.season(boss.id) : null;
        } catch (RuntimeException ignored) {
            s = null;
        }
        if (s != null) record(m, s.figures);
        return m;
    }

    /** Pure: a manager's record from his season's figures ({label, value}: Matches, Won, Drawn, Lost). */
    static void record(Promo.Person m, List<String[]> figures) {
        for (String[] f : figures) {
            int v = num(f[1].replace(",", ""));
            switch (f[0]) {
                case "Matches": m.games = v; break;
                case "Won": m.won = v; break;
                case "Drawn": m.drawn = v; break;
                case "Lost": m.lost = v; break;
                default: break;
            }
        }
    }

    // ---- the meetings ----------------------------------------------------------------------------------------------------

    /**
     * Pure: the meetings on record from FotMob's head to head (its matches, newest first; homeTeam and awayTeam this game's
     * sides' FotMob ids): how many, the wins each way, the draws, the goals, the first one listed, each side's biggest win,
     * and the last five.
     */
    static void h2h(Promo.Facts f, JSONObject h2h, String homeTeam, String awayTeam) {
        JSONArray ms = h2h == null ? null : h2h.optJSONArray("matches");
        if (ms == null) return;
        int n = 0, hw = 0, dr = 0, aw = 0, hgs = 0, ags = 0, bigH = -1, bigA = -1;
        List<Promo.Meeting> last = new ArrayList<>();
        Promo.Meeting first = null;
        for (int i = 0; i < ms.length(); i++) {
            JSONObject m = ms.optJSONObject(i);
            if (m == null) continue;
            JSONObject st = m.optJSONObject("status");
            if (st == null || !st.optBoolean("finished") || st.optBoolean("cancelled")) continue;
            int[] g = goals(st.optString("scoreStr"));
            JSONObject mh = m.optJSONObject("home"), ma = m.optJSONObject("away");
            String hid = mh == null ? "" : mh.optString("id"), aid = ma == null ? "" : ma.optString("id");
            if (g == null || !(hid.equals(homeTeam) && aid.equals(awayTeam) || hid.equals(awayTeam) && aid.equals(homeTeam))) continue;
            n++;
            boolean same = hid.equals(homeTeam);
            int ours = same ? g[0] : g[1], theirs = same ? g[1] : g[0];
            hgs += ours;
            ags += theirs;
            JSONObject league = m.optJSONObject("league");
            Promo.Meeting meet = new Promo.Meeting(date(utc(m)), league == null ? "" : league.optString("name", ""),
                    mh == null ? "" : mh.optString("name"), g[0], ma == null ? "" : ma.optString("name"), g[1]);
            meet.homeId = hid;
            meet.awayId = aid;
            meet.scorers.clear();
            String id = m.optString("id", "");
            if (!id.isEmpty()) meet.scorers.add(new String[]{"#" + id, "", ""});
            if (ours > theirs) {
                hw++;
                if (ours - theirs > bigH) {
                    bigH = ours - theirs;
                    f.bigHome = meet;
                }
            } else if (ours == theirs) {
                dr++;
            } else {
                aw++;
                if (theirs - ours > bigA) {
                    bigA = theirs - ours;
                    f.bigAway = meet;
                }
            }
            if (last.size() < 5) last.add(meet);
            first = meet;
        }
        if (n == 0) return;
        f.meetings = n;
        f.homeWins = hw;
        f.draws = dr;
        f.awayWins = aw;
        f.homeGoals = hgs;
        f.awayGoals = ags;
        f.first = first;
        f.last.clear();
        f.last.addAll(last);
    }

    /**
     * The last meetings' scorers, each from FotMob's details of that game (five reads at most, made once ahead of the
     * break): its goals by player and minute; a meeting FotMob can't give keeps its score alone.
     */
    static void scorers(Promo.Facts f) {
        for (Promo.Meeting m : f.last) {
            String id = m.scorers.isEmpty() ? "" : m.scorers.get(0)[0];
            m.scorers.clear();
            if (!id.startsWith("#")) continue;
            int fm = num(id.substring(1));
            JSONObject d = fm > 0 ? FotMob.raw(fm) : null;
            if (d != null) goalsOf(d, m);
        }
    }

    /** Pure: a game's goals from FotMob's details (header.events: homeTeamGoals, awayTeamGoals), in minute order. */
    static void goalsOf(JSONObject details, Promo.Meeting m) {
        JSONObject h = details.optJSONObject("header");
        JSONObject ev = h == null ? null : h.optJSONObject("events");
        if (ev == null) return;
        List<String[]> all = new ArrayList<>();
        for (String[] side : new String[][]{{"homeTeamGoals", "h"}, {"awayTeamGoals", "a"}}) {
            JSONObject goals = ev.optJSONObject(side[0]);
            if (goals == null) continue;
            for (Iterator<String> it = goals.keys(); it.hasNext(); ) {
                String who = it.next();
                JSONArray list = goals.optJSONArray(who);
                for (int i = 0; list != null && i < list.length(); i++) {
                    JSONObject g = list.optJSONObject(i);
                    if (g == null) continue;
                    int min = g.optInt("time", -1);
                    String name = g.optString("nameStr", g.optString("fullName", who));
                    boolean own = g.optBoolean("ownGoal", false);
                    String pen = g.optBoolean("isPenalty", false) || "penalty".equalsIgnoreCase(g.optString("goalDescription")) ? " (pen)" : "";
                    all.add(new String[]{surname(name) + (own ? " (og)" : pen), min < 0 ? "" : min + "'", side[1],
                            String.valueOf(min < 0 ? 999 : min)});
                }
            }
        }
        all.sort((a, b) -> Integer.compare(num(a[3]), num(b[3])));
        for (String[] s : all) m.scorers.add(new String[]{s[0], s[1], s[2]});
    }

    // ---- the match so far -------------------------------------------------------------------------------------------------

    /**
     * At half time (full: at full time): this match so far from the board's last summary of it and FotMob's shared read:
     * the score, the goals, the stats (xG when FotMob has it), each side's best-rated player, at full time the table as it
     * stands (pre: the table before kick-off, Espn.table's rows, kept from the set before kick-off; null: no table page,
     * as one read now may already count this match and would count it twice).
     */
    public static Promo.Facts soFar(Game g, int[] shades, Espn.Summary s, boolean full, List<String[]> pre) {
        if (g == null || g.id == null) return null;
        Promo.Facts f = base(g, shades, full ? Promo.FULL : Promo.HALF);
        if (s != null) {
            goals(f, s.events);
            for (String[] st : s.stats) if (st.length >= 3) f.stats.add(new String[]{st[0], st[1], st[2]});
        }
        FotMob.Match m = null;
        try {
            m = FotMob.forGame(g.id, g.homeName, g.awayName, g.kickoff);
        } catch (RuntimeException ignored) {
            m = null;
        }
        if (m != null) {
            String[] xg = m.stats.get("expected_goals");
            if (xg != null && !xg[0].isEmpty() && !xg[1].isEmpty()) f.stats.add(1, new String[]{"Expected goals (xG)", xg[0], xg[1]});
            standout(f, m.homeTop, "h");
            standout(f, m.awayTop, "a");
        }
        if (full && pre != null) table(f, pre);
        return f;
    }

    /** Pure: the goals from the summary's events {minute, what, player, "home"/"away", ...}, in order. */
    static void goals(Promo.Facts f, List<String[]> events) {
        if (events == null) return;
        for (String[] e : events) {
            if (e.length < 4 || e[1] == null) continue;
            String what = e[1].toLowerCase(Locale.ROOT);
            if (!what.contains("goal") || what.contains("disallowed") || what.contains("no goal")) continue;
            String mark = what.contains("own") ? "og" : what.contains("penalty") ? "pen" : "";
            f.goals.add(new String[]{e[0], surname(e[2]), "home".equals(e[3]) ? "h" : "a", mark});
        }
    }

    private static void standout(Promo.Facts f, String[] top, String side) {
        if (top == null || top.length < 3 || top[0] == null || top[0].isEmpty()) return;
        int id = num(top[2]);
        Promo.Person p = new Promo.Person(top[0], id > 0 ? FotMob.photoUrl(id) : "");
        if (!p.photo.isEmpty()) p.photoTries.add(p.photo);
        p.rating = top[1] == null ? "" : top[1];
        p.role = side;
        f.standouts.add(p);
    }

    /**
     * Pure: the table as it stands at full time: the rows before kick-off (Espn.table's) with this result added to the two
     * sides (the points, the game, the goal difference), sorted again by points then goal difference; each row's places
     * moved, and its crest. The rows round the two sides (eight), both kept.
     */
    static void table(Promo.Facts f, List<String[]> before) {
        f.table.clear();
        if (before == null || before.size() < 4 || f.homeScore < 0 || f.awayScore < 0) return;
        List<int[]> rows = new ArrayList<>();
        List<String[]> src = new ArrayList<>();
        String group = null;
        for (String[] r : before) {
            if (r.length < 8) continue;
            boolean ours = r[1].equals(f.home.id) || r[1].equals(f.away.id);
            if (ours && group == null) group = r[7];
        }
        if (group == null) return;
        for (String[] r : before) {
            if (r.length < 8 || !r[7].equals(group)) continue;
            int pts = num(r[6]), gd = num(r[5].replace("+", "")), pl = num(r[4]);
            if (r[1].equals(f.home.id) || r[1].equals(f.away.id)) {
                boolean home = r[1].equals(f.home.id);
                int us = home ? f.homeScore : f.awayScore, them = home ? f.awayScore : f.homeScore;
                pts += us > them ? 3 : us == them ? 1 : 0;
                gd += us - them;
                pl += 1;
            }
            rows.add(new int[]{src.size(), num(r[0]), pts, gd, pl});
            src.add(r);
        }
        List<int[]> sorted = new ArrayList<>(rows);
        sorted.sort((a, b) -> a[2] != b[2] ? Integer.compare(b[2], a[2]) : a[3] != b[3] ? Integer.compare(b[3], a[3])
                : Integer.compare(a[1], b[1]));
        int hi = -1, ai = -1;
        for (int i = 0; i < sorted.size(); i++) {
            String id = src.get(sorted.get(i)[0])[1];
            if (id.equals(f.home.id)) hi = i;
            if (id.equals(f.away.id)) ai = i;
        }
        if (hi < 0 || ai < 0) return;
        int lo = Math.min(hi, ai), top = Math.max(hi, ai);
        int from = Math.max(0, Math.min(lo - 1, sorted.size() - 8));
        if (top - from >= 8) from = Math.max(0, top - 7);
        for (int i = from; i < Math.min(sorted.size(), from + 8); i++) {
            int[] r = sorted.get(i);
            String[] s = src.get(r[0]);
            int moved = r[1] - (i + 1);
            String crest = s[3] != null && !s[3].isEmpty() ? s[3] : Espn.crest(s[1]);
            f.table.add(new String[]{String.valueOf(i + 1), s[2], String.valueOf(r[4]), (r[3] > 0 ? "+" : "") + r[3],
                    String.valueOf(r[2]), moved > 0 ? "+" + moved : moved < 0 ? String.valueOf(moved) : "", s[1], crest});
        }
    }

    // ---- small things ------------------------------------------------------------------------------------------------------

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.UK);

    /** Pure: an ISO time or day as "12 Jan 2025" in the TV's zone ("" for none). */
    static String date(String iso) {
        if (iso == null || iso.isEmpty()) return "";
        try {
            Instant t = iso.length() <= 10 ? java.time.LocalDate.parse(iso).atStartOfDay(ZoneId.systemDefault()).toInstant()
                    : Instant.parse(iso.endsWith("Z") || iso.contains("+") ? iso.replace("+00:00", "Z") : iso + "Z");
            return DAY.format(t.atZone(ZoneId.systemDefault()));
        } catch (RuntimeException e) {
            try {
                return DAY.format(java.time.OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault()));
            } catch (RuntimeException e2) {
                return "";
            }
        }
    }

    private static String utc(JSONObject m) {
        JSONObject t = m.optJSONObject("time");
        return t == null ? "" : t.optString("utcTime", "");
    }

    /** Pure: "2 - 1" as {2, 1}; null for anything else. */
    static int[] goals(String score) {
        if (score == null) return null;
        String[] p = score.split("-");
        if (p.length != 2) return null;
        try {
            return new int[]{Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim())};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Pure: a full name's surname for a scorer's line ("Bukayo Saka" "Saka", "Vinícius Júnior" "Júnior"). */
    static String surname(String full) {
        if (full == null) return "";
        String s = full.trim();
        int sp = s.lastIndexOf(' ');
        return sp > 0 ? s.substring(sp + 1) : s;
    }

    private static String plain(String s) {
        if (s == null) return "";
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z ]", "").trim().replaceAll(" +", " ");
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    /** Pure: a whole number in words ("12", " 3 "), -1 for anything else. */
    static int num(String s) {
        if (s == null) return -1;
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
