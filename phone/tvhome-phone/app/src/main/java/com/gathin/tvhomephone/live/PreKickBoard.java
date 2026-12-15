package com.gathin.tvhomephone.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.widget.FrameLayout;

import com.gathin.broadcast.PreFacts;
import com.gathin.broadcast.PreKick;
import com.gathin.broadcast.PreStrip;
import com.gathin.tvhomephone.sports.Clubs;
import com.gathin.tvhomephone.sports.Espn;
import com.gathin.tvhomephone.sports.Game;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The phone's board before kick-off (PreKick), as Homefield TV's: the countdown dressed onto the board's look as the
 * picture goes, and the strip of match facts under the board (PreStrip) with its LINE-UPS IN tab, a tap on it opening
 * the line-ups. The facts are made with each read of the game's summary (ScoreBoard.readStats, off the main thread),
 * from what it read; nothing more is read for them.
 */
final class PreKickBoard {
    /**
     * The strip's line in the board's heights (bigger than the board's own words, to read at a glance; two lines of it,
     * PreStrip.TWO, when a fact needs them), and how far it tucks under the board in its line's heights.
     */
    static final float TALL = 0.82f, TUCK = 0.16f;

    final PreStrip strip;
    private final PreKick.Run run = new PreKick.Run();
    private PreKick.Shown shown = new PreKick.Shown();
    private String factsFor = "";
    private List<PreFacts.Fact> facts = new ArrayList<>();
    private boolean lineupsIn;

    PreKickBoard(Context c) {
        strip = new PreStrip(c);
    }

    /** What the board shows before kick-off, as chosen ("Before kick-off"; synced as board.prekick). */
    static String mode(Context c) {
        return PreKick.of(prefs(c).getString(PreKick.KEY, null));
    }

    static void setMode(Context c, String mode) {
        prefs(c).edit().putString(PreKick.KEY, PreKick.of(mode)).apply();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("score_overlay", Context.MODE_PRIVATE);
    }

    PreKick.Shown shown() {
        return shown;
    }

    /**
     * The board's look now: l as it is (the kick-off's time chosen, or none of it now), else the clubs and "v" with the
     * countdown, KICK-OFF or SOON in the clock's place. g is the game as the picture has it (its state the picture's),
     * scoresOn whether the latest read has it started (the picture may be behind it).
     */
    OverlayBug.Look dress(Game g, OverlayBug.Look l, String mode, long now, long screenNow, boolean scoresOn) {
        if (g == null || l == null || l.f1 || !PreKick.counts(mode)) {
            shown = new PreKick.Shown();
            return l;
        }
        shown = run.at(g.id, g.kickoff, screenNow, g.state != Game.PRE, scoresOn, now);
        if (!shown.on()) return l;
        l.score = "v";
        l.live = false;
        l.stoppage = false;
        l.added = "";
        l.clock = shown.clock;
        l.preOn = true;
        l.pre = shown.label;
        l.preFrom = shown.pulseFrom;
        return l;
    }

    /** Pure but for the clubs' list: the facts from a read of the game before kick-off (off the main thread). */
    static List<PreFacts.Fact> facts(Context c, Game g, Espn.Summary s, FotMob.Match m, long now) {
        Set<String> starred;
        try {
            starred = Clubs.starred(c);
        } catch (RuntimeException e) {
            starred = null;
        }
        return PreFacts.build(input(g, s, m, starred, now));
    }

