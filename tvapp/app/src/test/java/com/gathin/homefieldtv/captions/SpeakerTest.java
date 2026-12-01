package com.gathin.homefieldtv.captions;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

/** Telling speakers apart and giving each a colour: on made-up voice features and on made-up voices. */
public class SpeakerTest {
    /** A voice: its pitch (octaves above 100 Hz) and a spectrum shape, as the features give them. */
    private static VoiceFeatures.Mean voice(double pitch, double tilt, int n) {
        float[] v = new float[VoiceFeatures.DIM];
        v[0] = (float) pitch;
        for (int i = 1; i < VoiceFeatures.DIM; i++) v[i] = (float) (tilt * (i - 4.5));
        return new VoiceFeatures.Mean(v, n);
    }

    @Test public void aChangeOfVoiceIsAChangeOfSpeaker() {
        SpeakerTracker t = new SpeakerTracker();
        double low = Math.log(120 / 100.0) / Math.log(2), high = Math.log(220 / 100.0) / Math.log(2);
        assertEquals(0, t.assign(voice(low, -1.5, 12), 0));
        assertEquals(0, t.assign(voice(low + 0.1, -1.4, 10), 600));
        assertEquals(1, t.assign(voice(high, -0.5, 14), 900));
        assertEquals(1, t.assign(voice(high - 0.08, -0.6, 9), 200));
        // The first voice again after the second: the same speaker, not a third.
        assertEquals(0, t.assign(voice(low - 0.05, -1.6, 11), 700));
        assertEquals(2, t.count());
        assertEquals(0, t.last());
    }

    @Test public void thePitchOfOneVoiceVariesWithoutMakingAnotherSpeaker() {
        SpeakerTracker t = new SpeakerTracker();
        Random r = new Random(3);
        t.assign(voice(0.3, -1.0, 10), 0);
        for (int i = 0; i < 40; i++) {
            assertEquals("stretch " + i, 0, t.assign(voice(0.3 + (r.nextDouble() - 0.5) * 0.24, -1.0 + (r.nextDouble() - 0.5), 8), 500 + r.nextInt(500)));
        }
        assertEquals(1, t.count());
    }

    @Test public void aPauseMakesAChangeLikelier() {
        // A voice a little over the usual spread from the first: the same speaker in the middle of a run of talk,
        // another after a long pause.
        double apart = SpeakerTracker.PITCH_UNIT * 1.05;
        SpeakerTracker run = new SpeakerTracker();
        run.assign(voice(0.5, -1, 12), 0);
        assertEquals(0, run.assign(voice(0.5 + apart, -1, 12), 100));
        SpeakerTracker pause = new SpeakerTracker();
        pause.assign(voice(0.5, -1, 12), 0);
        assertEquals(1, pause.assign(voice(0.5 + apart, -1, 12), 2_000));
    }

    @Test public void tooLittleVoiceKeepsTheLastSpeakerAndNothingIsLearnt() {
        SpeakerTracker t = new SpeakerTracker();
        assertEquals(0, t.assign(null, 0));
        t.assign(voice(0.3, -1, 12), 0);
        t.assign(voice(1.2, 0, 12), 1_000);
        assertEquals(1, t.last());
        assertEquals(1, t.assign(voice(0.3, -1, 2), 1_000));
        assertEquals(1, t.assign(null, 1_000));
        // Looking is not learning.
        assertEquals(0, t.peek(voice(0.3, -1, 12), 1_000));
        assertEquals(1, t.last());
        assertEquals(2, t.count());
    }

    @Test public void thereAreNeverMoreThanFourSpeakers() {
        SpeakerTracker t = new SpeakerTracker();
        for (int i = 0; i < 8; i++) {
            int who = t.assign(voice(i * 0.6, -2 + i * 0.5, 12), 2_000);
            assertTrue(who >= 0 && who < SpeakerTracker.MAX);
        }
        assertEquals(SpeakerTracker.MAX, t.count());
        t.clear();
        assertEquals(0, t.count());
        assertEquals(-1, t.last());
    }

