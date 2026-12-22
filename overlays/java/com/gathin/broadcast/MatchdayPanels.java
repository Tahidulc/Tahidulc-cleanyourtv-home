package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Coming up's panels (the pop-up, Home's and Sports' rows) in the matchday posters' looks (PosterLooks; MatchdayPoster
 * draws them), the same on Homefield TV and the phone, and what the card reveal's looks share with them (FixturePosters'
 * matchday model). Each poster is made off the main thread from what the device has: the game's names, crests and the
 * colours each side wears (Worn), the competition's logos, the channel's logo, the ground, the worker's plate (PosterArt)
 * and the players' real photos (the worker's athletes, the panel's own match photos, the clubs' cut-outs: PosterPlayers).
 * The look chosen first, then the next looks in their order (PosterLooks.chain), each side's photos fetched only as a look
 * needs them (Fill); none can be made: null, and the panel is drawn as the collage (ComingUpCollages: the collage always
 * last), the card reveal as the fixture poster. Never a broken poster.
 *
 * <p>Before all of that, the user's own artwork: a full-art plate for the game (PosterArt's people plates, the fixture's
 * or its two sides' whatever the date), in the look PosterLooks.withPeople gives, only its words drawn on it (fullArt).
 */
public final class MatchdayPanels {
    private MatchdayPanels() {}

    /** Pure: whether a Coming up look as saved is one of the matchday posters' (or Auto). */
    public static boolean matchday(String look) {
        return PosterLooks.known(look);
    }

    /** Pure: whether a panel can have a matchday poster at all: two sides (a race's: its two drivers). */
    public static boolean can(ComingUp.Panel p) {
        if (p == null) return false;
        if (ComingUp.F1.equals(p.sport)) return !p.homeWho.isEmpty() && !p.awayWho.isEmpty();
        return !p.solo();
    }

    /** The players tried a side at most (the roster's order), and the photos a side is given at most (the pop art's four, a spare). */
    static final int TRIES = 10, MOST_PICS = 6;

    /**
     * The panel's poster w by h, its look laid out over the top contentH (Coming up's bar below), in look (a matchday look
     * or Auto): the first of its chain the photos make; null when none can be made (the collage then). Off the main thread.
     */
    public static Bitmap make(Context c, ComingUp.Panel p, String look, int w, int h, int contentH, ZoneId zone) {
        return make(c, p, look, w, h, contentH, zone, false);
    }

    /**
     * As make, and with shaped a poster from the user's own artwork takes its picture's shape inside w by h (the in-match
     * pop-up, whose card is as wide and as tall as its poster): the sofa's tall picture whole, its players not cropped
     * and its words not squeezed. Without: the panel's own shape, the picture whole in it (a soft backdrop round it).
     */
    public static Bitmap make(Context c, ComingUp.Panel p, String look, int w, int h, int contentH, ZoneId zone, boolean shaped) {
        if (!can(p) || !matchday(look) || w <= 0 || h <= 0) return null;
        Context app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        String fixture = PosterArt.fixtureId(p);
        FixturePosters.World world = FixturePosters.live(app);
        // the user's own artwork with the players in it, before any look made from photos
        Bitmap own = fullArt(app, world, p, look, w, h, shaped && contentH >= h ? -1 : contentH, zone);
        if (own != null) return own;
        List<PosterTheme> chain = PosterLooks.chain(look, sport(p), fixture);
        if (chain.isEmpty()) return null;
        MatchdayPoster.Data d = null;
        try {
            Set<String> used = new HashSet<>();
            d = data(world, p, zone, w, needsGround(chain), used);
            Fill[] fills = fills(world, p, d, used);
            PlateSource plates = world.art();
            for (PosterTheme t : chain) {
                if (!ready(t, d, fills)) continue;
                d.theme = t;
                d.plate = plates == null ? null : plates.plate(t, fixture, p.compSlug, w, h);
                Bitmap b = MatchdayPoster.make(app, t, d, MatchdayPoster.PRE, -1, -1, w, h, contentH);
                FixturePoster.free(d.plate);
                d.plate = null;
                if (b != null) return b;
            }
            return null;
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        } finally {
            if (d != null) d.recycle();
        }
    }

