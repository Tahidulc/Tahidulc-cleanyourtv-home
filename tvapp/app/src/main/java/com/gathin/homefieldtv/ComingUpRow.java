package com.gathin.homefieldtv;

import android.content.Context;
import android.graphics.Bitmap;

import com.gathin.broadcast.ComingUp;
import com.gathin.broadcast.MatchdayPosterCard;
import com.gathin.broadcast.PosterTheme;
import com.gathin.broadcast.MatchdayPlates;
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
 * Main thread.
 */
final class ComingUpRow {
    private final Context c;
    /** The row's name on the shelf (ComingUpTv.SPORTS_ROW, HOME_ROW). */
    private final String row;
    private ComingUpArt art;
    private ComingUpPoster poster;
    private final Map<String, Bitmap> drawn = new HashMap<>();
    private final Map<String, String> drawnFor = new HashMap<>();
    /** The panels drawn without one of their pictures (a crest, a logo): drawn again when pictures come (picturesCame). */
    private final Set<String> missing = new HashSet<>();
    private final ComingUpArt.Pics pics;

    /** changed: run when a picture the panels need comes (they are drawn again). */
    private final Runnable onPlate;

    ComingUpRow(Context c, String row, Runnable changed) {
        this.c = c;
        this.row = row;
        onPlate = changed;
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
        MatchdayPlates.prefetch(c, look, list, onPlate);
        if (PosterTheme.active(look) || !ComingUp.poster(look)) return new ArrayList<>(list);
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
        Bitmap collage = collageLook ? ComingUpCollages.get(c, p, k) : null;
        boolean themed = PosterTheme.active(look);
        String state = MatchdayPosterCard.state(p, look) + ComingUp.look(look) + "|" + focused + "|" + set + "|" + p.live + "|" + p.start + "|" + p.channel + "|"
                + Math.round(k * 1000f) + (posterLook ? "|" + ComingUpPhotos.state(p, k, pad) : "") + "|" + (collage != null);
        Bitmap b = drawn.get(p.key);
        if (b != null && b.isRecycled()) b = null;
        if (b != null && state.equals(drawnFor.get(p.key))) return b;
        boolean ready = themed || !posterLook || ComingUpPhotos.ready(p, k, pad);
        boolean last = collageLook && ComingUpCollages.can(p) ? collage != null : ready;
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
        if (themed) {
            b = MatchdayPosterCard.card(c, p, look, k, pad, focused, noted);
        } else if (posterLook) {
            if (poster == null) poster = new ComingUpPoster(c, ZoneId.systemDefault());
            b = collage != null ? poster.collagePanel(collage, p, k, focused, set, true, false)
                    : poster.panel(p, k, focused, set, true, now, noted, false);
        } else {
            if (art == null) art = new ComingUpArt(c, ZoneId.systemDefault());
            b = art.panel(p, k, focused, set, true, now, noted, false);
        }
        drawn.put(p.key, b);
        drawnFor.put(p.key, state);
        if (miss[0]) missing.add(p.key);
        else missing.remove(p.key);
        // in its final look with every picture in: kept on the shelf for the next time a row of them opens
        if (!themed && posterLook && last && !miss[0] && !focused) ComingUpShelf.put(c, ComingUpShelf.name(look, p, row, set), b);
        return b;
    }

    /** A picture came: the panels drawn without one of theirs drawn again. */
    void picturesCame() {
        for (String k : missing) {
            drawnFor.remove(k);
        }
        missing.clear();
    }

    /** A panel's state changed (its reminder): drawn again. */
    void changed(ComingUp.Panel p) {
        if (p != null) drawnFor.remove(p.key);
    }

    /** The panels' bitmaps of games no longer in keys let go. */
    void keepOnly(Collection<String> keys) {
        for (String k : new ArrayList<>(drawn.keySet())) {
            if (keys.contains(k)) continue;
            Bitmap b = drawn.remove(k);
            drawnFor.remove(k);
            if (b != null) b.recycle();
        }
    }

    /** Every bitmap let go (the row out of sight, or a new look). */
    void forget() {
        for (Bitmap b : drawn.values()) b.recycle();
        drawn.clear();
        drawnFor.clear();
        missing.clear();
    }
}
