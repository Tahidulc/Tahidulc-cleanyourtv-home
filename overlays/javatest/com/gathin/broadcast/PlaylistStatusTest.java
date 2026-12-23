package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;

/**
 * A playlist's state from how its read ended, the words for it, and telling the family once (PlaylistStatus): the
 * pure parts. Made-up names and dates throughout; no login appears anywhere in what is kept or said.
 */
public class PlaylistStatusTest {
    private static final ZoneId UTC = ZoneId.of("UTC");
    private static final long DAY = 86_400_000L;
    /** Tuesday 22 December 2026, half past three. */
    private static final long NOW = at("2026-12-22T15:30:00Z");

    private static long at(String iso) {
        return Instant.parse(iso).toEpochMilli();
    }

    private static PlaylistStatus.Outcome failed(int why, int http, int auth, String status, long expires) {
        return PlaylistStatus.failed(why, http, auth, status, expires);
    }

    // ---- a read's end to a state ---------------------------------------------------------------------------------------

    @Test public void aReadThatWorkedIsFineWhateverItsDateSays() {
        assertEquals(PlaylistStatus.OK, PlaylistStatus.state(PlaylistStatus.read("", 0), NOW));
        assertEquals(PlaylistStatus.OK, PlaylistStatus.state(PlaylistStatus.read("Active", -1), NOW));
        assertEquals(PlaylistStatus.OK, PlaylistStatus.state(PlaylistStatus.read("active", NOW + 40 * DAY), NOW));
        // A date already gone on an account that was read and calls itself active: the date is the one that is wrong.
        assertEquals(PlaylistStatus.OK, PlaylistStatus.state(PlaylistStatus.read("Active", NOW - DAY), NOW));
    }

    @Test public void aReadThatWorkedSaysItIsEndingWithinTheWeek() {
        assertEquals(PlaylistStatus.EXPIRING, PlaylistStatus.state(PlaylistStatus.read("Active", NOW + 5 * DAY), NOW));
        assertEquals(PlaylistStatus.EXPIRING, PlaylistStatus.state(PlaylistStatus.read("Active", NOW + 7 * DAY), NOW));
        assertEquals(PlaylistStatus.EXPIRING, PlaylistStatus.state(PlaylistStatus.read("", NOW + 1), NOW));
        assertEquals(PlaylistStatus.OK, PlaylistStatus.state(PlaylistStatus.read("Active", NOW + 7 * DAY + 1), NOW));
    }

    @Test public void theProvidersWordForAnAccountThatHasStoppedIsBelieved() {
        for (String word : new String[]{"Expired", "Banned", "Disabled", "expired"}) {
            assertEquals(word, PlaylistStatus.ENDED, PlaylistStatus.state(PlaylistStatus.read(word, NOW + 30 * DAY), NOW));
            assertEquals(word, PlaylistStatus.ENDED, PlaylistStatus.state(failed(PlaylistStatus.NONE, 0, 1, word, 0), NOW));
        }
        assertFalse(PlaylistStatus.stopped("Active"));
        assertFalse(PlaylistStatus.stopped(" active "));
        assertFalse(PlaylistStatus.stopped(""));
        assertFalse(PlaylistStatus.stopped(null));
    }

    @Test public void aLoginThatWasNotAcceptedIsRefused() {
        // Xtream Codes' auth 0, and the two HTTP answers that mean the same.
        assertEquals(PlaylistStatus.REFUSED, PlaylistStatus.state(failed(PlaylistStatus.NONE, 0, 0, "", 0), NOW));
        assertEquals(PlaylistStatus.REFUSED, PlaylistStatus.state(failed(PlaylistStatus.SERVER_ERROR, 401, -1, "", 0), NOW));
        assertEquals(PlaylistStatus.REFUSED, PlaylistStatus.state(failed(PlaylistStatus.SERVER_ERROR, 403, -1, "", 0), NOW));
        // Refused, with a date still to come: refused (the login may have changed), not ended.
        assertEquals(PlaylistStatus.REFUSED, PlaylistStatus.state(failed(PlaylistStatus.NONE, 0, 0, "", NOW + 20 * DAY), NOW));
    }

