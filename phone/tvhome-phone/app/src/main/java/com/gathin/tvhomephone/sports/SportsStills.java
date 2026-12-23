package com.gathin.tvhomephone.sports;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;

import com.gathin.broadcast.FixtureStills;
import com.gathin.tvhomephone.live.PosterInputs;

import java.util.ArrayList;
import java.util.HashMap;

/**
 * Sports' fixtures as their card posters on the phone: the few finished pictures both pages share (the featured game on
 * the Sports page, a game's own page), made off the main thread by FixtureStills and let go a little after no page shows
 * one. A page keeps its plain look until its picture is made, and when the game has none.
 */
final class SportsStills {
    private SportsStills() {}

    /** Finished pictures kept (about 2 MB each on a 1080-wide phone). */
    static final int KEEP = 3;
    /** How long after the last page showing one has gone they are let go. */
    static final long LEAVE_MS = 30_000L;
    /** The widest a picture is made, px (a tablet's is drawn up from it). */
    static final int WIDEST = 1280;
    /** How many games' last pictures are remembered by name. */
    static final int LAST = 8;

    /** Previews and tests: the posters made this way, on the calling thread (null: the device's own). */
    static volatile FixtureStills.Maker maker;

    private static FixtureStills stills;
    private static final ArrayList<FixtureStillView> shown = new ArrayList<>();
    /** A game (FixtureStills' base) to the picture drawn for it last: shown while its next (a goal's) is made. */
    private static final HashMap<String, String> last = new HashMap<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Runnable LEFT = () -> {
        if (stills != null && shown.isEmpty()) {
            stills.forget();
            last.clear();
        }
    };

    /** The app's stills (main thread). */
    static FixtureStills stills(Context c) {
        if (stills == null) {
            stills = maker != null ? new FixtureStills(c, maker, Runnable::run, Runnable::run, KEEP) : new FixtureStills(c, KEEP);
            stills.listener(SportsStills::made);
        }
        return stills;
    }

    /** Tests: the stills made again (after maker is set or taken off). */
    static void reset() {
        if (stills != null) stills.forget();
        stills = null;
        last.clear();
        shown.clear();
    }

    /** A picture was made (or a game found to have none): every view on the screen looks again. */
    private static void made() {
        for (int i = shown.size() - 1; i >= 0; i--) shown.get(i).look();
    }

    /** A view came onto the screen. */
    static void attach(FixtureStillView v) {
        MAIN.removeCallbacks(LEFT);
        if (!shown.contains(v)) shown.add(v);
    }

    /** A view left the screen: with none left, nothing more is made and the pictures go soon. */
    static void detach(FixtureStillView v) {
        shown.remove(v);
        if (!shown.isEmpty()) return;
        if (stills != null) stills.rest();
        MAIN.removeCallbacks(LEFT);
        MAIN.postDelayed(LEFT, LEAVE_MS);
    }

    /** The picture drawn last for a game (its key), null for none. */
    static String last(String base) {
        return last.get(base);
    }

    static void remember(String base, String key) {
        if (key.equals(last.get(base))) return;
        if (last.size() >= LAST) last.clear();
        last.put(base, key);
    }

    /**
     * What to ask the stills for a football game as it stands (main thread; not each frame): null when it can have no
     * poster (no game, or the classic card chosen). channel: the family's channel for it, or null.
     */
    static FixtureStills.Want want(Context c, Game g, String channel) {
        if (g == null || g.id == null || g.id.isEmpty() || !PosterInputs.posters(c)) return null;
        FixtureStills.Want w = new FixtureStills.Want();
        w.in = PosterInputs.of(c, g, channel, channel == null ? null : ChannelLogos.known(c, channel));
        w.moment = FixtureStills.moment(g.state == Game.LIVE, g.halftime, g.state == Game.POST);
        // (its own label says LIVE alone: the clock turns each second on the page beside it, and no still is made each minute)
        w.clock = "";
        boolean begun = g.state != Game.PRE;
        w.home = begun ? g.homeScore : -1;
        w.away = begun ? g.awayScore : -1;
        DisplayMetrics m = c.getResources().getDisplayMetrics();
        int[] size = size(m.widthPixels, m.heightPixels);
        w.w = size[0];
        w.h = size[1];
        return w;
    }

    /** Pure: the picture's size for a screen, 16:9: as wide as the screen's short side, never over WIDEST, both even. */
    static int[] size(int screenW, int screenH) {
        int w = Math.max(320, Math.min(Math.min(screenW, screenH), WIDEST));
        w -= w % 16;
        return new int[]{w, w * 9 / 16};
    }
}
