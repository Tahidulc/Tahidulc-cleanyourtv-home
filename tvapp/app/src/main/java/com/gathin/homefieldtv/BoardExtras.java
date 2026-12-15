package com.gathin.homefieldtv;

import android.content.Context;
import android.graphics.Rect;

import com.gathin.broadcast.AsSeen;
import com.gathin.broadcast.MatchExtras;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.sports.BoardClock;
import com.gathin.homefieldtv.sports.BoardTime;
import com.gathin.homefieldtv.sports.Espn;
import com.gathin.homefieldtv.sports.Game;

import java.util.Locale;
import java.util.Set;

/**
 * The board's match extras (MatchExtras: Player in focus, cards and bans, a tie's aggregate), BoardLayer's part of them
 * kept here: the game, the summary's and FotMob's reads handed over as they come (each stamped: used once the picture has
 * reached it), the squads' season read once a game off the main thread at the lowest priority, and each second where the
 * board is and whether anything of its own is out.
 */
final class BoardExtras {
    final MatchExtras x;
    private String gameFor = "";
    private final MatchExtras.Now now = new MatchExtras.Now();

    BoardExtras(Context c, MatchExtras.Faces faces) {
        x = new MatchExtras(c, faces);
    }

    /** The board's game this second: another one, all it had goes; the club the family follows looked up once. */
    void game(Context c, Game g, BoardBug bug) {
        if (g == null || g.id == null) return;
        MatchExtras.Match m = x.match();
        if (!g.id.equals(gameFor)) {
            gameFor = g.id;
            m = new MatchExtras.Match();
            m.id = g.id;
            m.slug = g.slug == null ? "" : g.slug;
            m.homeName = nz(g.homeName);
            m.awayName = nz(g.awayName);
            m.homeId = nz(g.homeId);
            m.awayId = nz(g.awayId);
            Set<String> starred = HighlightsRow.starred(c);
            m.followed = starred.contains(m.homeId) ? 1 : starred.contains(m.awayId) ? 2 : 0;
            m.weeks = MatchExtras.weeks(null, m.homeId, m.awayId, g.kickoff);
            x.game(m);
        }
        m.homeCrest = bug.lineupsPicture(true);
        m.awayCrest = bug.lineupsPicture(false);
    }

    /** The game's summary read at stamp st: its line-ups, its events, a tie; the squads' season asked for once. */
    void summarised(Context c, Game g, Espn.Summary s, AsSeen.Stamp st) {
        if (g == null || s == null || !g.id.equals(gameFor)) return;
        x.read(st, s.homeLineup, s.awayLineup, s.events);
        x.tie(s.tie);
        if (!s.table.isEmpty()) x.match().weeks = MatchExtras.weeks(s.table, x.match().homeId, x.match().awayId, g.kickoff);
        if (!x.wantsSeason(BoardPrefs.bansOn(c))) return;
        String id = g.id, slug = g.slug, home = g.homeId, away = g.awayId;
        Exec.io(() -> MatchExtras.lowly(() -> {
            java.util.Map<String, Integer> got;
            try {
                got = MatchExtras.seasonOf(Espn.roster(slug, home), Espn.roster(slug, away));
            } catch (RuntimeException | OutOfMemoryError e) {
                got = null;
            }
            java.util.Map<String, Integer> season = got;
            Exec.main(() -> x.season(id, season));
        }));
    }

    /** FotMob's read for the board's game (its players' figures, a tie when ESPN gives none), at stamp st. */
    void fotmob(Game g, BoardTime.FotMobRead fm, AsSeen.Stamp st) {
        if (g == null || fm == null || !g.id.equals(gameFor)) return;
        x.fotmob(st, fm.players);
        if (x.tie() == null) x.tie(fm.tie);
    }

    /**
     * This second: the board's look and place, the picture, whether anything of its own is out (busy) and whether the board
     * is up; what is due comes, placed by the board or where the pop-ups go.
     */
    void tick(Context c, long now, AsSeen.Picture picture, BoardBug.Look l, BoardClock.Reading r, Game g, BoardBug bug, Rect board,
              int row, int sw, int sh, boolean up, boolean busy, String popPlace, Espn.Summary last) {
        MatchExtras.Now n = this.now;
        n.now = now;
        n.picture = picture;
        n.clock = l == null ? "" : l.clock;
        n.live = l != null && l.live && r != null && r.state == Game.LIVE;
        n.halftime = r != null && r.halftime;
        n.shootout = shootout(g, r, last);
        n.home = r == null ? -1 : r.home;
        n.away = r == null ? -1 : r.away;
        n.et = l == null || l.et == null ? "" : l.et;
        n.boardUp = up && g != null && g.id.equals(gameFor);
        n.busy = busy;
        n.frameX = 0;
        n.frameY = 0;
        n.frameW = sw;
        n.frameH = sh;
        n.boardX = board.left;
        n.boardY = board.top;
        n.boardW = board.width();
        n.boardH = board.height();
        n.row = row;
        n.look = bug.preStripLook();
        n.light = com.gathin.broadcast.KitBoards.sky(bug.kind());
        n.lite = Motion.lite();
        n.popPlace = popPlace;
        n.spotOn = BoardPrefs.spotlightOn(c);
        n.bansOn = BoardPrefs.bansOn(c);
        n.aggOn = BoardPrefs.aggregateOn(c);
        n.saidByCard = false;
        MatchExtras.Match m = x.match();
        if (l != null) {
            m.homeColour = l.homeColour;
            m.awayColour = l.awayColour;
        }
        x.tick(n);
    }

    /** Pure: the game in its penalty shootout (ESPN's fifth period, its words, or the summary's kicks past 120 minutes). */
    static boolean shootout(Game g, BoardClock.Reading r, Espn.Summary last) {
        if (g != null && g.period >= 5) return true;
        String d = r == null || r.detail == null ? "" : r.detail.toLowerCase(Locale.ROOT);
        if (d.contains("pen") || d.contains("shootout")) return true;
        return last != null && (!last.homePens.isEmpty() || !last.awayPens.isEmpty())
                && r != null && com.gathin.broadcast.Spotlight.minute(r.detail) >= 120;
    }

    /** The game let go. */
    void reset() {
        gameFor = "";
        x.game(null);
        x.reset();
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
