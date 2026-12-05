package com.gathin.homefieldtv;

import android.content.Context;
import android.widget.Toast;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.Reminders;
import com.gathin.homefieldtv.sports.Espn;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.Matching;
import com.gathin.homefieldtv.sports.MoreSports;
import com.gathin.homefieldtv.sports.SportsData;

import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * Kick-off reminders: a game on Sports that hasn't started yet, its reminder set or taken off (Hold OK on its row in
 * Today, or Remind me on its page), kept with the guide's programmes' reminders (Reminders), its card at the kick-off
 * itself in the same panel (ReminderCard): "Arsenal v Chelsea", "Kick-off now · Premier League". Watch on the card
 * tunes the channel that shows the game best, looked for again then (the guide may only know it by then), else the one
 * found when it was set, else the game's page. A few minutes before the kick-off it is looked at again on ESPN, and the
 * card moves with a game put back.
 */
final class KickOffs {
    private KickOffs() {}

    /** A kick-off further than this from the one set is taken for another game (a misread), not a game put back. */
    static final long FAR_MS = 12 * 3_600_000L;

    /** Pure: whether a reminder can be set for it (not started, not over, its start known and still to come). */
    static boolean upcoming(SportsData.Item it, long now) {
        return it != null && !it.live && !it.over && it.start > now && it.key != null && !it.key.isEmpty();
    }

    /** Whether the game has a kick-off reminder. */
    static boolean has(Context c, SportsData.Item it) {
        return it != null && Reminders.hasGame(c, it.key);
    }

    // ---- the words ------------------------------------------------------------------------------------------------

    /** Pure: the sport's word for its start in the card's pill: "Kick-off", "Tip-off", "Starting now". */
    static String pill(String sport) {
        if (SportsData.FOOTBALL.equals(sport) || SportsData.NFL.equals(sport)) return "Kick-off";
        if (SportsData.NBA.equals(sport)) return "Tip-off";
        return "Starting now";
    }

    /** Pure: the card's line under the title: "Kick-off now", or "Kicked off at 20:00" once it is well on (Remind again). */
    static String startWords(String sport, long start, long now) {
        boolean on = now - start > 90_000L;
        if (SportsData.FOOTBALL.equals(sport) || SportsData.NFL.equals(sport)) return on ? "Kicked off at " + LiveText.hm(start) : "Kick-off now";
        if (SportsData.NBA.equals(sport)) return on ? "Tipped off at " + LiveText.hm(start) : "Tip-off now";
        return on ? "Started at " + LiveText.hm(start) : "Starting now";
    }

    /** Pure: the card's line: "Kick-off now · Premier League". */
    static String sub(Reminders.Reminder r, long now) {
        String w = startWords(r.sport, r.start, now);
        return r.comp.isEmpty() ? w : w + "  ·  " + r.comp;
    }

    /** Pure: the card's message: "Your reminder: Arsenal v Chelsea is kicking off now on Sky Sports Main Event". */
    static String message(String title, String channel, String sport, long start, long now) {
        String t = title == null || title.isEmpty() ? "Your game" : title;
        boolean on = now - start > 90_000L;
        String verb = SportsData.FOOTBALL.equals(sport) || SportsData.NFL.equals(sport) ? (on ? "has kicked off" : "is kicking off now")
                : SportsData.NBA.equals(sport) ? (on ? "has tipped off" : "is tipping off now") : (on ? "has started" : "is starting now");
        if (channel == null || channel.isEmpty()) return "Your reminder: " + t + " " + verb + ". Watch finds it in your channels";
        return "Your reminder: " + t + " " + verb + " on " + channel;
    }

    // ---- set and taken off ------------------------------------------------------------------------------------------

    /** Pure: the channel row a reminder keeps for a game: the one Matching marked best, else its first with a channel. */
    static Matching.Row best(List<Matching.Row> rows) {
        if (rows == null) return null;
        for (Matching.Row r : rows) if (r.ch != null && r.best) return r;
        for (Matching.Row r : rows) if (r.ch != null) return r;
        return null;
    }

    /** Pure enough: the reminder for a game, with the best channel known now (rows: Sports' matches, or null). */
    static Reminders.Reminder of(SportsData.Item it, List<Matching.Row> rows) {
        Matching.Row b = best(rows);
        String match = it.game == null ? "" : it.game.json().toString();
        String logo = b != null && !b.logo.isEmpty() ? b.logo : it.compLogo;
        return Reminders.Reminder.forGame(it.key, it.kind, it.comp, match, it.home + " v " + it.away, it.start,
                b == null ? "" : b.ch.key, b == null ? "" : b.name, logo);
    }

