package com.gathin.homefieldtv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.SurfaceView;

import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.Exec;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;

/**
 * The pictures over the scrubber's knob as the family moves through a film or an episode ("include a preview screen when
 * scrolling on the progress bar"), from where they can come without hurting what plays:
 *
 * <pre>
 *   TorBox (debrid)   its links allow more than one connection: frames grabbed from the file itself by a second, small
 *                     reader (MediaMetadataRetriever, the nearest key frame, decoded at the preview's size), on its own
 *                     thread, one at a time; kept by 10 s bucket (BUCKET_MS), the knob's bucket first and those either
 *                     side read ahead; a request the knob has moved on from is let go; nothing read while not scrubbing,
 *                     and the reader closed a while after (IDLE_MS)
 *   a playlist        a provider allows one connection (StreamGate): never a second one. Instead the picture playing is
 *                     copied every CAPTURE_MS while it plays (PixelCopy of the surface, CAP_W x CAP_H), kept in memory
 *                     (MEMORY of them) and on this TV (a small JPEG each, per title, the newest TITLES titles), so a later
 *                     viewing has them too; the one nearest the knob within NEAR_MS shows, else nothing (the overlay
 *                     draws the title's backdrop dimmed with the time over it)
 * </pre>
 *
 * Nothing is decoded on the main thread: the copies are made by the GPU and written off it, the files read off it, the
 * frames grabbed on the reader's own thread. A copy that is nearly black (a fade, the start) isn't kept.
 */
final class ScrubFrames {
    static final long BUCKET_MS = 10_000L, NEAR_MS = 15_000L, CAPTURE_MS = 10_000L, IDLE_MS = 20_000L;
    /** The playing picture's copies (px), how many in memory, how many titles' on this TV, how many a title keeps. */
    static final int CAP_W = 192, CAP_H = 108, MEMORY = 48, TITLES = 8, PER_TITLE = 1200;
    /** Grabbed frames: their size (px), how many kept, how many buckets either side read ahead. */
    static final int GRAB_W = 320, GRAB_H = 180, GRABBED = 24, AHEAD = 2;

    /** A second connection to a copy that allows one, giving frames (its own thread). */
    interface Reader {
        /** The frame nearest ms (its key frame), at most w x h; null when it can't. */
        Bitmap frame(long ms, int w, int h);

        void close();
    }

    /** What opens a Reader on an address: the only way a second connection is made (tests count them). */
    interface Opener {
        Reader open(String url);
    }

    /** The second connection's maker: MediaMetadataRetriever (tests put a fake one here). */
    static volatile Opener opener = ScrubFrames::retriever;

    private final Context app;
    private final Runnable changed;
    private final Handler main = new Handler(Looper.getMainLooper());
    /** The copy playing: its address (TorBox's, for the reader), whether it allows a second connection, the title's key. */
    private String url = "", titleKey = "";
    private boolean second;
    private int generation;
    /** The playing picture's copies: their times (all known, in memory or on this TV) and those in memory, newest kept. */
    private final TreeSet<Long> captured = new TreeSet<>();
    private final LinkedHashMap<Long, Bitmap> kept = new LinkedHashMap<>(MEMORY, 0.75f, true);
    private final java.util.Set<Long> loading = new java.util.HashSet<>();
    private File dir;
    private Bitmap copyInto;
    private boolean copying;
    private long lastCapture = Long.MIN_VALUE;
    /** Copies in a row that held the screen's drawing too long (see PictureWatch.SLOW_MS). */
    private int slowCopies;
    /** Grabbed frames by bucket, the buckets asked for (the knob's first), the one being read, the reader. */
    private final LinkedHashMap<Long, Bitmap> grabbed = new LinkedHashMap<>(GRABBED, 0.75f, true);
    private final ArrayDeque<Long> wanted = new ArrayDeque<>();
    private long reading = Long.MIN_VALUE;
    private Reader reader;
    private HandlerThread thread;
    private Handler work;
    private boolean scrubbing;
    private final Runnable idle = this::closeReader;

    ScrubFrames(Context c, Runnable changed) {
        this.app = c.getApplicationContext();
        this.changed = changed;
    }

    // ---- pure -------------------------------------------------------------------------------------------------------

