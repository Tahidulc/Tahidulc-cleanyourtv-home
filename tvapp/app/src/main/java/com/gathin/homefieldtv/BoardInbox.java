package com.gathin.homefieldtv;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import com.gathin.broadcast.AlertRoute;
import com.gathin.broadcast.BoardAlert;

/**
 * The TV launcher's football alerts for the scoreboard over Homefield TV's player (BoardLayer), as the launcher's own
 * board over TiviMate takes them (BoardCover.take): the launcher, the one source of the family's alerts, offers each one
 * here first while Homefield TV is in front (ChannelCardsProvider, call BoardAlert.BOARD_ALERT, behind the two apps'
 * signature permission), and shows no card of its own when it is taken. Taken only while the board is up over a channel
 * playing full screen and live with nothing over it (BoardGate), switched on with its alerts beside it, not being moved:
 * then another game's goal (or card, or full time) slides out beside the board in its look, queued with the board's own
 * (BoardLayer.drop); the board's own game's goals, cards, half and full time, kick-off and VAR are said by the board
 * itself from its own reading as the picture reaches it, so the launcher's is let go (BoardAlert.decide). Not taken (the
 * board away, resting, covered, off), the launcher shows its card over the app as it does over TiviMate's guide.
 *
 * <p>While the live screen plays a channel with nothing over it and the Scoreboard is on with its alerts (a game on the
 * channel or not), the board claims every football alert from the launcher (AlertRoute: a lease renewed every few seconds
 * in the launcher's SyncTokenProvider, let go at once when that stops holding, run out by itself if this app closes or
 * crashes): the launcher hands each one here and shows nothing of its own, and what is taken comes out of the board, or
 * pops up on the screen when there is no board up to come out of (no game on the channel, half time resting).
 *
 * <p>The board's state is kept here as it is drawn (main thread) and read on Binder's thread as the launcher asks; what is
 * taken goes on to the board on the main thread.
 */
final class BoardInbox {
    private BoardInbox() {}

    /** The board up to take an alert, its game (null: none), and whether its full time is late in its minute. */
    private static volatile boolean up, ftLate;
    private static volatile String game;
    /** The game whose full-time graphics are due, up or just done (BoardLayer.fullTime): the launcher's full time and table for it are let go. */
    private static volatile String ftHold;
    private static volatile BoardLayer board;
    private static final Handler main = new Handler(Looper.getMainLooper());

    /** The board's state as it is drawn now (main thread): up to take alerts or not, its game, its full time late. */
    static void state(BoardLayer b, boolean takes, String gameId, boolean late) {
        board = takes ? b : null;
        up = takes;
        game = gameId;
        ftLate = late;
    }

    /**
     * The match the board is showing now (null: none): up, or away a moment for its own pop-up, the strap, a replay or
     * half time. Its own events are said by the board itself, so the launcher's card over the app for the same event is let
     * go even while the board is away for its own goal pop-up: never the same goal twice.
     */
    private static volatile String following;

    /** The match the board is showing now (main thread), or null. */
    static void following(String gameId) {
        following = gameId;
    }

    /**
     * Pure: whether the launcher's alert of kind for alertGame is let go because the board is showing that match
     * (following) and says that kind of event itself (goals, cards, VAR, half and full time, the kick-off, substitutions).
     * Another match's alert is not.
     */
    static boolean saidByBoard(String following, String alertGame, String kind) {
        if (following == null || alertGame == null || !following.equals(alertGame)) return false;
        return BoardAlert.boardSaysIt(kind) || "sub".equals(kind) || "subs".equals(kind) || "yellow".equals(kind) || "pen".equals(kind);
    }

    /** The full-time graphics for this game are due or up (null: none): the launcher's own full time and table for it are let go. */
    static void hold(String gameId) {
        ftHold = gameId;
    }

    /** The game the full-time graphics hold (null: none). */
    static String holding() {
        return ftHold;
    }

    /** The board gone (the live screen away): nothing taken until it is back, and the claim let go at once. */
    static void gone(BoardLayer b) {
        if (board == b || board == null) {
            board = null;
            up = false;
            game = null;
        }
        following = null;
        if (claimer == b || claimer == null) claim(b == null ? null : b.getContext(), b, false, null, "the live screen went");
    }

    /** Whether the board takes alerts now (the tests; the launcher's answer). */
    static boolean takes() {
        return up && board != null || claimed && claimer != null;
    }

    // ---- the claim on the launcher's alerts (AlertRoute) ------------------------------------------------------------------

    /** The board claiming every football alert now, and the layer that shows them. */
    private static volatile boolean claimed;
    private static volatile BoardLayer claimer;
    /** The claim as last sent to the launcher, and when (main thread; SystemClock.elapsedRealtime). */
    private static boolean sentClaims;
    private static long sentAt;