    // ---- made-up voices -------------------------------------------------------------------------------------------

    /** A tenth of a second of a voice at f0, its harmonics falling away by the given power. */
    private static short[] speech(double f0, double power, int offset) {
        short[] s = new short[Pcm.CHUNK];
        double norm = 0;
        for (int h = 1; h * f0 < 4_000; h++) norm += 1 / Math.pow(h, power);
        for (int i = 0; i < s.length; i++) {
            double v = 0;
            for (int h = 1; h * f0 < 4_000; h++) v += Math.sin(2 * Math.PI * h * f0 * (i + offset) / Pcm.RATE) / Math.pow(h, power);
            s[i] = (short) Math.round(9_000 * v / norm);
        }
        return s;
    }

    @Test public void pitchIsFoundInAVoice() {
        for (double f0 : new double[]{95, 120, 165, 220, 310}) {
            double got = VoiceFeatures.pitch(speech(f0, 1.0, 0), Pcm.CHUNK);
            assertEquals("f0 " + f0, f0, got, f0 * 0.04);
        }
        java.util.Random r = new java.util.Random(11);
        short[] noise = new short[Pcm.CHUNK];
        for (int i = 0; i < noise.length; i++) noise[i] = (short) (r.nextGaussian() * 3_000);
        assertEquals(0, VoiceFeatures.pitch(noise, noise.length), 0);
        assertNull(new VoiceFeatures().push(new short[Pcm.CHUNK], Pcm.CHUNK));
    }

    @Test public void twoMadeUpVoicesAreToldApart() {
        VoiceFeatures vf = new VoiceFeatures();
        VoiceFeatures.Log log = new VoiceFeatures.Log();
        SpeakerTracker t = new SpeakerTracker();
        // Four stretches of a second: a deep voice, a higher one with a brighter sound, the deep one, the higher one.
        double[][] who = {{110, 1.4}, {210, 0.8}, {112, 1.4}, {205, 0.8}};
        int[] got = new int[4];
        int chunk = 0;
        for (int k = 0; k < who.length; k++) {
            int from = chunk;
            for (int i = 0; i < 10; i++, chunk++) log.add(vf.push(speech(who[k][0] * (1 + 0.01 * (i % 3)), who[k][1], chunk * Pcm.CHUNK), Pcm.CHUNK));
            VoiceFeatures.Mean m = log.mean(from, chunk - 1);
            assertNotNull("stretch " + k, m);
            assertTrue(m.n >= 8);
            got[k] = t.assign(m, 1_000);
        }
        assertEquals(0, got[0]);
        assertEquals(1, got[1]);
        assertEquals(0, got[2]);
        assertEquals(1, got[3]);
    }

    // ---- colours --------------------------------------------------------------------------------------------------

    @Test public void eachSpeakerHasABroadcastColour() {
        assertEquals(0xFFFFFFFF, SpeakerColours.colour(0, false));
        assertEquals(SpeakerColours.YELLOW, SpeakerColours.colour(1, false));
        assertEquals(SpeakerColours.CYAN, SpeakerColours.colour(2, false));
        assertEquals(SpeakerColours.GREEN, SpeakerColours.colour(3, false));
        Set<Integer> all = new HashSet<>();
        for (int i = 0; i < SpeakerTracker.MAX; i++) all.add(SpeakerColours.colour(i, false));
        assertEquals(4, all.size());
        // A yellow look: the first speaker keeps yellow, and white is the one that moves.
        assertEquals(SpeakerColours.YELLOW, SpeakerColours.colour(0, true));
        assertEquals(SpeakerColours.WHITE, SpeakerColours.colour(1, true));
        Set<Integer> yellow = new HashSet<>();
        for (int i = 0; i < SpeakerTracker.MAX; i++) yellow.add(SpeakerColours.colour(i, true));
        assertEquals(4, yellow.size());
        // The same speaker, the same colour, however often asked.
        assertEquals(SpeakerColours.colour(2, false), SpeakerColours.colour(2, false));
        assertEquals(SpeakerColours.colour(1, false), SpeakerColours.colour(5, false));
    }
}