    @Test public void aRefusedLoginWhoseDateHasPassedHasEnded() {
        assertEquals(PlaylistStatus.ENDED, PlaylistStatus.state(failed(PlaylistStatus.NONE, 0, 0, "", NOW - 2 * DAY), NOW));
        assertEquals(PlaylistStatus.ENDED, PlaylistStatus.state(failed(PlaylistStatus.SERVER_ERROR, 403, -1, "", NOW - 1), NOW));
        // An account that never runs out (-1) is not one whose date has passed.
        assertEquals(PlaylistStatus.REFUSED, PlaylistStatus.state(failed(PlaylistStatus.NONE, 0, 0, "", -1), NOW));
    }

    @Test public void anythingElseThatFailedCouldNotBeReached() {
        for (int why : new int[]{PlaylistStatus.NO_ANSWER, PlaylistStatus.OFFLINE, PlaylistStatus.NOT_A_PLAYLIST, PlaylistStatus.EMPTY,
                PlaylistStatus.BAD_ADDRESS}) {
            assertEquals(PlaylistStatus.UNREACHABLE, PlaylistStatus.state(failed(why, 0, -1, "", 0), NOW));
        }
        assertEquals(PlaylistStatus.UNREACHABLE, PlaylistStatus.state(failed(PlaylistStatus.SERVER_ERROR, 500, -1, "", 0), NOW));
        assertEquals(PlaylistStatus.UNREACHABLE, PlaylistStatus.state(failed(PlaylistStatus.SERVER_ERROR, 404, -1, "", 0), NOW));
    }

    @Test public void anErrorIsTakenByItsKindNotItsWords() {
        PlaylistStatus.Outcome refused = PlaylistStatus.failed(PlaylistFault.http("The server refused the login (HTTP 403)", 403), 0, false);
        assertFalse(refused.read);
        assertEquals(403, refused.http);
        assertEquals(PlaylistStatus.REFUSED, PlaylistStatus.state(refused, NOW));

        PlaylistStatus.Outcome account = PlaylistStatus.failed(PlaylistFault.account("The login wasn't accepted", 0, "", 0), 0, false);
        assertEquals(0, account.auth);
        assertEquals(PlaylistStatus.REFUSED, PlaylistStatus.state(account, NOW));

        PlaylistStatus.Outcome expired = PlaylistStatus.failed(PlaylistFault.account("The account says it is expired", 1, "Expired",
                NOW - 3 * DAY), 0, false);
        assertEquals(PlaylistStatus.ENDED, PlaylistStatus.state(expired, NOW));
        assertEquals(NOW - 3 * DAY, expired.expires);

        // Any other error (a line dropped part-way) is no answer.
        PlaylistStatus.Outcome dropped = PlaylistStatus.failed(new IOException("unexpected end of stream"), 0, false);
        assertEquals(PlaylistStatus.NO_ANSWER, dropped.why);
        assertEquals(PlaylistStatus.UNREACHABLE, PlaylistStatus.state(dropped, NOW));
    }

    @Test public void aFailureGivesTheDateKnownFromBeforeWhenItHasNoneOfItsOwn() {
        // Refused now, and the account was known to run out two days ago: it has ended.
        PlaylistStatus.Outcome o = PlaylistStatus.failed(PlaylistFault.account("The login wasn't accepted", 0, "", 0), NOW - 2 * DAY, false);
        assertEquals(NOW - 2 * DAY, o.expires);
        assertEquals(PlaylistStatus.ENDED, PlaylistStatus.state(o, NOW));
        // Its own date, when it gives one, is the one used.
        o = PlaylistStatus.failed(PlaylistFault.account("The account says it is expired", 1, "Expired", NOW - 9 * DAY), NOW - 2 * DAY, false);
        assertEquals(NOW - 9 * DAY, o.expires);
    }