    /**
     * The panel's poster from the user's own artwork (PosterArt's full-art plates: the fixture's, else its two sides', the
     * home side on the left): the look PosterLooks.withPeople gives (the chosen one when it has one, else the first in the
     * family's order that has), the next of them when its picture does not load; only the poster's words drawn on it, the
     * picture whole (never stretched or recoloured). contentH below 0: the picture's own shape inside w by h (shaped).
     * Null when the game has none (the photos' chain then). Off the main thread.
     */
    static Bitmap fullArt(Context app, FixturePosters.World world, ComingUp.Panel p, String look, int w, int h, int contentH, ZoneId zone) {
        PosterArt art = world.art();
        if (art == null) return null;
        String fixture = PosterArt.fixtureId(p), sport = sport(p);
        List<PosterTheme> tries = PosterLooks.peopleChain(look, art.peopleLooks(fixture, sport, p.homeTeam, p.awayTeam), fixture);
        if (tries.isEmpty()) return null;
        MatchdayPoster.Data d = null;
        try {
            for (PosterTheme t : tries) {
                PosterArt.Plate e = art.entry(t, fixture, sport, p.homeTeam, p.awayTeam);
                Bitmap plate = art.picture(e, w, contentH < 0 ? h : Math.max(1, Math.min(h, contentH)));
                if (plate == null) continue;
                if (d == null) d = words(world, p, zone, w);
                d.theme = t;
                people(d, plate, e);
                int[] size = contentH < 0 ? shape(plate.getWidth(), plate.getHeight(), w, h) : new int[]{w, h, contentH};
                Bitmap b = MatchdayPoster.make(app, t, d, MatchdayPoster.PRE, -1, -1, size[0], size[1], size[2]);
                FixturePoster.free(d.plate);
                d.plate = null;
                if (b != null) return b;
            }
            return null;
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        } finally {
            if (d != null) d.recycle();
        }
    }

    /** Pure: a picture pw by ph's own shape inside w by h, as big as fits: {width, height, the content's height (all of it)}. */
    static int[] shape(int pw, int ph, int w, int h) {
        if (pw <= 0 || ph <= 0) return new int[]{w, h, h};
        float a = (float) pw / ph;
        if (a < (float) w / h) {
            int ow = Math.max(1, Math.round(h * a));
            return new int[]{ow, h, h};
        }
        int oh = Math.max(1, Math.round(w / a));
        return new int[]{w, oh, oh};
    }

    /** A full-art plate put in a poster's data (its picture, its shape, the part of it to keep): only the words are drawn then. */
    static void people(MatchdayPoster.Data d, Bitmap plate, PosterArt.Plate e) {
        d.plate = plate;
        d.people = true;
        d.drawn = e != null && e.drawn;
        d.plateW = plate.getWidth();
        d.plateH = plate.getHeight();
        d.keep = e == null || e.keep == null ? null : e.keep.clone();
    }

    /** Pure: the poster engine's sport for a panel's (Coming up's sports as they are). */
    static String sport(ComingUp.Panel p) {
        return p.sport == null || p.sport.isEmpty() ? ComingUp.FOOTBALL : p.sport;
    }

    /** Pure: whether any look in a chain shows the ground (the split panels' night view, the glow's stadium). */
    static boolean needsGround(List<PosterTheme> chain) {
        for (PosterTheme t : chain) if (t == PosterTheme.SPLIT_PANEL_CHIAROSCURO || t == PosterTheme.MATCHDAY_GLOW_SPLIT) return true;
        return false;
    }

    /** The corners' colours of a fight (red and blue), unless a fighter has his own. */
    static final int RED_CORNER = 0xFFC8102E, BLUE_CORNER = 0xFF0A3D91;

    /** Pure: a crest or logo's size for a poster w across: about a third of it, 96 to 320 pixels. */
    static int markPx(int w) {
        return Math.max(96, Math.min(320, Math.round(w * 0.32f)));
    }

