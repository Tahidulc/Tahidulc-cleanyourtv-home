package com.gathin.homefieldtv;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.gathin.broadcast.FixturePosters;
import com.gathin.broadcast.FixtureStills;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.sports.FotMob;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.Matching;

import java.util.List;

/**
 * Sports' fixtures as their card posters (FixtureStills): the game the remote rests on in the hub, and the header of a
 * game's own page, shown as the match card the scoreboard plays before kick-off, at half time and at full time, in the
 * look chosen for it (Card reveal: the classic card chosen means no poster here either). One set of finished pictures
 * for the app, made at the hub's size and drawn smaller on the game's page, so the page a game opens on has its poster
 * at once. They are let go a little after Sports is left.
 */
final class SportsPosters {
    private SportsPosters() {}

    /** The poster on the hub's game card, design px (16:9); the game page's header draws the same picture smaller. */
    static final float W = 740f, H = 416f;
    /** Finished pictures kept (about 1.2 MB each at 1080p). */
    static final int KEEP = 4;
    /** How long after Sports is left they are let go. */
    static final long LEAVE_MS = 30_000L;

    /** Previews and tests: the posters made this way, on the calling thread (null: the device's own). */
    static volatile FixtureStills.Maker maker;

    private static FixtureStills stills;
    private static final Handler H_MAIN = new Handler(Looper.getMainLooper());
    private static final Runnable LEFT = () -> {
        if (stills != null) stills.forget();
    };

    /** The app's stills (main thread). */
    static FixtureStills stills(Context c) {
        if (stills == null) {
            stills = maker != null ? new FixtureStills(c, maker, Runnable::run, Runnable::run, KEEP) : new FixtureStills(c, KEEP);
        }
        return stills;
    }

    /** Tests: the stills made again (after maker is set or taken off). */
    static void reset() {
        if (stills != null) stills.forget();
        stills = null;
    }

    /** A Sports page is shown: its pictures stay, and it is the one told when one is made. */
    static void enter(Context c, Runnable changed) {
        H_MAIN.removeCallbacks(LEFT);
        stills(c).listener(changed);
    }

    /** A Sports page is hidden: the pictures go unless another is shown soon (a game's page over the hub, and back). */
    static void leave() {
        H_MAIN.removeCallbacks(LEFT);
        if (stills == null) return;
        stills.rest();
        H_MAIN.postDelayed(LEFT, LEAVE_MS);
    }

    /** Whether fixtures show as posters: a poster look is chosen for the card (and, in the tests, a maker is given). */
    static boolean on(Context c) {
        if (Exec.inline && maker == null) return false;
        return FixturePosters.poster(BoardPrefs.cardReveal(c));
    }

    /**
     * What to ask the stills for a football game as it stands (main thread; not each frame): null when it can have no
     * poster (no game, or the classic card chosen). rows: the family's channels showing it, best first, or null.
     */
    static FixtureStills.Want want(Context c, Game g, List<Matching.Row> rows) {
        if (g == null || g.id == null || g.id.isEmpty() || !on(c)) return null;
        FixtureStills.Want w = new FixtureStills.Want();
        w.in = inputs(c, g, rows);
        w.moment = FixtureStills.moment(g.state == Game.LIVE, g.halftime, g.state == Game.POST);
        // (its own label says LIVE alone: the clock turns each second on the page beside it, and no still is made each minute)
        w.clock = "";
        boolean begun = g.state != Game.PRE;
        w.home = begun ? g.homeScore : -1;
        w.away = begun ? g.awayScore : -1;
        w.w = Math.max(1, Math.round(Ui.f(W)));
        w.h = Math.max(1, Math.round(Ui.f(H)));
        return w;
    }

    /** The poster's inputs for a game, as the scoreboard gives them for its own (BoardLayer.posterInputs), without line-ups. */
    static FixturePosters.Inputs inputs(Context c, Game g, List<Matching.Row> rows) {
        FixturePosters.Inputs in = new FixturePosters.Inputs();
        in.gameId = g.id;
        in.match = BoardLayer.match(g);
        in.espnLeague = g.slug == null || g.slug.isEmpty() ? "" : "soccer/" + g.slug;
        in.kind = com.gathin.broadcast.CompBug.forGame(g.slug, g.leagueName);
        in.fotmob = () -> FotMob.detailsFor(g);
        in.look = BoardPrefs.cardReveal(c);
        // the family's best channel for it: its logo on the looks that show one
        Channel on = rows == null || rows.isEmpty() ? null : rows.get(0).ch;
        in.channel = on == null || on.name == null ? "" : on.name;
        in.channelLogoUrl = on == null || on.logo == null ? "" : on.logo;
        in.city = g.city == null ? "" : g.city;
        return in;
    }
}
