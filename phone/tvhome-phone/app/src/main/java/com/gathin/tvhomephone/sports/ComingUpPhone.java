package com.gathin.tvhomephone.sports;

import android.content.Context;
import android.widget.Toast;

import com.gathin.broadcast.ComingUp;
import com.gathin.broadcast.ComingUpPhotos;
import com.gathin.broadcast.SportBoard;
import com.gathin.tvhomephone.SyncStore;
import com.gathin.tvhomephone.live.LiveLinks;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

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
    }

    /** The playlist's channels (LiveLinks). */
    public static Mine mine(Context c) {
        Context app = c.getApplicationContext();
        return new Mine() {
            @Override public boolean has(String channel) {
                return LiveLinks.has(app, channel);
            }

            @Override public String logo(String channel) {
                String l = LiveLinks.logo(app, channel);
                return l == null ? "" : l;
            }
        };
    }

    // ---- which ------------------------------------------------------------------------------------------------------

    /**
     * The panels from what Sports read (its parts by name, as SportsFragment keeps them): today's football, the coming
     * days', the next Grand Prix, tennis, UFC, the NFL and the NBA; each only on a channel of the family's; live first,
     * then the soonest (ComingUp.pick).
     */
    @SuppressWarnings("unchecked")
    public static List<ComingUp.Panel> from(Map<String, Object> kept, Mine mine, long now) {
        List<ComingUp.Panel> all = new ArrayList<>();
        try {
            Object[] f = (Object[]) kept.get("football");
            if (f != null) {
                Map<String, List<Game>> days = (Map<String, List<Game>>) f[0];
                Map<String, String> channels = (Map<String, String>) f[1];
                for (List<Game> games : days.values()) for (Game g : games) add(all, game(g, channels.get(g.id)), mine);
            }
            Object[] coming = (Object[]) kept.get("coming");
            if (coming != null) {
                for (List<Object[]> games : ((Map<LocalDate, List<Object[]>>) coming[0]).values()) {
                    for (Object[] x : games) add(all, game((Game) x[0], (String) x[1]), mine);
                }
            }
            Object[] f1 = (Object[]) kept.get("f1");
            if (f1 != null && f1[0] != null) add(all, f1((F1.Weekend) f1[0], (String) f1[2], now), mine);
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
        if (p.channelLogo.isEmpty()) p.channelLogo = mine.logo(p.channel);
        all.add(p);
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
        p.homeCrest = g.homeLogo == null ? "" : g.homeLogo;
        p.awayCrest = g.awayLogo == null ? "" : g.awayLogo;
        // Each club's best-known player's photo (ComingUpPhotos: its ESPN roster, then the line-ups' sources).
        if (g.slug != null && !g.slug.isEmpty()) p.espnLeague = "soccer/" + g.slug;
        p.homeTeam = g.homeId == null ? "" : g.homeId;
        p.awayTeam = g.awayId == null ? "" : g.awayId;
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
        drivers(p, F1.keptDrivers());
        return p;
    }

    /** Pure: a race's panel's two pictures: the championship's two leaders (formula1.com's photo, then ESPN's headshot). */
    static void drivers(ComingUp.Panel p, List<F1.Standing> standings) {
        if (p == null || standings == null) return;
        for (int i = 0; i < 2 && i < standings.size(); i++) {
            F1.Standing st = standings.get(i);
            List<String> own = i == 0 ? p.homeOwn : p.awayOwn;
            own.clear();
            String photo = F1.photo(st, 320);
            if (photo != null) own.add(photo);
            if (st.headshot != null && !st.headshot.isEmpty()) own.add(st.headshot);
            if (i == 0) p.homeWho = st.name;
            else p.awayWho = st.name;
        }
    }

    /** Pure: a tennis match or a fight on its channel as a panel, each side's own photo. */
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
        p.homePhoto = b.a.photoUrl;
        p.awayPhoto = b.b.photoUrl;
        p.homeWho = b.a.name;
        p.awayWho = b.b.name;
        p.homeAthlete = b.a.athleteId;
        p.awayAthlete = b.b.athleteId;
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
        p.home = m.homeShort.isEmpty() ? m.home : m.homeShort;
        p.away = m.awayShort.isEmpty() ? m.away : m.awayShort;
        // Each team's star's photo (ComingUpPhotos: its ESPN roster's headshot).
        p.espnLeague = ComingUp.NBA.equals(sport) ? "basketball/nba" : "football/nfl";
        p.homeTeam = ComingUpPhotos.teamFromLogo(m.homeLogo);
        p.homeCrest = m.homeLogo == null ? "" : m.homeLogo;
        p.awayCrest = m.awayLogo == null ? "" : m.awayLogo;
        p.awayTeam = ComingUpPhotos.teamFromLogo(m.awayLogo);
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
        if (kept.get("f1") != null && F1.keptDrivers() == null) {
            try {
                F1.drivers();
            } catch (RuntimeException ignored) {
                // the race's own mark
            }
        }
        List<ComingUp.Panel> out = from(kept, mine(app), System.currentTimeMillis());
        // Every panel's players' photos looked for now, on their own thread (each shown the moment it is in).
        ComingUpPhotos.prefetch(app, out);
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