    /** Pure: a channel's name for the poster's words (its country's prefix left off: "UK: Sky Sports Main Event" -> "Sky Sports Main Event"). */
    static String channelWords(String name) {
        return name == null ? "" : name.trim().replaceFirst("^[A-Za-z]{2,3}\\s*[:|\\-]\\s*", "").trim();
    }

    /**
     * What a panel's poster is made of (off the main thread: it may fetch, through w): its words and marks (words), the
     * ground (ground: only when a look shows it), and the players the panel has already: the worker's athletes, its match
     * photos, a driver's or a fighter's own (used: the photos taken).
     */
    static MatchdayPoster.Data data(FixturePosters.World w, ComingUp.Panel p, ZoneId zone, int width, boolean ground, Set<String> used) {
        MatchdayPoster.Data d = words(w, p, zone, width);
        String sport = sport(p);
        boolean race = ComingUp.F1.equals(sport);
        if (ground) d.stadium = w.stadium(d.venue, p.home, p.homeTeam);
        // the worker's athletes and kits first (its cut-outs wear them), then the panel's own match photos
        PosterArt art = w.art();
        PosterArt.Fixture fx = art == null ? null : art.fixture(d.fixtureId, System.currentTimeMillis());
        worker(d, fx, art, used);
        for (int s = 0; s < 2; s++) {
            boolean home = s == 0;
            MatchdayPoster.Side side = home ? d.home : d.away;
            List<MatchdayPoster.Pic> own = new ArrayList<>();
            MatchdayPoster.Pic match = found(p, !home);
            if (match != null && used.add(match.url)) own.add(match);
            else if (match != null) match.recycle();
            if (race || ComingUp.FIGHT.equals(sport) || ComingUp.TENNIS.equals(sport)) {
                MatchdayPoster.Pic one = PosterPlayers.own(w, side.name, home ? p.homeOwn : p.awayOwn, used);
                if (one != null) own.add(one);
            }
            List<MatchdayPoster.Pic> all = PosterPlayers.merge(new ArrayList<>(side.pics), own);
            side.pics.clear();
            side.pics.addAll(all);
        }
        return d;
    }


    /**
     * What a panel's poster says and shows of the game (off the main thread: it may fetch, through w): its names, the kits
     * each side wears, the crests and the competition's logos, the time, the ground's name and the channel's logo; no
     * photos (a full-art plate's poster needs no more).
     */
    static MatchdayPoster.Data words(FixturePosters.World w, ComingUp.Panel p, ZoneId zone, int width) {
        MatchdayPoster.Data d = new MatchdayPoster.Data();
        String sport = sport(p);
        boolean race = ComingUp.F1.equals(sport);
        d.fixtureId = PosterArt.fixtureId(p);
        d.sport = sport;
        d.home.name = race ? p.homeWho : p.home;
        d.away.name = race ? p.awayWho : p.away;
        d.home.code = p.homeCode == null ? "" : p.homeCode;
        d.away.code = p.awayCode == null ? "" : p.awayCode;
        d.comp = race && p.event != null && !p.event.isEmpty() ? p.event : p.comp;
        d.compSlug = p.compSlug == null ? "" : p.compSlug;
        d.compShades = FixturePoster.compShades(null, d.compSlug, d.comp);
        d.venue = p.venue == null ? "" : p.venue;
        d.city = p.city == null ? "" : p.city;
        d.start = p.start;
        d.zone = zone == null ? ZoneId.systemDefault() : zone;
        d.live = p.live;
        d.channel = channelWords(p.channel);
        // the kits worn: a fight's corners, else Worn's choice (the away side in a change colour on a clash)
        if (ComingUp.FIGHT.equals(sport)) {
            d.home.kit = p.homeKit != 0 ? p.homeKit : RED_CORNER;
            d.away.kit = p.awayKit != 0 ? p.awayKit : BLUE_CORNER;
        } else {
            int[] k = Worn.pick(Worn.get(d.fixtureId), p.homeKit, 0, p.awayKit, 0);
            if (k[0] != 0) d.home.kit = k[0];
            if (k[2] != 0) d.away.kit = k[2];
            if (k[1] != 0) d.home.trim = k[1];
            if (k[3] != 0 && k[3] != d.away.kit) d.away.trim = k[3];
        }
        int mark = markPx(width);
        d.home.crest = picture(w, p.homeCrest, mark);
        d.away.crest = picture(w, p.awayCrest, mark);
        logos(w, d, p.compLogo, null, mark);
        d.channelLogo = picture(w, p.channelLogo, Math.max(96, Math.min(360, Math.round(width * 0.4f))));
        return d;
    }

