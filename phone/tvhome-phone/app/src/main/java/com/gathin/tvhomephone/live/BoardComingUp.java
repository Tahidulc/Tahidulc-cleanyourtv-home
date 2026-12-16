package com.gathin.tvhomephone.live;

import android.content.Context;

import com.gathin.broadcast.ComingUp;
import com.gathin.broadcast.ComingUpArt;
import com.gathin.broadcast.ComingUpPhotos;
import com.gathin.broadcast.ComingUpView;
import com.gathin.tvhomephone.App;
import com.gathin.tvhomephone.sports.ComingUpPhone;
import com.gathin.tvhomephone.sports.Game;

import java.util.Collections;
import java.util.List;

/**
 * Coming up over the match in the player (ScoreBoard): the games on the family's channels as panels to swipe between,
 * once in the match's build-up and once after it, only with nothing else of the board's out and the switch on (the
 * board's menu: "Coming up pop-ups"). A tap sets a reminder (or plays a game on now), Back or a tap beside the panels
 * closes it; it goes by itself after ComingUp.SHOW_MS. Its panels are read off the main thread (ComingUpPhone).
 */
final class BoardComingUp {
    /** What it asks of the board. */
    interface Host {
        /** The match on the channel, or null. */
        Game game();

        /** The player's own picture with room over it (not the small window, nothing hidden). */
        boolean clear();

        /** Something else of the board's out or on its way. */
        boolean busy();
    }

    static final String PREFS = "score_overlay";

    static boolean on(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(ComingUp.KEY, true);
    }

    static void setOn(Context c, boolean on) {
        c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(ComingUp.KEY, on).apply();
    }

    final ComingUpView view;
    private final Context c;
    private final Host host;
    private final ComingUp.Gate gate = new ComingUp.Gate();
    private boolean reading;
    private long lastAt;

    BoardComingUp(Context c, Host host) {
        this.c = c;
        this.host = host;
        view = new ComingUpView(c, ComingUpView.POPUP, false);
        view.setPics(new ComingUpPics(c, view::picturesChanged));
        view.setHost(new ComingUpView.Host() {
            @Override public boolean isSet(ComingUp.Panel p) {
                return ComingUpPhone.isSet(c, p);
            }

            @Override public void press(ComingUp.Panel p) {
                ComingUpPhone.press(c, p);
                if (p.live) view.gone();
                else view.changed(p);
            }

            @Override public void closed() {
                // the board's own moments carry on
            }
        });
    }

    /** From the board's tick: once a second, up when its time has come; away when the picture isn't clear any more. */
    void tick(long now) {
        if (now - lastAt < 1_000L) return;
        lastAt = now;
        view.setSound(PlayerIntro.swishOn(c));
        view.setPopSound(PlayerIntro.popSound(c));
        view.setStill(com.gathin.tvhomephone.glass.Motion.reduced(c));
        if (view.isOut()) {
            if (!host.clear()) view.gone();
            return;
        }
        Game g = host.game();
        if (g == null || g.id == null || reading) return;
        int which = gate.due(g.id, g.state, g.kickoff, now, on(c), host.busy() || !host.clear());
        if (which == ComingUp.NONE) return;
        gate.shown(g.id, which);
        reading = true;
        String watched = "game:" + g.id;
        boolean poster = view.posterLook();
        float k = view.panelK();
        App.io.execute(() -> {
            List<ComingUp.Panel> all;
            try {
                all = ComingUpPhone.load(c);
            } catch (RuntimeException e) {
                all = Collections.emptyList();
            }
            // The posters: only the games with both players' match photos (never a crest in a player's place), their
            // halves made here; none: it doesn't come.
            List<ComingUp.Panel> pick = ComingUp.pick(poster ? ComingUpPhotos.withPhotos(all) : all, Collections.singleton(watched),
                    System.currentTimeMillis(), ComingUp.MAX);
            if (poster && !pick.isEmpty()) ComingUpPhotos.warm(pick, pick.size(), k, ComingUpArt.RING * k);
            App.main.post(() -> {
                reading = false;
                Game now2 = host.game();
                if (pick.isEmpty() || now2 == null || !g.id.equals(now2.id) || !host.clear() || host.busy()) return;
                view.show(pick);
            });
        });
    }

    boolean busy() {
        return view.isOut();
    }

    /** Back (the phone's button or gesture): away; false when it wasn't up. */
    boolean back() {
        return view.back();
    }

    void gone() {
        view.gone();
    }
}