    /** Pure: what the facts are made from. */
    static PreFacts.Input input(Game g, Espn.Summary s, FotMob.Match m, Set<String> starred, long now) {
        PreFacts.Input in = new PreFacts.Input();
        in.now = now;
        in.open = "tap";
        if (g == null) return in;
        in.home = word(g.homeName, g.home);
        in.away = word(g.awayName, g.away);
        in.homeCode = word(g.home, g.homeName);
        in.awayCode = word(g.away, g.awayName);
        in.homeId = g.homeId == null ? "" : g.homeId;
        in.awayId = g.awayId == null ? "" : g.awayId;
        in.venue = g.venue == null ? "" : g.venue;
        in.kickoff = g.kickoff;
        in.homeForm = g.homeForm == null ? "" : g.homeForm;
        in.awayForm = g.awayForm == null ? "" : g.awayForm;
        if (s != null) {
            in.homeLast.addAll(s.homeLast);
            in.awayLast.addAll(s.awayLast);
            in.table.addAll(s.table);
            in.leaders.addAll(s.leaders);
            in.meetings.addAll(s.meetings);
            if (s.chances != null && s.chances.length == 3) {
                in.win = new int[]{(int) Math.round(s.chances[0] * 100), (int) Math.round(s.chances[1] * 100),
                        (int) Math.round(s.chances[2] * 100)};
            }
            in.referee = s.referee == null ? "" : s.referee;
            in.lineups = !s.homeLineup.isEmpty() && !s.awayLineup.isEmpty();
            in.homeShape = s.homeFormation == null ? "" : s.homeFormation;
            in.awayShape = s.awayFormation == null ? "" : s.awayFormation;
            if (!s.homeId.isEmpty()) in.homeId = s.homeId;
            if (!s.awayId.isEmpty()) in.awayId = s.awayId;
        }
        if (starred != null) in.mine = !in.homeId.isEmpty() && starred.contains(in.homeId) ? 1
                : !in.awayId.isEmpty() && starred.contains(in.awayId) ? 2 : 0;
        if (m != null) {
            in.h2h = m.h2h;
            in.homeRun = m.homeForm;
            in.awayRun = m.awayForm;
            in.homeTeamId = m.homeTeamId;
            in.awayTeamId = m.awayTeamId;
            if (in.referee.isEmpty() && m.referee != null) in.referee = m.referee;
            in.refereeCountry = m.refereeCountry == null ? "" : m.refereeCountry;
            if (m.weatherIcon >= 0) {
                in.sky = com.gathin.broadcast.BoardFx.sky(m.weatherIcon, m.rain, m.snow, m.windKmh, m.cloudCover);
                in.windKmh = m.windKmh;
            }
        }
        return in;
    }

    private static String word(String a, String b) {
        return a != null && !a.isEmpty() ? a : b == null ? "" : b;
    }

    /** The facts made from a read (main thread): for game id, and whether its line-ups are in. */
    /** The facts kept for this game (empty: none yet, or another game's), for the match card's panel before kick-off. */
    List<PreFacts.Fact> factsFor(String id) {
        return id != null && id.equals(factsFor) ? new ArrayList<>(facts) : new ArrayList<>();
    }

    void facts(String id, List<PreFacts.Fact> list, boolean lineups) {
        if (list == null) return;
        factsFor = id == null ? "" : id;
        facts = list;
        lineupsIn = lineups;
    }

    /**
     * The strip's words and its place (left, top, w, h, worked out by ScoreBoard from the board's), shown while the board
     * is up before kick-off: its facts and the tab with the facts chosen, else (Countdown only) Homefield's mark and its
     * words alone for a board that does not draw them itself.
     */
    void place(OverlayBug bug, String gameId, String mode, boolean up, int left, int top, int w, int h, long now) {
        words(bug, gameId, mode);
        if (!up || !shown.on() || !strip.hasContent() || w <= 0 || h <= 0) {
            strip.show(false);
            return;
        }
        FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) strip.getLayoutParams();
        if (l.width != w || l.height != h || l.leftMargin != left || l.topMargin != top) {
            l.width = w;
            l.height = h;
            l.leftMargin = left;
            l.topMargin = top;
            strip.setLayoutParams(l);
        }
        strip.show(true);
        strip.tick(now);
    }

    /**
     * What the strip says now (its look, Homefield's mark's words, the facts, the tab), before its size is worked out
     * for them (ScoreBoard, PreStrip.sizeFor); again in place (nothing done when nothing changed).
     */
    void words(OverlayBug bug, String gameId, String mode) {
        if (!shown.on()) return;
        boolean withFacts = PreKick.strip(mode) && factsFor.equals(gameId == null ? "" : gameId);
        strip.look(bug.preStripLook());
        strip.lead(bug.drawsPre() ? null : shown.label, shown.pulseFrom);
        strip.facts(withFacts ? facts : null);
        strip.lineups(withFacts && lineupsIn, "TAP");
    }

    /** The game let go. */
    void reset() {
        shown = new PreKick.Shown();
        facts = new ArrayList<>();
        factsFor = "";
        lineupsIn = false;
        strip.facts(null);
        strip.lineups(false, "TAP");
        strip.show(false);
    }
}
