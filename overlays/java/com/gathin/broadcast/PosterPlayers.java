package com.gathin.broadcast;

import android.graphics.Bitmap;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The players a matchday poster (MatchdayPoster) shows, the same on Homefield TV and the phone: real photos only, from the
 * app's own pipelines (the card reveal's cut-outs: FixturePosters.World; Coming up's match photos: ComingUpPhotos; the
 * poster worker's cut-outs in its manifest: PosterArt), never a made-up face.
 *
 * <ul>
 * <li>The order: FixturePosters.choose's (with the line-ups confirmed: the top scorer, the captain, then the best known;
 * before then the roster's top scorers), never the goalkeeper.</li>
 * <li>Never a manager, a coach or anyone else of the staff, whatever a list puts first: a position or role naming one
 * (staff) is never taken.</li>
 * <li>A player out injured or suspended (his roster's injuries or status) only when too few others are left for the look.</li>
 * <li>Each player once, each photo once (by its address).</li>
 * <li>The worker's athletes for the fixture first, where its manifest has them and their photos load (manifest).</li>
 * <li>As many a side as the look needs (PosterTheme.perSide); MatchdayPoster.pics then takes the first that will do.</li>
 * </ul>
 */
public final class PosterPlayers {
    private PosterPlayers() {}

    /** Words that name the staff, never a player (a position, a role, a FotMob "coach" row). */
    private static final Pattern STAFF = Pattern.compile("(?i)\\b(manager|coach|coaches|staff|assistant|trainer|head coach)\\b");

    /** Pure: whether a position or role names a manager, a coach or anyone else of the staff. */
    public static boolean staff(String role) {
        return role != null && STAFF.matcher(role).find();
    }

    /** Pure: whether a player is one of the staff by any of his words (his position or his role). */
    public static boolean staff(FixturePosters.Starter s) {
        return s == null || staff(s.pos) || staff(s.role);
    }

    /** Words in a roster's status that say a player is out (injured, suspended); "active", "day-to-day" are not. */
    private static final Pattern OUT = Pattern.compile("(?i)\\b(out|injur\\w*|suspen\\w*|ineligible|inactive)\\b");

    /** Pure: whether a roster status says he is out (injured or suspended). */
    public static boolean outStatus(String status) {
        return status != null && OUT.matcher(status).find();
    }

    /**
     * Pure: a side's players for a look in the poster's order (FixturePosters.choose over the line-up and the roster), at
     * most tries: never the staff; those out injured or suspended only after the others, and only when fewer than want
     * others are left; each player once (by id, else by name: a list naming one twice never costs a try).
     */
    public static List<FixturePosters.Starter> order(List<FixturePosters.Starter> lineup, List<String> captains,
                                                     List<FixturePosters.Starter> roster, int want, int tries) {
        List<FixturePosters.Starter> lu = players(lineup, true), all = players(roster, true), fit = players(roster, false);
        List<FixturePosters.Starter> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        // every candidate in order (choose's), each once, then the first tries of them
        add(out, seen, FixturePosters.choose(lu, captains, fit, Integer.MAX_VALUE), tries);
        if (out.size() < want) add(out, seen, FixturePosters.choose(lu, captains, all, Integer.MAX_VALUE), tries);
        return out;
    }

    /** Pure: a list's players without the staff (and without those out, unless outToo), each once. */
    static List<FixturePosters.Starter> players(List<FixturePosters.Starter> in, boolean outToo) {
        List<FixturePosters.Starter> out = new ArrayList<>();
        if (in == null) return out;
        for (FixturePosters.Starter s : in) {
            if (s == null || staff(s) || !outToo && s.out) continue;
            out.add(s);
        }
        return out;
    }

    private static void add(List<FixturePosters.Starter> out, Set<String> seen, List<FixturePosters.Starter> more, int max) {
        for (FixturePosters.Starter s : more) {
            if (out.size() >= max) return;
            if (s == null || staff(s)) continue;
            if (seen.add(who(s))) out.add(s);
        }
    }

    /** Pure: a player as one (his id, else his name folded). */
    static String who(FixturePosters.Starter s) {
        if (s.id != null && !s.id.trim().isEmpty()) return "id:" + s.id.trim();
        return "name:" + java.text.Normalizer.normalize(s.name == null ? "" : s.name, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").trim().toLowerCase(Locale.ROOT);
    }

    // ---- the photos ----------------------------------------------------------------------------------------------------

    /** A player's photo is decoded to about this many pixels across (the cut-outs are 500 to 700; a match photo its own). */
    static final int PHOTO_PX = 600;
    /** A face is taken with one face found, this sure (FaceDetector's confidence), and its eyes this far apart at least. */
    static final float MIN_CONFIDENCE = FixturePoster.MIN_CONFIDENCE, MIN_EYES = 14f;

    /**
     * Pure: a photo made a poster's: its eyes ({middle x, middle y, apart, confidence, faces found}, as eyesOf gives them)
     * passing the gate (one face, sure enough, its eyes apart enough), whether it is a cut-out (see-through round him) and
     * how far he shows below his eyes; null when it will not do.
     */
    public static MatchdayPoster.Pic pic(String name, String id, String url, Bitmap b, float[] eyes) {
        if (b == null || b.isRecycled() || eyes == null || eyes.length < 5) return null;
        if (Math.round(eyes[4]) != 1 || eyes[3] < MIN_CONFIDENCE || eyes[2] < MIN_EYES) return null;
        MatchdayPoster.Pic p = new MatchdayPoster.Pic();
        p.name = name == null ? "" : name;
        p.id = id == null ? "" : id;
        p.url = url == null ? "" : url;
        p.photo = b;
        p.cx = eyes[0];
        p.cy = eyes[1];
        p.ed = eyes[2];
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        p.cutout = FixturePoster.seeThrough(px);
        p.below = p.cutout ? lowest(px, w, h) - p.cy : h - p.cy;
        return p.below > 0f ? p : null;
    }

    /** Pure: a cut-out's lowest row with some of him in it (a tenth of its width solid). */
    static float lowest(int[] px, int w, int h) {
        for (int y = h - 1; y >= 0; y--) {
            int solid = 0;
            for (int x = 0; x < w; x++) if ((px[y * w + x] >>> 24) > 128) solid++;
            if (solid >= w / 10) return y;
        }
        return 0f;
    }

    /**
     * A side's photos for a poster (off the main thread: it may fetch): the players in order, each his first photo that
     * will do (in the kit worn first: FixturePosters.preferKit), until want are found or the players run out; never a
     * photo twice (used: the addresses taken already, both sides').
     */
    public static List<MatchdayPoster.Pic> photos(FixturePosters.World w, List<FixturePosters.Starter> order, String club, String clubId,
                                                  String worn, int want, Set<String> used) {
        List<MatchdayPoster.Pic> out = new ArrayList<>();
        if (w == null || order == null) return out;
        for (FixturePosters.Starter who : order) {
            if (out.size() >= want) break;
            List<String[]> found = new ArrayList<>(FixturePosters.preferKit(w.photos(who, club, clubId), worn));
            // the roster's own headshot last (ESPN's: other sports have only it)
            if (who.headshot != null && !who.headshot.isEmpty()) found.add(new String[]{who.headshot, "home"});
            for (String[] f : found) {
                if (f == null || f.length < 1 || f[0] == null || f[0].isEmpty() || used.contains(f[0])) continue;
                Bitmap b = w.picture(f[0], PHOTO_PX);
                if (b == null) continue;
                MatchdayPoster.Pic p = pic(who.name, who.id, f[0], b, w.eyes(b));
                if (p == null) {
                    b.recycle();
                    continue;
                }
                used.add(f[0]);
                out.add(p);
                break;
            }
        }
        return out;
    }

    /**
     * A person's side (a driver, a fighter, a tennis player): his own photos to try (the panel's, best first), the first
     * that will do; null for none.
     */
    public static MatchdayPoster.Pic own(FixturePosters.World w, String name, List<String> urls, Set<String> used) {
        if (w == null || urls == null) return null;
        for (String u : urls) {
            if (u == null || u.isEmpty() || used.contains(u)) continue;
            Bitmap b = w.picture(u, PHOTO_PX);
            if (b == null) continue;
            MatchdayPoster.Pic p = pic(name, "", u, b, w.eyes(b));
            if (p == null) {
                b.recycle();
                continue;
            }
            used.add(u);
            return p;
        }
        return null;
    }

    /**
     * The worker's athletes for a side as the poster's photos (PosterArt.Fixture's, theirs first): each one's cut-out and
     * his other poses, his eyes as the manifest gives them; those whose cut-out does not load are left out (the app's own
     * photos follow). Off the main thread.
     */
    public static List<MatchdayPoster.Pic> manifest(PosterArt art, PosterArt.Fixture fx, boolean home, int px, Set<String> used) {
        List<MatchdayPoster.Pic> out = new ArrayList<>();
        if (art == null || fx == null) return out;
        for (PosterArt.Athlete a : fx.athletes) {
            if (a.home != home || staff(a.role)) continue;
            MatchdayPoster.Pic main = null;
            for (PosterArt.Pose pose : a.poses) {
                if (used.contains(pose.url)) continue;
                MatchdayPoster.Pic p = art.pic(a, pose, px);
                if (p == null) continue;
                used.add(pose.url);
                if (main == null) main = p;
                else main.poses.put(p.pose, p);
            }
            if (main != null) out.add(main);
        }
        return out;
    }

    /** Pure: the two lists as one, the first's players first, each player once (by name), each photo once. */
    public static List<MatchdayPoster.Pic> merge(List<MatchdayPoster.Pic> first, List<MatchdayPoster.Pic> then) {
        List<MatchdayPoster.Pic> out = new ArrayList<>();
        Set<String> names = new HashSet<>(), urls = new HashSet<>();
        for (List<MatchdayPoster.Pic> in : java.util.Arrays.asList(first, then)) {
            if (in == null) continue;
            for (MatchdayPoster.Pic p : in) {
                if (p == null) continue;
                String n = p.name == null ? "" : p.name.trim().toLowerCase(Locale.ROOT);
                boolean twice = !n.isEmpty() && names.contains(n) || p.url != null && !p.url.isEmpty() && urls.contains(p.url);
                if (twice) {
                    // the same player (or photo) again: let go
                    p.recycle();
                    continue;
                }
                if (!n.isEmpty()) names.add(n);
                if (p.url != null && !p.url.isEmpty()) urls.add(p.url);
                out.add(p);
            }
        }
        return out;
    }
}
