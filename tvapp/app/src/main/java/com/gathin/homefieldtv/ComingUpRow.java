package com.gathin.homefieldtv;

import android.content.Context;
import android.graphics.Bitmap;

import com.gathin.broadcast.ComingUp;
import com.gathin.broadcast.ComingUpArt;
import com.gathin.broadcast.ComingUpCollages;
import com.gathin.broadcast.ComingUpPhotos;
import com.gathin.broadcast.ComingUpPoster;
import com.gathin.broadcast.ComingUpShelf;
import com.gathin.homefieldtv.engine.Exec;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A row of Coming up's panels on the TV (Sports' front page, Home), drawn as the look chosen (Coming up look: the collage,
 * the photo poster or the compact panel): each panel drawn onto a bitmap once a state (focused, its reminder, its photos,
 * its collage) and only moved as the row slides. In the poster and collage looks a panel is shown at once as Coming up's
 * shelf kept it last (ComingUpShelf: the app's last run included) until it can be drawn in its final look here, then
 * drawn anew at the same size in its place, without a jump; each drawn in its final look is put on the shelf in turn.
 *
 * <p>A panel has two bitmaps, each kept: its own, and the remote's (lit: the ring's room, its button lit). To 5.00 it had
 * one, drawn again whenever the remote came onto it or left it, so every move along the row drew two posters whole
 * inside one frame (measured on the Google TV Streamer on Sports' front page: 70 ms of a frame that should take 16, each
 * move). Now a move draws nothing when both are kept, and the panels beside the remote's are made ready in the remote's
 * look while nothing moves (warm). A few of the remote's are kept (LIT_KEPT), the oldest let go. Main thread.
 */
final class ComingUpRow {
    private final Context c;
    /** The row's name on the shelf (ComingUpTv.SPORTS_ROW, HOME_ROW). */
    private final String row;
    private ComingUpArt art;
    private ComingUpPoster poster;
    /** The bitmaps by place (slot: a panel's own, or the remote's of it) and the state each was drawn for. */
    private final Map<String, Bitmap> drawn = new HashMap<>();
    private final Map<String, String> drawnFor = new HashMap<>();
    /** The places drawn without one of their pictures (a crest, a logo): drawn again when pictures come (picturesCame). */
    private final Set<String> missing = new HashSet<>();
    /** How many of the remote's (lit) bitmaps are kept: the one it is on, those either side made ready, the one it left. */
    static final int LIT_KEPT = 4;
    private static final String LIT = "\u0001lit";
    /** The remote's bitmaps' places, the one used longest ago first. */
    private final java.util.ArrayDeque<String> litOrder = new java.util.ArrayDeque<>();
    /** How many panels were drawn whole (tests: none for a move between panels kept). */
    int draws;

    /** A panel's place among the bitmaps: its own, or the remote's (focused). */
    static String slot(String key, boolean focused) {
        return focused ? key + LIT : key;
    }

    /** The game a place is of. */
    private static String gameOf(String slot) {
        return slot.endsWith(LIT) ? slot.substring(0, slot.length() - LIT.length()) : slot;
    }

    /** One of the remote's bitmaps used now: the last to be let go; more than LIT_KEPT of them, the oldest goes. */
    private void used(String slot) {
        litOrder.remove(slot);
        litOrder.addLast(slot);
        while (litOrder.size() > LIT_KEPT) {
            String old = litOrder.removeFirst();
            Bitmap b = drawn.remove(old);
            drawnFor.remove(old);
            missing.remove(old);
            if (b != null) b.recycle();
        }
    }
    private final ComingUpArt.Pics pics;

    /** changed: run when a picture the panels need comes (they are drawn again). */
    ComingUpRow(Context c, String row, Runnable changed) {
        this.c = c;
        this.row = row;
        pics = (url, w, h) -> Exec.inline ? null : Pics.get(url, w, h, Pics.FIT, changed);
    }

    /** A panel's bitmap's size at k (px): its poster and its ring's room either side. */
    static int[] size(float k) {
        return new int[]{Math.max(1, Math.round((ComingUpArt.W + 2 * ComingUpArt.RING) * k)),
                Math.max(1, Math.round((ComingUpArt.H + 2 * ComingUpArt.RING) * k))};
    }

    /**
     * The panels of list the row shows now in look at k: every one in the compact look; in the poster and collage looks
     * those that can be drawn in it (ComingUpPhotos.ready: their halves asked for) or are kept on the shelf.
     */
    List<ComingUp.Panel> shown(List<ComingUp.Panel> list, String look, float k) {
        if (!ComingUp.poster(look)) return new ArrayList<>(list);
        List<ComingUp.Panel> out = new ArrayList<>();
        float pad = ComingUpArt.RING * k;
        for (ComingUp.Panel p : list) {
            if (ComingUpPhotos.ready(p, k, pad) || shelf(p, look, k) != null) out.add(p);
        }
        return out;
    }

