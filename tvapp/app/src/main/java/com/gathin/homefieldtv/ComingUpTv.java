package com.gathin.homefieldtv;

import android.content.Context;
import android.widget.Toast;

import com.gathin.broadcast.ComingUp;
import com.gathin.broadcast.ComingUpPhotos;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Reminders;
import com.gathin.homefieldtv.sports.F1;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.Matching;
import com.gathin.homefieldtv.sports.SportsData;
import com.gathin.homefieldtv.sports.TodayFeed;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Coming up on Homefield TV: the games, races, matches and fights on the family's own channels (the same channels the
 * Sports hub's "Watch on" finds for each: Matching), as ComingUp's panels, for the pop-up over a match (BoardLayer) and the
 * row on Sports' front page. OK on one sets its kick-off reminder (the hub's own: Reminders, as Hold OK there), or takes it
 * off; on one already on, it watches it. Read off the main thread, kept a few minutes.
 */
final class ComingUpTv {
    private ComingUpTv() {}

    /** The panels read are kept this long (the pop-up and the row share them). */
    static final long KEEP_MS = 5 * 60_000L;
    /** At most this many games are looked for on the channels (each a look through the playlist and its guide). */
    static final int LOOK_AT = 14;

    private static List<ComingUp.Panel> kept = Collections.emptyList();
    private static long keptAt;
    /** Each panel's channels as found (its key's): Watch's and the reminder's channel. */
    private static final Map<String, List<Matching.Row>> ROWS = new HashMap<>();

    /** What was read last, when it is recent enough (else empty). Any thread. */
    static synchronized List<ComingUp.Panel> kept(long now) {
        return now - keptAt < KEEP_MS ? kept : Collections.emptyList();
    }

    /** Previews and tests: these panels as if read, with their channels. */
    static synchronized void keep(List<ComingUp.Panel> list, Map<String, List<Matching.Row>> rows, long now) {
        kept = new ArrayList<>(list);
        keptAt = now;
        ROWS.clear();
        if (rows != null) ROWS.putAll(rows);
    }

    static synchronized void forget() {
        kept = Collections.emptyList();
        keptAt = 0;
        ROWS.clear();
    }

    private static synchronized List<Matching.Row> rowsOf(String key) {
        return ROWS.get(key);
    }

    /**
     * The panels now (kept when recent, else read): today's games as the hub read them (TodayFeed; read here when the hub
     * hasn't been opened), tomorrow's football, the next Grand Prix; each on a channel of the family's (Matching, the hub's
     * own look), live first then the soonest. Off the main thread.
     */
    static List<ComingUp.Panel> load(Context c, Channel playing) {
        // one read at a time (Home's, Sports', the pop-up's, the start's): the second gets what the first read
        synchronized (LOADING) {
            return loadNow(c, playing);
        }
    }

    private static final Object LOADING = new Object();

    private static List<ComingUp.Panel> loadNow(Context c, Channel playing) {
        long now = System.currentTimeMillis();
        boolean poster = ComingUp.poster(BoardPrefs.comingUpLook(c));
        if (poster != ComingUpPhotos.isOn()) {
            // The look changed (here or from the phone): the panels read again, a poster's drivers and photos with them.
            ComingUpPhotos.setOn(poster);
            forget();
        }
        List<ComingUp.Panel> had = kept(now);
        if (!had.isEmpty()) return had;
        List<SportsData.Item> all = new ArrayList<>(TodayFeed.last());
        try {
            if (all.isEmpty()) all.addAll(SportsData.load(TodayFeed.FRESH_MS));
            all.addAll(SportsData.footballOn(1, 30 * 60_000L));
            SportsData.Item f1 = f1(F1.next(), now);
            if (f1 != null) all.add(f1);
        } catch (RuntimeException ignored) {
            // what was read
        }
        Map<String, List<Matching.Row>> rows = new HashMap<>();
        List<ComingUp.Panel> found = new ArrayList<>();
        for (SportsData.Item it : candidates(all, now, LOOK_AT)) {
            long when = it.live ? now : Math.max(now, it.start + 60_000L);
            List<Matching.Row> r = Matching.rows(c, it.game, playing, when);
            ComingUp.Panel p = panel(it, channelFor(r));
            if (p.channel.isEmpty()) continue;
            rows.put(p.key, r);
            found.add(p);
        }
        List<ComingUp.Panel> out = ComingUp.pick(found, null, now, ComingUp.MAX);
        if (poster) {
            // The posters: a Grand Prix's two drivers (the championship's top two), and each side's photo as kept, the
            // ones missing or a day old looked for again in the background (ComingUpPhotos).
            for (ComingUp.Panel p : out) {
                if (SportsData.F1.equals(p.sport)) {
                    try {
                        drivers(p, F1.drivers());
                    } catch (RuntimeException ignored) {
                        // the race on its own
                    }
                }
            }
            ComingUpPhotos.apply(c, out);
        }
        keep(out, rows, now);
        // on the shelf too: there at once the next time a row of them opens, even after a restart (ComingUpShelf)
        com.gathin.broadcast.ComingUpShelf.keep(c, out);
        return out;
    }