    /** Pure: the 10 s bucket a time is in. */
    static long bucket(long ms) {
        return Math.max(0L, ms) / BUCKET_MS;
    }

    /** Pure: the buckets to read for the knob's: its own first, then either side nearest first (b+1, b-1, b+2, …), none past last. */
    static long[] around(long b, int ahead, long last) {
        long[] out = new long[1 + 2 * ahead];
        int n = 0;
        out[n++] = b;
        for (int d = 1; d <= ahead; d++) {
            if (last < 0 || b + d <= last) out[n++] = b + d;
            if (b - d >= 0) out[n++] = b - d;
        }
        return java.util.Arrays.copyOf(out, n);
    }

    /** Pure: of the times copied, the one nearest t within near ms; Long.MIN_VALUE for none. */
    static long nearest(TreeSet<Long> times, long t, long near) {
        Long below = times.floor(t), above = times.ceiling(t);
        long best = Long.MIN_VALUE, d = Long.MAX_VALUE;
        if (below != null && t - below <= near) {
            best = below;
            d = t - below;
        }
        if (above != null && above - t <= near && above - t < d) best = above;
        return best;
    }

    /** Pure: a copy that allows a second connection to its file: TorBox's (debrid) only; a playlist's never. */
    static boolean allowsSecond(Catalog.Play p) {
        return p != null && p.torbox;
    }

    /** Pure: the playing picture is due to be copied again (CAPTURE_MS of it played since the last, or moved away from it). */
    static boolean due(long last, long pos) {
        return last == Long.MIN_VALUE || Math.abs(pos - last) >= CAPTURE_MS;
    }

    /** Pure: a title's folder name on this TV (its key and episode, never its address). */
    static String folder(String titleKey) {
        return Integer.toHexString(titleKey.hashCode()) + "-" + Integer.toHexString(titleKey.length());
    }

    // ---- the copy playing -----------------------------------------------------------------------------------------

    /**
     * A copy starts (a film, an episode, another source): its title's earlier copies read from this TV (off the main
     * thread); url: its address as the player has it (TorBox's link), for the reader where it allows a second connection.
     */
    void use(Catalog.Play p, String url, String titleKey) {
        String key = titleKey == null ? "" : titleKey;
        boolean sameTitle = key.equals(this.titleKey);
        generation++;
        closeReader();
        wanted.clear();
        grabbed.clear();
        this.url = url == null ? "" : url;
        this.second = allowsSecond(p) && !this.url.isEmpty();
        lastCapture = Long.MIN_VALUE;
        if (sameTitle) return;
        this.titleKey = key;
        captured.clear();
        kept.clear();
        loading.clear();
        dir = key.isEmpty() ? null : new File(new File(app.getCacheDir(), "scrub"), folder(key));
        File d = dir;
        int gen = generation;
        if (d == null) return;
        Exec.io(() -> {
            TreeSet<Long> found = new TreeSet<>();
            String[] names = d.list();
            if (names != null) {
                for (String n : names) {
                    if (!n.endsWith(".jpg")) continue;
                    try {
                        found.add(Long.parseLong(n.substring(0, n.length() - 4)));
                    } catch (NumberFormatException ignored) {
                        // not one of ours
                    }
                }
            }
            prune(d.getParentFile(), d);
            Exec.main(() -> {
                if (gen != generation) return;
                captured.addAll(found);
                changed.run();
            });
        });
    }

    /** Whether frames are read from the file itself (a copy that allows a second connection). */
    boolean reads() {
        return second;
    }

    /** The playing picture copied (every CAPTURE_MS while it plays, not while scrubbing), at position pos. */
    void capture(SurfaceView sv, long pos) {
        if (copying || scrubbing || slowCopies >= PictureWatch.SLOW_COPIES || dir == null || sv == null
                || !due(lastCapture, pos)) return;
        if (Exec.inline || !sv.getHolder().getSurface().isValid()) return;
        if (copyInto == null) copyInto = Bitmap.createBitmap(CAP_W, CAP_H, Bitmap.Config.ARGB_8888);
        copying = true;
        lastCapture = pos;
        int gen = generation;
        long asked = android.os.SystemClock.uptimeMillis();
        try {
            PixelCopy.request(sv, copyInto, result -> {
                copying = false;
                // A copy is drawn on the app's drawing thread: on a TV that must untile 4K frames first it holds the
                // screen for most of a second, so after SLOW_COPIES slow ones this picture isn't copied again.
                slowCopies = android.os.SystemClock.uptimeMillis() - asked >= PictureWatch.SLOW_MS ? slowCopies + 1 : 0;
                if (result != PixelCopy.SUCCESS || gen != generation || dark(copyInto)) return;
                keep(pos, copyInto.copy(Bitmap.Config.RGB_565, false), true);
            }, main);
        } catch (RuntimeException e) {
            copying = false;
        }
    }

