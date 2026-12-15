package com.gathin.homefieldtv;

import android.content.Context;
import android.widget.Toast;

import com.gathin.broadcast.ComingUp;
import com.gathin.broadcast.ComingUpPhotos;
import com.gathin.broadcast.SportBoard;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Channel;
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
        long now = System.currentTimeMillis();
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
        for (ComingUp.Panel p : out) {
            if (SportsData.F1.equals(p.sport)) {
                try {
                    drivers(p, F1.drivers());
                } catch (RuntimeException ignored) {
                    // its own mark
                }
            }
        }
        keep(out, rows, now);
        // Every panel's players' photos looked for now, on their own thread (shown the moment each is in).
        if (!Exec.inline) ComingUpPhotos.prefetch(c, out);
        return out;
    }

    /** Pure: the games worth looking for on the channels: on now or to come within the week, each once, live first, soonest. */
    static List<SportsData.Item> candidates(List<SportsData.Item> all, long now, int most) {
        List<SportsData.Item> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (SportsData.Item it : all) {
            if (it == null || it.over || it.game == null || it.key.isEmpty()) continue;
            if (!it.live && (it.start <= now || it.start > now + ComingUp.AHEAD_MS)) continue;
            if (seen.add(it.key)) out.add(it);
        }
        out.sort((a, b) -> a.live != b.live ? (a.live ? -1 : 1) : Long.compare(a.start, b.start));
        return out.size() > most ? new ArrayList<>(out.subList(0, most)) : out;
    }

    /**
     * Pure: the channel a game is surest to be on, from Sports' matches: the one named for the game or with it in its guide
     * before one only listed for the broadcaster, an English channel first (as the hub ranks them), 4K before HD, the one playing now
     * counted like any other (the game coming up is often on the channel being watched). Null when there are none.
     */
    static Matching.Row channelFor(java.util.List<Matching.Row> rows) {
        if (rows == null) return null;
        Matching.Row best = null;
        for (Matching.Row r : rows) {
            if (r == null || r.ch == null) continue;
            if (best == null || sure(r) > sure(best)) best = r;
        }
        return best;
    }

    private static int sure(Matching.Row r) {
        return r.english * 10000 + r.score * 10 + (r.uhd ? 2 : 0) + (r.now ? 1 : 0);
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
        if (it.game != null) {
            p.homeKit = BoardLayer.hex(it.game.homeColor);
            p.awayKit = BoardLayer.hex(it.game.awayColor);
            p.homeCrest = it.game.homeLogo == null ? "" : it.game.homeLogo;
            p.awayCrest = it.game.awayLogo == null ? "" : it.game.awayLogo;
        }
        who(p, it);
        if (best != null && best.ch != null) {
            p.channel = best.name == null || best.name.isEmpty() ? best.ch.name : best.name;
            p.channelLogo = best.logo == null ? "" : best.logo;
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

    // ---- the players' photos ---------------------------------------------------------------------------------------

    /**
     * Pure: what each side's photo is looked for by (ComingUpPhotos, for every sport): a football club's or an NBA or NFL
     * team's ESPN roster (its best-known player's photo), a tennis player's or a fighter's own (the feed's photo, his
     * ESPN id, his name).
     */
    static void who(ComingUp.Panel p, SportsData.Item it) {
        if (SportsData.FOOTBALL.equals(it.kind) && it.game != null) {
            Game g = it.game;
            if (g.slug != null && !g.slug.isEmpty()) p.espnLeague = "soccer/" + g.slug;
            p.homeTeam = g.homeId == null ? "" : g.homeId;
            p.awayTeam = g.awayId == null ? "" : g.awayId;
        } else if ((SportsData.NBA.equals(it.kind) || SportsData.NFL.equals(it.kind)) && it.match != null) {
            p.espnLeague = SportsData.NBA.equals(it.kind) ? "basketball/nba" : "football/nfl";
            p.homeTeam = ComingUpPhotos.teamFromLogo(it.match.homeLogo);
            p.awayTeam = ComingUpPhotos.teamFromLogo(it.match.awayLogo);
        } else if (it.board != null) {
            SportBoard b = it.board;
            p.homePhoto = b.a.photoUrl;
            p.awayPhoto = b.b.photoUrl;
            p.homeWho = b.a.name;
            p.awayWho = b.b.name;
            p.homeAthlete = b.a.athleteId;
            p.awayAthlete = b.b.athleteId;
        }
    }

    /** Pure: a race's panel's two pictures: the championship's two leaders (formula1.com's photo, then ESPN's headshot). */
    static void drivers(ComingUp.Panel p, List<F1.Standing> standings) {
        if (standings == null) return;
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
        String logo = b != null && !b.logo.isEmpty() ? b.logo : p.channelLogo;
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
            if (b != null && b.ch != null) tv.watch(b.ch);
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