    /** The rows Coming up's posters are kept for on the TV (ComingUpShelf): Sports' and Home's. */
    static final String SPORTS_ROW = "tv-sports", HOME_ROW = "tv-home";
    /** The panels made ready ahead (those first in sight on Home's and Sports' rows). */
    static final int PREBUILD = 5;

    /**
     * Coming up as kept last (ComingUpShelf) read in as the app starts: its panels (the games since finished left out),
     * their sides' photos as found, and their posters for Sports' and Home's rows in the look chosen. Off the main thread;
     * nothing from the network.
     */
    static void warmShelf(Context c) {
        try {
            com.gathin.broadcast.ComingUpShelf.read(c);
            List<ComingUp.Panel> list = com.gathin.broadcast.ComingUpShelf.panels(c, System.currentTimeMillis());
            String look = BoardPrefs.comingUpLook(c);
            if (list.isEmpty() || !ComingUp.poster(look)) return;
            ComingUpPhotos.apply(c, list);
            List<String> names = new ArrayList<>();
            for (ComingUp.Panel p : list) {
                boolean set = isSet(c, p);
                names.add(com.gathin.broadcast.ComingUpShelf.name(look, p, SPORTS_ROW, set));
                names.add(com.gathin.broadcast.ComingUpShelf.name(look, p, HOME_ROW, set));
            }
            com.gathin.broadcast.ComingUpShelf.warm(c, names);
        } catch (RuntimeException ignored) {
            // read when a row opens
        }
    }

    /**
     * Coming up made ready in the background once the app has settled (StartQuiet; the quiet thread): the panels read
     * (the network), and each poster's photo halves or collage made at Sports' and Home's sizes (ks), so the rows draw
     * them at once. Never on the main thread.
     */
    static void prebuild(Context c, float... ks) {
        try {
            List<ComingUp.Panel> out = load(c, null);
            String look = BoardPrefs.comingUpLook(c);
            if (out.isEmpty() || !ComingUp.poster(look) || !ComingUpPhotos.isOn()) return;
            for (float k : ks) {
                if (ComingUp.collage(look)) com.gathin.broadcast.ComingUpCollages.warm(c, out, PREBUILD, k);
                ComingUpPhotos.warm(out, PREBUILD, k, com.gathin.broadcast.ComingUpArt.RING * k);
            }
        } catch (RuntimeException | OutOfMemoryError ignored) {
            // made as the rows ask
        }
    }

    /** Pure: the games worth looking for on the channels: on now or to come within the week, each once, live first, soonest. */
    static List<SportsData.Item> candidates(List<SportsData.Item> all, long now, int most) {
        List<SportsData.Item> out = new ArrayList<>();
        Map<String, Integer> positions = new HashMap<>();
        for (SportsData.Item it : all) {
            if (it == null || it.over || it.game == null || it.key.isEmpty()) continue;
            if (!it.live && (it.start <= now || it.start > now + ComingUp.AHEAD_MS)) continue;
            Integer prior = positions.get(it.key);
            if (prior == null) {
                positions.put(it.key, out.size());
                out.add(it);
            } else if (it.live && !out.get(prior).live) {
                out.set(prior, it);
            }
        }
        out.sort((a, b) -> a.live != b.live ? (a.live ? -1 : 1) : Long.compare(a.start, b.start));
        return out.size() > most ? new ArrayList<>(out.subList(0, most)) : out;
    }