    /** A copy of the playing picture at pos (from PixelCopy, or a preview's): kept in memory, and on this TV when save. */
    void keep(long pos, Bitmap b, boolean save) {
        if (b == null) return;
        long t = Math.max(0L, pos / 1000L * 1000L);
        captured.add(t);
        kept.put(t, b);
        trim(kept, MEMORY);
        File d = dir;
        if (!save || d == null) return;
        Exec.io(() -> {
            try {
                //noinspection ResultOfMethodCallIgnored
                d.mkdirs();
                File f = new File(d, t + ".jpg");
                try (FileOutputStream o = new FileOutputStream(f)) {
                    b.compress(Bitmap.CompressFormat.JPEG, 70, o);
                }
            } catch (Exception | OutOfMemoryError e) {
                // Not kept on this TV: this viewing still has it.
            }
        });
    }

    /** Pure enough: a copy nearly all black (16 points looked at). */
    static boolean dark(Bitmap b) {
        int bright = 0;
        for (int i = 0; i < 16; i++) {
            int px = b.getPixel((i % 4) * b.getWidth() / 4 + b.getWidth() / 8, (i / 4) * b.getHeight() / 4 + b.getHeight() / 8);
            int lum = ((px >> 16) & 0xFF) + ((px >> 8) & 0xFF) + (px & 0xFF);
            if (lum > 60) bright++;
        }
        return bright < 2;
    }

    // ---- while scrubbing ---------------------------------------------------------------------------------------------

    /**
     * The knob is at t: its frame for the overlay (the reader's bucket, else the nearest copy within NEAR_MS, else
     * null: the backdrop), the frames around it asked for. Never decodes here.
     */
    Bitmap frame(long t, long durationMs) {
        scrubbing = true;
        main.removeCallbacks(idle);
        long b = bucket(t);
        if (second) {
            Bitmap g = grabbed.get(b);
            ask(b, durationMs);
            if (g != null) return g;
        }
        long near = nearest(captured, t, NEAR_MS);
        if (near == Long.MIN_VALUE) return null;
        Bitmap k = kept.get(near);
        if (k == null) load(near);
        return k;
    }

    /** The scrubbing ended (jumped or let go): nothing more read, the reader closed a while after. */
    void rest() {
        if (!scrubbing) return;
        scrubbing = false;
        wanted.clear();
        main.removeCallbacks(idle);
        if (Exec.inline) closeReader();
        else main.postDelayed(idle, IDLE_MS);
    }

    /** Everything let go (the player closing). */
    void release() {
        generation++;
        scrubbing = false;
        closeReader();
        wanted.clear();
        grabbed.clear();
        kept.clear();
        main.removeCallbacks(idle);
        if (thread != null) {
            thread.quitSafely();
            thread = null;
            work = null;
        }
    }

    /** The knob's bucket and those either side, the knob's first; the ones it has moved on from let go. */
    private void ask(long b, long durationMs) {
        long last = durationMs > 0 ? bucket(durationMs - 1) : -1;
        long[] want = around(b, AHEAD, last);
        if (!wanted.isEmpty() && wanted.peekFirst() == b) return;
        wanted.clear();
        for (long w : want) if (!grabbed.containsKey(w) && w != reading) wanted.add(w);
        next();
    }

