package com.gathin.homefieldtv.breaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * An ad break needs proof from the picture: the hand-over (black and silent) with no logo after it, the logo gone 2.5 s
 * just after a hand-over, or the logo gone 10 s; with no logo to watch, black and silent for a second; none in a
 * programme's first two minutes.
 */
public class BreakProofTest {
    private static final boolean BLACK = true, PICTURE = false;
    private static final int QUIET = BlackWatch.SOUND_QUIET, LOUD = BlackWatch.SOUND_LOUD, NO_LEVEL = BlackWatch.SOUND_UNKNOWN;
    private static final int LOGO = LogoWatch.PRESENT, NO_LOGO = LogoWatch.ABSENT, UNREAD = LogoWatch.UNSURE;
    private static final long WALL = 1_800_000_000_000L, MIN = 60_000L;

    private final List<String> said = new ArrayList<>();
    private final BreakProof proof = new BreakProof(said::add);
    /** Copies are taken of the logo's spot (it is lined up). */
    private boolean spot = true;
    /** The picture's clock (the copies'): where the next stretch starts, the next copy, the last copy of the spot. */
    private long now = 10_000, next = 10_000, logoAt = Long.MIN_VALUE / 4;
    /** When each break and each return was proved. */
    private final List<Long> breaks = new ArrayList<>(), backs = new ArrayList<>();

    {
        proof.spot(true);
    }

    /**
     * ms of the picture, copied as PictureWatch copies it: every half second, every tenth while it is black, the spot with
     * a copy at most every 450 ms. black: the picture black; sound: over a black run (SOUND_*); logo: what the spot's
     * copies say (LogoWatch.judge: a black picture's spot is no logo unless the logo is drawn over the black).
     */
    private void show(long ms, boolean black, int sound, int logo) {
        long end = now + ms;
        while (next < end) {
            long at = next;
            got(proof.whole(black, black ? sound : NO_LEVEL, at), at);
            if (spot && at - logoAt >= 450) {
                logoAt = at;
                got(proof.logo(logo, at), at);
            }
            next = at + (black ? 100 : 500);
        }
        now = end;
    }

    private void picture(long ms, int logo) {
        show(ms, PICTURE, NO_LEVEL, logo);
    }

    private void got(int proved, long at) {
        if (proved == BreakProof.BREAK) breaks.add(at);
        else if (proved == BreakProof.BACK) backs.add(at);
    }

    private void noSpot() {
        spot = false;
        proof.spot(false);
    }

    // ---- the logo gone alone ------------------------------------------------------------------------------------------------

    @Test public void aLogoBlipOfThreeSecondsIsNothing() {
        picture(2_000, LOGO);
        assertTrue(proof.watched());
        assertTrue(said.contains("the channel's logo seen in its spot"));
        // gone at 12.0 s for three seconds (a full-screen graphic): gone 2.5 s, but no hand-over
        picture(3_000, NO_LOGO);
        assertTrue(said.contains("the logo gone 2.5 s, no hand-over just before it: a break only if it stays gone 10 s"));
        picture(5_000, LOGO);
        assertEquals(Collections.emptyList(), breaks);
        assertEquals(Collections.singletonList(16_000L), backs);
        assertEquals("the logo back after 3.0 s, no hand-over: a blip, nothing", proof.words());
    }

    @Test public void theLogoGoneTenSecondsIsABreak() {
        picture(2_000, LOGO);
        picture(12_000, NO_LOGO);
        assertEquals(Collections.singletonList(12_000L + BreakProof.ALONE_MS), breaks);
        assertEquals("the logo gone 10 s, no hand-over: a break", proof.words());
        // once
        picture(5_000, NO_LOGO);
        assertEquals(1, breaks.size());
        // back: the programme
        picture(2_000, LOGO);
        assertEquals(1, backs.size());
        assertEquals("the channel's logo back", proof.words());
    }

    @Test public void tenSecondsNeedTheLogoReadGone() {
        picture(2_000, LOGO);
        picture(9_000, NO_LOGO);
        // copies that can't tell (or a black picture) at ten seconds decide nothing
        picture(2_000, UNREAD);
        show(1_000, BLACK, LOUD, NO_LOGO);
        assertEquals(Collections.emptyList(), breaks);
        picture(1_000, NO_LOGO);
        assertEquals(Collections.singletonList(24_000L), breaks);
    }

    @Test public void theLogoBackBeforeTenSecondsIsNothing() {
        picture(2_000, LOGO);
        picture(9_500, NO_LOGO);
        picture(3_000, LOGO);
        assertEquals(Collections.emptyList(), breaks);
        assertEquals("the logo back after 9.5 s, no hand-over: a blip, nothing", proof.words());
        // gone again at 24.5 s: a copy of it once it is gone (a bright corner) doesn't end the ten seconds
        picture(3_000, NO_LOGO);
        picture(500, LOGO);
        picture(8_000, NO_LOGO);
        assertEquals(Collections.singletonList(34_500L), breaks);
    }

    // ---- the hand-over ------------------------------------------------------------------------------------------------------

