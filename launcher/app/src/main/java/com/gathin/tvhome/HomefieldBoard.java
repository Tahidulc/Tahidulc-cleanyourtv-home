package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;

import com.gathin.broadcast.AlertRoute;

/**
 * The football alerts while Homefield TV is in front: offered to its own scoreboard first, to slide out of it as they
 * slide out of the launcher's board over TiviMate (BoardCover.take), as the family asked: "the other games goals
 * notifications coming from the scoreboard ... the same as tivimate ... only when I'm watching it on the full screen in
 * homefield tv app". The launcher stays the one source of alerts (its scores' service, the games followed, each goal held
 * its minute, Settings › Notifications passed first); Homefield TV is where they show while its board is up over a
 * channel playing full screen. Taken (its answer, at once, from its ChannelCardsProvider behind the two apps' signature
 * permission), the launcher shows no card of its own, so a goal never comes twice; not taken (Homefield TV's guide, a
 * list or a menu up, its board resting or switched off, or a Homefield TV too old to answer), the launcher's card shows
 * over it as it shows over TiviMate's guide. Its own game's goals and cards Homefield TV's board says itself: the launcher's
 * are taken and let go there (BoardAlert.decide). Main thread; asks only while Homefield TV is in front, so its process is
 * never started for it.
 *
 * <p>Homefield TV claims the alerts while its board is on over a channel playing (AlertRoute: a lease it renews every
 * few seconds through SyncTokenProvider, call BOARD_CLAIM): while the lease runs every football alert is handed to it, a
 * game on its channel or not, without asking which app is in front, and the launcher shows none of its own once it is
 * taken. Let go, or run out (Homefield TV closed or crashed, the board switched off), the launcher's own show again.
 */
final class HomefieldBoard {
    private HomefieldBoard() { }

    /** Who answers the offer: Homefield TV's provider (a fake in the tests); null when no Homefield TV answered. */
    interface Asker {
        Bundle offer(Context c, Bundle alert);
    }

    static volatile Asker asker = HomefieldBoard::ask;
    /** Whether Homefield TV is in front now (a fake in the tests). */
    static volatile java.util.function.Predicate<Context> front = HomefieldBoard::inFront;

    /** When Homefield TV's claim on the alerts runs out (on clock; 0: none). */
    private static volatile long claimUntil;
    /** The clock the claim runs on (a fake in the tests). */
    static volatile java.util.function.LongSupplier clock = android.os.SystemClock::elapsedRealtime;

    /** Homefield TV's claim, as it sent it (Binder's thread): runs ms from now (0 lets it go), its board's game (null: none). */
    static void claim(long ms, String game) {
        long now = clock.getAsLong();
        boolean was = AlertRoute.held(claimUntil, now);
        claimUntil = AlertRoute.until(now, ms);
        boolean is = AlertRoute.held(claimUntil, now);
        if (was != is) log(is ? "Homefield TV's scoreboard claimed the match alerts" + (game == null ? " (no game on its channel)" : " (game " + game + ")")
                : "Homefield TV let the match alerts go: the launcher's notifications are back");
    }

    /** Whether Homefield TV's board claims the alerts now (its lease running; run out by itself when it stops renewing). */
    static boolean claimed() {
        return AlertRoute.held(claimUntil, clock.getAsLong());
    }

    /** Forgotten (the tests). */
    static void resetClaim() {
        claimUntil = 0;
    }

    /** Pure: whether an alert is offered to Homefield TV: its board's claim running, else it in front (an older Homefield TV). */
    static boolean offers(boolean claimed, boolean inFront) {
        return claimed || inFront;
    }

    /** Pure: whether the launcher shows the alert itself: not offered, or offered and not taken (no answer: Homefield TV gone). */
    static boolean launcherShows(boolean offered, boolean taken) {
        return !offered || !taken;
    }

    /** The routing decision, once per alert, to logcat (TvhRoute); never fails an alert (the JVM tests have no log). */
    private static void log(String line) {
        try {
            android.util.Log.i(AlertRoute.LAUNCHER_TAG, line);
        } catch (RuntimeException ignored) {
            // no log here
        }
    }

    private static Bundle ask(Context c, Bundle alert) {
        try {
            return c.getApplicationContext().getContentResolver().call(Uri.parse(com.gathin.broadcast.BoardAlert.HOMEFIELD_CARDS),
                    com.gathin.broadcast.BoardAlert.BOARD_ALERT, null, alert);
        } catch (RuntimeException e) {
            // no Homefield TV here, one from before it took alerts, or not the family's own: the launcher's card shows
            return null;
        }
    }

    private static boolean inFront(Context c) {
        String f = AppSearchService.front();
        if (f == null || f.equals(c.getPackageName())) f = AlertLog.front(c);
        return OverlayScope.HOMEFIELD.equals(f);
    }