    /** The next bucket read, one at a time, on the reader's own thread. */
    private void next() {
        if (reading != Long.MIN_VALUE || wanted.isEmpty() || !second) return;
        long b = wanted.pollFirst();
        reading = b;
        int gen = generation;
        String u = url;
        Runnable job = () -> {
            Bitmap got = null;
            try {
                if (reader == null) reader = opener.open(u);
                if (reader != null) {
                    Bitmap f = reader.frame(b * BUCKET_MS + BUCKET_MS / 2, GRAB_W, GRAB_H);
                    if (f != null) {
                        got = f.getConfig() == Bitmap.Config.RGB_565 ? f : f.copy(Bitmap.Config.RGB_565, false);
                        if (got != f) f.recycle();
                    }
                }
            } catch (RuntimeException | OutOfMemoryError e) {
                got = null;
            }
            Bitmap frame = got;
            Runnable done = () -> {
                reading = Long.MIN_VALUE;
                if (gen != generation) return;
                if (frame != null) {
                    grabbed.put(b, frame);
                    trim(grabbed, GRABBED);
                    changed.run();
                }
                if (scrubbing) next();
            };
            if (Exec.inline) done.run();
            else main.post(done);
        };
        if (Exec.inline) {
            job.run();
            return;
        }
        if (thread == null) {
            thread = new HandlerThread("scrub-frames", android.os.Process.THREAD_PRIORITY_BACKGROUND);
            thread.start();
            work = new Handler(thread.getLooper());
        }
        work.post(job);
    }

    private void closeReader() {
        Reader r = reader;
        reader = null;
        if (r == null) return;
        if (Exec.inline || work == null) r.close();
        else work.post(r::close);
    }

    /** A copy kept on this TV read back for the overlay (off the main thread). */
    private void load(long t) {
        File d = dir;
        if (d == null || !loading.add(t)) return;
        int gen = generation;
        Exec.io(() -> {
            Bitmap b = null;
            try {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inPreferredConfig = Bitmap.Config.RGB_565;
                b = BitmapFactory.decodeFile(new File(d, t + ".jpg").getPath(), o);
            } catch (RuntimeException | OutOfMemoryError ignored) {
                // none
            }
            Bitmap got = b;
            Exec.main(() -> {
                loading.remove(t);
                if (gen != generation || got == null) return;
                kept.put(t, got);
                trim(kept, MEMORY);
                changed.run();
            });
        });
    }

    private static void trim(LinkedHashMap<Long, Bitmap> m, int most) {
        Iterator<Map.Entry<Long, Bitmap>> it = m.entrySet().iterator();
        while (m.size() > most && it.hasNext()) {
            it.next();
            it.remove();
        }
    }

    /** The newest TITLES titles' copies kept on this TV (and PER_TITLE of each), the rest let go. Off the main thread. */
    private static void prune(File root, File mine) {
        File[] titles = root == null ? null : root.listFiles();
        if (titles == null) return;
        java.util.Arrays.sort(titles, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        int n = 0;
        for (File t : titles) {
            if (!t.isDirectory()) continue;
            if (t.equals(mine) || n < TITLES - 1) {
                if (!t.equals(mine)) n++;
                File[] fs = t.listFiles();
                if (fs != null && fs.length > PER_TITLE) {
                    java.util.Arrays.sort(fs, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
                    for (int i = 0; i < fs.length - PER_TITLE; i++) //noinspection ResultOfMethodCallIgnored
                        fs[i].delete();
                }
                continue;
            }
            File[] fs = t.listFiles();
            if (fs != null) for (File f : fs) //noinspection ResultOfMethodCallIgnored
                f.delete();
            //noinspection ResultOfMethodCallIgnored
            t.delete();
        }
        if (mine != null && mine.exists()) //noinspection ResultOfMethodCallIgnored
            mine.setLastModified(System.currentTimeMillis());
    }

    // ---- the second connection ---------------------------------------------------------------------------------------

    /** MediaMetadataRetriever on a copy's address: the nearest key frame, decoded at the preview's size (Android 8.1 on). */
    private static Reader retriever(String url) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return null;
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(url, new HashMap<>());
        } catch (RuntimeException e) {
            try {
                r.release();
            } catch (Exception ignored) {
                // gone
            }
            return null;
        }
        return new Reader() {
            @Override public Bitmap frame(long ms, int w, int h) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return null;
                return r.getScaledFrameAtTime(ms * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, w, h);
            }

            @Override public void close() {
                try {
                    r.release();
                } catch (Exception ignored) {
                    // gone
                }
            }
        };
    }
}