    @Test public void blackAndSilentThenNoLogoForTwoSecondsIsABreak() {
        picture(2_000, LOGO);
        // black and silent from 12.0 s, a hand-over at 12.3 s, the picture back at 12.5 s with no logo
        show(500, BLACK, QUIET, NO_LOGO);
        assertTrue(said.contains("black and silent for 300 ms: a hand-over, the logo looked for as the picture comes back"));
        assertEquals(Collections.emptyList(), breaks);
        picture(1_500, NO_LOGO);
        assertEquals(Collections.emptyList(), breaks);
        picture(2_500, NO_LOGO);
        assertEquals(Collections.singletonList(14_500L), breaks);
        assertEquals("black and silent, then no logo for 2 s: a break", proof.words());
        // the logo's 2.5 s that follow are the same absence
        assertTrue(said.contains("the logo gone 2.5 s: the same absence, judged already"));
        assertEquals(1, breaks.size());
    }

    @Test public void blackAndSilentThenTheLogoBackIsAFade() {
        picture(2_000, LOGO);
        show(500, BLACK, QUIET, NO_LOGO);
        picture(15_000, LOGO);
        assertEquals(Collections.emptyList(), breaks);
        assertTrue(said.contains("black and silent, then the logo back: a fade in the programme, nothing"));
        // the logo drawn over the black is there too
        show(500, BLACK, QUIET, LOGO);
        picture(15_000, LOGO);
        assertEquals(Collections.emptyList(), breaks);
    }

    @Test public void aLongFadeToBlackIsNoBreakWhileItIsBlack() {
        picture(2_000, LOGO);
        // three seconds black and silent, the logo faded with the picture: its going isn't read on black
        show(3_000, BLACK, QUIET, NO_LOGO);
        assertEquals(Collections.emptyList(), breaks);
        for (String s : said) assertFalse(s, s.startsWith("the logo gone"));
        picture(5_000, LOGO);
        assertEquals(Collections.emptyList(), breaks);
    }

    @Test public void theLogoOverTheBlackDoesntCountAsBack() {
        picture(2_000, LOGO);
        // the logo still drawn over the hand-over's black, gone as the adverts come
        show(500, BLACK, QUIET, LOGO);
        picture(3_000, NO_LOGO);
        assertEquals(Collections.singletonList(14_500L), breaks);
    }

    @Test public void blackWithNoSoundLevelIsAHandOverAfterLonger() {
        picture(2_000, LOGO);
        show(800, BLACK, NO_LEVEL, NO_LOGO);
        assertTrue(said.contains("black (no sound level to read) for 600 ms: a hand-over, the logo looked for as the picture"
                + " comes back"));
        picture(3_000, NO_LOGO);
        assertEquals(1, breaks.size());
        assertEquals("black (no sound level to read), then no logo for 2 s: a break", proof.words());
    }

    @Test public void blackWithTheSoundGoingOnIsNoHandOver() {
        picture(2_000, LOGO);
        show(1_000, BLACK, LOUD, NO_LOGO);
        picture(4_000, NO_LOGO);
        assertEquals(Collections.emptyList(), breaks);
        for (String s : said) assertFalse(s, s.contains(": a hand-over"));
    }

    @Test public void theLogoGoneJustAfterAHandOverIsABreak() {
        picture(2_000, LOGO);
        show(500, BLACK, QUIET, NO_LOGO);
        // the logo there as the picture comes back (a fade, by itself), gone a second later: gone 2.5 s at 16.0 s
        picture(1_000, LOGO);
        picture(4_000, NO_LOGO);
        assertEquals(Collections.singletonList(16_000L), breaks);
        assertEquals("the logo gone 2.5 s, black and silent 1.0 s before it went: a break", proof.words());
    }

    @Test public void aHandOverLongerBeforeTheLogoWentNeedsTheTenSeconds() {
        picture(2_000, LOGO);
        show(500, BLACK, QUIET, NO_LOGO);
        // back at 12.5 s with the logo, gone at 16.5 s: four seconds after the hand-over
        picture(4_000, LOGO);
        picture(5_000, NO_LOGO);
        assertEquals(Collections.emptyList(), breaks);
        picture(6_000, NO_LOGO);
        assertEquals(Collections.singletonList(26_500L), breaks);
        assertEquals("the logo gone 10 s, no hand-over: a break", proof.words());
    }

    @Test public void aHandOverWhileTheLogoIsGoneProvesItSooner() {
        picture(2_000, LOGO);
        // gone at 12.0 s (gone 2.5 s at 14.5 s, waiting for ten), then black and silent at 15.0 s
        picture(3_000, NO_LOGO);
        show(500, BLACK, QUIET, NO_LOGO);
        picture(3_000, NO_LOGO);
        assertEquals(Collections.singletonList(17_500L), breaks);
        assertEquals("black and silent, then no logo for 2 s: a break", proof.words());
        // and not again at ten seconds
        picture(10_000, NO_LOGO);
        assertEquals(1, breaks.size());
    }