    @Test public void noAnswerWhileThisDeviceHasNoConnectionIsTheDevicesDoing() {
        PlaylistStatus.Outcome o = PlaylistStatus.failed(new PlaylistFault("Couldn't find that server", PlaylistStatus.NO_ANSWER), 0, true);
        assertEquals(PlaylistStatus.OFFLINE, o.why);
        assertEquals(PlaylistStatus.OFFLINE, PlaylistStatus.failed(new IOException("x"), 0, true).why);
        // An answer is an answer, connection or not.
        assertEquals(PlaylistStatus.SERVER_ERROR, PlaylistStatus.failed(PlaylistFault.http("The server answered HTTP 500", 500), 0, true).why);
    }

    // ---- the words ------------------------------------------------------------------------------------------------------

    private static PlaylistStatus.Kept kept(int state, int why, long okAt, long expires, String status) {
        return new PlaylistStatus.Kept(state, why, okAt, NOW, expires, status, "", 0);
    }

    @Test public void whenIsSaidAsAFamilyWould() {
        assertEquals("today at 14:05", PlaylistStatus.when(at("2026-12-22T14:05:00Z"), NOW, UTC));
        assertEquals("yesterday at 09:12", PlaylistStatus.when(at("2026-12-21T09:12:00Z"), NOW, UTC));
        assertEquals("Sat 19 Dec at 20:31", PlaylistStatus.when(at("2026-12-19T20:31:00Z"), NOW, UTC));
        // By the calendar where the family is, not by hours: ten to midnight in London is still yesterday there.
        assertEquals("yesterday at 23:50", PlaylistStatus.when(at("2026-12-21T23:50:00Z"), NOW, ZoneId.of("Europe/London")));
        assertEquals("Sun 20 Dec", PlaylistStatus.day(at("2026-12-20T00:00:00Z"), NOW, UTC));
        assertEquals("2 Mar 2025", PlaylistStatus.day(at("2025-03-02T10:00:00Z"), NOW, UTC));
        assertEquals("Sat 2 Jan", PlaylistStatus.day(at("2027-01-02T10:00:00Z"), NOW, UTC));
        assertEquals("today", PlaylistStatus.comes(at("2026-12-22T23:00:00Z"), NOW, UTC));
        assertEquals("tomorrow", PlaylistStatus.comes(at("2026-12-23T01:00:00Z"), NOW, UTC));
        assertEquals("in 5 days, on Sun 27 Dec", PlaylistStatus.comes(at("2026-12-27T12:00:00Z"), NOW, UTC));
    }

    @Test public void couldNotRefreshSaysWhyAndWhenTheChannelsAreFrom() {
        PlaylistStatus.Kept k = kept(PlaylistStatus.UNREACHABLE, PlaylistStatus.NO_ANSWER, at("2026-12-22T14:05:00Z"), 0, "");
        assertEquals("Couldn't refresh Sofa TV: the server didn't answer. Still showing the channels from today at 14:05.",
                PlaylistStatus.notice(k, "Sofa TV", NOW, UTC));
        assertEquals("Couldn't refresh: the server didn't answer  ·  Channels from today at 14:05", PlaylistStatus.line(k, NOW, UTC));

        k = kept(PlaylistStatus.UNREACHABLE, PlaylistStatus.NOT_A_PLAYLIST, at("2026-12-19T20:31:00Z"), 0, "");
        assertEquals("Couldn't refresh Sofa TV: what came back isn't a playlist. Still showing the channels from Sat 19 Dec at 20:31.",
                PlaylistStatus.notice(k, "Sofa TV", NOW, UTC));

        k = kept(PlaylistStatus.UNREACHABLE, PlaylistStatus.OFFLINE, at("2026-12-21T09:12:00Z"), 0, "");
        assertEquals("Couldn't refresh: there's no internet connection  ·  Channels from yesterday at 09:12", PlaylistStatus.line(k, NOW, UTC));

        // One that has never been read has no channels to speak of.
        k = kept(PlaylistStatus.UNREACHABLE, PlaylistStatus.SERVER_ERROR, 0, 0, "");
        assertEquals("Couldn't refresh Sofa TV: the server answered with an error.", PlaylistStatus.notice(k, "Sofa TV", NOW, UTC));
        assertEquals("Couldn't refresh: the server answered with an error", PlaylistStatus.line(k, NOW, UTC));
    }

