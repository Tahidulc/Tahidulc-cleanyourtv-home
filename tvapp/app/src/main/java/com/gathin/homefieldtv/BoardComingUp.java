package com.gathin.homefieldtv;

import com.gathin.broadcast.ComingUp;
import com.gathin.broadcast.ComingUpArt;
import com.gathin.broadcast.ComingUpPhotos;
import com.gathin.broadcast.ComingUpView;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.SportsData;

import java.util.Collections;
import java.util.List;

/**
 * Coming up over the match being watched (BoardLayer): the games on the family's channels as panels side by side, once in
 * the match's build-up (after its facts and line-ups have had their turn) and once after it (after the full-time cards and
 * stats), only in plain full-screen playback with nothing else of the board's out, and with its switch on (the scoreboard
 * menu's "Coming up pop-ups"). Left and Right choose, OK sets a reminder (or watches a game on now), Back closes it; it
 * goes by itself after ComingUp.SHOW_MS. Its panels are read off the main thread (ComingUpTv), never as the stream starts.
 * In the poster look ("Coming up look") the first panels' photos are made ready there too, before it comes.
 */
final class BoardComingUp {
    /** What it asks of the board. */
    interface Host {
        /** The match on the channel, or null. */
        Game game();

        /** Plain full-screen playback with nothing of the app's over it (no menu, no banner). */
        boolean clear();

        /** Something else of the board's out or on its way (a pop-up, the line-ups, the stats, a story card). */
        boolean busy();

        /** The channel playing (its own, when it shows a panel's game). */
        Channel playing();
    }

    final ComingUpView view;
    private final TvActivity tv;
    private final Host host;
    private final ComingUp.Gate gate = new ComingUp.Gate();
    private boolean reading;

    BoardComingUp(TvActivity tv, Host host) {
        this.tv = tv;
        this.host = host;
        view = new ComingUpView(tv, ComingUpView.POPUP, true);
        view.setPics((url, w, h) -> Pics.get(url, w, h, Pics.FIT, view::picturesChanged));
        view.setHost(new ComingUpView.Host() {
            @Override public boolean isSet(ComingUp.Panel p) {
                return ComingUpTv.isSet(tv, p);
            }

            @Override public void press(ComingUp.Panel p) {
                ComingUpTv.press(tv, p);
                if (p.live) view.gone();
                else view.changed(p);
            }

            @Override public void closed() {
                // nothing to put back: the board's own moments carry on as they were
            }
        });
    }

    /** The look chosen ("Coming up look", set here or synced from the phone): its panels drawn in it. */
    void look(String look) {
        boolean poster = ComingUp.poster(look);
        // Changed: the panels read again next time (a poster's drivers and photos are only read for the posters).
        if (poster != ComingUpPhotos.isOn()) ComingUpTv.forget();
        view.setLook(look);
        ComingUpPhotos.setOn(poster);
    }

    /** Each second (BoardLayer.update): away when the screen isn't plain any more; else up when its time has come. */
    void tick(long now) {
        look(BoardPrefs.comingUpLook(tv));
        view.setSound(BoardPrefs.swishOn(tv));
        view.setPopSound(BoardPrefs.popSound(tv));
        view.setStill(Motion.light());
        if (view.isOut()) {
            if (!host.clear()) view.gone();
            return;
        }
        Game g = host.game();
        if (g == null || reading) return;
        int which = gate.due(g.id, g.state, g.kickoff, now, BoardPrefs.comingUpOn(tv), host.busy() || !host.clear());
        if (which == ComingUp.NONE) return;
        // Once each: nothing to show is shown too.
        gate.shown(g.id, which);
        reading = true;
        Channel playing = host.playing();
        String watched = SportsData.FOOTBALL + ":" + g.id;
        boolean poster = view.posterLook();
        int high = view.getHeight() > 0 ? view.getHeight() : tv.getResources().getDisplayMetrics().heightPixels;
        Exec.io(() -> {
            List<ComingUp.Panel> all;
            try {
                all = ComingUpTv.load(tv, playing);
            } catch (RuntimeException e) {
                all = Collections.emptyList();
            }
            List<ComingUp.Panel> pick = ComingUp.pick(all, Collections.singleton(watched), System.currentTimeMillis(), ComingUp.MAX);
            if (poster && !pick.isEmpty()) {
                // the photos of the panels first in sight made ready here, so they come in with their faces
                float k = high / 1080f * ComingUp.POP_SCALE;
                ComingUpPhotos.warm(pick, ComingUp.ACROSS, k, ComingUpArt.RING * k);
            }
            Exec.main(() -> {
                reading = false;
                Game now2 = host.game();
                if (pick.isEmpty() || now2 == null || !g.id.equals(now2.id) || !host.clear() || host.busy()) return;
                view.show(pick);
            });
        });
    }

    /** Up (or going): the rest of the board's moments wait. */
    boolean busy() {
        return view.isOut();
    }

    /** The remote while it is up: Left, Right, Up, Down. */
    boolean key(int code) {
        return view.isOut() && view.key(code);
    }

    /** OK while it is up. */
    boolean ok() {
        return view.isOut() && view.ok();
    }

    /** Back while it is up: away. */
    boolean dismiss() {
        return view.back();
    }

    /** Away at once (another channel, the board gone). */
    void gone() {
        view.gone();
    }
}
