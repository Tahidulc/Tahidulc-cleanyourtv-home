package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.gathin.homefieldtv.breaks.BreakPlan;
import com.gathin.homefieldtv.breaks.BreakWindows;
import com.gathin.homefieldtv.breaks.Promo;
import com.gathin.homefieldtv.sports.Game;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The break programme's small pure parts: where YouTube's own player is told to stop a clip (its slot, clear of the end
 * screen), a video too short to show; the embed (YouTube's documented address and the app's identity as its origin and
 * the page's address); the stings' words; and what BreakPrep gathers when (half time's set or full time's, the crests and
 * photos tried in turn, each person once).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class BreakProgrammeWordsTest {
    @Test public void theClipsEndWhereThePlayerStopsThem() {
        // length not known: the slot's time from its start
        assertEquals(8 + 40, BreakProgramme.endFor(8, 40_000L, 0f));
        // a long video: the slot's time
        assertEquals(8 + 40, BreakProgramme.endFor(8, 40_000L, 600f));
        // a short one: well before YouTube's end screen (its last 20 s, less of a short one)
        assertEquals(50 - 8, BreakProgramme.endFor(8, 40_000L, 50f));
        assertEquals(8 + 40, BreakProgramme.endFor(8, 40_000L, 60f));
        assertEquals(20, BreakProgramme.spare(300f));
        assertEquals(9, BreakProgramme.spare(60f));
        assertEquals(4, BreakProgramme.spare(10f));
        assertTrue(BreakProgramme.playable(8, 0f));
        assertTrue(BreakProgramme.playable(8, 60f));
        assertFalse("too short to show anything clear of the end screen", BreakProgramme.playable(8, 18f));
        // never before its own start
        assertTrue(BreakProgramme.endFor(8, 40_000L, 9f) > 8);
    }

    @Test public void theEmbedIsYouTubesOwnWithTheAppsIdentity() {
        String origin = ClipPlayer.origin("com.gathin.homefieldtv");
        assertEquals("https://com.gathin.homefieldtv", origin);
        String e = ClipPlayer.embed("Abc_def-123", 8, 48, origin);
        assertTrue(e, e.startsWith("https://www.youtube.com/embed/Abc_def-123?"));
        for (String p : new String[]{"enablejsapi=1", "controls=0", "rel=0", "iv_load_policy=3", "playsinline=1", "start=8", "end=48",
                "origin=https%3A%2F%2Fcom.gathin.homefieldtv"}) {
            assertTrue(p, e.contains(p));
        }
        String page = ClipPlayer.page(origin, "Abc_def-123", 8, 48);
        assertTrue(page.contains("https://www.youtube.com/iframe_api"));
        assertTrue(page.contains("<meta name=\"referrer\" content=\"strict-origin-when-cross-origin\">"));
        assertTrue(page.contains("onError"));
        // nothing of the app's drawn in the page: the player fills it
        assertFalse(page.contains("<img"));
        assertFalse(page.contains("<div"));
        // the player trimmed by its own start and end, never seeked
        assertFalse(page.contains("seekTo"));
        assertFalse(page.contains("mute"));
        assertFalse(page.contains("setVolume"));
        assertTrue(page.contains("startSeconds:s,endSeconds:e"));
        // the errors YouTube gives, in words for the log
        assertTrue(ClipPlayer.error(150).contains("outside YouTube"));
        assertTrue(ClipPlayer.error(153).contains("embed"));
        assertTrue(ClipPlayer.error(ClipPlayer.TOO_SHORT).contains("end screen"));
    }

    @Test public void theStingsWords() {
        assertEquals("The first half", BreakProgramme.statsTitle(BreakWindows.HALF_TIME));
        assertEquals("Full time", BreakProgramme.statsTitle(BreakWindows.FULL_TIME));
        assertEquals("The stats", BreakProgramme.statsTitle(BreakWindows.BUILD_UP));
        BreakPlan plan = new BreakPlan(0L, 3, 90_000L, false);
        plan.backAt(200_000L);
        BreakPlan.Step s = plan.start(0L);
        assertEquals("a sting into highlights, 2.4 s", BreakProgramme.describe(s, 0L));
        assertTrue(BreakProgramme.HINT.endsWith("Back to the channel"));
    }

    @Test public void whatIsGatheredWhen() {
        // before kick-off nothing of the match so far; in the first half and at half time, half time's; then full time's
        assertEquals(-1, BreakPrep.soFar(Game.PRE, 0, false, BreakWindows.NONE));
        assertEquals(Promo.HALF, BreakPrep.soFar(Game.LIVE, 1, false, BreakWindows.NONE));
        assertEquals(Promo.HALF, BreakPrep.soFar(Game.LIVE, 1, true, BreakWindows.NONE));
        assertEquals(Promo.HALF, BreakPrep.soFar(Game.LIVE, 2, false, BreakWindows.HALF_TIME));
        assertEquals(Promo.FULL, BreakPrep.soFar(Game.LIVE, 2, false, BreakWindows.NONE));
        assertEquals(Promo.FULL, BreakPrep.soFar(Game.POST, 2, false, BreakWindows.FULL_TIME));
        assertEquals(-1, BreakPrep.soFar(Game.POST, 2, false, BreakWindows.NONE));
    }

    @Test public void photosAndCrestsTriedInTurnEachPersonOnce() {
        List<String> tries = Arrays.asList("https://photos.example/a.png", "https://photos.example/b.png");
        assertEquals("https://photos.example/b.png", BreakPrep.next(tries, "https://photos.example/a.png"));
        assertEquals("", BreakPrep.next(tries, "https://photos.example/b.png"));
        assertEquals("", BreakPrep.next(null, "x"));
        assertEquals(Collections.emptyList(), BreakPrep.crestTries(""));
        assertEquals(Collections.singletonList("https://crests.example/club.png"), BreakPrep.crestTries("https://crests.example/club.png"));
        // the dark-ground crest of the sports pages first, then its own
        List<String> c = BreakPrep.crestTries("https://a.espncdn.com/i/teamlogos/soccer/500/1.png");
        assertEquals(2, c.size());
        assertTrue(c.get(0).contains("/500-dark/"));
        assertTrue(c.get(1).contains("/500/"));
        Promo.Facts f = new Promo.Facts();
        Promo.Person a = new Promo.Person("Ada Stone", "https://photos.example/ada.png");
        Promo.Person m = new Promo.Person("Cal Moor", "https://photos.example/cal.png");
        f.home.keyMan = a;
        f.home.manager = m;
        f.duels.add(new Promo.Person[]{a, new Promo.Person("Bo Reed", "https://photos.example/bo.png")});
        f.standouts.add(a);
        assertEquals(3, BreakPrep.people(f).size());
        assertTrue(BreakPrep.people(null).isEmpty());
    }
}