    @Test public void aRefusedLoginPointsAtSettings() {
        PlaylistStatus.Kept k = kept(PlaylistStatus.REFUSED, PlaylistStatus.NONE, at("2026-12-21T09:12:00Z"), 0, "");
        assertEquals("The login for Sofa TV was refused. It may have changed: edit it in Settings.", PlaylistStatus.notice(k, "Sofa TV", NOW, UTC));
        assertEquals("Login refused: it may have changed", PlaylistStatus.line(k, NOW, UTC));
    }

    @Test public void anEndedSubscriptionSaysWhen() {
        PlaylistStatus.Kept k = kept(PlaylistStatus.ENDED, PlaylistStatus.NONE, at("2026-12-01T08:00:00Z"), at("2026-12-20T00:00:00Z"), "Expired");
        assertEquals("Your Sofa TV subscription ended on Sun 20 Dec.", PlaylistStatus.notice(k, "Sofa TV", NOW, UTC));
        assertEquals("Subscription ended on Sun 20 Dec", PlaylistStatus.line(k, NOW, UTC));
        // No date known, or one still to come (the provider says it has ended all the same): no date is given.
        k = kept(PlaylistStatus.ENDED, PlaylistStatus.NONE, 0, 0, "Expired");
        assertEquals("Your Sofa TV subscription has ended.", PlaylistStatus.notice(k, "Sofa TV", NOW, UTC));
        assertEquals("Subscription ended", PlaylistStatus.line(k, NOW, UTC));
        k = kept(PlaylistStatus.ENDED, PlaylistStatus.NONE, 0, NOW + 3 * DAY, "Expired");
        assertEquals("Your Sofa TV subscription has ended.", PlaylistStatus.notice(k, "Sofa TV", NOW, UTC));
        // Stopped by the provider: said as that.
        k = kept(PlaylistStatus.ENDED, PlaylistStatus.NONE, 0, 0, "Banned");
        assertEquals("Your Sofa TV account has been banned by its provider.", PlaylistStatus.notice(k, "Sofa TV", NOW, UTC));
        assertEquals("Account banned by its provider", PlaylistStatus.line(k, NOW, UTC));
        k = kept(PlaylistStatus.ENDED, PlaylistStatus.NONE, 0, 0, "Disabled");
        assertEquals("Your Sofa TV account has been switched off by its provider.", PlaylistStatus.notice(k, "Sofa TV", NOW, UTC));
        assertEquals("Account switched off by its provider", PlaylistStatus.line(k, NOW, UTC));
    }

    @Test public void oneEndingWithinTheWeekIsAQuietLine() {
        PlaylistStatus.Kept k = kept(PlaylistStatus.EXPIRING, PlaylistStatus.NONE, at("2026-12-22T14:05:00Z"), at("2026-12-27T12:00:00Z"), "");
        assertEquals("Your Sofa TV subscription ends in 5 days, on Sun 27 Dec.", PlaylistStatus.notice(k, "Sofa TV", NOW, UTC));
        assertEquals("Ends in 5 days, on Sun 27 Dec  ·  Refreshed today at 14:05", PlaylistStatus.line(k, NOW, UTC));
        assertFalse(k.troubled());
        // Its date gone by since it was last read: it has ended, without waiting for the next read to say so.
        long later = at("2026-12-28T09:00:00Z");
        assertEquals(PlaylistStatus.ENDED, PlaylistStatus.stateAt(k, later));
        assertEquals("Your Sofa TV subscription ended on Sun 27 Dec.", PlaylistStatus.notice(k, "Sofa TV", later, UTC));
    }

