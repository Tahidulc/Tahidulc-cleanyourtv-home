package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.gathin.broadcast.AlertRoute;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * The launcher's football alerts while Versa TV's scoreboard is on (VersaBoard): what Versa TV says itself the launcher
 * leaves to it, so a goal comes once; everything else the launcher still shows, so nothing is lost; and only Versa TV
 * itself, by its certificate, is believed.
 */
public class VersaBoardTest {
    private final long[] now = {1_000_000L};

    @Before public void clean() {
        VersaBoard.clock = () -> now[0];
        VersaBoard.resetClaim();
    }

    @After public void back() {
        VersaBoard.resetClaim();
        VersaBoard.clock = android.os.SystemClock::elapsedRealtime;
    }

    private static Set<String> of(String... v) {
        return new HashSet<>(Arrays.asList(v));
    }

    /** The game on Versa TV's scoreboard: its goals, cards, whistles, VAR and line-ups are the scoreboard's, not a card too. */
    @Test public void theScoreboardsOwnGameIsLeftToIt() {
        VersaBoard.claim(AlertRoute.LEASE_MS, "401", null, null, null);
        assertTrue(VersaBoard.claimed());
        for (String kind : new String[]{"goal", "drama", "red", "ht", "ft", "kickoff", "var", "lineups"}) {
            assertTrue(kind, VersaBoard.says("401", kind));
        }
        // What a scoreboard does not say stays the launcher's: the live table, a prediction, a milestone.
        for (String kind : new String[]{"table", "prediction", "milestone", "goalrush"}) {
            assertFalse(kind, VersaBoard.says("401", kind));
        }
    }

    /** Another game Versa TV is announcing: its goals, reds and whistles are left to it; a game it does not follow is not. */
    @Test public void aFollowedGameIsLeftToItAndAnyOtherIsTheLaunchers() {
        VersaBoard.claim(AlertRoute.LEASE_MS, "401", null, new String[]{"402", "403"}, null);
        assertTrue(VersaBoard.says("402", "goal"));
        assertTrue(VersaBoard.says("403", "ft"));
        assertTrue(VersaBoard.says("402", "drama"));
        // VAR and the line-ups of another game Versa TV does not say: the launcher's card still comes.
        assertFalse(VersaBoard.says("402", "var"));
        assertFalse(VersaBoard.says("402", "lineups"));
        // A game only the launcher follows is never kept back: no alert is lost.
        assertFalse(VersaBoard.says("999", "goal"));
        assertFalse(VersaBoard.says(null, "goal"));
        assertFalse(VersaBoard.says("402", null));
    }

    /** The kinds Versa TV has switched off it does not say, so the launcher's card for them still comes. */
    @Test public void aKindSwitchedOffInVersaIsStillTheLaunchers() {
        VersaBoard.claim(AlertRoute.LEASE_MS, "401", new String[]{"goal", "ft"}, new String[]{"402"}, new String[]{"goal"});
        assertTrue(VersaBoard.says("401", "goal"));
        assertTrue("a dramatic goal is a goal", VersaBoard.says("401", "drama"));
        assertTrue(VersaBoard.says("401", "ft"));
        assertFalse("red cards off in Versa TV", VersaBoard.says("401", "red"));
        assertTrue(VersaBoard.says("402", "goal"));
        assertFalse(VersaBoard.says("402", "ft"));
        // Every kind off: nothing is left to it.
        VersaBoard.claim(AlertRoute.LEASE_MS, "401", new String[0], new String[]{"402"}, new String[0]);
        assertFalse(VersaBoard.says("401", "goal"));
        assertFalse(VersaBoard.says("402", "goal"));
    }

    /** No scoreboard on, the claim let go, or Versa TV gone (nothing renewed): the launcher's notifications as ever. */
    @Test public void withoutAClaimTheLauncherShowsEverything() {
        assertFalse(VersaBoard.claimed());
        assertFalse(VersaBoard.says("401", "goal"));
        // Claimed, then renewed through a match: it holds.
        for (int i = 0; i < 40; i++) {
            VersaBoard.claim(AlertRoute.LEASE_MS, "401", null, null, null);
            now[0] += AlertRoute.RENEW_MS;
            assertTrue(VersaBoard.says("401", "goal"));
        }
        // Let go at once (the scoreboard switched off, a menu over the picture).
        VersaBoard.claim(0, null, null, null, null);
        assertFalse(VersaBoard.claimed());
        assertFalse(VersaBoard.says("401", "goal"));
        // Claimed and then nothing more (Versa TV closed or crashed): out by itself within the lease.
        VersaBoard.claim(AlertRoute.LEASE_MS, "401", null, null, null);
        now[0] += AlertRoute.LEASE_MS;
        assertFalse(VersaBoard.claimed());
        assertFalse(VersaBoard.says("401", "goal"));
        // A claim asking for an hour runs no longer than the longest lease.
        VersaBoard.claim(3_600_000L, "401", null, null, null);
        now[0] += AlertRoute.LEASE_MAX_MS;
        assertFalse(VersaBoard.claimed());
    }

