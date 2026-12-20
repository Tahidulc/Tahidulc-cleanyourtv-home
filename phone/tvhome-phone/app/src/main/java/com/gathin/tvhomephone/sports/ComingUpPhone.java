package com.gathin.tvhomephone.sports;

import android.content.Context;
import android.widget.Toast;

import com.gathin.broadcast.ComingUp;
import com.gathin.broadcast.ComingUpPhotos;
import com.gathin.broadcast.SportBoard;
import com.gathin.tvhomephone.SyncStore;
import com.gathin.tvhomephone.live.AlsoShowing;
import com.gathin.tvhomephone.live.LiveLinks;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Coming up on the phone: the games, races, matches and fights on the family's own channels (the playlist's: LiveLinks,
 * the channel each part of Sports found for it), as ComingUp's panels: the row under Live now on Sports and the pop-up in
 * the player before and after a match. A tap sets its reminder (the synced "reminder" items, SYNC.md: the same as Remind
 * me on a game's page) or takes it off; on one already on, it plays that channel.
 */
public final class ComingUpPhone {
    private ComingUpPhone() {}

    /** The family's channels: whether the playlist has one by that name, and its logo there ("" none). */
    public interface Mine {
        boolean has(String channel);

        String logo(String channel);

        /** The logo of the playlist's 4K/UHD version of the channel, null when there is none. */
        default String uhdLogo(String channel) {
            return null;
        }

        /** The British channels Sky's guide has the game live on, best first (none when it isn't on one, or not read). */
        default List<String> ukOn(Game g) {
            return Collections.emptyList();
        }

        /** Whether Sky's guide was read for the game's day (ukOn() then says for sure). */
        default boolean ukKnown(Game g) {
            return false;
        }

        /** The competition's main British broadcasters, by name. */
        default List<String> rights(Game g) {
            return Collections.emptyList();
        }

        /** Whether a broadcaster's name is a British channel (Channels.british). */
        default boolean british(String channel) {
            return false;
        }

        /**
         * The family's channel likeliest to show the game when none of its broadcasters' names is one of theirs: one named
         * for it or with it in its guide, as Also Showing On lists them; {its name, its logo}, or null for none.
         */
        default String[] showing(Game g) {
            return null;
        }
    }

    /** Also Showing On's answers kept a while, by game (each a look through the playlist's names and guides). */
    private static final Map<String, Object[]> SHOWING = new ConcurrentHashMap<>();
    private static final long SHOWING_MS = 10 * 60_000L;

    /** The playlist's channels (LiveLinks), Sky's guide (Channels) and Also Showing On's look. */
    public static Mine mine(Context c) {
        Context app = c.getApplicationContext();
        return new Mine() {
            @Override public boolean has(String channel) {
                return LiveLinks.has(app, channel);
            }

            @Override public String uhdLogo(String channel) {
                com.gathin.tvhomephone.live.Channel u = LiveLinks.uhd(app, channel);
                return u == null || u.logo.isEmpty() ? null : u.logo;
            }

            @Override public String logo(String channel) {
                String l = LiveLinks.logo(app, channel);
                return l == null ? "" : l;
            }

            @Override public List<String> ukOn(Game g) {
                return Channels.ukAll(g);
            }

            @Override public boolean ukKnown(Game g) {
                return Channels.ukKnown(g);
            }

            @Override public List<String> rights(Game g) {
                return Channels.rights(g);
            }

            @Override public boolean british(String channel) {
                return Channels.british(channel);
            }

            @Override public String[] showing(Game g) {
                if (g == null || g.id == null) return null;
                long now = System.currentTimeMillis();
                Object[] kept = SHOWING.get(g.id);
                if (kept != null && now - (Long) kept[0] < SHOWING_MS) return (String[]) kept[1];
                String[] got = null;
                List<String> onSky = Channels.ukAll(g);
                boolean known = Channels.ukKnown(g);
                for (AlsoShowing.Listed l : AlsoShowing.listed(app, g)) {
                    if (l.name == null || l.name.isEmpty()) continue;
                    // never a British channel Sky's guide, read for the day, hasn't got it on
                    if (known && Channels.british(l.name) && !Channels.among(l.name, onSky)) continue;
                    got = new String[]{l.name, l.logo == null ? "" : l.logo};
                    break;
                }
                if (SHOWING.size() > 200) SHOWING.clear();
                SHOWING.put(g.id, new Object[]{now, got});
                return got;
            }
        };
    }

    // ---- the look ---------------------------------------------------------------------------------------------------

    /** The look chosen ("Coming up look", in the board's menu; synced to the TVs): ComingUp.COLLAGE, the default, POSTER or COMPACT. */
    public static String look(Context c) {
        return ComingUp.look(c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(ComingUp.LOOK_KEY, ComingUp.COLLAGE));
    }

    public static void setLook(Context c, String look) {
        String l = ComingUp.look(look);
        c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(ComingUp.LOOK_KEY, l).apply();
        ComingUpPhotos.setOn(ComingUp.poster(l));
    }

    /** The board's settings' file, where the look is kept beside Coming up's switch (BoardComingUp). */
    static final String PREFS = "score_overlay";

    /** With the poster look: each side's photo as kept, the ones missing or a day old looked for in the background. */
    public static void photos(Context c, List<ComingUp.Panel> panels) {
        if (ComingUpPhotos.isOn() && panels != null && !panels.isEmpty()) ComingUpPhotos.apply(c, panels);
    }

    // ---- which ------------------------------------------------------------------------------------------------------

    /** The rows Coming up's posters are kept for on the phone (ComingUpShelf): Sports' and Home's. */
    public static final String[] SHELF_ROWS = {"phone-row", "phone-home"};

    /**
     * Coming up as kept last (ComingUpShelf) read in: its panels (the games since finished left out), their sides' photos
     * as found, and their posters for Sports' and Home's rows in the look chosen. Off the main thread (the app's start).
     */
    public static void warmShelf(Context c) {
        try {
            com.gathin.broadcast.ComingUpShelf.read(c);
            List<ComingUp.Panel> list = com.gathin.broadcast.ComingUpShelf.panels(c, System.currentTimeMillis());
            if (list.isEmpty()) return;
            photos(c, list);
            String look = look(c);
            if (!ComingUp.poster(look)) return;
            List<String> names = new ArrayList<>();
            for (ComingUp.Panel p : list) {
                boolean set = isSet(c, p);
                for (String row : SHELF_ROWS) names.add(com.gathin.broadcast.ComingUpShelf.name(look, p, row, set));
            }
            com.gathin.broadcast.ComingUpShelf.warm(c, names);
        } catch (RuntimeException ignored) {
            // read when a row opens
        }
    }

    /**
     * Pure: the cards to show: those read once every part is in (all), else those kept last (ComingUpShelf) while there are
     * any, else those read so far.
     */
    public static List<ComingUp.Panel> upNext(List<ComingUp.Panel> read, List<ComingUp.Panel> kept, boolean all) {
        if (all || kept == null || kept.isEmpty()) return read == null ? new ArrayList<>() : read;
        return kept;
    }

    /**
     * The panels from what Sports read (its parts by name, as SportsFragment keeps them): today's football, the coming
     * days', the next Grand Prix, tennis, UFC, the NFL and the NBA; each only on a channel of the family's; live first,
     * then the soonest (ComingUp.pick).
     */
    @SuppressWarnings("unchecked")
    public static List<ComingUp.Panel> from(Map<String, Object> kept, Mine mine, long now) {
        List<ComingUp.Panel> all = new ArrayList<>();
        try {
            // Each football game with the channel Sports found for it (its British one), today's and the coming days'.
            List<Object[]> games = new ArrayList<>();
            Object[] f = (Object[]) kept.get("football");
            if (f != null) {
                Map<String, List<Game>> days = (Map<String, List<Game>>) f[0];
                Map<String, String> channels = (Map<String, String>) f[1];
                for (List<Game> list : days.values()) for (Game g : list) games.add(new Object[]{g, channels.get(g.id)});
            }
            Object[] coming = (Object[]) kept.get("coming");
            if (coming != null) {
                for (List<Object[]> list : ((Map<LocalDate, List<Object[]>>) coming[0]).values()) {
                    for (Object[] x : list) games.add(new Object[]{x[0], x[1]});
                }
            }
            football(all, games, mine, now);
            Object[] f1 = (Object[]) kept.get("f1");
            if (f1 != null && f1[0] != null) {
                ComingUp.Panel p = f1((F1.Weekend) f1[0], (String) f1[2], now);
                // The poster's two drivers: the championship's top two, as Sports read them.
                if (p != null && f1.length > 1 && f1[1] instanceof List) drivers(p, (List<F1.Standing>) f1[1]);
                add(all, p, mine);
            }
            List<Object[]> tennis = (List<Object[]>) kept.get("tennis");
            if (tennis != null) {
                for (Object[] t : tennis) for (SportBoard b : (List<SportBoard>) t[1]) add(all, board(ComingUp.TENNIS, (String) t[0], b, (String) t[2]), mine);
            }
            Object[] ufc = (Object[]) kept.get("ufc");
            if (ufc != null) for (SportBoard b : (List<SportBoard>) ufc[0]) add(all, board(ComingUp.FIGHT, "UFC", b, (String) ufc[1]), mine);
            for (String s : new String[]{"nfl", "nba"}) {
                List<MoreSports.Match> ms = (List<MoreSports.Match>) kept.get(s);
                if (ms != null) for (MoreSports.Match m : ms) add(all, match(s, m), mine);
            }
        } catch (RuntimeException ignored) {
            // what could be read
        }
        return ComingUp.pick(all, null, now, ComingUp.MAX);
    }

    private static void add(List<ComingUp.Panel> all, ComingUp.Panel p, Mine mine) {
        if (p == null || p.channel.isEmpty() || !mine.has(p.channel)) return;
        // the channel's 4K/UHD version's logo whenever the playlist has one
        String u = mine.uhdLogo(p.channel);
        if (u != null && !u.isEmpty()) p.channelLogo = u;
        if (p.channelLogo.isEmpty()) p.channelLogo = mine.logo(p.channel);
        all.add(p);
    }

    /** At most this many games are looked for in the playlist's names and guides (Mine.showing) each time. */
    static final int LOOK_AT = 8;

    /**
     * The football games ({game, the channel Sports found}) as panels, each once, on the family's channel for it
     * (channel()): those none of whose broadcasters the family has looked for in the playlist (Also Showing On), live
     * first then the soonest, LOOK_AT at most.
     */
    static void football(List<ComingUp.Panel> all, List<Object[]> games, Mine mine, long now) {
        Map<String, Object[]> unique = new LinkedHashMap<>();
        for (Object[] x : games) {
            Game g = (Game) x[0];
            if (g == null || g.id == null || g.id.isEmpty() || g.state == Game.POST) continue;
            Object[] old = unique.get(g.id);
            if (old == null) {
                unique.put(g.id, x);
                continue;
            }
            boolean newer = g.state == Game.LIVE && ((Game) old[0]).state != Game.LIVE;
            Object[] selected = newer ? x : old;
            Object[] other = newer ? old : x;
            String given = (String) selected[1];
            if (given == null || given.trim().isEmpty()) given = (String) other[1];
            unique.put(g.id, new Object[]{selected[0], given});
        }
        List<Object[]> look = new ArrayList<>();
        for (Object[] x : unique.values()) {
            Game g = (Game) x[0];
            String[] ch = channel(g, (String) x[1], mine, false);
            if (ch != null) {
                addOn(all, g, ch, mine);
            } else if (g.state == Game.LIVE || g.state == Game.PRE && g.kickoff > now && g.kickoff <= now + ComingUp.AHEAD_MS) {
                look.add(x);
            }
        }
        look.sort((a, b) -> {
            Game ga = (Game) a[0], gb = (Game) b[0];
            boolean la = ga.state == Game.LIVE, lb = gb.state == Game.LIVE;
            return la != lb ? (la ? -1 : 1) : Long.compare(ga.kickoff, gb.kickoff);
        });
        for (int i = 0; i < look.size() && i < LOOK_AT; i++) {
            Game g = (Game) look.get(i)[0];
            String[] ch = channel(g, (String) look.get(i)[1], mine, true);
            if (ch != null) addOn(all, g, ch, mine);
        }
    }

    private static void addOn(List<ComingUp.Panel> all, Game g, String[] ch, Mine mine) {
        ComingUp.Panel p = game(g, ch[0]);
        if (p == null) return;
        if (ch.length > 1 && ch[1] != null) p.channelLogo = ch[1];
        add(all, p, mine);
    }

    /**
     * Pure: the channel a game's panel is on, of the family's (Mine.has), from what Sports' channels say of it: a British
     * channel Sky's guide has it on; while the guide can't say (not read for its day), the British one Sports found
     * (given) or one of the competition's British broadcasters, as before; when no British channel of the family's
     * shows it, one abroad that does (ESPN's for it, then the one Sports found); else, with look, the family's channel
     * likeliest to show it (one named for it or with it in its guide: Mine.showing). {its name, its logo or ""}; null
     * when none of the family's channels has it.
     */
    static String[] channel(Game g, String given, Mine mine, boolean look) {
        if (g == null) return null;
        String sports = given == null ? "" : given.trim();
        List<String> british = new ArrayList<>(mine.ukOn(g));
        if (!mine.ukKnown(g)) {
            if (!sports.isEmpty() && mine.british(sports) && !british.contains(sports)) british.add(sports);
            for (String n : mine.rights(g)) if (!british.contains(n)) british.add(n);
        }
        for (String n : british) {
            if (n == null) continue;
            String name = n.toLowerCase(java.util.Locale.ROOT);
            if ((name.contains("uhd") || name.contains("4k") || name.contains("main event")) && mine.has(n))
                return new String[]{n, ""};
        }
        for (String n : british) if (mine.has(n)) return new String[]{n, ""};
        // No British channel of the family's shows it: one abroad that does.
        if (g.broadcasts != null) for (String n : g.broadcasts) if (!mine.british(n) && mine.has(n)) return new String[]{n, ""};
        if (!sports.isEmpty() && !mine.british(sports) && mine.has(sports)) return new String[]{sports, ""};
        if (!look) return null;
        String[] s = mine.showing(g);
        return s == null || s.length < 2 || s[0] == null || s[0].isEmpty() ? null : new String[]{s[0], s[1] == null ? "" : s[1]};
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

    /** Pure: a football game on a channel as a panel (no channel: "" and it isn't shown). Its key is its reminder's. */
    static ComingUp.Panel game(Game g, String channel) {
        if (g == null || g.id == null) return null;
        ComingUp.Panel p = new ComingUp.Panel();
        p.key = "game:" + g.id;
        p.sport = ComingUp.FOOTBALL;
        p.comp = g.leagueName == null ? "" : g.leagueName;
        p.compLogo = g.leagueLogo == null ? "" : g.leagueLogo;
        p.start = g.kickoff;
        p.live = g.state == Game.LIVE;
        p.over = g.state == Game.POST;
        p.status = p.live ? (g.halftime ? "HT" : g.detail == null ? "" : g.detail) : "";
        p.home = g.homeName == null ? "" : g.homeName;
        p.away = g.awayName == null ? "" : g.awayName;
        p.homeKit = hex(g.homeColor);
        p.awayKit = hex(g.awayColor);
        p.city = g.city;
        p.fullHome = g.homeFull;
        p.fullAway = g.awayFull;
        p.half = g.halftime;
        p.scoreA = g.homeScore;
        p.scoreB = g.awayScore;
        com.gathin.broadcast.FixtureKitResolver.bind(p, g.id, g.homeAlt, g.awayAlt);
        // Each club's crest (the picture on the panel), never a player's photo.
        p.homeCrest = g.homeLogo == null ? "" : g.homeLogo;
        p.awayCrest = g.awayLogo == null ? "" : g.awayLogo;
        // The clubs as ESPN knows them, and the competition: the poster's players and their photos (ComingUpPhotos).
        p.compSlug = g.slug == null ? "" : g.slug;
        p.homeTeam = g.homeId == null ? "" : g.homeId;
        p.awayTeam = g.awayId == null ? "" : g.awayId;
        // its collage poster's label and ground (ComingUpCollage)
        p.homeCode = g.home == null ? "" : g.home;
        p.awayCode = g.away == null ? "" : g.away;
        p.venue = g.venue == null ? "" : g.venue;
        p.channel = channel == null ? "" : channel;
        p.tag = g;
        return p;
    }

    /** Pure: the next Grand Prix on its channel as a panel. */
    static ComingUp.Panel f1(F1.Weekend w, String channel, long now) {
        if (w == null || w.race <= 0 || w.name == null || now > w.race + 2 * 3_600_000L) return null;
        ComingUp.Panel p = new ComingUp.Panel();
        p.key = "game:f1:" + w.race / 60_000L;
        p.sport = ComingUp.F1;
        p.comp = "Formula 1";
        p.start = w.race;
        p.live = now >= w.race;
        p.status = p.live ? "Race" : "";
        p.event = w.name;
        p.channel = channel == null ? "" : channel;
        return p;
    }

    /** Pure: a tennis match or a fight on its channel as a panel (no crests: its competition's logo, else its mark). */
    static ComingUp.Panel board(String sport, String comp, SportBoard b, String channel) {
        if (b == null || b.id.isEmpty()) return null;
        ComingUp.Panel p = new ComingUp.Panel();
        p.key = "game:" + sport + ":" + b.id;
        p.sport = sport;
        p.comp = b.event.isEmpty() ? comp : b.event;
        p.start = b.start;
        p.live = b.live();
        p.over = b.over();
        p.home = b.a.shortName.isEmpty() ? b.a.name : b.a.shortName;
        p.away = b.b.shortName.isEmpty() ? b.b.name : b.b.shortName;
        p.homeKit = b.a.colour;
        p.awayKit = b.b.colour;
        p.channel = channel == null ? "" : channel;
        return p;
    }

    /** Pure: an NFL or NBA game on its channel as a panel. */
    static ComingUp.Panel match(String sport, MoreSports.Match m) {
        if (m == null || m.id.isEmpty()) return null;
        ComingUp.Panel p = new ComingUp.Panel();
        p.key = "game:" + sport + ":" + m.id;
        p.sport = sport;
        p.comp = sport.toUpperCase(java.util.Locale.UK);
        p.compLogo = m.leagueLogo;
        p.start = m.start;
        p.live = m.live();
        p.over = m.over();
        p.status = p.live ? m.detail : "";
        p.teams(m.venue, m.city, m.homeColor, m.awayColor, m.awayAlt, m.homeScore, m.awayScore);
        p.home = m.homeShort.isEmpty() ? m.home : m.homeShort;
        p.away = m.awayShort.isEmpty() ? m.away : m.awayShort;
        // Each team's logo (the picture on the panel), never a player's photo.
        p.homeCrest = m.homeLogo == null ? "" : m.homeLogo;
        p.awayCrest = m.awayLogo == null ? "" : m.awayLogo;
        p.channel = m.channel == null ? "" : m.channel;
        return p;
    }

    static int hex(String hex) {
        if (hex == null) return 0;
        String s = hex.trim().replace("#", "");
        if (s.length() != 6) return 0;
        try {
            return 0xFF000000 | Integer.parseInt(s, 16);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * The panels now: from what Sports read this run, else today's football read here (the player's pop-up before Sports
     * was opened). Off the main thread.
     */
    public static List<ComingUp.Panel> load(Context c) {
        Context app = c.getApplicationContext();
        Map<String, Object> kept = SportsFragment.kept();
        if (!kept.containsKey("football")) {
            try {
                kept.put("football", SportsFragment.football(app));
            } catch (RuntimeException e) {
                return Collections.emptyList();
            }
        }
        List<ComingUp.Panel> out = from(kept, mine(app), System.currentTimeMillis());
        photos(app, out);
        return out;
    }

    // ---- a tap ------------------------------------------------------------------------------------------------------

    /** Whether the panel's reminder is set (the synced reminders: the row and the pop-up read the same). */
    public static boolean isSet(Context c, ComingUp.Panel p) {
        return p != null && !p.live && SyncStore.get(c, "reminder", p.key) != null;
    }

    /** Pure: the synced reminder for a panel (SYNC.md "reminder", kind "game"), as a game's page sets it. */
    static JSONObject reminder(ComingUp.Panel p) {
        JSONObject d = new JSONObject();
        try {
            Game g = p.tag instanceof Game ? (Game) p.tag : null;
            d.put("title", p.title()).put("at", p.start).put("kind", "game").put("slug", g == null || g.slug == null ? "" : g.slug)
                    .put("id", g == null ? p.key.substring(p.key.indexOf(':') + 1) : g.id).put("channel", p.channel);
        } catch (JSONException ignored) {
            // plain fields
        }
        return d;
    }

    /** Set or taken off; true when it is set now (its heads-up planned: KickOff). */
    public static boolean toggle(Context c, ComingUp.Panel p) {
        boolean set;
        if (SyncStore.get(c, "reminder", p.key) != null) {
            SyncStore.delete(c, "reminder", p.key);
            set = false;
        } else {
            SyncStore.put(c, "reminder", p.key, reminder(p));
            set = true;
        }
        KickOff.plan(c);
        return set;
    }

    /** A tap on a panel: on now, its channel in the player; else its reminder set or taken off, said in a toast. */
    public static void press(Context c, ComingUp.Panel p) {
        if (p.live) {
            if (!LiveLinks.open(c, p.channel)) Toast.makeText(c, p.channel + " isn't in your channels", Toast.LENGTH_SHORT).show();
            return;
        }
        if (p.start <= System.currentTimeMillis()) {
            Toast.makeText(c, p.title() + " has already started", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean set = toggle(c, p);
        Toast.makeText(c, set ? "Reminder set: " + p.title() : "Reminder cancelled: " + p.title(), Toast.LENGTH_SHORT).show();
    }
}