    @Test public void allWellSaysWhenItWasRefreshedAndNothingElse() {
        PlaylistStatus.Kept k = kept(PlaylistStatus.OK, PlaylistStatus.NONE, at("2026-12-22T14:05:00Z"), 0, "");
        assertEquals("Refreshed today at 14:05", PlaylistStatus.line(k, NOW, UTC));
        assertEquals("", PlaylistStatus.notice(k, "Sofa TV", NOW, UTC));
        assertEquals("", PlaylistStatus.line(PlaylistStatus.Kept.NONE, NOW, UTC));
        assertEquals("", PlaylistStatus.notice(null, "Sofa TV", NOW, UTC));
        assertFalse(k.troubled());
        assertTrue(kept(PlaylistStatus.REFUSED, 0, 0, 0, "").troubled());
        assertTrue(kept(PlaylistStatus.UNREACHABLE, PlaylistStatus.NO_ANSWER, 0, 0, "").troubled());
        assertTrue(kept(PlaylistStatus.ENDED, 0, 0, 0, "").troubled());
    }

    // ---- told once ------------------------------------------------------------------------------------------------------

    private static final PlaylistStatus.Outcome NO_ANSWER = failed(PlaylistStatus.NO_ANSWER, 0, -1, "", 0);
    private static final PlaylistStatus.Outcome REFUSED = failed(PlaylistStatus.NONE, 0, 0, "", 0);
    private static final PlaylistStatus.Outcome FINE = PlaylistStatus.read("Active", -1);

    @Test public void aProblemIsToldOnceHoweverOftenItIsMet() {
        long since = at("2026-12-22T09:00:00Z");
        PlaylistStatus.Kept k = PlaylistStatus.next(PlaylistStatus.Kept.NONE, NO_ANSWER, since, NOW);
        assertEquals(PlaylistStatus.UNREACHABLE, k.state);
        // The channels the device has are from when they were last read, before this failure.
        assertEquals(since, k.okAt);
        assertTrue(PlaylistStatus.tell(k));
        k = PlaylistStatus.told(k);
        assertFalse(PlaylistStatus.tell(k));
        // Every refresh after that meets it again: nothing more is said, and the channels' time stays what it was.
        for (int i = 1; i <= 5; i++) {
            k = PlaylistStatus.next(k, NO_ANSWER, 0, NOW + i * 3_600_000L);
            assertFalse("refresh " + i, PlaylistStatus.tell(k));
            assertEquals(since, k.okAt);
            assertEquals(NOW + i * 3_600_000L, k.triedAt);
        }
    }

    @Test public void itIsToldAgainOnlyWhenTheStateChanges() {
        PlaylistStatus.Kept k = PlaylistStatus.told(PlaylistStatus.next(PlaylistStatus.Kept.NONE, NO_ANSWER, NOW - DAY, NOW));
        // It becomes another problem: told.
        k = PlaylistStatus.next(k, REFUSED, 0, NOW + 1);
        assertEquals(PlaylistStatus.REFUSED, k.state);
        assertTrue(PlaylistStatus.tell(k));
        k = PlaylistStatus.told(k);
        assertFalse(PlaylistStatus.tell(PlaylistStatus.next(k, REFUSED, 0, NOW + 2)));
        // It works again: nothing to tell, and what was told is behind it.
        k = PlaylistStatus.next(k, FINE, 0, NOW + 3);
        assertEquals(PlaylistStatus.OK, k.state);
        assertEquals(NOW + 3, k.okAt);
        assertFalse(PlaylistStatus.tell(k));
        // The same problem again after it had worked is a new one.
        k = PlaylistStatus.next(k, REFUSED, 0, NOW + 4);
        assertTrue(PlaylistStatus.tell(k));
        assertEquals(NOW + 3, k.okAt);
    }

    @Test public void aFailureWhileThisDeviceIsOfflineIsKeptButNotTold() {
        PlaylistStatus.Kept k = PlaylistStatus.next(PlaylistStatus.Kept.NONE, failed(PlaylistStatus.OFFLINE, 0, -1, "", 0), NOW - DAY, NOW);
        assertEquals(PlaylistStatus.UNREACHABLE, k.state);
        assertTrue(k.troubled());
        assertFalse(PlaylistStatus.tell(k));
        // The connection is back and the server still doesn't answer: that is the playlist's, and is told.
        k = PlaylistStatus.next(k, NO_ANSWER, 0, NOW + 1);
        assertTrue(PlaylistStatus.tell(k));
    }