    /**
     * Pure: the channel a game is surest to be on, from Sports' matches: a British channel first, then one that doesn't
     * say where it is from, then another country's (a game no British channel shows is shown on the channel abroad that
     * has it: Matching.Row.country); never a British channel Sky's guide says hasn't got it (Matching.Row.shows). Among
     * those, the one named for the game or with it in its guide before one only listed for the broadcaster, an English
     * channel first (as the hub ranks them), 4K before HD, the one playing now counted like any other (the game coming up
     * is often on the channel being watched). Null when there are none.
     */
    static Matching.Row channelFor(java.util.List<Matching.Row> rows) {
        if (rows == null) return null;
        Matching.Row best = null;
        for (Matching.Row r : rows) {
            if (r == null || r.ch == null || !r.shows) continue;
            if (best == null || priority(r) > priority(best)) best = r;
        }
        // the same channel's 4K/UHD version whenever the playlist has it, for every poster
        if (best != null && !best.uhd) {
            String base = plainName(best.name);
            for (Matching.Row r : rows) {
                if (r == null || r.ch == null || !r.shows || !r.uhd || r.country != best.country) continue;
                if (!base.isEmpty() && base.equals(plainName(r.name))) return r;
            }
        }
        return best;
    }

    /** Pure: a channel's name without its picture words and marks ("UK: Sky Sports Main Event UHD" -> "sky sports main event"). */
    static String plainName(String name) {
        if (name == null) return "";
        String n = name.toLowerCase(java.util.Locale.ROOT).replaceAll("^[a-z]{2,3}\\s*[:|\\-]\\s*", " ");
        n = n.replaceAll("[^a-z0-9]+", " ");
        n = (" " + n + " ").replaceAll(" (4k|uhd|fhd|hd|sd|hdr|hevc|h265|x265|50fps|60fps|2160p|1080p|720p|raw|backup) ", " ");
        n = (" " + n + " ").replaceAll(" (4k|uhd|fhd|hd|sd|hdr|hevc|h265|x265|50fps|60fps|2160p|1080p|720p|raw|backup) ", " ");
        return n.trim().replaceAll("\\s+", " ");
    }

    /** Pure: how good a channel is for the panel (channelFor): Britain first, then how sure, English, 4K, playing now. */
    private static long priority(Matching.Row r) {
        return sure(r) * 2 + (r.name != null && r.name.toLowerCase(java.util.Locale.ROOT).contains("main event") ? 1 : 0);
    }

    static long sure(Matching.Row r) {
        int where = r.country >= 2 ? 2 : r.country == 1 ? 1 : 0;
        return where * 1_000_000L + r.english * 10_000L + r.score * 10L + (r.uhd ? 2 : 0) + (r.now ? 1 : 0);
    }

    private static String channelLogo(Matching.Row row, String fallback) {
        if (row != null) {
            if (row.logo != null && !row.logo.trim().isEmpty()) return row.logo.trim();
            if (row.ch != null && !row.ch.logo.trim().isEmpty()) return row.ch.logo.trim();
        }
        return fallback == null ? "" : fallback;
    }

    /** Pure: a hub item as a panel on the channel found for it (best: null, none: its channel left "" and it isn't shown). */
    static ComingUp.Panel panel(SportsData.Item it, Matching.Row best) {
        ComingUp.Panel p = new ComingUp.Panel();
        p.key = it.key;
        p.sport = it.kind;
        p.comp = it.comp;
        p.compLogo = it.compLogo;
        p.start = it.start;
        p.live = it.live;
        p.over = it.over;
        p.status = it.live ? it.status : "";
        if (SportsData.F1.equals(it.kind)) {
            p.event = it.home;
        } else {
            p.home = it.home;
            p.away = it.away;
        }
        if (it.match != null) {
            p.teams(it.match.venue, it.match.city, it.match.homeColor, it.match.awayColor, it.match.awayAlt,
                    it.match.homeScore, it.match.awayScore);
        } else if (it.board != null) {
            p.homeKit = it.board.a.colour;
            p.awayKit = it.board.b.colour;
        } else if (it.game != null && SportsData.FOOTBALL.equals(it.kind)) {
            p.city = it.game.city;
            p.fullHome = it.game.homeFull;
            p.fullAway = it.game.awayFull;
            p.homeKit = BoardLayer.hex(it.game.homeColor);
            p.awayKit = BoardLayer.hex(it.game.awayColor);
            p.half = it.game.halftime;
            p.scoreA = it.game.homeScore;
            p.scoreB = it.game.awayScore;
            p.venue = it.game.venue == null ? "" : it.game.venue;
            com.gathin.broadcast.FixtureKitResolver.bind(p, it.game.id, it.game.homeAlt, it.game.awayAlt);
            // The clubs as ESPN knows them, and the competition: the poster's players and their photos (ComingUpPhotos).
            p.compSlug = it.game.slug == null ? "" : it.game.slug;
            p.homeTeam = it.game.homeId == null ? "" : it.game.homeId;
            p.awayTeam = it.game.awayId == null ? "" : it.game.awayId;
            // its collage poster's label and ground (ComingUpCollage)
            p.homeCode = it.game.home == null ? "" : it.game.home;
            p.awayCode = it.game.away == null ? "" : it.game.away;
        }
        crests(p, it);
        if (best != null && best.ch != null) {
            p.channel = best.name == null || best.name.isEmpty() ? best.ch.name : best.name;
            p.channelLogo = channelLogo(best, "");
        }
        p.tag = it;
        return p;
    }