    /** Set (Toast "Kick-off reminder set") or taken off; true when the over-apps question is due (the guide's, once). */
    static boolean toggle(TvActivity tv, SportsData.Item it, List<Matching.Row> rows) {
        if (it == null) return false;
        long now = System.currentTimeMillis();
        String title = it.home + " v " + it.away;
        if (Reminders.hasGame(tv, it.key)) {
            Reminders.removeGame(tv, it.key);
            ReminderAlarm.schedule(tv);
            Toast.makeText(tv, "Reminder cancelled: " + title, Toast.LENGTH_SHORT).show();
            return false;
        }
        if (!upcoming(it, now)) {
            Toast.makeText(tv, it.over ? title + " is over" : title + " has already started", Toast.LENGTH_SHORT).show();
            return false;
        }
        Reminders.add(tv, of(it, rows));
        ReminderAlarm.schedule(tv);
        Toast.makeText(tv, "Kick-off reminder set: " + title + ", " + Ui.day(it.start, now) + " " + LiveText.hm(it.start),
                Toast.LENGTH_SHORT).show();
        return ReminderCard.shouldAsk(tv);
    }

    // ---- Watch on the card ------------------------------------------------------------------------------------------

    /** The game a reminder keeps (as the hub read it), or null. */
    static Game game(Reminders.Reminder r) {
        if (r == null || r.match.isEmpty()) return null;
        try {
            return Game.from(new JSONObject(r.match));
        } catch (Exception e) {
            return null;
        }
    }

    /** Pure: Watch's channel: one found for the game now first, else the one kept when it was set; null: neither. */
    static Channel pick(List<Matching.Row> fresh, Channel stored) {
        Matching.Row b = best(fresh);
        return b != null ? b.ch : stored;
    }

    /** Watch's channel for a game's reminder: looked for again now, else the one kept (off the main thread). */
    static Channel channelFor(Context c, Reminders.Reminder r) {
        Game g = game(r);
        List<Matching.Row> fresh = g == null ? new ArrayList<>() : Matching.rows(c, g, null, System.currentTimeMillis());
        Channel stored = r.key.isEmpty() ? null : Library.get(c).byKey(r.key);
        return pick(fresh, stored);
    }

    /** The game's page for a reminder (no channel found for it): as the hub lists it. */
    static SportsData.Item item(Reminders.Reminder r) {
        Game g = game(r);
        if (SportsData.FOOTBALL.equals(r.sport) && g != null) {
            SportsData.Item it = SportsData.item(g);
            it.key = r.game;
            return it;
        }
        SportsData.Item it = new SportsData.Item();
        it.kind = r.sport.isEmpty() ? SportsData.FOOTBALL : r.sport;
        it.key = r.game;
        it.game = g;
        int v = r.title.indexOf(" v ");
        it.home = g != null && g.homeName != null ? g.homeName : v > 0 ? r.title.substring(0, v) : r.title;
        it.away = g != null && g.awayName != null ? g.awayName : v > 0 ? r.title.substring(v + 3) : "";
        it.comp = r.comp;
        it.start = r.start;
        it.live = r.start <= System.currentTimeMillis();
        return it;
    }

    /** Watch on a game's card: the best channel showing it now, else the game's page. */
    static void watch(TvActivity tv, Reminders.Reminder r) {
        Exec.io(() -> {
            Channel ch = channelFor(tv, r);
            Exec.main(() -> {
                if (tv.isFinishing()) return;
                if (ch != null) tv.watch(ch);
                else tv.push(new GameScreen(tv, item(r), null));
            });
        });
    }

    // ---- a game put back ---------------------------------------------------------------------------------------

    /**
     * Pure: the kick-off to keep after looking again: found when it is one (not too far from the one set, else a misread);
     * a game said to have begun already, now (its card at once).
     */
    static long moved(long stored, long found, long now) {
        if (found <= 0 || Math.abs(found - stored) > FAR_MS) return stored;
        return Math.max(found, Math.min(now, stored));
    }

    /**
     * The game's kick-off as ESPN has it now (football and the NFL and NBA; -1 for the rest, or when ESPN doesn't
     * answer): its scoreboard, as the hub reads it. Off the main thread.
     */
    static long kickoff(Reminders.Reminder r) {
        int colon = r.game.indexOf(':');
        if (colon <= 0) return -1L;
        String id = r.game.substring(colon + 1);
        try {
            if (SportsData.FOOTBALL.equals(r.sport)) {
                Game g = game(r);
                if (g == null || g.slug == null || g.slug.isEmpty()) return -1L;
                LocalDate day = Instant.ofEpochMilli(r.start).atZone(ZoneId.systemDefault()).toLocalDate();
                for (Game n : Espn.scoreboard(g.slug, day, 30_000L)) if (id.equals(n.id)) return n.kickoff;
            } else if (SportsData.NFL.equals(r.sport) || SportsData.NBA.equals(r.sport)) {
                for (MoreSports.Match m : SportsData.NFL.equals(r.sport) ? MoreSports.nfl() : MoreSports.nba()) {
                    if (id.equals(m.id)) return m.start;
                }
            }
        } catch (RuntimeException ignored) {
            // the card comes as set
        }
        return -1L;
    }
}
