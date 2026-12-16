package com.gathin.homefieldtv.breaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The look-ahead's proof, from what the reader makes of each segment before it shows (its sound's silent stretches,
 * then its keyframes: black or not, the logo's spot measured), all on the player's clock: BreakProof's rules, with a
 * black keyframe inside a silent stretch as the hand-over. A logo that comes back is nothing; a break found ahead is
 * where its black began, so its intro can end as it shows; the programme back after it is where its silence ended.
 */
public class AheadProofTest {
    /** The logo's spot measured (LogoWatch.measures): the logo there, not there, and a black picture's. */
    private static final float[] LOGO = {200f, 20f, 50f, 5f}, NO_LOGO = {50f, 5f, 50f, 5f}, DARK = {16f, 0f, 16f, 0f};
    /** The reader's keyframes a second apart; its segments 6 s long. */
    private static final long KEY = 1_000L, SEG = 6_000L;
    private static final long WALL = 1_800_000_000_000L;

    private final List<String> said = new ArrayList<>();
    private final AheadProof proof = new AheadProof(said::add);
    /** When each break and each return was proved (the reading's time). */
    private final List<Long> breaks = new ArrayList<>(), backs = new ArrayList<>();

    {
        proof.spot(true);
    }

    private void got(int proved, long at) {
        if (proved == AheadProof.BREAK) breaks.add(at);
        else if (proved == AheadProof.BACK) backs.add(at);
    }

    /** A segment's sound from..to: its silent stretches {from, to...} (none: loud all through). */
    private void sound(long from, long to, long... quiet) {
        got(proof.sound(from, to, quiet), from);
    }

    /** A segment's sound whose level couldn't be read. */
    private void deaf(long from, long to) {
        got(proof.sound(from, to, null), from);
    }

    private void key(long t, boolean black, float[] spot) {
        got(proof.frame(t, black, spot), t);
    }

    /** Keyframes from..to, a second apart, none black, the spot as given. */
    private void keys(long from, long to, float[] spot) {
        for (long t = from; t < to; t += KEY) key(t, false, spot);
    }

    /** Segments from..to, loud, their keyframes showing the spot as given. */
    private void segments(long from, long to, float[] spot) {
        for (long t = from; t < to; t += SEG) {
            sound(t, t + SEG);
            keys(t, t + SEG, spot);
        }
    }

    /** The programme with its logo, from..to. */
    private void programme(long from, long to) {
        segments(from, to, LOGO);
    }

    // ---- the hand-over --------------------------------------------------------------------------------------------------

    @Test public void theLogoIsWatchedOnceSeenInItsSpot() {
        assertFalse(proof.watched());
        programme(0, 6_000);
        assertTrue(proof.watched());
        assertTrue(said.contains("the channel's logo seen in its spot"));
    }

    @Test public void blackAndSilentThenNoLogoIsABreakFromItsBlack() {
        programme(0, 12_000);
        // the sound silent 0.7 s as the segment begins, its first keyframe black; no logo after it
        sound(12_000, 18_000, 12_000, 12_700);
        key(12_000, true, DARK);
        assertTrue(said.contains("a black keyframe in 700 ms of silence: a hand-over, the logo looked for as the picture"
                + " comes back"));
        keys(13_000, 18_000, NO_LOGO);
        // the third keyframe with no logo, 2 s after the picture came back
        assertEquals(Collections.singletonList(15_000L), breaks);
        assertEquals(12_000, proof.breakAt());
        assertEquals("black and silent, then no logo for 2 s: a break", proof.words());
        // the logo's 2.5 s that follow are the same absence: one break
        segments(18_000, 60_000, NO_LOGO);
        assertEquals(1, breaks.size());
        assertTrue(said.contains("the logo gone 2.5 s: the same absence, judged already"));
    }

    @Test public void blackAndSilentThenTheLogoBackIsAFadeNothing() {
        programme(0, 12_000);
        sound(12_000, 18_000, 12_000, 12_700);
        key(12_000, true, DARK);
        keys(13_000, 18_000, LOGO);
        programme(18_000, 60_000);
        assertEquals(Collections.emptyList(), breaks);
        assertEquals(Collections.emptyList(), backs);
        assertTrue(said.contains("black and silent, then the logo back: a fade in the programme, nothing"));
        assertEquals(-1, proof.breakAt());
    }

    @Test public void aBlackKeyframeWithTheSoundGoingOnIsNoHandOver() {
        programme(0, 12_000);
        sound(12_000, 18_000);
        key(12_000, true, DARK);
        keys(13_000, 18_000, NO_LOGO);
        segments(18_000, 21_000, LOGO);
        assertEquals(Collections.emptyList(), breaks);
        // nor too short a silence
        sound(24_000, 30_000, 24_000, 24_200);
        key(24_000, true, DARK);
        keys(25_000, 30_000, NO_LOGO);
        assertEquals(Collections.emptyList(), breaks);
    }

