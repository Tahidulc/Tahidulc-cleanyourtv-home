package com.gathin.tvhome;

import android.content.pm.PackageManager;
import android.os.Build;

import com.gathin.broadcast.AlertRoute;
import com.gathin.broadcast.BoardAlert;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * The launcher's football alerts while Versa TV's scoreboard is on, so a goal comes once. Versa TV follows games of its
 * own and says them out of its scoreboard (its own game's goals, cards, half and full time, and the other games it
 * follows); the launcher follows the family's and shows its cards over any app. Both on, the same goal came twice: once
 * out of Versa TV's scoreboard and once as the launcher's card over it.
 *
 * <p>Versa TV claims the alerts it says itself while its scoreboard is on over a channel playing, the way Homefield TV
 * does (AlertRoute: a lease through SyncTokenProvider, call BOARD_CLAIM, renewed every few seconds), and names them: its
 * scoreboard's game, the other games it is announcing, and the kinds of alert its switches let it say for each. While
 * the lease runs the launcher shows no card of its own for exactly those; every other alert (a game Versa TV does not
 * follow, a kind it has switched off) shows as before, so nothing is lost. Versa TV closed or crashed renews nothing and
 * the lease runs out within seconds. Unlike Homefield TV nothing is handed over: Versa TV reads its games itself.
 *
 * <p>Versa TV is not one of the family's own apps (another signing key), so its claim is believed only from its package
 * signed with a certificate listed here, and all a claim can do is keep the launcher's own football cards back for a
 * few seconds.
 */
final class VersaBoard {
    private VersaBoard() { }

    /** Versa TV's packages: the one from the store and the one put on by hand. */
    static final String[] PACKAGES = {"com.homefield.app", "com.homefield.app.direct"};
    /** The signing certificates (SHA-256, lower-case hex) of the Versa TV builds whose claim is believed. */
    static final String[] SIGNERS = {"c030dcb5be87e44487a79db33d2a2577ce15ef8a932f7fdf9799ffd7abfd9bee"};

    /**
     * The claim's keys beside AlertRoute's (how long it runs and the scoreboard's game): the kinds of alert the scoreboard
     * says for its own game, the other games it is announcing, and the kinds it says for those.
     */
    static final String CLAIM_KINDS = "claim_kinds", CLAIM_GAMES = "claim_games", CLAIM_GAMES_KINDS = "claim_games_kinds";
    /** What another followed game is taken to be said for when the claim names no kinds: its goals, red cards and whistles. */
    static final String[] OTHER_KINDS = {"goal", "drama", "red", "kickoff", "ht", "ft"};
    /** The most games a claim may name. */
    static final int GAMES_MAX = 200;

    /** A claim as last sent. */
    static final class Claim {
        final long until;
        final String game;
        final Set<String> kinds, games, gamesKinds;

        Claim(long until, String game, Set<String> kinds, Set<String> games, Set<String> gamesKinds) {
            this.until = until;
            this.game = game;
            this.kinds = kinds;
            this.games = games;
            this.gamesKinds = gamesKinds;
        }
    }

    private static volatile Claim claim;
    /** The clock the claim runs on (a fake in the tests). */
    static volatile java.util.function.LongSupplier clock = android.os.SystemClock::elapsedRealtime;

    /**
     * Versa TV's claim, as it sent it (Binder's thread): runs ms from now (0 lets it go), its scoreboard's game (null:
     * none), the kinds it says for that game (null: those a scoreboard says, BoardAlert.boardSaysIt), the other games it
     * is announcing (null: none) and the kinds it says for those (null: OTHER_KINDS).
     */
    static void claim(long ms, String game, String[] kinds, String[] games, String[] gamesKinds) {
        long now = clock.getAsLong();
        Claim was = claim;
        boolean held = was != null && AlertRoute.held(was.until, now);
        Claim is = new Claim(AlertRoute.until(now, ms), game, set(kinds, 64), set(games, GAMES_MAX), set(gamesKinds, 64));
        claim = is;
        boolean holds = AlertRoute.held(is.until, now);
        if (held != holds) log(holds ? "Versa TV's scoreboard claimed its match alerts" + (game == null ? " (no game on its channel)" : " (game " + game + ")")
                + (is.games == null ? "" : ", " + is.games.size() + " more followed")
                : "Versa TV let the match alerts go: the launcher's notifications are back");
    }

    /** Whether Versa TV's claim runs now (it runs out by itself when Versa TV stops renewing it). */
    static boolean claimed() {
        Claim c = claim;
        return c != null && AlertRoute.held(c.until, clock.getAsLong());
    }

    /** Forgotten (the tests). */
    static void resetClaim() {
        claim = null;
    }

