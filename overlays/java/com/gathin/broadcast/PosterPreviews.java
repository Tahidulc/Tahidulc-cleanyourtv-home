package com.gathin.broadcast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Which match the menus' Preview card shows, the same on Homefield TV and the phone (the family: "The preview card
 * isn't showing the sofa look even though I've selected that I wanted to see it"). A look is shown whenever any picture
 * for it exists, tried in this order (plan):
 *
 * <ol>
 * <li>the match picked (the one on the channel, else the best of the day's football), when the look can be made for
 * it: its own artwork in the look, else, for a look drawn from the players' photos, those photos;</li>
 * <li>another of the day's (or the next days') matches with artwork in the look;</li>
 * <li>any fixture in the artwork list (PosterArt's manifest: the household's own pack, the poster service's) with a
 * picture in the look, the soonest first, ones already played after those: shown as an example, the poster's words
 * from the entry itself (inputs), the note saying so (exampleNote);</li>
 * <li>only then what the moment itself would do for the match picked: the next look that can be made, with its note
 * (FixturePosters.previewNote).</li>
 * </ol>
 *
 * <p>The choice is pure (plan, examples, inputs, verdict: no Android), so both apps and their tests share it; the walk
 * down the plan (Walk) makes each try's poster off the main thread through the app's own FixturePosters.Run.
 */
public final class PosterPreviews {
    private PosterPreviews() {}

    /** A match as an app's scores have it: its id and its two sides' ESPN ids ("" where not known). */
    public static final class Match {
        public final String id, homeId, awayId;

        public Match(String id, String homeId, String awayId) {
            this.id = id == null ? "" : id;
            this.homeId = homeId == null ? "" : homeId;
            this.awayId = awayId == null ? "" : awayId;
        }
    }

    /** One thing a preview tries: the match picked, another of the list handed in, or an example from the artwork. */
    public static final class Try {
        public static final int PICKED = 0, OTHER = 1, EXAMPLE = 2;
        public final int kind;
        /** OTHER: its place in the list handed to plan. */
        public final int index;
        /** EXAMPLE: the manifest's fixture, else its pair. */
        public final PosterArt.Fixture fixture;
        public final PosterArt.Pair pair;
        /** Whether the look's own picture is there for it (else it is made from photos, and may fall to the next look). */
        public final boolean art;

        private Try(int kind, int index, PosterArt.Fixture fixture, PosterArt.Pair pair, boolean art) {
            this.kind = kind;
            this.index = index;
            this.fixture = fixture;
            this.pair = pair;
            this.art = art;
        }

        /** Whether it is an example from the artwork (not one of the app's own matches). */
        public boolean example() {
            return kind == EXAMPLE;
        }
    }

    /** The most matches with artwork tried before the match picked is shown as it would come (each is a picture read). */
    public static final int MOST_ART = 3;

    /** Pure: whether a manifest has a picture, the players in it, in a look for a match (its own entry, else its two sides'). */
    public static boolean has(PosterArt.Manifest m, PosterTheme t, Match g) {
        if (m == null || t == null || g == null) return false;
        PosterArt.Plate p = PosterArt.entry(m, t, g.id, PosterArt.pairKey(ComingUp.FOOTBALL, g.homeId, g.awayId));
        return p != null && p.people;
    }

    /**
     * Pure: whether the list of the day's matches is worth reading for a preview of a look with this match picked (null:
     * none on the channel): always with none picked; else only for one of the eleven looks the match has no picture of
     * its own in (another match, or an example, may have).
     */
    public static boolean wantsOthers(String chosen, Match picked, PosterArt.Manifest m) {
        if (picked == null) return true;
        PosterTheme t = PosterLooks.theme(FixturePosters.of(chosen));
        return t != null && !has(m, t, picked);
    }

    /**
     * Pure: what a preview tries, in order, for the look chosen (the class's words): each tried until one comes up in the
     * look; the match picked is what shows when none does (it comes last for a look that is only ever artwork, the Studio
     * sofa; first for one drawn from photos, kept in hand while the artwork is tried). picked: the match picked (null:
     * none); others: the day's matches (the picked one among them is passed over); m: the artwork list (null: none).
     * Never more than MOST_ART tries from the artwork.
     */
    public static List<Try> plan(String chosen, Match picked, List<Match> others, PosterArt.Manifest m, long now) {
        List<Try> out = new ArrayList<>();
        PosterTheme t = PosterLooks.theme(FixturePosters.of(chosen));
        // the fixture poster, Auto, the classic card: the match picked, as it would come
        if (t == null) {
            if (picked != null) out.add(new Try(Try.PICKED, -1, null, null, false));
            return out;
        }
        boolean own = has(m, t, picked), photos = PosterLooks.drawn(t);
        if (picked != null && (own || photos)) out.add(new Try(Try.PICKED, -1, null, null, own));
        if (own) return out;
        List<Try> art = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        if (picked != null) seen.add(picked.id);
        for (int i = 0; others != null && i < others.size(); i++) {
            Match g = others.get(i);
            if (g == null || g.id.isEmpty() || seen.contains(g.id) || !has(m, t, g)) continue;
            seen.add(g.id);
            art.add(new Try(Try.OTHER, i, null, null, true));
        }
        for (Try e : examples(m, t, now)) {
            if (e.fixture != null && seen.contains(e.fixture.id)) continue;
            art.add(e);
        }
        out.addAll(art.subList(0, Math.min(MOST_ART, art.size())));
        if (picked != null && !photos) out.add(new Try(Try.PICKED, -1, null, null, false));
        return out;
    }

    /**
     * Pure: the artwork list's own fixtures with a picture in a look (football's: a fixture of another sport is passed
     * over), as examples: the ones still to be played first, the soonest first; then the ones already played, the latest
     * first; then those with no date (a pair of sides whatever the date), by their key.
     */
    public static List<Try> examples(PosterArt.Manifest m, PosterTheme t, long now) {
        List<Try> out = new ArrayList<>();
        if (m == null || t == null) return out;
        List<PosterArt.Fixture> dated = new ArrayList<>(), undated = new ArrayList<>();
        for (PosterArt.Fixture f : m.fixtures.values()) {
            PosterArt.Plate p = f.plates.get(t);
            if (p == null || !p.people || !football(f.sport) || f.homeName.isEmpty() || f.awayName.isEmpty()) continue;
            (f.kickoff > 0 ? dated : undated).add(f);
        }
        Collections.sort(dated, (a, b) -> {
            boolean an = a.kickoff >= now, bn = b.kickoff >= now;
            if (an != bn) return an ? -1 : 1;
            int c = an ? Long.compare(a.kickoff, b.kickoff) : Long.compare(b.kickoff, a.kickoff);
            return c != 0 ? c : a.id.compareTo(b.id);
        });
        Collections.sort(undated, (a, b) -> a.id.compareTo(b.id));
        for (PosterArt.Fixture f : dated) out.add(new Try(Try.EXAMPLE, -1, f, null, true));
        for (PosterArt.Fixture f : undated) out.add(new Try(Try.EXAMPLE, -1, f, null, true));
        List<PosterArt.Pair> pairs = new ArrayList<>();
        for (PosterArt.Pair p : m.pairs.values()) {
            PosterArt.Plate e = p.plates.get(t);
            if (e == null || !e.people || !p.key.startsWith(ComingUp.FOOTBALL + ":") || ids(p.key) == null) continue;
            if (p.homeName.isEmpty() || p.awayName.isEmpty()) continue;
            pairs.add(p);
        }
        Collections.sort(pairs, (a, b) -> a.key.compareTo(b.key));
        for (PosterArt.Pair p : pairs) out.add(new Try(Try.EXAMPLE, -1, null, p, true));
        return out;
    }

    /** Pure: whether a manifest's sport is football ("" too: the posters' own sport when it does not say). */
    static boolean football(String sport) {
        String s = sport == null ? "" : sport.trim().toLowerCase(Locale.ROOT);
        return s.isEmpty() || ComingUp.FOOTBALL.equals(s) || "soccer".equals(s);
    }

    /** Pure: a pair's two ESPN ids from its key ("football:110-103": {"110", "103"}); null for one that is not such a key. */
    static String[] ids(String key) {
        int colon = key == null ? -1 : key.indexOf(':');
        String[] ids = colon < 0 ? new String[0] : key.substring(colon + 1).split("-", 2);
        return ids.length == 2 && !ids[0].isEmpty() && !ids[1].isEmpty() ? ids : null;
    }

    /** Pure: an example's two sides, {home, away}, as its entry names them. */
    public static String[] names(Try e) {
        if (e != null && e.fixture != null) return new String[]{e.fixture.homeName, e.fixture.awayName};
        if (e != null && e.pair != null) return new String[]{e.pair.homeName, e.pair.awayName};
        return new String[]{"", ""};
    }

    /**
     * Pure: what an example's poster is made from, from the artwork's entry itself: the two sides (their names, short
     * names, ESPN ids, crests by those ids), and what a fixture's entry has besides (the competition, the ground and its
     * town, the kits it resolved, the start); a pair of sides whatever the date has only its sides. No line-ups and no
     * squads are read for it (espnLeague stays ""): its picture has its players already.
     */
    public static FixturePosters.Inputs inputs(Try e, String look) {
        FixturePosters.Inputs in = new FixturePosters.Inputs();
        in.look = look;
        if (e == null) return in;
        BroadcastData.Match m = in.match;
        if (e.fixture != null) {
            PosterArt.Fixture f = e.fixture;
            in.gameId = f.id;
            m.homeName = f.homeName;
            m.awayName = f.awayName;
            m.homeShort = f.homeAbbr;
            m.awayShort = f.awayAbbr;
            m.homeId = f.homeId;
            m.awayId = f.awayId;
            m.homeColor = f.homeKit;
            m.homeAlt = f.homeTrim;
            m.awayColor = f.awayKit;
            m.awayAlt = f.awayTrim;
            m.venue = f.venue;
            m.kickoff = f.kickoff;
            m.compId = f.league;
            m.compName = BroadcastData.compName(BroadcastData.compKey(f.league, ""), "");
            in.city = f.city;
            in.kind = CompBug.forGame(f.league, m.compName);
        } else if (e.pair != null) {
            String[] ids = ids(e.pair.key);
            m.homeName = e.pair.homeName;
            m.awayName = e.pair.awayName;
            m.homeId = ids == null ? "" : ids[0];
            m.awayId = ids == null ? "" : ids[1];
        }
        m.homeCrestUrl = PicSources.crest(m.homeId);
        m.awayCrestUrl = PicSources.crest(m.awayId);
        return in;
    }

    /** The heading of a preview's note. */
    public static final String HEADING = "Card preview";

    /** Pure: a preview's note for an example from the artwork: {"Card preview", "Example: Inter v Milan"}. */
    public static String[] exampleNote(String home, String away) {
        return new String[]{HEADING, "Example: " + (home == null ? "" : home.trim()) + " v " + (away == null ? "" : away.trim())};
    }

    /**
     * Pure: what a preview says beside the card it shows, {its heading, its line}; null for nothing to say (the look
     * chosen, for the match picked). An example from the artwork says so, by its two sides; another of the day's matches
     * says which ("Shown with ..."); a look that is not the one chosen says which stands in (FixturePosters.previewNote).
     */
    public static String[] note(String chosen, String made, Try of, String home, String away) {
        String[] fell = FixturePosters.previewNote(chosen, made);
        if (fell != null) return fell;
        if (of == null || of.kind == Try.PICKED) return null;
        if (of.kind == Try.EXAMPLE) return exampleNote(home, away);
        return new String[]{HEADING, "Shown with " + (home == null ? "" : home.trim()) + " v " + (away == null ? "" : away.trim())};
    }

    // ---- the walk down the plan -----------------------------------------------------------------------------------------

    /** What a walk asks of its app (main thread). */
    public interface Source {
        /** What a try's poster is made from, copied on the main thread; null passes the try over. */
        FixturePosters.Inputs inputs(Try e);
    }

    /** Where a walk ends (main thread). */
    public interface Shown {
        /**
         * The poster to play, now the host's to play and recycle, and the try it is of; both null when none could be made
         * (the host shows the classic card of the match picked, as at the moment itself).
         */
        void poster(FixturePoster p, Try of);
    }

    /** What a walk does with the poster that came back for a try. */
    static final int SHOW = 0, KEEP = 1, DROP = 2;

    /**
     * Pure: what a walk does with a poster made in `made` (FixturePoster.lookName) for a try of this kind, the look chosen
     * being `chosen`: shown at once when it is the look chosen (or no one look was: the fixture poster, Auto); kept in hand
     * when it is the match picked in the next look that could be made and none is kept yet (it shows if nothing comes up
     * in the look chosen); else let go.
     */
    static int verdict(String chosen, String made, int kind, boolean kept) {
        String c = FixturePosters.of(chosen);
        if (PosterLooks.theme(c) == null || c.equals(made)) return SHOW;
        return kind == Try.PICKED && !kept ? KEEP : DROP;
    }

    /**
     * A preview's walk down its plan (main thread; the posters made on FixturePosters' own thread through run.preview,
     * one at a time): each try made in turn until one comes up in the look chosen; else the match picked as it came (the
     * next look that could be made); else nothing. stop lets go of it all (Back, the host gone).
     */
    public static final class Walk {
        private final FixturePosters.Run run;
        private final List<Try> plan;
        private final String chosen;
        private final int w, h;
        private final Source src;
        private final Shown shown;
        private FixturePoster kept;
        private Try keptOf;
        private boolean over;
        /** Checks only: how many tries were made. */
        public int made;

        private Walk(FixturePosters.Run run, List<Try> plan, String chosen, int w, int h, Source src, Shown shown) {
            this.run = run;
            this.plan = plan;
            this.chosen = chosen;
            this.w = w;
            this.h = h;
            this.src = src;
            this.shown = shown;
        }

        /** Starts down a plan for a screen w by h; shown is told once, unless it is stopped first. */
        public static Walk start(FixturePosters.Run run, List<Try> plan, String chosen, int w, int h, Source src, Shown shown) {
            Walk k = new Walk(run, plan == null ? new ArrayList<>() : plan, chosen, w, h, src, shown);
            k.step(0);
            return k;
        }

        private void step(int i) {
            if (over) return;
            if (i >= plan.size()) {
                over = true;
                FixturePoster p = kept;
                kept = null;
                shown.poster(p, p == null ? null : keptOf);
                return;
            }
            Try e = plan.get(i);
            FixturePosters.Inputs in = src.inputs(e);
            if (in == null) {
                step(i + 1);
                return;
            }
            made++;
            run.preview(in, w, h, p -> {
                if (over) {
                    if (p != null) p.recycle();
                    return;
                }
                if (p == null || !p.fits(w, h)) {
                    if (p != null) p.recycle();
                    step(i + 1);
                    return;
                }
                switch (verdict(chosen, p.lookName(), e.kind, kept != null)) {
                    case SHOW:
                        over = true;
                        if (kept != null) kept.recycle();
                        kept = null;
                        shown.poster(p, e);
                        return;
                    case KEEP:
                        kept = p;
                        keptOf = e;
                        break;
                    default:
                        p.recycle();
                        break;
                }
                step(i + 1);
            });
        }

        /** Let go: what is in hand recycled, what is being made dropped as it comes back; shown is not told. */
        public void stop() {
            if (over) return;
            over = true;
            run.previewGone();
            if (kept != null) kept.recycle();
            kept = null;
        }
    }
}
