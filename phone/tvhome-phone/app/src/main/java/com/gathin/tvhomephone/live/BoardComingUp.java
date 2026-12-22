package com.gathin.tvhomephone.live;

import android.content.Context;

import com.gathin.broadcast.ComingUp;
import com.gathin.broadcast.ComingUpArt;
import com.gathin.broadcast.ComingUpCollage;
import com.gathin.broadcast.ComingUpCollageView;
import com.gathin.broadcast.ComingUpPhotos;
import com.gathin.broadcast.ComingUpView;
import com.gathin.tvhomephone.App;
import com.gathin.tvhomephone.sports.ComingUpPhone;
import com.gathin.tvhomephone.sports.Game;

import java.time.ZoneId;
import java.util.Collections;
import java.util.List;

/**
 * Coming up over the match in the player (ScoreBoard): the games on the family's channels as panels to swipe between,
 * once in the match's build-up and once after it, only with nothing else of the board's out and the switch on (the
 * board's menu: "Coming up pop-ups"). A tap sets a reminder (or plays a game on now), Back or a tap beside the panels
 * closes it; it goes by itself after ComingUp.SHOW_MS. Its panels are read off the main thread (ComingUpPhone).
 *
 * <p>Once during the match (ComingUpCollage: from 20 minutes in), with the same switch, one game still to come as a
 * collage poster (ComingUpCollageView) where the notifications go: made off the main thread, only with both its players'
 * match photos; a tap on it sets its reminder, Back closes it.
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

        /** Where the collage poster goes: where the notifications go, clear of the board. */
        ComingUpCollageView.Place place();
    }

    static final String PREFS = "score_overlay";

    static boolean on(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(ComingUp.KEY, true);
    }

    static void setOn(Context c, boolean on) {
        c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(ComingUp.KEY, on).apply();
    }

    final ComingUpView view;
    /** The collage poster, once a match. */
    final ComingUpCollageView collage;
    private final ComingUpCollage.Gate collageGate = new ComingUpCollage.Gate();
    private boolean making;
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
        collage = new ComingUpCollageView(c, false);
        collage.setPlace(host.place());
        collage.setHost(new ComingUpCollageView.Host() {
            @Override public boolean isSet(ComingUp.Panel p) {
                return ComingUpPhone.isSet(c, p);
            }

            @Override public void press(ComingUp.Panel p) {
                ComingUpPhone.press(c, p);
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
        collage.setSound(PlayerIntro.swishOn(c));
        collage.setPopSound(PlayerIntro.popSound(c));
        collage.setStill(com.gathin.tvhomephone.glass.Motion.reduced(c));
        if (collage.isOut()) {
            if (!host.clear()) collage.gone();
            return;
        }
        if (view.isOut()) {
            if (!host.clear()) view.gone();
            return;
        }
        Game g = host.game();
        if (g == null || g.id == null || reading) return;
        collageTick(g, now);
        if (making) return;
        int which = gate.due(g.id, g.state, g.kickoff, now, on(c), host.busy() || !host.clear());
        if (which == ComingUp.NONE) return;
        gate.shown(g.id, which);
        reading = true;
        String watched = "game:" + g.id;
        boolean poster = view.posterLook(), collageLook = view.collageLook();
        String look = view.look();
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
            // the collage look: the first panels' collages made here too (a panel whose can't be: in the poster look)
            if (collageLook && !pick.isEmpty()) com.gathin.broadcast.ComingUpCollages.warm(c, pick, ComingUp.ACROSS, k, look);
            App.main.post(() -> {
                reading = false;
                Game now2 = host.game();
                if (pick.isEmpty() || now2 == null || !g.id.equals(now2.id) || !host.clear() || host.busy()) return;
                view.show(pick);
            });
        });
    }

    /** The collage poster when its time has come: made off the main thread, shown if all is still clear. */
    private void collageTick(Game g, long now) {
        if (making || !collageGate.due(g.id, g.state, g.kickoff, now, on(c), host.busy() || !host.clear())) return;
        // Once a match: nothing to show is shown too.
        collageGate.had(g.id);
        ComingUpCollageView.Place place = host.place();
        int fh = place == null ? 0 : place.frameHeight();
        if (fh <= 0) return;
        making = true;
        String watched = "game:" + g.id;
        int pw = ComingUpCollageView.posterWidth(fh);
        ZoneId zone = ZoneId.systemDefault();
        // in Coming up's look: a matchday look's poster where one can be made, else the collage poster
        String look = view.look();
        App.io.execute(() -> {
            ComingUp.Panel pick = null;
            android.graphics.Bitmap poster = null;
            try {
                pick = ComingUpCollage.pick(ComingUpPhone.load(c), watched, System.currentTimeMillis());
                if (pick != null) poster = com.gathin.broadcast.ComingUpCollages.poster(c, pick, look, pw, zone);
            } catch (RuntimeException e) {
                poster = null;
            }
            ComingUp.Panel p = pick;
            android.graphics.Bitmap b = poster;
            App.main.post(() -> {
                making = false;
                Game now2 = host.game();
                if (b == null) return;
                if (now2 == null || !g.id.equals(now2.id) || !host.clear() || host.busy() || view.isOut()
                        || !collage.show(b, p, ComingUpCollage.label(p, System.currentTimeMillis(), zone))) {
                    b.recycle();
                }
            });
        });
    }

    boolean busy() {
        return view.isOut() || collage.isOut();
    }

    /** Back (the phone's button or gesture): away; false when it wasn't up. */
    boolean back() {
        return collage.back() || view.back();
    }

    void gone() {
        view.gone();
        collage.gone();
    }
}