    @Test public void aSilenceRunningIntoTheNextSegmentIsJoined() {
        programme(0, 12_000);
        // 0.2 s of silence at the segment's end, its last keyframe black: judged with the next segment's sound
        sound(12_000, 18_000, 17_800, 18_000);
        key(17_900, true, DARK);
        assertEquals(Collections.emptyList(), breaks);
        sound(18_000, 24_000, 18_000, 18_300);
        assertTrue(said.contains("a black keyframe in 500 ms of silence: a hand-over, the logo looked for as the picture"
                + " comes back"));
        keys(18_900, 24_000, NO_LOGO);
        assertEquals(Collections.singletonList(20_900L), breaks);
        assertEquals(17_800, proof.breakAt());
    }

    @Test public void theLogoGone25SecondsJustAfterAHandOverIsABreak() {
        programme(0, 12_000);
        // the hand-over, the logo there a moment as the picture comes back, then gone
        sound(12_000, 18_000, 12_000, 12_700);
        key(12_000, true, DARK);
        key(13_000, false, LOGO);
        keys(14_000, 18_000, NO_LOGO);
        sound(18_000, 24_000);
        keys(18_000, 24_000, NO_LOGO);
        // gone 2.5 s (its fourth copy, at 17 s), a second after the hand-over: a break from the hand-over's black
        assertEquals(Collections.singletonList(17_000L), breaks);
        assertEquals(12_000, proof.breakAt());
        assertEquals("the logo gone 2.5 s, black and silent 1.0 s before it went: a break", proof.words());
    }

    // ---- the logo alone -------------------------------------------------------------------------------------------------

    @Test public void aLogoBlipOfThreeSecondsIsNothing() {
        programme(0, 12_000);
        sound(12_000, 18_000);
        keys(12_000, 15_000, NO_LOGO);
        keys(15_000, 18_000, LOGO);
        programme(18_000, 60_000);
        assertEquals(Collections.emptyList(), breaks);
        assertEquals(Collections.emptyList(), backs);
    }

    @Test public void theLogoBackAfterAnAbsenceThatProvedNothingIsABlip() {
        programme(0, 12_000);
        // gone 4 s: gone 2.5 s with no hand-over, so a break only after 10 s; back first
        sound(12_000, 18_000);
        keys(12_000, 16_000, NO_LOGO);
        keys(16_000, 18_000, LOGO);
        programme(18_000, 30_000);
        assertTrue(said.contains("the logo gone 2.5 s, no hand-over just before it: a break only if it stays gone 10 s"));
        assertTrue(said.contains("the logo back after 4.0 s, no hand-over: a blip, nothing"));
        assertEquals(Collections.emptyList(), breaks);
        // not the programme back after a break
        assertEquals(Collections.emptyList(), backs);
        assertEquals(-1, proof.backAt());
    }

    @Test public void theLogoGoneTenSecondsIsABreakFromItsGoing() {
        programme(0, 12_000);
        segments(12_000, 30_000, NO_LOGO);
        assertEquals(Collections.singletonList(12_000L + BreakProof.ALONE_MS), breaks);
        assertEquals(12_000, proof.breakAt());
        assertEquals("the logo gone 10 s, no hand-over: a break", proof.words());
    }

    // ---- the programme back -----------------------------------------------------------------------------------------------

    @Test public void theProgrammeBackIsWhereItsSilenceEnded() {
        programme(0, 12_000);
        sound(12_000, 18_000, 12_000, 12_700);
        key(12_000, true, DARK);
        keys(13_000, 18_000, NO_LOGO);
        // three minutes of ads, then the hand-over back: silent 192.0 to 192.6 s, the programme and its logo after it
        segments(18_000, 192_000, NO_LOGO);
        assertEquals(1, breaks.size());
        sound(192_000, 198_000, 192_000, 192_600);
        key(192_000, true, DARK);
        keys(193_000, 198_000, LOGO);
        assertTrue(said.contains("black and silent, then the logo back: the programme back"));
        assertEquals(Collections.singletonList(195_000L), backs);
        assertEquals(192_600, proof.backAt());
        assertEquals("the channel's logo back", proof.words());
        // the next break is a new one
        programme(198_000, 300_000);
        sound(300_000, 306_000, 300_000, 300_500);
        key(300_000, true, DARK);
        keys(301_000, 306_000, NO_LOGO);
        assertEquals(2, breaks.size());
        assertEquals(300_000, proof.breakAt());
    }

    @Test public void theProgrammeBackWithNoHandOverIsItsLogosFirstKeyframe() {
        programme(0, 12_000);
        segments(12_000, 120_000, NO_LOGO);
        assertEquals(1, breaks.size());
        programme(120_000, 126_000);
        assertEquals(Collections.singletonList(122_000L), backs);
        assertEquals(120_000, proof.backAt());
    }

    // ---- with no logo to watch ------------------------------------------------------------------------------------------

