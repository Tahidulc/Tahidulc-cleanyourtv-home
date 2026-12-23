package com.gathin.homefieldtv;

import com.gathin.broadcast.ComingUp;
import com.gathin.broadcast.ComingUpArt;
import com.gathin.broadcast.ComingUpCollage;
import com.gathin.broadcast.ComingUpCollageView;
import com.gathin.broadcast.ComingUpPhotos;
import com.gathin.broadcast.ComingUpView;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.SportsData;

import java.time.ZoneId;
import java.util.Collections;
import java.util.List;

/**
 * Coming up over the match being watched (BoardLayer): the games on the family's channels as panels side by side, once in
 * the match's build-up (after its facts and line-ups have had their turn) and once after it (after the full-time cards and
 * stats), only in plain full-screen playback with nothing else of the board's out, and with its switch on (the scoreboard
 * menu's "Coming up pop-ups"). Left and Right choose, OK sets a reminder (or watches a game on now), Back closes it; it
 * goes by itself after ComingUp.SHOW_MS. Its panels are read off the main thread (ComingUpTv), never as the stream starts.
 * In the poster look ("Coming up look") the first panels' photos are made ready there too, before it comes.
 *
 * <p>Once during the match (ComingUpCollage: from 20 minutes in), with the same switch, one game still to come as a
 * collage poster (ComingUpCollageView) at the family's pop-up place: made off the main thread, only with both its
 * players' match photos; OK sets its reminder, Back closes it.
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

        /** Where the collage poster goes: the family's pop-up place, clear of the board. */
        ComingUpCollageView.Place place();
    }

    final ComingUpView view;
    /** The collage poster, once a match. */
    final ComingUpCollageView collage;
    private final ComingUpCollage.Gate collageGate = new ComingUpCollage.Gate();
    private boolean making;
    private final TvActivity tv;
    private final Host host;
    private final ComingUp.Gate gate = new ComingUp.Gate();
    private boolean reading;
    /** The menu's try up now: what to do when it has gone (once). */
    private Runnable tried;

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
                // nothing to put back: the board's own moments carry on as they were (the menu's try: the menu again)
                Runnable after = tried;
                tried = null;
                if (after != null) after.run();
            }
        });
        collage = new ComingUpCollageView(tv, true);
        collage.setPlace(host.place());
        collage.setHost(new ComingUpCollageView.Host() {
            @Override public boolean isSet(ComingUp.Panel p) {
                return ComingUpTv.isSet(tv, p);
            }

            @Override public void press(ComingUp.Panel p) {
                ComingUpTv.press(tv, p);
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
        collage.setSound(BoardPrefs.swishOn(tv));
        collage.setPopSound(BoardPrefs.popSound(tv));
        collage.setStill(Motion.light());
        if (collage.isOut()) {
            if (!host.clear()) collage.gone();
            return;
        }
        if (view.isOut()) {
            if (!host.clear()) view.gone();
            return;
        }
        Game g = host.game();
        if (g == null || reading) return;
        collageTick(g, now);
        if (making) return;
        int which = gate.due(g.id, g.state, g.kickoff, now, BoardPrefs.comingUpOn(tv), host.busy() || !host.clear());
        if (which == ComingUp.NONE) return;
        // Once each: nothing to show is shown too.
        gate.shown(g.id, which);
        reading = true;
        Channel playing = host.playing();
        String watched = SportsData.FOOTBALL + ":" + g.id;
        boolean poster = view.posterLook(), collageLook = view.collageLook();
        String look = view.look();
        float k = view.panelK();
        Exec.io(() -> {
            List<ComingUp.Panel> all;
            try {
                all = ComingUpTv.load(tv, playing);
            } catch (RuntimeException e) {
                all = Collections.emptyList();
            }
            // The posters: only the games with both players' match photos (never a crest in a player's place), their
            // halves made here, so they come in with their faces; none: it doesn't come.
            List<ComingUp.Panel> pick = ComingUp.pick(poster ? ComingUpPhotos.withPhotos(all) : all, Collections.singleton(watched),
                    System.currentTimeMillis(), ComingUp.MAX);
            if (poster && !pick.isEmpty()) ComingUpPhotos.warm(pick, pick.size(), k, ComingUpArt.RING * k);
            // the collage look: the first panels' collages made here too (a panel whose can't be: in the poster look)
            if (collageLook && !pick.isEmpty()) com.gathin.broadcast.ComingUpCollages.warm(tv, pick, ComingUp.ACROSS, k, look);
            Exec.main(() -> {
                reading = false;
                Game now2 = host.game();
                if (pick.isEmpty() || now2 == null || !g.id.equals(now2.id) || !host.clear() || host.busy()) return;
                view.show(pick);
            });
        });
    }

    /** The collage poster when its time has come: made off the main thread, shown if all is still clear. */
    private void collageTick(Game g, long now) {
        if (making || !collageGate.due(g.id, g.state, g.kickoff, now, BoardPrefs.comingUpOn(tv), host.busy() || !host.clear())) return;
        // Once a match: nothing to show is shown too.
        collageGate.had(g.id);
        ComingUpCollageView.Place place = host.place();
        int fh = place == null ? 0 : place.frameHeight();
        if (fh <= 0) return;
        making = true;
        Channel playing = host.playing();
        String watched = SportsData.FOOTBALL + ":" + g.id;
        int pw = ComingUpCollageView.posterWidth(fh);
        ZoneId zone = ZoneId.systemDefault();
        // in Coming up's look: a matchday look's poster where one can be made, else the collage poster
        String look = view.look();
        Exec.io(() -> {
            ComingUp.Panel pick = null;
            android.graphics.Bitmap poster = null;
            try {
                long at = System.currentTimeMillis();
                pick = ComingUpCollage.pick(ComingUpTv.load(tv, playing), watched, at);
                if (pick != null) poster = com.gathin.broadcast.ComingUpCollages.poster(tv, pick, look, pw, zone);
            } catch (RuntimeException e) {
                poster = null;
            }
            ComingUp.Panel p = pick;
            android.graphics.Bitmap b = poster;
            Exec.main(() -> {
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

    /**
     * The menu's try ("Coming up look", OK): the panels up now in the look chosen, read as at their moments but whatever
     * the time, and not counted as the match's own (those still come). none: nothing to show (no games coming up on the
     * family's channels, or the screen no longer plain); closed: it has been and gone.
     */
    void tryNow(Runnable none, Runnable closed) {
        if (reading || busy()) {
            none.run();
            return;
        }
        look(BoardPrefs.comingUpLook(tv));
        view.setSound(BoardPrefs.swishOn(tv));
        view.setPopSound(BoardPrefs.popSound(tv));
        view.setStill(Motion.light());
        reading = true;
        Game g = host.game();
        Channel playing = host.playing();
        java.util.Set<String> watched = g == null ? Collections.<String>emptySet() : Collections.singleton(SportsData.FOOTBALL + ":" + g.id);
        boolean poster = view.posterLook(), collageLook = view.collageLook();
        String look = view.look();
        float k = view.panelK();
        Exec.io(() -> {
            List<ComingUp.Panel> all;
            try {
                all = ComingUpTv.load(tv, playing);
            } catch (RuntimeException e) {
                all = Collections.emptyList();
            }
            List<ComingUp.Panel> pick = ComingUp.pick(poster ? ComingUpPhotos.withPhotos(all) : all, watched, System.currentTimeMillis(), ComingUp.MAX);
            if (poster && !pick.isEmpty()) ComingUpPhotos.warm(pick, pick.size(), k, ComingUpArt.RING * k);
            if (collageLook && !pick.isEmpty()) com.gathin.broadcast.ComingUpCollages.warm(tv, pick, ComingUp.ACROSS, k, look);
            Exec.main(() -> {
                reading = false;
                if (pick.isEmpty() || !host.clear() || busy() || !view.show(pick)) {
                    none.run();
                    return;
                }
                tried = closed;
            });
        });
    }

    /** The try let go (the menu took it away, or something real came): what was to follow it does not. */
    void tryOver() {
        tried = null;
    }

    /** Up (or going): the rest of the board's moments wait. */
    boolean busy() {
        return view.isOut() || collage.isOut();
    }

    /** The remote while it is up: Left, Right, Up, Down. */
    boolean key(int code) {
        if (collage.isOut()) return collage.key(code);
        return view.isOut() && view.key(code);
    }

    /** OK while it is up. */
    boolean ok() {
        if (collage.isOut()) return collage.ok();
        return view.isOut() && view.ok();
    }

    /** Back while it is up: away. */
    boolean dismiss() {
        return collage.back() || view.back();
    }

    /** Away at once (another channel, the board gone). */
    void gone() {
        view.gone();
        collage.gone();
    }
}
