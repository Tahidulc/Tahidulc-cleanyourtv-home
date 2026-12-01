package com.gathin.homefieldtv.engine;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;

/**
 * Where a film's or an episode's intro, recap and credits are, best first (the film player's Skip Intro, Skip Recap and
 * Skip Credits):
 *
 * <pre>
 *   1 the file's own chapters   TorBox's copies only (they allow a second connection): a few range reads of the file
 *                               (Chapters), kept per file on this TV. A playlist's copy is never opened a second time
 *                               (a provider allows one connection: StreamGate)
 *   2 the public databases      IntroDB, TheIntroDB, AniSkip for anime (SkipDb), by the title's IMDb or TMDB id,
 *                               season and episode, kept on this TV
 *   3 learned from the family   the season's intro from their jumps, the series' credits from where they press Next
 *                               (SkipLearn)
 *   4 a guess, credits only     an episode: a fortieth of it before its end, between 25 s and a minute (as Up next);
 *                               a film of 75 minutes or more: its last 4 to 8 minutes; nothing else
 * </pre>
 *
 * Each part is taken from the first source that has it and makes sense for the length (plausible(): an intro that
 * starts in the first quarter of an hour, credits in the second half and their last quarter hour, and so on): better
 * no button than a wrong one.
 */
public final class SkipTimes {
    private SkipTimes() {}

    public static final int INTRO = 0, RECAP = 1, CREDITS = 2;
    public static final String CHAPTERS = "Chapters", LEARNED = "Learned", GUESS = "Guess";

    /** What is known: each part (null for none) and where it came from (Range.from). */
    public static final class Times {
        public SkipDb.Range intro, recap, credits;

        public SkipDb.Range get(int kind) {
            return kind == INTRO ? intro : kind == RECAP ? recap : credits;
        }

        public boolean any() {
            return intro != null || recap != null || credits != null;
        }
    }

    /** What the second connection to a TorBox file is made by (tests count them: never one for a playlist's copy). */
    public interface Opener {
        Chapters.Bytes open(String url);
    }

    private static final Opener REAL = SkipTimes::ranges;
    public static volatile Opener opener = REAL;

    // ---- pure -------------------------------------------------------------------------------------------------------

    /** Pure: the chapters' parts: the first intro and recap, the credits (the first in the second half, else the last). */
    public static SkipDb.Found fromChapters(List<Chapters.Chapter> cs, long durationMs) {
        SkipDb.Found f = new SkipDb.Found();
        if (cs == null) return f;
        SkipDb.Range lastCredits = null;
        for (Chapters.Chapter c : cs) {
            int k = Chapters.kind(c.name);
            SkipDb.Range r = new SkipDb.Range(c.startMs, c.endMs, CHAPTERS);
            if (k == Chapters.INTRO && f.intro == null) f.intro = r;
            else if (k == Chapters.RECAP && f.recap == null) f.recap = r;
            else if (k == Chapters.CREDITS) {
                if (f.credits == null && durationMs > 0 && c.startMs >= durationMs / 2) f.credits = r;
                lastCredits = r;
            }
        }
        if (f.credits == null) f.credits = lastCredits;
        return f;
    }

    /**
     * Pure: a part kept only when it makes sense for a film or an episode of this length (durationMs 0: not known yet,
     * only its own length looked at; credits then wait): the intro 5 s to 200 s, starting in the first 15 minutes (and
     * the first 40 %); a recap 5 s to 5 minutes in the first 10 minutes (and 30 %); credits starting past half, within
     * the last 15 minutes of an episode or 20 of a film, at least 10 s before the end. Null when not.
     */
    public static SkipDb.Range plausible(int kind, SkipDb.Range r, long durationMs, boolean series) {
        if (r == null || r.start < 0) return null;
        long end = r.end < 0 ? durationMs : r.end;
        if (kind == CREDITS) {
            if (durationMs <= 0) return null;
            long before = durationMs - r.start;
            if (r.start < durationMs / 2 || before > (series ? 15 : 20) * 60_000L || before < 10_000L) return null;
            return new SkipDb.Range(r.start, Math.min(durationMs, end > r.start ? end : durationMs), r.from);
        }
        if (end <= r.start) return null;
        long len = end - r.start;
        long maxLen = kind == INTRO ? 200_000L : 300_000L, latest = kind == INTRO ? 15 * 60_000L : 10 * 60_000L;
        if (len < 5_000L || len > maxLen || r.start > latest) return null;
        if (durationMs > 0 && (r.start > durationMs * (kind == INTRO ? 40 : 30) / 100 || end > durationMs)) return null;
        return new SkipDb.Range(r.start, end, r.from);
    }

    /**
     * Pure: the guess for the credits when nothing knows them: an episode's last fortieth (between 25 s and a minute, as
     * Up next comes); a film's last 4 to 8 minutes (a twenty-fifth of it) when it runs 75 minutes or more; else -1.
     */
    public static long guessCredits(boolean series, long durationMs) {
        if (durationMs <= 0) return -1;
        if (series) return durationMs - Math.max(25_000L, Math.min(60_000L, durationMs / 40));
        if (durationMs < 75 * 60_000L) return -1;
        return durationMs - Math.max(4 * 60_000L, Math.min(8 * 60_000L, durationMs / 25));
    }