    /** Pure: the next Grand Prix as a hub item (in a game's shape, so its channels are found the hub's way), or null. */
    static SportsData.Item f1(F1.Weekend w, long now) {
        if (w == null || w.race <= 0 || w.name == null || w.name.isEmpty() || now > w.race + 2 * 3_600_000L) return null;
        SportsData.Item it = new SportsData.Item();
        it.kind = SportsData.F1;
        it.key = SportsData.F1 + ":" + w.race / 60_000L;
        it.home = w.name;
        it.away = "";
        it.comp = "Formula 1";
        it.start = w.race;
        it.live = now >= w.race;
        it.status = it.live ? "Race" : "";
        Game g = new Game();
        g.id = it.key;
        g.slug = SportsData.F1;
        g.homeName = "Formula 1";
        g.awayName = w.name;
        g.homeFull = "Formula 1";
        g.awayFull = w.name;
        g.kickoff = w.race;
        g.state = it.live ? Game.LIVE : Game.PRE;
        it.game = g;
        return it;
    }

    /**
     * Pure: a Grand Prix poster's two drivers, the championship's top two (standings, in order): each one's name, his
     * photos best first (formula1.com's for the season, else ESPN's headshot), his team's logo for the block and its
     * colour. Nothing when there aren't two.
     */
    static void drivers(ComingUp.Panel p, List<F1.Standing> standings) {
        if (p == null || standings == null || standings.size() < 2) return;
        for (int i = 0; i < 2; i++) {
            F1.Standing st = standings.get(i);
            if (st == null || st.name == null || st.name.isEmpty()) return;
        }
        for (int i = 0; i < 2; i++) {
            F1.Standing st = standings.get(i);
            List<String> own = i == 0 ? p.homeOwn : p.awayOwn;
            own.clear();
            String photo = F1.photo(st, 1000);
            if (photo != null) own.add(photo);
            if (st.headshot != null && !st.headshot.isEmpty()) own.add(st.headshot);
            String logo = F1.logo(st.teamId, st.season, 400);
            int kit = F1.colour(st.teamId);
            if (i == 0) {
                p.homeWho = st.name;
                p.constructorA = st.team;
                p.familyA = st.family;
                p.homeCrest = logo == null ? "" : logo;
                p.homeKit = kit;
            } else {
                p.awayWho = st.name;
                p.constructorB = st.team;
                p.familyB = st.family;
                p.awayCrest = logo == null ? "" : logo;
                p.awayKit = kit;
            }
        }
    }

    // ---- the crests ------------------------------------------------------------------------------------------------

    /**
     * Pure: each side's crest, the picture on its panel: a football club's, an NBA or NFL team's logo (the hub's). A sport
     * of people (tennis, a fight, a race) has none: its competition's logo, else its own mark. Never a player's photo.
     */
    static void crests(ComingUp.Panel p, SportsData.Item it) {
        if (!ComingUp.teams(it.kind)) return;
        String home = it.homeLogo, away = it.awayLogo;
        if ((home == null || home.isEmpty()) && it.game != null) home = it.game.homeLogo;
        if ((away == null || away.isEmpty()) && it.game != null) away = it.game.awayLogo;
        if ((home == null || home.isEmpty()) && it.match != null) home = it.match.homeLogo;
        if ((away == null || away.isEmpty()) && it.match != null) away = it.match.awayLogo;
        p.homeCrest = home == null ? "" : home;
        p.awayCrest = away == null ? "" : away;
    }

    // ---- OK on a panel ---------------------------------------------------------------------------------------------