    @Test public void endingSoonIsToldOnceForItsDate() {
        long date = NOW + 5 * DAY;
        PlaylistStatus.Kept k = PlaylistStatus.next(PlaylistStatus.Kept.NONE, PlaylistStatus.read("Active", date), 0, NOW);
        assertEquals(PlaylistStatus.EXPIRING, k.state);
        assertEquals(date, k.expires);
        assertTrue(PlaylistStatus.tell(k));
        k = PlaylistStatus.told(k);
        for (int i = 1; i <= 4; i++) {
            k = PlaylistStatus.next(k, PlaylistStatus.read("Active", date), 0, NOW + i * DAY);
            assertFalse("day " + i, PlaylistStatus.tell(k));
        }
        // Paid for another month: fine again, and nothing said until that date comes near.
        long renewed = date + 30 * DAY;
        k = PlaylistStatus.next(k, PlaylistStatus.read("Active", renewed), 0, NOW + 5 * DAY);
        assertEquals(PlaylistStatus.OK, k.state);
        assertFalse(PlaylistStatus.tell(k));
        k = PlaylistStatus.next(k, PlaylistStatus.read("Active", renewed), 0, renewed - 3 * DAY);
        assertTrue(PlaylistStatus.tell(k));
    }

    @Test public void anEndedAccountIsToldOnceEvenWhileItsListStillReads() {
        // An M3U address whose list still comes while its account says it has expired: read, and ended.
        PlaylistStatus.Outcome o = PlaylistStatus.read("Expired", NOW - DAY);
        PlaylistStatus.Kept k = PlaylistStatus.next(PlaylistStatus.Kept.NONE, o, 0, NOW);
        assertEquals(PlaylistStatus.ENDED, k.state);
        assertTrue(PlaylistStatus.tell(k));
        k = PlaylistStatus.told(k);
        assertFalse(PlaylistStatus.tell(PlaylistStatus.next(k, o, 0, NOW + 1)));
        assertFalse(PlaylistStatus.tell(PlaylistStatus.next(PlaylistStatus.next(k, o, 0, NOW + 1), o, 0, NOW + 2)));
    }

    @Test public void anEndedSubscriptionWhoseLoginIsThenRefusedIsTheSameProblem() {
        // "Expired" one day; the next, the server just says no. The date kept is in the past: it has ended, as told.
        PlaylistStatus.Kept k = PlaylistStatus.told(PlaylistStatus.next(PlaylistStatus.Kept.NONE, failed(PlaylistStatus.NONE, 0, 1, "Expired", NOW - DAY), 0, NOW));
        PlaylistStatus.Kept next = PlaylistStatus.next(k, failed(PlaylistStatus.NONE, 0, 0, "", NOW - DAY), 0, NOW + 1);
        assertEquals(PlaylistStatus.ENDED, next.state);
        assertFalse(PlaylistStatus.tell(next));
        assertEquals(PlaylistStatus.notice(k, "Sofa TV", NOW, UTC), PlaylistStatus.notice(next, "Sofa TV", NOW, UTC));
        // Banned instead: that is said differently, so it is told.
        assertTrue(PlaylistStatus.tell(PlaylistStatus.next(next, failed(PlaylistStatus.NONE, 0, 1, "Banned", NOW - DAY), 0, NOW + 2)));
    }