    private Bitmap shelf(ComingUp.Panel p, String look, float k) {
        int[] s = size(k);
        return ComingUpShelf.picture(c, ComingUpShelf.name(look, p, row, ComingUpTv.isSet(c, p)), s[0], s[1]);
    }

    /**
     * Panel p's bitmap at k in look (focused: the remote's), null when there is nothing to show yet. Never recycle it: the
     * row's (or the shelf's).
     */
    Bitmap bitmap(ComingUp.Panel p, String look, float k, boolean focused, long now) {
        boolean set = ComingUpTv.isSet(c, p), posterLook = ComingUp.poster(look), collageLook = ComingUp.collage(look);
        float pad = ComingUpArt.RING * k;
        Bitmap collage = collageLook ? ComingUpCollages.get(c, p, k, look) : null;
        String state = ComingUp.look(look) + "|" + focused + "|" + set + "|" + p.live + "|" + p.start + "|" + p.channel + "|"
                + Math.round(k * 1000f) + (posterLook ? "|" + ComingUpPhotos.state(p, k, pad) : "") + "|" + (collage != null);
        String slot = slot(p.key, focused);
        Bitmap b = drawn.get(slot);
        if (b != null && b.isRecycled()) b = null;
        if (b != null && state.equals(drawnFor.get(slot))) {
            if (focused) used(slot);
            return b;
        }
        boolean ready = !posterLook || ComingUpPhotos.ready(p, k, pad);
        boolean last = collageLook && ComingUpCollages.can(p, look) ? collage != null : ready;
        if (!last && b == null) {
            // not in its final look yet: as kept on the shelf (the row just opened), till it can be drawn here
            Bitmap kept = shelf(p, look, k);
            if (kept != null) return kept;
        }
        if (posterLook && collage == null && !ready) {
            // a player's half being made again (a new size): the poster as drawn kept till it is, else nothing yet
            return b;
        }
        if (b != null) b.recycle();
        boolean[] miss = {false};
        ComingUpArt.Pics noted = (url, w, h) -> {
            Bitmap got = pics.get(url, w, h);
            if (got == null) miss[0] = true;
            return got;
        };
        if (posterLook) {
            if (poster == null) poster = new ComingUpPoster(c, ZoneId.systemDefault());
            b = collage != null ? poster.collagePanel(collage, p, k, focused, set, true, false)
                    : poster.panel(p, k, focused, set, true, now, noted, false);
        } else {
            if (art == null) art = new ComingUpArt(c, ZoneId.systemDefault());
            b = art.panel(p, k, focused, set, true, now, noted, false);
        }
        draws++;
        drawn.put(slot, b);
        drawnFor.put(slot, state);
        if (focused) used(slot);
        if (miss[0]) missing.add(slot);
        else missing.remove(slot);
        // in its final look with every picture in: kept on the shelf for the next time a row of them opens
        if (posterLook && last && !miss[0] && !focused) ComingUpShelf.put(c, ComingUpShelf.name(look, p, row, set), b);
        return b;
    }

    /** A picture came: the panels drawn without one of theirs drawn again. */
    void picturesCame() {
        for (String k : missing) {
            drawnFor.remove(k);
        }
        missing.clear();
    }

    /**
     * The remote's bitmap of panel p made ahead (a panel beside the one it is on, while nothing moves), so the move onto
     * it draws nothing. True when one was made: one a call, each being a poster drawn whole.
     */
    boolean warm(ComingUp.Panel p, String look, float k, long now) {
        if (p == null) return false;
        String slot = slot(p.key, true);
        Bitmap had = drawn.get(slot);
        if (had != null && !had.isRecycled()) return false;
        int before = draws;
        bitmap(p, look, k, true, now);
        return draws > before;
    }

    /** A panel's state changed (its reminder): drawn again. */
    void changed(ComingUp.Panel p) {
        if (p == null) return;
        drawnFor.remove(slot(p.key, false));
        drawnFor.remove(slot(p.key, true));
    }

    /** The panels' bitmaps of games no longer in keys let go. */
    void keepOnly(Collection<String> keys) {
        for (String k : new ArrayList<>(drawn.keySet())) {
            if (keys.contains(gameOf(k))) continue;
            Bitmap b = drawn.remove(k);
            drawnFor.remove(k);
            missing.remove(k);
            litOrder.remove(k);
            if (b != null) b.recycle();
        }
    }

    /** Every bitmap let go (the row out of sight, or a new look). */
    void forget() {
        for (Bitmap b : drawn.values()) b.recycle();
        drawn.clear();
        drawnFor.clear();
        missing.clear();
        litOrder.clear();
    }
}