    /** Who hears the claim: the launcher's provider (a fake in the tests); the answer is not needed. */
    static volatile java.util.function.BiConsumer<Context, Bundle> launcher = BoardInbox::tell;

    private static void tell(Context c, Bundle claim) {
        try {
            c.getContentResolver().call(android.net.Uri.parse(BoardAlert.LAUNCHER_SYNC), AlertRoute.BOARD_CLAIM, null, claim);
        } catch (RuntimeException e) {
            // no launcher here, one from before the claim, or not the family's own: it shows its own as before
        }
    }

    /**
     * The board's claim as it is drawn (main thread, each second): claims (AlertRoute.claims) and why not when it does
     * not, its game (null: none). Sent to the launcher when it changes, and renewed every AlertRoute.RENEW_MS while it holds.
     */
    static void claim(Context c, BoardLayer b, boolean claims, String gameId, String whyNot) {
        long now = android.os.SystemClock.elapsedRealtime();
        claimed = claims && b != null;
        claimer = claimed ? b : null;
        if (!AlertRoute.send(claimed, sentClaims, sentAt, now)) return;
        if (claimed != sentClaims) {
            android.util.Log.i(AlertRoute.HOMEFIELD_TAG, claimed ? "claimed the match alerts: the scoreboard is on over a channel playing"
                    + (gameId == null ? " (no game on it)" : " (game " + gameId + ")") : "let the match alerts go to the launcher: " + whyNot);
        }
        sentClaims = claimed;
        sentAt = now;
        if (c == null) return;
        Bundle q = new Bundle();
        q.putLong(AlertRoute.CLAIM_MS, claimed ? AlertRoute.LEASE_MS : 0L);
        q.putString(AlertRoute.CLAIM_GAME, gameId);
        Context app = c.getApplicationContext();
        com.gathin.homefieldtv.engine.Exec.io(() -> launcher.accept(app, q));
    }

    /** Whether the board claims the launcher's alerts now (the tests). */
    static boolean claimed() {
        return claimed && claimer != null;
    }

    /** Forgotten (the tests). */
    static void resetClaim() {
        claimed = false;
        claimer = null;
        sentClaims = false;
        sentAt = 0;
    }

    /** An alert the launcher offers (Binder's thread): the answer at once; what is taken goes on to the board. */
    static Bundle offer(Bundle extras) {
        BoardAlert a = BoardAlert.from(extras);
        if (a == null) return BoardAlert.answer(false, "nothing to say");
        Bundle answer = route(a);
        // The decision on each alert, once (the launcher offers each event once): which app shows it and why.
        android.util.Log.i(AlertRoute.HOMEFIELD_TAG, (answer.getBoolean(BoardAlert.TAKEN) ? "Homefield TV: " : "the launcher: ")
                + a.kind + " for game " + a.gameId + " (" + answer.getString(BoardAlert.WHY) + ")");
        return answer;
    }

    private static Bundle route(BoardAlert a) {
        // Claimed (the board on over a channel playing): every alert is the board's, up or away a moment, a game on the
        // channel or none; else only while the board is up, as before.
        BoardLayer c = claimer;
        boolean claim = claimed && c != null;
        BoardLayer b = up && board != null ? board : claim ? c : null;
        boolean paged = a.pages != null && a.pages.length > 0;
        int what = BoardAlert.decide(b != null, game, a.gameId, a.kind, paged, ftLate, ftHold);
        if (what == BoardAlert.SAID && com.gathin.broadcast.FullTime.holds(ftHold, a.gameId, a.kind)) {
            return BoardAlert.answer(true, "the full-time graphics say it");
        }
        // The board showing this match says its events itself, even away a moment for its own pop-up: no card as well.
        if (what == BoardAlert.NOT_UP && !paged && saidByBoard(following, a.gameId, a.kind)) {
            com.gathin.broadcast.BoardLog.note(null, "dedupe", "launcher's " + a.kind + " for game " + a.gameId + " let go: the scoreboard says it");
            return BoardAlert.answer(true, "the scoreboard is showing this match and says it itself");
        }
        if (what == BoardAlert.NOT_UP) return BoardAlert.answer(false, b == null ? "the scoreboard isn't on over a channel playing" : "full time is nearly over");
        if (what == BoardAlert.SAID) return BoardAlert.answer(true, "the scoreboard says its own game's itself");
        main.post(() -> b.fromLauncher(a));
        boolean own = game != null && game.equals(a.gameId);
        return BoardAlert.answer(true, b == board && up ? "out of the scoreboard" : "claimed by the scoreboard: " + (own ? "its own game's" : "another game's"));
    }
}
