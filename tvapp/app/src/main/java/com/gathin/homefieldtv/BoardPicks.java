package com.gathin.homefieldtv;

import android.content.Context;
import android.graphics.Rect;
import android.view.View;
import android.widget.FrameLayout;

import com.gathin.broadcast.FamilyPicks;
import com.gathin.broadcast.PreStrip;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.prefs.Profiles;
import com.gathin.homefieldtv.sports.Game;

import java.time.ZoneId;
import java.util.List;

/**
 * Family predictions over Homefield TV's player, BoardLayer's part of it kept here (FamilyPicks, PicksStore): at full time
 * on the picture the result is kept and, once nothing else is on the picture (the full-time pop-up, the table and stats,
 * what slides out beside the board: BoardLayer's busy), the family's leaderboard comes up by the board for CARD_MS
 * (PicksCard), going at once if anything else comes. Before kick-off the facts' strip says how many picks are in, and
 * the menu's "Family predictions" line opens the score picker for the profile in use (PickPanel).
 */
final class BoardPicks {
    /** A card not shown within this long of full time is let go (the picture moved on). */
    static final long FRESH_MS = 5 * 60_000L;

    final PicksCard card;
    final PickPanel panel;
    private final Context app;
    /** The game whose card is due (null: none), when full time reached the picture, its lines once made. */
    private String dueGame, doneFor;
    private long dueAt = -1, shownAt = -1;
    private boolean making;
    private List<FamilyPicks.Row> dueRows;
    private int dueH, dueA;

    BoardPicks(Context c) {
        app = c.getApplicationContext();
        card = new PicksCard(c);
        panel = new PickPanel(c);
    }

    /** Full time reached the picture for game g at score (as the board showed it): the result kept, the card made ready. */
    void fullTime(Game g, int[] score, long now) {
        if (g == null || g.id == null || score == null || g.id.equals(doneFor) || !PicksStore.on(app)) return;
        doneFor = g.id;
        dueGame = g.id;
        dueAt = now;
        dueRows = null;
        making = true;
        int h = score[0], a = score[1];
        Exec.io(() -> {
            List<FamilyPicks.Row> rows;
            try {
                FamilyPicks.Book b = PicksStore.book(app);
                PicksStore.result(app, b, g, h, a);
                rows = FamilyPicks.card(b, g.id, h, a, g.kickoff, ZoneId.systemDefault());
            } catch (RuntimeException e) {
                rows = null;
            }
            List<FamilyPicks.Row> got = rows;
            Exec.main(() -> {
                making = false;
                if (!g.id.equals(dueGame)) return;
                if (got == null || got.isEmpty()) {
                    dueGame = null;
                    return;
                }
                dueRows = got;
                dueH = h;
                dueA = a;
            });
        });
    }

    /** Lines made elsewhere (the previews and tests): the card due now. */
    void dueNow(String gameId, List<FamilyPicks.Row> rows, int h, int a, long now) {
        dueGame = gameId;
        doneFor = gameId;
        dueAt = now;
        dueRows = rows;
        dueH = h;
        dueA = a;
        making = false;
    }

    /**
     * Each second: the card up when it is due and nothing else is on the picture (busy), by the board (under it, or over it
     * when the board is low); away after CARD_MS, or at once when anything else comes.
     */
    void step(long now, boolean busy, Rect board, int sw, int sh, java.util.function.Supplier<PreStrip.Look> look) {
        if (showing()) {
            if (busy || now - shownAt >= FamilyPicks.CARD_MS) hide();
            return;
        }
        if (dueGame == null || making) return;
        if (now - dueAt > FRESH_MS || !PicksStore.on(app)) {
            dueGame = null;
            return;
        }
        if (busy || dueRows == null || sw <= 0) return;
        card.set(dueRows, dueH, dueA, look == null ? null : look.get());
        place(board, sw, sh);
        card.setAlpha(Motion.lite() ? 1f : 0f);
        card.setVisibility(View.VISIBLE);
        if (!Motion.lite()) card.animate().alpha(1f).setDuration(260L).start();
        shownAt = now;
        dueGame = null;
    }

    /** Where it sits: under the board, its left edge with the board's; over it when there is no room under. */
    void place(Rect board, int sw, int sh) {
        int[] s = card.size();
        int margin = Math.round(sw * 0.02f), gap = Math.round(Ui.f(10));
        int left, top;
        if (board == null || board.width() <= 0) {
            left = Math.round(sw * 0.05f);
            top = Math.round(sh * 0.06f);
        } else {
            left = board.left;
            top = board.bottom + gap;
            if (top + s[1] > sh - margin) top = board.top - gap - s[1];
        }
        left = Math.max(margin, Math.min(sw - margin - s[0], left));
        top = Math.max(margin / 2, Math.min(sh - margin / 2 - s[1], top));
        FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) card.getLayoutParams();
        if (l == null) return;
        if (l.width != s[0] || l.height != s[1] || l.leftMargin != left || l.topMargin != top) {
            l.width = s[0];
            l.height = s[1];
            l.leftMargin = left;
            l.topMargin = top;
            card.setLayoutParams(l);
        }
    }

    boolean showing() {
        return card.getVisibility() == View.VISIBLE;
    }

    /** Whether a card is due or up (the others wait for it: one thing at a time on the picture). */
    boolean busy() {
        return showing() || dueGame != null && dueRows != null;
    }

    void hide() {
        card.animate().cancel();
        card.setVisibility(View.GONE);
    }

    /** Covered, another channel or the live screen gone: the card away and nothing left due. */
    void away() {
        hide();
        dueGame = null;
        panel.close();
    }

    // ---- before kick-off ------------------------------------------------------------------------------------------------

    /** The facts' line before kick-off (off the main thread), or null with predictions off. */
    com.gathin.broadcast.PreFacts.Fact fact(Game g) {
        try {
            return PicksStore.fact(app, g);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * The menu's "Family predictions" OK: the score picker for the profile in use, up now (null), or why it can't be (the
     * words for the note: no game, too late, switched off). saved runs with the pick's words once one is kept.
     */
    String[] openPicker(Game g, long now, java.util.function.Consumer<String> saved, Runnable closed) {
        if (!PicksStore.on(app)) return new String[]{"Family predictions are off", "Switch them on with Left or Right on this line"};
        if (g == null) return new String[]{"No match on this channel now", "Predict the score of the match on this channel before it starts"};
        if (g.state != Game.PRE || !FamilyPicks.open(g.kickoff, now)) {
            return new String[]{"Picks are locked", "They lock at kick-off: the family's leaderboard comes at full time"};
        }
        Profiles.Profile p = Profiles.active(app);
        FamilyPicks.Book b = PicksStore.book(app);
        FamilyPicks.Pick mine = b.of(g.id, PicksStore.tag(p));
        int others = 0;
        for (FamilyPicks.Pick k : b.forGame(g.id)) if (!k.who.equals(PicksStore.tag(p))) others++;
        String note = others == 0 ? "no family picks yet" : others + (others == 1 ? " other family pick in" : " other family picks in");
        String home = PicksStore.name(g, true), away = PicksStore.name(g, false);
        panel.show(p.name, home, away, mine == null ? 0 : mine.h, mine == null ? 0 : mine.a, g.kickoff, note, (h, a) -> {
            boolean kept = PicksStore.pick(app, g, p, h, a, System.currentTimeMillis());
            if (kept && saved != null) saved.accept(FamilyPicks.pickWords(home, away, h, a).replace("Your pick: ", ""));
            return kept;
        }, closed);
        return null;
    }
}