    /**
     * Pure: what shows, for this length: each part the first plausible one of chapters, databases, learned (intro;
     * credits as how long before the end), then the guess for the credits.
     */
    public static Times choose(SkipDb.Found chapters, SkipDb.Found databases, long[] learnedIntro, long learnedBeforeEnd,
                               boolean series, long durationMs) {
        Times t = new Times();
        SkipDb.Found learned = new SkipDb.Found();
        if (learnedIntro != null) learned.intro = new SkipDb.Range(learnedIntro[0], learnedIntro[1], LEARNED);
        if (learnedBeforeEnd > 0 && durationMs > 0) learned.credits = new SkipDb.Range(durationMs - learnedBeforeEnd, -1, LEARNED);
        SkipDb.Found[] order = {chapters, databases, learned};
        for (int kind = INTRO; kind <= CREDITS; kind++) {
            SkipDb.Range pick = null;
            for (SkipDb.Found f : order) {
                if (f == null) continue;
                SkipDb.Range r = plausible(kind, kind == INTRO ? f.intro : kind == RECAP ? f.recap : f.credits, durationMs, series);
                if (r != null) {
                    pick = r;
                    break;
                }
            }
            if (kind == CREDITS && pick == null) {
                long g = guessCredits(series, durationMs);
                if (g >= 0) pick = new SkipDb.Range(g, durationMs, GUESS);
            }
            if (kind == INTRO) t.intro = pick;
            else if (kind == RECAP) t.recap = pick;
            else t.credits = pick;
        }
        // A recap and an intro over each other: the one that comes first.
        if (t.intro != null && t.recap != null && t.recap.end > t.intro.start && t.recap.start < t.intro.end) {
            if (t.recap.start <= t.intro.start) t.intro = null;
            else t.recap = null;
        }
        return t;
    }

    // ---- the file's chapters ------------------------------------------------------------------------------------------

    private static SharedPreferences kept(Context c) {
        return c.getApplicationContext().getSharedPreferences("skip_chapters", Context.MODE_PRIVATE);
    }

    /**
     * Off the main thread: a TorBox file's chapters (its stored name "torbox:…" as the key, never its address), read
     * once by a few range reads of url and kept; none for a copy that doesn't allow a second connection.
     */
    public static SkipDb.Found chapters(Context c, Catalog.Play p, String url, long durationMs) {
        if (p == null || !p.torbox || url == null || url.isEmpty()) return null;
        String key = p.url;
        String had = kept(c).getString(key, null);
        List<Chapters.Chapter> cs;
        if (had != null) {
            cs = unpack(had);
        } else {
            if (Exec.inline && opener == REAL) return null;
            Chapters.Bytes b = opener.open(url);
            if (b == null) return null;
            try {
                cs = Chapters.read(b);
            } catch (IOException | RuntimeException e) {
                return null;
            }
            kept(c).edit().putString(key, pack(cs)).apply();
        }
        return fromChapters(cs, durationMs);
    }

    /** Every chapter kept (the player's Chapters tab shows them all; the parts are picked out of them as read), at most 120. */
    static String pack(List<Chapters.Chapter> cs) {
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (Chapters.Chapter c : cs) {
            if (n++ >= 120) break;
            b.append(b.length() == 0 ? "" : "\n").append(c.startMs).append('\t').append(c.endMs).append('\t').append(c.name.replace('\t', ' ').replace('\n', ' '));
        }
        return b.toString();
    }

    /** A TorBox file's chapters as kept once read (chapters()), on the main thread; none for any other copy, or not yet read. */
    public static List<Chapters.Chapter> keptChapters(Context c, Catalog.Play p) {
        if (p == null || !p.torbox) return new java.util.ArrayList<>();
        return unpack(kept(c).getString(p.url, null));
    }

    static List<Chapters.Chapter> unpack(String s) {
        List<Chapters.Chapter> out = new java.util.ArrayList<>();
        if (s == null || s.isEmpty()) return out;
        for (String line : s.split("\n")) {
            String[] f = line.split("\t", 3);
            if (f.length < 3) continue;
            try {
                out.add(new Chapters.Chapter(Long.parseLong(f[0]), Long.parseLong(f[1]), f[2]));
            } catch (NumberFormatException ignored) {
                // not one of ours
            }
        }
        return out;
    }

    /** Range reads of a file: TorBox's link followed once to where the file is, then a small GET a read. */
    private static Chapters.Bytes ranges(String url) {
        return new Chapters.Bytes() {
            private String at = url;

            @Override public byte[] read(long offset, int length) throws IOException {
                HttpURLConnection h = (HttpURLConnection) new URL(at).openConnection();
                h.setConnectTimeout(6000);
                h.setReadTimeout(8000);
                h.setInstanceFollowRedirects(true);
                h.setRequestProperty("User-Agent", SkipDb.UA);
                h.setRequestProperty("Range", "bytes=" + offset + "-" + (offset + length - 1));
                try {
                    int code = h.getResponseCode();
                    if (code != 206 && code != 200) throw new IOException("HTTP " + code);
                    // A server that ignores the range: only the file's start is worth reading through.
                    if (code == 200 && offset > (1 << 20)) throw new IOException("no ranges");
                    // Where the link led (the file itself): asked directly from now on.
                    at = h.getURL().toString();
                    long skip = code == 200 ? offset : 0;
                    try (InputStream in = h.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(length, 1 << 16))) {
                        while (skip > 0) {
                            long s = in.skip(skip);
                            if (s <= 0) break;
                            skip -= s;
                        }
                        byte[] buf = new byte[8192];
                        int n, left = length;
                        while (left > 0 && (n = in.read(buf, 0, Math.min(buf.length, left))) > 0) {
                            out.write(buf, 0, n);
                            left -= n;
                        }
                        return out.toByteArray();
                    }
                } finally {
                    h.disconnect();
                }
            }
        };
    }
}
