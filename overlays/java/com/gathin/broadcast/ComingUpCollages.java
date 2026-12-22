package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;

import java.time.ZoneId;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Coming up's panels in the collage look (ComingUp.COLLAGE) and the matchday posters' looks (PosterLooks, MatchdayPanels):
 * each panel's picture (the collage: ComingUpCollageArt, laid out as PANEL; a matchday look: the first of its chain the
 * photos make, else the collage) made once a size and look on a background thread of its own, never the main one, and
 * kept (the oldest let go past KEEP_BYTES). A panel is drawn so only once its picture is made; until then, and for a game
 * whose picture cannot be made (no match photo for a side: ComingUpCollage.photos), in the poster look. The views are
 * told when one is made (ComingUpPhotos' listeners), and draw it again.
 */
public final class ComingUpCollages {
    private ComingUpCollages() {}

    static final int KEEP_BYTES = 16 << 20;

    private static final Map<String, Bitmap> MADE = new LinkedHashMap<>(16, 0.75f, true);
    private static final Set<String> MAKING = new HashSet<>(), FAILED = new HashSet<>();
    private static int bytes;
    private static ExecutorService maker;

    /** Pure: what a panel's collage is kept by: its game, its size, both photos, its channel's logo and its start. */
    static String key(ComingUp.Panel p, int w, int h) {
        ComingUpPhotos.Found a = ComingUpPhotos.found(p, false), b = ComingUpPhotos.found(p, true);
        return p.key + "|" + w + "x" + h + "|" + (a == null ? "" : a.file) + "|" + (b == null ? "" : b.file) + "|" + p.channelLogo + "|"
                + p.channel + "|" + p.start + "|" + ComingUpCollage.when(p.start, System.currentTimeMillis(), ZoneId.systemDefault());
    }

    /** Pure: a panel's collage size at k (ComingUpPoster's W x H): {w, h} px. */
    public static int[] size(float k) {
        return new int[]{Math.max(1, Math.round(ComingUpPoster.W * k)), Math.max(1, Math.round(ComingUpPoster.H * k))};
    }

    /** Whether a panel can have a collage at all (a football game with both its match photos). */
    public static boolean can(ComingUp.Panel p) {
        return p != null && ComingUp.FOOTBALL.equals(p.sport) && !p.solo() && ComingUpCollage.photos(p);
    }

    /** Whether a panel can have a picture in a look (a matchday look's: its poster or, last, its collage). */
    public static boolean can(ComingUp.Panel p, String look) {
        return MatchdayPanels.matchday(ComingUp.look(look)) ? MatchdayPanels.can(p) || can(p) : can(p);
    }

    /** Its collage at k as made, or null (asked for, once, unless it cannot be made). Main thread: it only looks. */
    public static Bitmap get(Context c, ComingUp.Panel p, float k) {
        return get(c, p, k, ComingUp.COLLAGE);
    }

    /**
     * Its picture at k in a look (the collage, or a matchday look's poster, else its collage) as made, or null (asked
     * for, once, unless it cannot be made). Main thread: it only looks.
     */
    public static Bitmap get(Context c, ComingUp.Panel p, float k, String look) {
        String l = ComingUp.look(look);
        if (!can(p, l)) return null;
        int[] s = size(k);
        String key = l + "|" + key(p, s[0], s[1]);
        synchronized (MADE) {
            Bitmap b = MADE.get(key);
            if (b != null && !b.isRecycled()) return b;
            if (FAILED.contains(key) || !MAKING.add(key)) return null;
        }
        Context app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        worker().execute(() -> {
            Bitmap b = null;
            try {
                if (ComingUpPhotos.waitQuiet()) b = make(app, p, s, l);
            } catch (RuntimeException | OutOfMemoryError ignored) {
                // the poster look stays for it
            }
            done(key, b);
            // the views drawn again (ComingUpPhotos' listeners)
            if (b != null) ComingUpPhotos.tell();
        });
        return null;
    }

    /** The first n panels' collages at k made now, on the caller's thread (the TV's pop-up, off the main thread before it comes). */
    public static void warm(Context c, List<ComingUp.Panel> panels, int n, float k) {
        warm(c, panels, n, k, ComingUp.COLLAGE);
    }

    /**
     * The first n panels' pictures at k in a look made now, on the caller's thread (the pop-up, off the main thread before
     * it comes); a matchday look's artwork plates fetched ahead too (PosterArt.prefetch).
     */
    public static void warm(Context c, List<ComingUp.Panel> panels, int n, float k, String look) {
        if (panels == null) return;
        String l = ComingUp.look(look);
        int[] s = size(k);
        if (MatchdayPanels.matchday(l)) PosterArt.shared(c).prefetch(panels, n, s[0] > 800);
        for (int i = 0; i < panels.size() && i < n; i++) {
            ComingUp.Panel p = panels.get(i);
            if (!can(p, l)) continue;
            String key = l + "|" + key(p, s[0], s[1]);
            synchronized (MADE) {
                Bitmap had = MADE.get(key);
                if (had != null && !had.isRecycled() || FAILED.contains(key)) continue;
            }
            Bitmap b;
            try {
                b = make(c, p, s, l);
            } catch (RuntimeException | OutOfMemoryError e) {
                b = null;
            }
            done(key, b);
        }
    }

    /**
     * The in-match pop-up's poster for p (ComingUpCollageView), w px wide in the collage poster's shape (4:5), in a look:
     * a matchday look's poster (the whole frame its own) where one can be made, else the collage poster, the matchday
     * looks' last; null when neither can be made. Off the main thread.
     */
    public static Bitmap poster(Context c, ComingUp.Panel p, String look, int w, ZoneId zone) {
        String l = ComingUp.look(look);
        if (MatchdayPanels.matchday(l) && MatchdayPanels.can(p)) {
            int h = Math.round(w * ComingUpCollage.H / ComingUpCollage.W);
            // the user's own artwork in its picture's shape (the card is as wide and as tall as its poster)
            Bitmap b = MatchdayPanels.make(c, p, l, w, h, h, zone, true);
            if (b != null) return b;
        }
        return ComingUpCollageArt.make(c, p, w, zone);
    }

    /**
     * A panel's picture w by h in a look, made now (off the main thread): a matchday look's poster (its look laid out above
     * the panel's bar), else its collage, the matchday looks' last; null when neither can be made (the poster look then).
     */
    static Bitmap make(Context c, ComingUp.Panel p, int[] s, String look) {
        if (MatchdayPanels.matchday(look) && MatchdayPanels.can(p)) {
            int content = Math.round(s[1] * (ComingUpPoster.BAR_TOP - 8f) / ComingUpPoster.H);
            Bitmap b = MatchdayPanels.make(c, p, look, s[0], s[1], content, ZoneId.systemDefault());
            if (b != null) return b;
        }
        return can(p) ? ComingUpCollageArt.make(c, p, s[0], ZoneId.systemDefault(), ComingUpCollageArt.PANEL) : null;
    }

    private static void done(String key, Bitmap b) {
        synchronized (MADE) {
            MAKING.remove(key);
            if (b == null) {
                FAILED.add(key);
                return;
            }
            Bitmap old = MADE.put(key, b);
            if (old != null) bytes -= old.getByteCount();
            bytes += b.getByteCount();
            // the least used let go (never recycled: a panel may still be drawing it)
            for (Iterator<Map.Entry<String, Bitmap>> it = MADE.entrySet().iterator(); bytes > KEEP_BYTES && it.hasNext(); ) {
                Map.Entry<String, Bitmap> e = it.next();
                if (e.getKey().equals(key)) continue;
                bytes -= e.getValue().getByteCount();
                it.remove();
            }
        }
    }

    private static synchronized ExecutorService worker() {
        if (maker == null) {
            maker = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "coming-up-collages");
                t.setPriority(Thread.MIN_PRIORITY);
                t.setDaemon(true);
                return t;
            });
        }
        return maker;
    }

    /** Tests: everything let go. */
    public static void forget() {
        synchronized (MADE) {
            MADE.clear();
            MAKING.clear();
            FAILED.clear();
            bytes = 0;
        }
    }
}