    @Test public void theLogoUnreadAfterAHandOverIsNothing() {
        picture(2_000, LOGO);
        show(500, BLACK, QUIET, NO_LOGO);
        picture(5_000, UNREAD);
        assertTrue(said.contains("black and silent, then the logo not read clearly: nothing"));
        picture(3_000, NO_LOGO);
        assertEquals(Collections.emptyList(), breaks);
    }

    // ---- no logo to watch ---------------------------------------------------------------------------------------------------

    @Test public void withNoSpotBlackAndSilentMustLastASecond() {
        noSpot();
        picture(2_000, NO_LOGO);
        assertFalse(proof.watched());
        assertEquals(BreakProof.BARE_QUIET_MS, proof.quietMs());
        // half a second: nothing
        show(500, BLACK, QUIET, NO_LOGO);
        picture(2_000, NO_LOGO);
        assertEquals(Collections.emptyList(), breaks);
        // a second: a break (black from 14.5 s)
        show(1_100, BLACK, QUIET, NO_LOGO);
        assertEquals(Collections.singletonList(15_500L), breaks);
        assertEquals("black and silent for 1.0 s, no logo to watch: a break", proof.words());
    }

    @Test public void withNoSpotBlackWithNoSoundLevelMustLastOneAndAHalf() {
        noSpot();
        picture(2_000, NO_LOGO);
        show(1_200, BLACK, NO_LEVEL, NO_LOGO);
        picture(2_000, NO_LOGO);
        assertEquals(Collections.emptyList(), breaks);
        show(1_600, BLACK, NO_LEVEL, NO_LOGO);
        assertEquals(1, breaks.size());
        assertEquals("black for 1.5 s (no sound level to read), no logo to watch: a break", proof.words());
    }

    @Test public void aSpotWhoseLogoIsntSeenIsNoLogoToWatch() {
        picture(3_000, NO_LOGO);
        assertFalse(proof.watched());
        show(500, BLACK, QUIET, NO_LOGO);
        picture(2_000, NO_LOGO);
        assertEquals(Collections.emptyList(), breaks);
        show(1_100, BLACK, QUIET, NO_LOGO);
        assertEquals(1, breaks.size());
        // once it is seen, a hand-over's lengths and the quiet run's
        picture(2_000, LOGO);
        assertTrue(proof.watched());
        assertEquals(BreakProof.QUIET_MS, proof.quietMs());
    }

    // ---- a programme's first two minutes ------------------------------------------------------------------------------------

    @Test public void notInAProgrammesFirstTwoMinutes() {
        // a programme began 30 s ago on the picture by the guide: its titles run without the logo
        proof.programme(WALL - 30_000, WALL, now);
        assertTrue(said.contains("a programme began 30.0 s ago by the guide: no break from the picture in its first two"
                + " minutes"));
        picture(2_000, LOGO);
        picture(12_000, NO_LOGO);
        assertEquals(Collections.emptyList(), breaks);
        assertTrue(said.contains("the logo gone 10 s, no hand-over: a break, but a programme began under two minutes ago"
                + " (its titles often run without the logo): nothing"));
        show(500, BLACK, QUIET, NO_LOGO);
        picture(3_000, NO_LOGO);
        assertEquals(Collections.emptyList(), breaks);
        // a programme three minutes in: the same signs are a break
        picture(3_000, LOGO);
        proof.programme(WALL - 3 * MIN, WALL, now);
        show(500, BLACK, QUIET, NO_LOGO);
        picture(3_000, NO_LOGO);
        assertEquals(1, breaks.size());
    }

    @Test public void theTitlesEndTwoMinutesIn() {
        // began 1:50 ago: ten seconds of titles left (until 20.0 s)
        proof.programme(WALL - 110_000, WALL, now);
        picture(2_000, LOGO);
        show(500, BLACK, QUIET, NO_LOGO);
        picture(3_000, NO_LOGO);
        assertEquals(Collections.emptyList(), breaks);
        picture(3_000, LOGO);
        show(500, BLACK, QUIET, NO_LOGO);
        picture(3_000, NO_LOGO);
        assertEquals(Collections.singletonList(21_000L), breaks);
    }

    @Test public void noGuideNoTitles() {
        proof.programme(-1, WALL, now);
        assertTrue(said.contains("no programme on the channel by the guide: a programme's first two minutes can't be told"));
        picture(2_000, LOGO);
        picture(12_000, NO_LOGO);
        assertEquals(1, breaks.size());
    }

    // ---- afresh -------------------------------------------------------------------------------------------------------------

    @Test public void resetForgetsTheLogo() {
        picture(2_000, LOGO);
        proof.programme(WALL - 30_000, WALL, now);
        proof.reset();
        assertFalse(proof.watched());
        assertEquals(-1, proof.blackSince());
        // the spot told again, its logo seen again
        proof.spot(true);
        picture(2_000, LOGO);
        assertTrue(proof.watched());
        // the programme too is told afresh
        picture(12_000, NO_LOGO);
        assertEquals(1, breaks.size());
    }

    @Test public void theSpotLostIsNoLogoToWatch() {
        picture(2_000, LOGO);
        assertTrue(proof.watched());
        noSpot();
        assertFalse(proof.watched());
        proof.spot(true);
        assertFalse(proof.watched());
    }
}