    /** The pure rule, case by case. */
    @Test public void theRule() {
        assertFalse("no claim", VersaBoard.says(false, "401", null, of("402"), null, "401", "goal"));
        assertTrue(VersaBoard.says(true, "401", null, null, null, "401", "goal"));
        assertFalse("no game on its scoreboard, none followed", VersaBoard.says(true, null, null, null, null, "401", "goal"));
        assertTrue("no game on its scoreboard, this one followed", VersaBoard.says(true, null, null, of("401"), null, "401", "goal"));
        assertFalse(VersaBoard.says(true, "401", null, of("402"), null, "", "goal"));
        assertFalse(VersaBoard.says(true, "401", of("ft"), null, null, "401", "goal"));
        assertTrue(VersaBoard.says(true, "401", of("ft"), of("402"), of("goal"), "402", "goal"));
    }

    /** A long list of games is cut, never trusted to be short. */
    @Test public void aLongListIsCut() {
        String[] many = new String[5_000];
        for (int i = 0; i < many.length; i++) many[i] = "g" + i;
        VersaBoard.claim(AlertRoute.LEASE_MS, null, null, many, null);
        int said = 0;
        for (String g : many) if (VersaBoard.says(g, "goal")) said++;
        assertEquals(VersaBoard.GAMES_MAX, said);
    }

    /** Only Versa TV's packages, and only signed with a certificate listed: a name alone is never believed. */
    @Test public void onlyVersaTvByItsCertificateIsBelieved() {
        assertEquals("com.homefield.app", VersaBoard.versa(new String[]{"com.example.other", "com.homefield.app"}));
        assertEquals("com.homefield.app.direct", VersaBoard.versa(new String[]{"com.homefield.app.direct"}));
        assertNull(VersaBoard.versa(new String[]{"com.homefield.app.evil", "com.gathin.homefieldtv"}));
        assertNull(VersaBoard.versa(null));
        // Signed with the certificate listed: believed. Signed with any other (a copy under Versa TV's name): not.
        String listed = VersaBoard.hex(VersaBoard.SIGNERS[0]);
        assertEquals(64, listed.length());
        assertTrue(VersaBoard.trusted("com.homefield.app", (p, sha) -> Arrays.equals(sha, VersaBoard.bytes(listed))));
        assertFalse(VersaBoard.trusted("com.homefield.app", (p, sha) -> false));
        assertFalse(VersaBoard.trusted(null, (p, sha) -> true));
        assertFalse(VersaBoard.trusted("com.homefield.app", null));
        // Digests as tools print them (capitals, colons) read the same; anything else is not one.
        assertEquals("ab12" + "00".repeat(30), VersaBoard.hex("AB:12:" + "00:".repeat(29) + "00"));
        assertNull(VersaBoard.hex("not a digest"));
        assertNull(VersaBoard.hex(null));
        assertEquals((byte) 0xc0, VersaBoard.bytes(listed)[0]);
        assertEquals(32, VersaBoard.bytes(listed).length);
    }

    /** Whose claim a caller's is: Homefield TV's by the family's own key, Versa TV's by its certificate, else nobody's. */
    @Test public void whoseClaim() {
        assertEquals(SyncTokenProvider.CLAIM_HOMEFIELD, SyncTokenProvider.claimant(true, true, false));
        assertEquals(SyncTokenProvider.CLAIM_VERSA, SyncTokenProvider.claimant(false, false, true));
        // Homefield TV's name without the family's key, or the family's key without its name: not Homefield TV's.
        assertEquals(SyncTokenProvider.CLAIM_NOBODY, SyncTokenProvider.claimant(false, true, false));
        assertEquals(SyncTokenProvider.CLAIM_NOBODY, SyncTokenProvider.claimant(true, false, false));
        assertEquals(SyncTokenProvider.CLAIM_NOBODY, SyncTokenProvider.claimant(false, false, false));
    }

    /** Versa TV's claim and Homefield TV's are kept apart: one never stands for the other. */
    @Test public void theTwoClaimsAreSeparate() {
        long[] t = {5_000_000L};
        HomefieldBoard.clock = () -> t[0];
        try {
            HomefieldBoard.resetClaim();
            VersaBoard.claim(AlertRoute.LEASE_MS, "401", null, null, null);
            assertFalse(HomefieldBoard.claimed());
            VersaBoard.claim(0, null, null, null, null);
            HomefieldBoard.claim(AlertRoute.LEASE_MS, "401");
            assertTrue(HomefieldBoard.claimed());
            assertFalse(VersaBoard.claimed());
            assertFalse(VersaBoard.says("401", "goal"));
        } finally {
            HomefieldBoard.resetClaim();
            HomefieldBoard.clock = android.os.SystemClock::elapsedRealtime;
        }
    }
}