    private static Set<String> set(String[] a, int most) {
        if (a == null) return null;
        Set<String> s = new HashSet<>();
        for (String v : a) {
            if (v != null && !v.isEmpty() && s.size() < most) s.add(v);
        }
        return Collections.unmodifiableSet(s);
    }

    /**
     * Pure: whether Versa TV says this alert itself, so the launcher shows no card for it: its claim running (claimed),
     * and the alert one of its scoreboard's own game's (boardGame) of a kind it says for it (kinds; null: those a
     * scoreboard says), or one of another game it is announcing (games) of a kind it says for those (gamesKinds; null:
     * OTHER_KINDS). A dramatic goal is a goal. Anything else is the launcher's to show.
     */
    static boolean says(boolean claimed, String boardGame, Set<String> kinds, Set<String> games, Set<String> gamesKinds,
            String alertGame, String kind) {
        if (!claimed || alertGame == null || alertGame.isEmpty() || kind == null) return false;
        if (alertGame.equals(boardGame)) return kinds == null ? BoardAlert.boardSaysIt(kind) : has(kinds, kind);
        if (games == null || !games.contains(alertGame)) return false;
        return gamesKinds == null ? Arrays.asList(OTHER_KINDS).contains(kind) : has(gamesKinds, kind);
    }

    private static boolean has(Set<String> kinds, String kind) {
        return kinds.contains(kind) || "drama".equals(kind) && kinds.contains("goal");
    }

    /** Whether Versa TV says this alert itself now (its claim running and naming it): no card from the launcher then. */
    static boolean says(String alertGame, String kind) {
        Claim c = claim;
        if (c == null) return false;
        boolean said = says(AlertRoute.held(c.until, clock.getAsLong()), c.game, c.kinds, c.games, c.gamesKinds, alertGame, kind);
        // The decision on this alert, once, only while a claim runs: which app shows it, and why.
        if (said) log("Versa TV shows " + kind + " for game " + alertGame + " (its scoreboard's claim"
                + (alertGame.equals(c.game) ? ": the game on its scoreboard)" : ": a game it follows)"));
        else if (AlertRoute.held(c.until, clock.getAsLong())) log("the launcher shows " + kind + " for game " + alertGame
                + " (Versa TV's scoreboard is on but doesn't say this one)");
        return said;
    }

    /** Pure: the caller's package that is Versa TV's (by its uid's packages), or null. */
    static String versa(String[] callerPackages) {
        if (callerPackages == null) return null;
        for (String p : callerPackages) {
            for (String v : PACKAGES) if (v.equals(p)) return p;
        }
        return null;
    }

    /** Pure: a certificate's SHA-256 as hex (any case, colons or not) made lower-case hex alone; null when it is not one. */
    static String hex(String digest) {
        if (digest == null) return null;
        String h = digest.replace(":", "").trim().toLowerCase(java.util.Locale.ROOT);
        return h.matches("[0-9a-f]{64}") ? h : null;
    }

    /** Pure: lower-case hex as bytes. */
    static byte[] bytes(String hex) {
        byte[] b = new byte[hex.length() / 2];
        for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(hex.substring(2 * i, 2 * i + 2), 16);
        return b;
    }

    /** Who says whether a package is signed with a certificate (the system's; a fake in the tests). */
    interface Signed {
        boolean with(String pkg, byte[] sha256);
    }

    /** Pure: whether pkg is Versa TV signed with one of the certificates listed (SIGNERS), as signed says. */
    static boolean trusted(String pkg, Signed signed) {
        if (pkg == null || signed == null) return false;
        for (String s : SIGNERS) {
            String h = hex(s);
            if (h != null && signed.with(pkg, bytes(h))) return true;
        }
        return false;
    }

    /**
     * Whether the app calling (its uid's packages) is Versa TV, signed with a certificate listed. Android 9 and later,
     * where the system answers for a certificate's digest; an older TV's Versa TV is not believed, and the launcher's
     * cards show as before.
     */
    static boolean caller(PackageManager pm, String[] callerPackages) {
        String pkg = versa(callerPackages);
        if (pm == null || pkg == null || Build.VERSION.SDK_INT < 28) return false;
        return trusted(pkg, (p, sha) -> {
            try {
                return pm.hasSigningCertificate(p, sha, PackageManager.CERT_INPUT_SHA256);
            } catch (RuntimeException e) {
                return false;
            }
        });
    }

    /** To logcat (TvhRoute), beside Homefield TV's; never fails an alert (the JVM tests have no log). */
    private static void log(String line) {
        try {
            android.util.Log.i(AlertRoute.LAUNCHER_TAG, line);
        } catch (RuntimeException ignored) {
            // no log here
        }
    }
}
