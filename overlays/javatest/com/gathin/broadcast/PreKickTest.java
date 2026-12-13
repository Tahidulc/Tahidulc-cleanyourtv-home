package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Before kick-off: the countdown's words, following the picture, KICK-OFF at nought, a late kick-off, the choices. */
public class PreKickTest {
    private static final long KO = 1_800_000_000_000L;

    @Test public void countsMinutesAndSeconds() {
        assertEquals("12:34", PreKick.count(12 * 60_000L + 34_000L));
        assertEquals("0:05", PreKick.count(5_000L));
        assertEquals("59:59", PreKick.count(59 * 60_000L + 59_000L));
        // rounded up: a part of a second still to go reads as that second
        assertEquals("0:01", PreKick.count(1L));
        assertEquals("10:00", PreKick.count(9 * 60_000L + 59_500L));
    }

    @Test public void countsHoursAndMinutesPastAnHour() {
        assertEquals("1:00 h", PreKick.count(60 * 60_000L));
        assertEquals("1:45 h", PreKick.count(105 * 60_000L));
        assertEquals("1:45 h", PreKick.count(104 * 60_000L + 30_000L));
        assertEquals("3:00 h", PreKick.count(3 * 3_600_000L));
    }

    @Test public void zeroAndPastNeverNegative() {
        assertEquals("0:00", PreKick.count(0));
        assertEquals("0:00", PreKick.count(-90_000L));
    }

    @Test public void countsDownAsThePictureGoes() {
        PreKick.Run run = new PreKick.Run();
        long now = KO - 10 * 60_000L;
        PreKick.Shown s = run.at("g", KO, now, false, false, now);
        assertEquals(PreKick.COUNT, s.phase);
        assertEquals(PreKick.IN, s.label);
        assertEquals("10:00", s.clock);
        // the stream 40 s behind: 40 s more to go on it
        s = run.at("g", KO, now - 40_000L, false, false, now);
        assertEquals("10:40", s.clock);
    }

    @Test public void kickOffPulsesAtNoughtThenTheBoard() {
        PreKick.Run run = new PreKick.Run();
        run.at("g", KO, KO - 3_000L, false, false, KO - 3_000L);
        PreKick.Shown s = run.at("g", KO, KO, false, false, KO);
        assertEquals(PreKick.KICKOFF, s.phase);
        assertEquals(PreKick.KICK, s.clock);
        assertEquals("", s.label);
        assertTrue(s.pulseFrom > 0);
        // the match on the picture: KICK-OFF for the rest of its few seconds, then the normal board
        s = run.at("g", KO, KO + 2_000L, true, true, KO + 2_000L);
        assertEquals(PreKick.KICKOFF, s.phase);
        s = run.at("g", KO, KO + PreKick.PULSE_MS + 1, true, true, KO + PreKick.PULSE_MS + 1);
        assertEquals(PreKick.NONE, s.phase);
        assertFalse(s.on());
    }

    @Test public void streamBehindKeepsKickOffNeverJumpsAhead() {
        PreKick.Run run = new PreKick.Run();
        long behind = 60_000L;
        // the scores have it under way, the picture a minute behind: still counting on the picture
        PreKick.Shown s = run.at("g", KO, KO + 20_000L - behind, false, true, KO + 20_000L);
        assertEquals(PreKick.COUNT, s.phase);
        assertEquals("0:40", s.clock);
        // the picture at nought, the match not on it yet: KICK-OFF pulsing (never the match clock, never SOON)
        for (long t = KO + behind; t < KO + behind + 30_000L; t += 5_000L) {
            s = run.at("g", KO, t - behind, false, true, t);
            assertEquals(PreKick.KICKOFF, s.phase);
        }
    }

    @Test public void lateKickOffSaysSoon() {
        PreKick.Run run = new PreKick.Run();
        run.at("g", KO, KO - 1_000L, false, false, KO - 1_000L);
        run.at("g", KO, KO, false, false, KO);
        PreKick.Shown s = run.at("g", KO, KO + 6 * 60_000L, false, false, KO + 6 * 60_000L);
        assertEquals(PreKick.LATE, s.phase);
        assertEquals(PreKick.KICK, s.label);
        assertEquals(PreKick.SOON, s.clock);
        // under way at last: its own few seconds of KICK-OFF
        long t = KO + 7 * 60_000L;
        s = run.at("g", KO, t, false, true, t);
        assertEquals(PreKick.KICKOFF, s.phase);
        s = run.at("g", KO, t + 1_000L, true, true, t + 1_000L);
        assertEquals(PreKick.KICKOFF, s.phase);
        s = run.at("g", KO, t + PreKick.PULSE_MS + 1_000L, true, true, t + PreKick.PULSE_MS + 1_000L);
        assertEquals(PreKick.NONE, s.phase);
    }

    @Test public void aGameFirstSeenUnderWayShowsNoKickOff() {
        PreKick.Run run = new PreKick.Run();
        assertEquals(PreKick.NONE, run.at("g", KO, KO + 600_000L, true, true, KO + 600_000L).phase);
        // another game starts afresh
        assertEquals(PreKick.COUNT, run.at("h", KO + 3_600_000L, KO, false, false, KO).phase);
    }

    @Test public void noKickOffTimeNoCountdown() {
        assertEquals(PreKick.NONE, new PreKick.Run().at("g", 0, KO, false, false, KO).phase);
    }

    @Test public void pulseIsGentle() {
        assertEquals(1f, PreKick.pulse(0), 1e-4);
        assertEquals(0.55f, PreKick.pulse(PreKick.BEAT_MS / 2), 1e-3);
        for (long t = 0; t < 5_000; t += 50) {
            float p = PreKick.pulse(t);
            assertTrue(p >= 0.549f && p <= 1.0001f);
        }
    }

    @Test public void theChoices() {
        assertEquals(PreKick.FACTS, PreKick.of(null));
        assertEquals(PreKick.FACTS, PreKick.of("nonsense"));
        assertEquals(PreKick.COUNTDOWN, PreKick.of("countdown"));
        assertEquals(PreKick.TIME, PreKick.of("time"));
        assertTrue(PreKick.counts(PreKick.FACTS));
        assertTrue(PreKick.counts(PreKick.COUNTDOWN));
        assertFalse(PreKick.counts(PreKick.TIME));
        assertTrue(PreKick.strip(PreKick.FACTS));
        assertFalse(PreKick.strip(PreKick.COUNTDOWN));
        assertFalse(PreKick.strip(PreKick.TIME));
        assertEquals(PreKick.COUNTDOWN, PreKick.step(PreKick.FACTS, 1));
        assertEquals(PreKick.TIME, PreKick.step(PreKick.FACTS, -1));
        assertEquals(PreKick.FACTS, PreKick.step(PreKick.TIME, 1));
        assertEquals("Countdown + facts", PreKick.words(PreKick.FACTS));
        assertEquals("Countdown only", PreKick.words(PreKick.COUNTDOWN));
        assertEquals("Kick-off time", PreKick.words(PreKick.TIME));
    }
}