    @Test public void aLoginTriedOutSaysHowItEndedWithoutTheLogin() {
        assertEquals("The login was refused", PlaylistStatus.tried(REFUSED, NOW)[0]);
        assertEquals("The server didn't accept it. Check the username and the password.", PlaylistStatus.tried(REFUSED, NOW)[1]);
        assertEquals("The login was refused", PlaylistStatus.tried(failed(PlaylistStatus.SERVER_ERROR, 403, -1, "", 0), NOW)[0]);
        assertEquals("Couldn't check the login", PlaylistStatus.tried(NO_ANSWER, NOW)[0]);
        assertEquals("The server didn't answer.", PlaylistStatus.tried(NO_ANSWER, NOW)[1]);
        assertEquals("What came back isn't a playlist.", PlaylistStatus.tried(failed(PlaylistStatus.NOT_A_PLAYLIST, 0, -1, "", 0), NOW)[1]);
        assertEquals("This subscription has ended", PlaylistStatus.tried(failed(PlaylistStatus.NONE, 0, 1, "Expired", NOW - DAY), NOW)[0]);
        assertEquals("This account has been banned", PlaylistStatus.tried(failed(PlaylistStatus.NONE, 0, 1, "Banned", 0), NOW)[0]);
        assertEquals("This account has been switched off", PlaylistStatus.tried(failed(PlaylistStatus.NONE, 0, 1, "Disabled", 0), NOW)[0]);
    }

    @Test public void anAddressIsShownByItsServerAlone() {
        // An M3U address carries the login in its query: only where it is, never what follows.
        assertEquals("http://lists.example:8080/…", PlaylistStatus.addressShown("http://lists.example:8080/get.php?username=sofa&password=cushion&type=m3u_plus"));
        assertEquals("https://lists.example/…", PlaylistStatus.addressShown("https://lists.example/sofa/cushion/list.m3u"));
        // A name and password before the @ are left out too.
        assertEquals("http://lists.example/…", PlaylistStatus.addressShown("http://sofa:cushion@lists.example"));
        assertEquals("http://lists.example/…", PlaylistStatus.addressShown("http://sofa:cushion@lists.example/tv.m3u"));
        // A server and nothing more is shown whole (an Xtream server's address).
        assertEquals("http://provider.example:8080", PlaylistStatus.addressShown("http://provider.example:8080"));
        assertEquals("http://provider.example:8080", PlaylistStatus.addressShown(" http://provider.example:8080/ "));
        assertEquals("provider.example", PlaylistStatus.addressShown("provider.example"));
        assertEquals("", PlaylistStatus.addressShown(null));
        assertEquals("", PlaylistStatus.addressShown("  "));
        assertTrue(PlaylistStatus.plain("http://provider.example:8080"));
        assertTrue(PlaylistStatus.plain("http://provider.example:8080/"));
        assertTrue(PlaylistStatus.plain(""));
        assertFalse(PlaylistStatus.plain("http://lists.example/get.php?username=sofa&password=cushion"));
        assertFalse(PlaylistStatus.plain("http://sofa:cushion@lists.example"));
        assertFalse(PlaylistStatus.plain("http://lists.example?token=abc"));
        for (String shown : new String[]{PlaylistStatus.addressShown("http://lists.example/get.php?username=sofa&password=cushion"),
                PlaylistStatus.addressShown("http://sofa:cushion@lists.example"), PlaylistStatus.addressShown("http://lists.example?token=cushion")}) {
            assertFalse(shown, shown.contains("sofa") || shown.contains("cushion"));
        }
    }

    @Test public void nothingOfALoginIsInWhatATellingIsKnownBy() {
        PlaylistStatus.Kept k = PlaylistStatus.next(PlaylistStatus.Kept.NONE, failed(PlaylistStatus.NONE, 0, 1, "Banned", NOW - DAY), 0, NOW);
        assertEquals("ended|banned", PlaylistStatus.key(k));
        assertEquals("refused", PlaylistStatus.key(PlaylistStatus.next(PlaylistStatus.Kept.NONE, REFUSED, 0, NOW)));
        assertEquals("unreachable", PlaylistStatus.key(PlaylistStatus.next(PlaylistStatus.Kept.NONE, NO_ANSWER, 0, NOW)));
        assertEquals("", PlaylistStatus.key(PlaylistStatus.next(PlaylistStatus.Kept.NONE, FINE, 0, NOW)));
    }
}