    /**
     * The worker's athletes for the game (its manifest: PosterArt) put first on each side, with the kits it resolved for
     * them (its cut-outs wear them), and its ground and town where the app has none; nothing when it has none.
     */
    static void worker(MatchdayPoster.Data d, PosterArt.Fixture fx, PosterArt art, Set<String> used) {
        if (fx == null || art == null) return;
        for (int s = 0; s < 2; s++) {
            boolean home = s == 0;
            MatchdayPoster.Side side = home ? d.home : d.away;
            List<MatchdayPoster.Pic> first = PosterPlayers.manifest(art, fx, home, PosterPlayers.PHOTO_PX, used);
            if (first.isEmpty()) continue;
            int kit = home ? fx.homeKit : fx.awayKit, trim = home ? fx.homeTrim : fx.awayTrim;
            if (kit != 0) side.kit = kit;
            if (trim != 0) side.trim = trim;
            side.pics.addAll(0, first);
        }
        if (d.city.isEmpty() && !fx.city.isEmpty()) d.city = fx.city;
        if (d.venue.isEmpty() && !fx.venue.isEmpty()) d.venue = fx.venue;
    }

    /** A picture through the world (decoded to about px), null for none. */
    static Bitmap picture(FixturePosters.World w, String url, int px) {
        return url == null || url.trim().isEmpty() ? null : w.picture(url.trim(), px);
    }

    /**
     * The competition's logos through the world: the one for dark grounds (darkUrl: ESPN's "500-dark") and the one for
     * light grounds (lightUrl, else ESPN's beside it), its icon cut from them (CompIcons.icon: the Premier League's lion)
     * in its colours and in white.
     */
    static void logos(FixturePosters.World w, MatchdayPoster.Data d, String darkUrl, String lightUrl, int px) {
        String light = lightUrl != null && !lightUrl.isEmpty() ? lightUrl : CompIcons.lightUrl(darkUrl);
        d.compDark = picture(w, darkUrl, px);
        d.compLogo = light == null || light.equals(darkUrl) ? null : picture(w, light, px);
        CompIcons.Icon ic = d.compDark == null && d.compLogo == null ? null : CompIcons.icon(d.compDark, d.compLogo, d.compSlug, d.comp);
        if (ic != null && ic.bitmap != null && !ic.bitmap.isRecycled()) {
            d.compIcon = ic.bitmap.copy(Bitmap.Config.ARGB_8888, false);
            d.compLight = MatchdayPoster.lightMark(ic);
        }
    }

    /** The panel's own match photo of a side (ComingUpPhotos, the collage's) as a poster's photo; null for none. */
    static MatchdayPoster.Pic found(ComingUp.Panel p, boolean away) {
        ComingUpPhotos.Found f = ComingUpPhotos.found(p, away);
        if (f == null) return null;
        Object[] got = ComingUpCollageArt.decode(f, 90f);
        if (got == null) return null;
        Bitmap b = (Bitmap) got[0];
        String url = f.url == null || f.url.isEmpty() ? f.file : f.url;
        MatchdayPoster.Pic pic = PosterPlayers.pic(f.player, "", url, b, new float[]{(Float) got[1], (Float) got[2], (Float) got[3], 1f, 1f});
        if (pic == null) b.recycle();
        return pic;
    }

    // ---- the players, fetched as the looks need them -------------------------------------------------------------------