    /** Whether the panel's reminder is set (the hub's kick-off reminders: the row and the pop-up read the same). */
    static boolean isSet(Context c, ComingUp.Panel p) {
        return p != null && !p.live && Reminders.hasGame(c, p.key);
    }

    /**
     * The panel's reminder set or taken off (the hub's kick-off reminder: the same as Hold OK on the hub's list), its card
     * at the start with Watch on the channel found. True when it is set now.
     */
    static boolean toggle(Context c, ComingUp.Panel p) {
        if (Reminders.hasGame(c, p.key)) {
            Reminders.removeGame(c, p.key);
            mark(c, p.key, false);
            ReminderAlarm.schedule(c);
            return false;
        }
        Matching.Row b = channelFor(rowsOf(p.key));
        SportsData.Item it = p.tag instanceof SportsData.Item ? (SportsData.Item) p.tag : null;
        String match = it != null && it.game != null ? it.game.json().toString() : "";
        String logo = channelLogo(b, p.channelLogo);
        Reminders.Reminder r = Reminders.Reminder.forGame(p.key, p.sport, p.comp, match, p.title(), p.start, b == null ? "" : b.ch.key,
                b == null ? p.channel : b.name, logo);
        // Its card a few minutes before the start ("Starting in 5 min"), as a reminder's card put off comes.
        long early = p.start - ComingUp.LEAD_MS;
        if (early > System.currentTimeMillis()) r = r.againAt(early);
        Reminders.add(c, r);
        mark(c, p.key, true);
        ReminderAlarm.schedule(c);
        return true;
    }

    // ---- which reminders came from here ----------------------------------------------------------------------------

    private static android.content.SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("coming_up", Context.MODE_PRIVATE);
    }

    /** A game's reminder set from Coming up (its card is Coming up's, ComingUpCard), or taken off. */
    static void mark(Context c, String game, boolean on) {
        Set<String> had = new HashSet<>(prefs(c).getStringSet("set", Collections.emptySet()));
        if (on ? !had.add(game) : !had.remove(game)) return;
        prefs(c).edit().putStringSet("set", had).apply();
    }

    /** Whether a game's reminder was set from Coming up. */
    static boolean marked(Context c, String game) {
        return game != null && !game.isEmpty() && prefs(c).getStringSet("set", Collections.emptySet()).contains(game);
    }

    /** The panel a game's reminder stands for (for its card), from what the reminder keeps. */
    static ComingUp.Panel of(Reminders.Reminder r) {
        ComingUp.Panel p = new ComingUp.Panel();
        p.key = r.game;
        p.sport = r.sport;
        p.comp = r.comp;
        p.start = r.start;
        int v = r.title.indexOf(" v ");
        if (v > 0) {
            p.home = r.title.substring(0, v);
            p.away = r.title.substring(v + 3);
        } else {
            p.event = r.title;
        }
        p.channel = r.channel;
        p.channelLogo = r.logo;
        return p;
    }

    /**
     * OK (a press) on a panel: on now, its channel full screen; else its reminder set or taken off, said in a toast. True
     * when the over-apps question is due (the hub's, once; the caller asks it where it can).
     */
    static boolean press(TvActivity tv, ComingUp.Panel p) {
        if (p.live) {
            Matching.Row b = channelFor(rowsOf(p.key));
            if (b != null && b.ch != null) {
                tv.watch(b.ch);
            } else if (!Exec.inline) {
                // shown as kept (ComingUpShelf) before its channels were looked up: looked up now, off the main thread
                Exec.io(() -> {
                    try {
                        load(tv, null);
                    } catch (RuntimeException ignored) {
                        return;
                    }
                    Matching.Row r = channelFor(rowsOf(p.key));
                    if (r != null && r.ch != null) Exec.main(() -> tv.watch(r.ch));
                });
            }
            return false;
        }
        if (p.start <= System.currentTimeMillis()) {
            Toast.makeText(tv, p.title() + " has already started", Toast.LENGTH_SHORT).show();
            return false;
        }
        boolean set = toggle(tv, p);
        Toast.makeText(tv, set ? "Reminder set: " + p.title() + ", " + Ui.day(p.start, System.currentTimeMillis()) + " "
                + LiveText.hm(p.start) : "Reminder cancelled: " + p.title(), Toast.LENGTH_SHORT).show();
        return set && ReminderCard.shouldAsk(tv);
    }
}