    /** Pure: whether Homefield TV took the alert, from its answer (null: none came). */
    static boolean taken(Bundle answer) {
        return answer != null && answer.getBoolean(com.gathin.broadcast.BoardAlert.TAKEN, false);
    }

    /** Pure: a board's alert as handed over, its kind (the switch it passed: NotifyKinds' id) and whether it is the line-ups. */
    static com.gathin.broadcast.BoardAlert of(BoardDrop.Drop d, String kind) {
        com.gathin.broadcast.BoardAlert a = new com.gathin.broadcast.BoardAlert();
        a.gameId = d.gameId;
        a.kind = d.lineups ? "lineups" : kind;
        a.chip = d.chip;
        a.title = d.title;
        a.line = d.line;
        a.line2 = d.line2;
        a.key = d.key;
        a.what = d.what;
        a.tag = d.tag;
        a.colour = d.colour;
        a.homeColour = d.homeColour;
        a.awayColour = d.awayColour;
        a.side = d.side;
        a.tagColour = d.tagColour;
        a.tagMark = d.tagMark;
        a.lineups = d.lineups;
        a.photo = d.photo;
        a.homeCrest = d.homeCrest;
        a.awayCrest = d.awayCrest;
        a.pages = d.pages;
        a.photos = d.photos;
        return a;
    }

    /**
     * Offers d to Homefield TV's board while it claims the alerts or is in front; true when taken (no card from the
     * launcher then). Main thread.
     */
    static boolean take(Context c, BoardDrop.Drop d, String kind) {
        if (d == null || c == null) return false;
        // Versa TV's scoreboard on and saying this one itself (VersaBoard: its claim names the game and the kind): no card
        // from the launcher, so the goal comes once. Nothing is handed over; Versa TV reads its games itself.
        if (VersaBoard.says(d.gameId, d.lineups ? "lineups" : kind)) {
            AlertLog.note(c, "left to Versa TV's scoreboard: " + d.what);
            return true;
        }
        // Claimed by Homefield TV's board (its lease running): handed over whichever app the launcher sees in front.
        boolean claim = claimed();
        if (!offers(claim, !claim && front.test(c))) {
            log("the launcher shows " + kind + " for game " + d.gameId + " (no claim from Homefield TV's scoreboard, and it isn't in front)");
            return false;
        }
        Bundle answer;
        try {
            answer = asker.offer(c, of(d, kind).toBundle());
        } catch (RuntimeException e) {
            answer = null;
        }
        boolean took = taken(answer);
        String why = answer == null ? "no answer" : answer.getString(com.gathin.broadcast.BoardAlert.WHY, "");
        AlertLog.note(c, (took ? "alert to Homefield TV's scoreboard: " : "Homefield TV's scoreboard didn't take it (" + why + "): ")
                + d.what);
        // The decision on this alert, once: which app shows it, and why.
        boolean ours = launcherShows(true, took);
        log((ours ? "the launcher shows " : "Homefield TV shows ") + kind + " for game " + d.gameId
                + " (" + (claim ? "its scoreboard's claim" : "Homefield TV in front") + "; " + why + ")");
        return !ours;
    }


    /** A game's card (ScoreCard) while Homefield TV is in front: offered to its board; true when taken. */
    static boolean take(Context c, ScoreCard.Data d) {
        if (d == null || d.f1 || d.gameId == null || d.homeName == null) return false;
        ScoresTicker.Game g = GoalWatchService.latestGame(d.gameId);
        BoardDrop.Drop drop = BoardCover.dropOf(d, g == null ? 0 : BoardBug.colour(g.homeColor, g.homeAlt),
                g == null ? 0 : BoardBug.colour(g.awayColor, g.awayAlt));
        return take(c, drop, NotifyKinds.ofCard(d.notify, d.kind, !d.podium.isEmpty()));
    }

    /** A football pop-up's line (the older alerts) while Homefield TV is in front: offered to its board; true when taken. */
    static boolean takeLine(Context c, CharSequence head, ScoresTicker.Game g, String sound, String scoredBy, Bitmap home, Bitmap away) {
        if (g == null || g.id == null) return false;
        return take(c, BoardCover.dropOfLine(head == null ? "" : head.toString(), g, sound, scoredBy, home, away),
                "incident".equals(sound) ? "var" : NotifyKinds.ofSound(sound));
    }

    /** A game's line-ups at its kick-off while Homefield TV is in front: both elevens offered to its board; true when taken. */
    static boolean takeLineups(Context c, ScoresTicker.Game g, ScoresTicker.Side[] sides, Bitmap home, Bitmap away) {
        if (g == null || g.id == null || sides == null || sides.length < 2 || sides[0] == null || sides[1] == null) return false;
        if (!BoardCover.lineupsOn(c) || !NotifyPrefs.allowed(c, "kickoff", false, g.slug, g.id)) return false;
        return take(c, BoardCover.lineupsDrop(g, sides, home, away), "kickoff");
    }
}