    /**
     * A side's players fetched as the looks need them: the rest of its players in the poster's order (PosterPlayers.order),
     * each one's first photo that will do added (PosterPlayers.photos) until a look has its players a side, never a player
     * twice (one there already by name: passed over) nor a photo twice (used).
     */
    static final class Fill {
        final MatchdayPoster.Side side;
        final FixturePosters.World w;
        final List<FixturePosters.Starter> left;
        final String club, clubId, worn;
        final Set<String> used;

        Fill(MatchdayPoster.Side side, FixturePosters.World w, List<FixturePosters.Starter> order, String club, String clubId, String worn,
             Set<String> used) {
            this.side = side;
            this.w = w;
            this.left = new ArrayList<>(order == null ? Collections.<FixturePosters.Starter>emptyList() : order);
            this.club = club == null ? "" : club;
            this.clubId = clubId == null ? "" : clubId;
            this.worn = worn == null ? "home" : worn;
            this.used = used;
        }

        /** Photos added until the look has its players a side here, or none are left to try. */
        void to(PosterTheme t) {
            while (MatchdayPoster.pics(t, side).size() < t.perSide && !left.isEmpty() && side.pics.size() < MOST_PICS) {
                FixturePosters.Starter who = left.remove(0);
                if (has(who.name)) continue;
                side.pics.addAll(PosterPlayers.photos(w, Collections.singletonList(who), club, clubId, worn, 1, used));
            }
        }

        private boolean has(String name) {
            String n = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
            if (n.isEmpty()) return false;
            for (MatchdayPoster.Pic p : side.pics) if (p.name != null && n.equals(p.name.trim().toLowerCase(Locale.ROOT))) return true;
            return false;
        }
    }

    /** Whether a look can be made now, each side's players fetched first as far as it needs (fills: null for none to fetch). */
    static boolean ready(PosterTheme t, MatchdayPoster.Data d, Fill[] fills) {
        if (fills != null) for (Fill f : fills) if (f != null) f.to(t);
        return MatchdayPoster.enough(t, d);
    }

    /**
     * Pure: ESPN's league path for a panel's sport and competition ("soccer/eng.1", "basketball/nba", "football/nfl");
     * "" for none (a driver's, a fighter's, a tennis player's photos are their own).
     */
    static String league(ComingUp.Panel p) {
        String sport = sport(p);
        if (ComingUp.NBA.equals(sport)) return "basketball/nba";
        if (ComingUp.NFL.equals(sport)) return "football/nfl";
        if (ComingUp.FOOTBALL.equals(sport) && p.compSlug != null && !p.compSlug.isEmpty()) return "soccer/" + p.compSlug;
        return "";
    }

    /**
     * The two sides' players to fetch for a panel (football, basketball, American football: their ESPN rosters, in the
     * poster's order: the top scorers, then the best known; other sports' rosters in their own order; never the staff);
     * null for a sport whose sides are people with their own photos.
     */
    static Fill[] fills(FixturePosters.World w, ComingUp.Panel p, MatchdayPoster.Data d, Set<String> used) {
        String league = league(p);
        if (league.isEmpty()) return null;
        boolean football = ComingUp.FOOTBALL.equals(sport(p));
        Fill[] out = new Fill[2];
        for (int s = 0; s < 2; s++) {
            boolean home = s == 0;
            String team = home ? p.homeTeam : p.awayTeam;
            String url = FixturePosters.rosterUrl(league, team);
            if (url.isEmpty()) continue;
            List<FixturePosters.Starter> roster = FixturePosters.roster(w.json(url));
            if (!football) {
                // no goalkeeper there (a "G" is a guard), no goals: the roster's own order
                for (FixturePosters.Starter st : roster) {
                    st.keeper = false;
                    st.known = 0;
                }
            }
            List<FixturePosters.Starter> order = PosterPlayers.order(null, null, roster, MOST_PICS, TRIES);
            out[s] = new Fill(home ? d.home : d.away, w, order, home ? p.home : p.away, team, "home", used);
        }
        return out;
    }
}