    @Test public void noSpotBlackAndSilentHalfASecondIsNothingASecondIsABreak() {
        proof.spot(false);
        sound(0, 6_000);
        keys(0, 6_000, null);
        sound(6_000, 12_000, 8_000, 8_500);
        key(8_000, true, null);
        keys(9_000, 12_000, null);
        assertEquals(Collections.emptyList(), breaks);
        sound(12_000, 18_000, 14_000, 15_000);
        key(14_000, true, null);
        assertEquals(Collections.singletonList(14_000L), breaks);
        assertEquals(14_000, proof.breakAt());
        assertEquals("a black keyframe in 1.0 s of silence, no logo to watch: a break", proof.words());
    }

    @Test public void noSoundLevelTheKeyframesTimeTheBlack() {
        proof.spot(false);
        deaf(0, 6_000);
        keys(0, 6_000, null);
        // black a second (two keyframes): not yet
        deaf(6_000, 12_000);
        key(6_000, true, null);
        key(7_000, true, null);
        keys(8_000, 12_000, null);
        assertEquals(Collections.emptyList(), breaks);
        // black two seconds (three keyframes): 1.5 s and more
        deaf(12_000, 18_000);
        key(12_000, true, null);
        key(13_000, true, null);
        key(14_000, true, null);
        assertEquals(Collections.singletonList(14_000L), breaks);
        assertEquals(12_000, proof.breakAt());
        assertEquals("black for 2.0 s (no sound level to read), no logo to watch: a break", proof.words());
    }

    // ---- a programme's titles, gaps ---------------------------------------------------------------------------------------

    @Test public void nothingInAProgrammesFirstTwoMinutes() {
        programme(0, 12_000);
        // the guide's programme began 30 s before the picture's moment of these readings
        proof.programme(WALL, WALL + 30_000, 12_000);
        sound(12_000, 18_000, 12_000, 12_700);
        key(12_000, true, DARK);
        keys(13_000, 18_000, NO_LOGO);
        assertEquals(Collections.emptyList(), breaks);
        assertTrue(said.contains("black and silent, then no logo for 2 s: a break, but a programme began under two minutes"
                + " ago (its titles often run without the logo): nothing"));
        // past its first two minutes: a hand-over then no logo is a break again
        programme(18_000, 120_000);
        proof.programme(WALL, WALL + 138_000, 120_000);
        sound(120_000, 126_000, 120_000, 120_700);
        key(120_000, true, DARK);
        keys(121_000, 126_000, NO_LOGO);
        assertEquals(Collections.singletonList(123_000L), breaks);
    }

    @Test public void aGapStartsTheProofAgainKeepingTheSpot() {
        programme(0, 12_000);
        sound(12_000, 18_000, 12_000, 12_700);
        key(12_000, true, DARK);
        proof.gap();
        assertFalse(proof.watched());
        // after the gap the logo must be seen again, and the hand-over before it is forgotten
        segments(30_000, 36_000, NO_LOGO);
        assertEquals(Collections.emptyList(), breaks);
        programme(36_000, 42_000);
        assertTrue(proof.watched());
        // a keyframe from before the last one read is let by
        assertEquals(AheadProof.NOTHING, proof.frame(20_000, true, DARK));
    }

    // ---- on the screen's clock ------------------------------------------------------------------------------------------

    @Test public void aBreakReadAheadIsTimedSoItsIntroEndsAsItShows() {
        // the playlist: 6 s segments from 120 s on the player's clock, read as they load (their times from their own first)
        LookAhead.Segments playlist = new LookAhead.Segments();
        for (int i = 0; i < 10; i++) playlist.put("seg-" + i, 120_000L + i * SEG, SEG);
        for (int i = 0; i < 3; i++) {
            long at = playlist.at("seg-" + i);
            sound(at, at + SEG);
            keys(at, at + SEG, LOGO);
        }
        // seg-3: the hand-over at its start, then no logo
        long at = playlist.at("seg-3");
        assertEquals(138_000, at);
        sound(at, at + SEG, at, at + 700);
        key(at, true, DARK);
        keys(at + KEY, at + SEG, NO_LOGO);
        assertEquals(1, breaks.size());
        assertEquals(138_000, proof.breakAt());
        // read with the picture at 121 s: the break shows 17 s from now, its intro 10.6 s before that
        long now = WALL, show = LookAhead.wallAt(proof.breakAt(), 121_000, now);
        assertEquals(now + 17_000, show);
        long intro = LookAhead.introAt(show, now, 10_000, 600, 500);
        assertEquals(now + 6_400, intro);
        assertEquals(show, intro + 600 + 10_000);
        // read later (the picture at 130 s): too late for the whole intro, left to the picture's own watch
        assertEquals(-1, LookAhead.introAt(LookAhead.wallAt(proof.breakAt(), 130_000, now), now, 10_000, 600, 500));
    }
}
