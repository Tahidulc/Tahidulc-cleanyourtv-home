package com.gathin.broadcast;

/**
 * Which of the two apps shows a football alert (a goal, a card, VAR, half and full time, the line-ups), so it comes once:
 * Homefield TV's scoreboard while it is in front playing a channel with the board switched on, the TV launcher's
 * notifications over apps otherwise. Homefield TV claims the alerts with a lease it renews every RENEW_MS while that holds
 * (the launcher's SyncTokenProvider, call BOARD_CLAIM, behind the two apps' signature), and lets it go at once when it
 * stops holding (the board switched off, the live screen gone, a menu over the picture). The launcher hands every alert to
 * Homefield TV while the lease runs (BoardAlert.BOARD_ALERT) and shows nothing of its own once taken; Homefield TV closed or
 * crashed renews nothing, so the lease runs out within LEASE_MS and the launcher's notifications are back by themselves.
 * Pure, for both apps' tests.
 */
public final class AlertRoute {
    private AlertRoute() {}

    /** The launcher's method for the claim, and its keys: how long it runs (0 lets it go) and the board's game (may be null). */
    public static final String BOARD_CLAIM = "board_claim", CLAIM_MS = "claim_ms", CLAIM_GAME = "claim_game";
    /** How long a claim runs, how often it is renewed, and the longest the launcher believes one. */
    public static final long LEASE_MS = 6_000L, RENEW_MS = 2_000L, LEASE_MAX_MS = 10_000L;
    /** The two apps' log tags for the decision on each alert. */
    public static final String HOMEFIELD_TAG = "HFRoute", LAUNCHER_TAG = "TvhRoute";

    /**
     * Pure: whether Homefield TV claims the alerts now: its live screen up (started) with a channel playing, nothing over
     * the picture (clear), its Scoreboard switched on with its alerts (boardOn); a game on the channel or not.
     */
    public static boolean claims(boolean started, boolean playing, boolean clear, boolean boardOn) {
        return started && playing && clear && boardOn;
    }

    /** Pure: when a claim of ms made at now runs out (now itself for none, or one let go); never past LEASE_MAX_MS. */
    public static long until(long now, long ms) {
        if (ms <= 0) return now;
        return now + Math.min(ms, LEASE_MAX_MS);
    }

    /** Pure: whether a claim running out at until still holds at now. */
    public static boolean held(long until, long now) {
        return now < until;
    }

    /**
     * Pure: whether Homefield TV sends its claim now: it changed (claimed or let go), or the last one sent at sentAt is due
     * its renewal.
     */
    public static boolean send(boolean claims, boolean sentClaims, long sentAt, long now) {
        if (claims != sentClaims) return true;
        return claims && (now - sentAt >= RENEW_MS || now < sentAt);
    }
}
