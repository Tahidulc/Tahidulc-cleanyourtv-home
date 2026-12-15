package com.gathin.homefieldtv;

import android.content.Context;
import android.graphics.Rect;
import android.view.View;
import android.widget.FrameLayout;

import com.gathin.broadcast.PreFacts;
import com.gathin.broadcast.PreKick;
import com.gathin.broadcast.PreStrip;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.sports.Espn;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.PreFactsFeed;

import java.util.ArrayList;
import java.util.List;

/**
 * The board before kick-off (PreKick), BoardLayer's part of it kept here: the countdown dressed onto the board's look as
 * the picture goes, and the strip of match facts under the board (PreStrip) with its LINE-UPS IN tab. Each second the
 * board's look changes only in its clock's words (the board draws them again, no new layout); the facts are made again
 * at most once a minute off the main thread from what the board has already read (PreFactsFeed).
 */
final class BoardPreKick {
    /** The facts made again this often (the summary and FotMob are read no more often before kick-off). */
    static final long FACTS_MS = 60_000L;
    /**
     * The strip's line in the board's heights (a third bigger than the board's own words, to read from the sofa; two
     * lines of it, PreStrip.TWO, when a fact needs them), and how far it tucks under the board in its line's heights.
     */
    static final float TALL = 0.75f, TUCK = 0.16f;

    final PreStrip strip;
    private final PreKick.Run run = new PreKick.Run();
    private PreKick.Shown shown = new PreKick.Shown();
    private String factsFor = "";
    private Espn.Summary factsFrom;
    private long nextFacts;
    private boolean making;
    private List<PreFacts.Fact> facts = new ArrayList<>();
    private boolean lineupsIn;
    /** A fact of the family's own (BoardPicks: how many predictions are in), asked off the main thread; null for none. */
    java.util.function.Function<Game, PreFacts.Fact> extra;

    BoardPreKick(Context c) {
        strip = new PreStrip(c);
        strip.lite(Motion.lite());
    }

    /** What it shows this second (NONE when nothing: the board as ever). */
    PreKick.Shown shown() {
        return shown;
    }

    /**
     * The board's look this second before kick-off: l as it is (the kick-off's time chosen, or none of it now), else the
     * clubs and "v" with the countdown, KICK-OFF or SOON in the clock's place (PreKick.Run: as the picture goes).
     */
    BoardBug.Look dress(Game g, BoardBug.Look l, String mode, long now, long screenNow, boolean pictureOn, boolean scoresOn) {
        if (g == null || !PreKick.counts(mode)) {
            shown = new PreKick.Shown();
            return l;
        }
        shown = run.at(g.id, g.kickoff, screenNow, pictureOn, scoresOn, now);
        if (!shown.on()) return l;
        BoardBug.Look p = BoardLayer.preLook(g);
        p.clock = shown.clock;
        p.preOn = true;
        p.pre = shown.label;
        p.preFrom = shown.pulseFrom;
        return p;
    }

    /**
     * The facts made again when due (once a minute, or a new summary read): off the main thread, handed to the strip on
     * it. Only before kick-off with the facts' strip chosen.
     */
    void facts(Context c, Game g, Espn.Summary s, String mode, long now) {
        if (g == null || !PreKick.strip(mode) || !shown.on()) return;
        lineupsIn = s != null && !s.homeLineup.isEmpty() && !s.awayLineup.isEmpty();
        boolean fresh = !g.id.equals(factsFor) || s != factsFrom || now >= nextFacts;
        if (making || !fresh) return;
        making = true;
        factsFor = g.id;
        factsFrom = s;
        nextFacts = now + FACTS_MS;
        Context app = c.getApplicationContext();
        java.util.function.Function<Game, PreFacts.Fact> own = extra;
        Exec.io(() -> {
            List<PreFacts.Fact> got;
            try {
                got = PreFactsFeed.facts(g, s, HighlightsRow.starred(app), now);
                PreFacts.Fact more = own == null ? null : own.apply(g);
                if (got != null && more != null) {
                    got = new ArrayList<>(got);
                    got.add(Math.min(1, got.size()), more);
                }
            } catch (RuntimeException | OutOfMemoryError e) {
                got = null;
            }
            List<PreFacts.Fact> list = got;
            Exec.main(() -> {
                making = false;
                if (list == null || !g.id.equals(factsFor)) return;
                facts = list;
                strip.facts(list);
            });
        });
    }

    /** Facts made elsewhere (the previews and tests). */
    void factsNow(List<PreFacts.Fact> list, boolean lineups) {
        facts = list == null ? new ArrayList<>() : list;
        lineupsIn = lineups;
        strip.facts(facts);
    }

    /**
     * The strip's words and its place under the board (over it when the board is too low), shown while the board is up
     * before kick-off: its facts and the tab with the facts chosen, else (Countdown only) Homefield's mark and its words
     * alone for a board that does not draw them itself. As wide as its facts need, up to PreStrip.MOST_W of the screen
     * (never narrower than most of the board); a fact wider than that on two lines.
     */
    void place(BoardBug bug, Rect board, int boardH, int sw, int sh, boolean up, String mode, long now) {
        boolean withFacts = PreKick.strip(mode);
        boolean ownWords = bug.drawsPre();
        if (shown.on()) {
            strip.look(bug.preStripLook());
            strip.lead(ownWords ? null : shown.label, shown.pulseFrom);
            strip.facts(withFacts ? facts : null);
            strip.lineups(withFacts && lineupsIn, "OK");
        }
        boolean on = up && shown.on() && strip.hasContent() && board.width() > 0;
        if (!on) {
            strip.show(false);
            return;
        }
        int u = Math.max(8, Math.round(boardH * TALL)), margin = Math.round(sw * 0.02f);
        int least = Math.round(board.width() * 0.8f), room = Math.max(1, sw - 2 * margin);
        int[] size = strip.sizeFor(u, Math.min(room, PreStrip.most(sw, least)));
        int w = Math.min(room, Math.max(least, size[0])), h = size[1];
        int left = Math.max(margin, Math.min(sw - margin - w, board.centerX() - w / 2));
        int tuck = Math.round(u * TUCK), top = board.bottom - tuck;
        if (top + h > sh - margin / 2) top = board.top - h + tuck;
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

    /** OK on the board before kick-off: the line-ups when its tab is there (true: taken). */
    boolean ok(Runnable openLineups) {
        if (!strip.tabShown() || strip.getVisibility() != View.VISIBLE) return false;
        openLineups.run();
        return true;
    }

    /** The facts made for this game (empty: none yet, or another game's), for the match card's panel before kick-off. */
    List<PreFacts.Fact> factsFor(String gameId) {
        return gameId != null && gameId.equals(factsFor) ? new ArrayList<>(facts) : new ArrayList<>();
    }

    /** The game let go: its countdown and facts too. */
    void reset() {
        shown = new PreKick.Shown();
        facts = new ArrayList<>();
        factsFor = "";
        factsFrom = null;
        nextFacts = 0;
        lineupsIn = false;
        strip.facts(null);
        strip.lineups(false, "OK");
        strip.show(false);
    }
}
