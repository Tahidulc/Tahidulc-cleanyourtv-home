package com.gathin.tvhomephone.captions;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

/** Telling speakers apart and giving each a colour: on made-up voices (pulses through formants), music and noise. */
public class SpeakerTest {
    /** {pitch in Hz, vocal tract scale, brightness}: a man, a woman, and one between. */
    private static final double[][] WHO = {{110, 1.0, 0.5}, {205, 1.17, 0.7}, {150, 1.08, 0.35}, {125, 1.2, 0.8},
            {260, 1.25, 0.6}, {95, 0.92, 0.3}};

    /** A conversation run through the features and the tracker: who talked in each turn, and what was made of it. */
    private static final class Talk {
        final SpeakerTracker tracker = new SpeakerTracker();
        final VoiceFeatures features = new VoiceFeatures();
        final MadeUpVoice[] voices;
        final int[] said, live, fin;
        final long[] mid;
        long chunk;

        Talk(int count, int turns, int tenths, int pause, long seed) {
            voices = new MadeUpVoice[count];
            for (int w = 0; w < count; w++) voices[w] = new MadeUpVoice(WHO[w][0], WHO[w][1], WHO[w][2], 5 + w);
            said = new int[turns];
            live = new int[turns];
            fin = new int[turns];
            mid = new long[turns];
            Random r = new Random(seed);
            int prev = -1;
            for (int k = 0; k < turns; k++) {
                int w = count == 1 ? 0 : r.nextInt(count);
                if (w == prev && count > 1) w = (w + 1) % count;
                prev = w;
                said[k] = w;
                int n = tenths + r.nextInt(tenths / 2 + 1);
                for (int i = 0; i < n; i++, chunk++) {
                    tracker.push(features.push(voices[w].chunk(), Pcm.CHUNK));
                    // Asked while they are still talking, 0.8 s in (as the words of a sentence come up).
                    if (i == 7) live[k] = tracker.at(chunk * 100 - 300);
                }
                mid[k] = (chunk - n / 2) * 100;
                quiet(pause);
            }
            for (int k = 0; k < turns; k++) fin[k] = tracker.at(mid[k]);
        }

        void quiet(int tenths) {
            for (int i = 0; i < tenths; i++, chunk++) tracker.push(features.push(new short[Pcm.CHUNK], Pcm.CHUNK));
        }

        /** Of the turns from one on, how many got the label most of that label's turns belong to. */
        int pure(int from) {
            int[][] c = new int[SpeakerTracker.MAX][voices.length];
            for (int k = from; k < said.length; k++) if (fin[k] >= 0) c[fin[k]][said[k]]++;
            int ok = 0;
            for (int[] row : c) {
                int best = 0;
                for (int v : row) best = Math.max(best, v);
                ok += best;
            }
            return ok;
        }
    }

    @Test public void twoVoicesTakingTurnsKeepTheirOwnLabels() {
        Talk t = new Talk(2, 40, 20, 5, 3);
        assertEquals(2, t.tracker.count());
        int[] label = {-1, -1};
        for (int k = 0; k < t.said.length; k++) {
            assertTrue("turn " + k, t.fin[k] >= 0);
            if (label[t.said[k]] < 0) label[t.said[k]] = t.fin[k];
            // Every turn of a voice has the label its first turn had: no flicker, however long they talk.
            assertEquals("turn " + k, label[t.said[k]], t.fin[k]);
        }
        assertTrue(label[0] != label[1]);
        assertEquals(0, t.fin[0]);
        // Asked while a turn is still going, the answer is already the one it ends with (bar the very first turns).
        int same = 0;
        for (int k = 3; k < t.said.length; k++) if (t.live[k] == t.fin[k]) same++;
        assertTrue("live matched " + same, same >= t.said.length - 4);
    }

    @Test public void quickTurnsAreStillToldApart() {
        // Turns of a second and a half to a little over two.
        Talk t = new Talk(2, 60, 15, 3, 3);
        assertEquals(2, t.tracker.count());
        assertTrue("pure " + t.pure(2), t.pure(2) >= 56);
    }

    @Test public void oneVoiceIsOnlyEverOneSpeaker() {
        // Long turns and short ones, saying different things each time: never a second label.
        Talk slow = new Talk(1, 30, 20, 5, 3);
        assertEquals(1, slow.tracker.count());
        for (int k = 0; k < slow.fin.length; k++) assertEquals("turn " + k, 0, slow.fin[k]);
        for (int tenths : new int[]{8, 15}) {
            Talk quick = new Talk(1, 60, tenths, 3, 3);
            assertEquals("turns of " + tenths, 1, quick.tracker.count());
            for (int k = 1; k < quick.fin.length; k++) assertEquals("turn " + k, 0, quick.fin[k]);
        }
    }

    @Test public void threeVoicesAreThreeSpeakers() {
        Talk t = new Talk(3, 40, 20, 5, 3);
        assertEquals(3, t.tracker.count());
        // Once each has been heard a few times, nearly every turn is its own speaker's.
        assertTrue("pure " + t.pure(8), t.pure(8) >= 30);
    }

    @Test public void thereAreNeverMoreThanFourSpeakers() {
        Talk t = new Talk(6, 60, 20, 5, 9);
        assertTrue(t.tracker.count() <= SpeakerTracker.MAX);
        for (int f : t.fin) assertTrue(f >= 0 && f < SpeakerTracker.MAX);
    }

    @Test public void theSpeakerDoesNotChangeInsideASentence() {
        // One voice talking for eight seconds with the short dips talk has: asked every tenth, always the same answer.
        SpeakerTracker tr = new SpeakerTracker();
        VoiceFeatures vf = new VoiceFeatures();
        MadeUpVoice a = new MadeUpVoice(WHO[0][0], WHO[0][1], WHO[0][2], 1), b = new MadeUpVoice(WHO[1][0], WHO[1][1], WHO[1][2], 2);
        long chunk = 0;
        for (int i = 0; i < 20; i++, chunk++) tr.push(vf.push(b.chunk(), Pcm.CHUNK));
        for (int i = 0; i < 5; i++, chunk++) tr.push(null);
        Set<Integer> seen = new HashSet<>();
        long from = chunk;
        for (int i = 0; i < 80; i++, chunk++) {
            // A tenth of nothing now and then: a consonant, a breath.
            tr.push(i % 17 == 16 ? null : vf.push(a.chunk(), Pcm.CHUNK));
            if (i >= 8) seen.add(tr.at(chunk * 100));
        }
        for (int i = 0; i < 5; i++, chunk++) tr.push(null);
        assertEquals(seen.toString(), 1, seen.size());
        // And once it is over, the whole of it is that one speaker, one stretch of speech.
        int who = tr.at(from * 100 + 4_000);
        assertEquals(1, who);
        assertEquals(tr.stretchAt(from * 100 + 500), tr.stretchAt(from * 100 + 7_500));
        for (long ms = from * 100; ms < (from + 80) * 100; ms += 100) assertEquals(who, tr.at(ms));
    }

    @Test public void aChangeOfVoiceWithHardlyAPauseIsFoundAtTheDip() {
        SpeakerTracker tr = new SpeakerTracker();
        VoiceFeatures vf = new VoiceFeatures();
        MadeUpVoice a = new MadeUpVoice(WHO[0][0], WHO[0][1], WHO[0][2], 1), b = new MadeUpVoice(WHO[4][0], WHO[4][1], WHO[4][2], 2);
        long chunk = 0;
        // Each heard on their own first.
        for (MadeUpVoice v : new MadeUpVoice[]{a, b}) {
            for (int i = 0; i < 25; i++, chunk++) tr.push(vf.push(v.chunk(), Pcm.CHUNK));
            for (int i = 0; i < 5; i++, chunk++) tr.push(null);
        }
        // Then one straight after the other, a fifth of a second between: too short to be a pause.
        long first = chunk;
        for (int i = 0; i < 25; i++, chunk++) tr.push(vf.push(a.chunk(), Pcm.CHUNK));
        for (int i = 0; i < 2; i++, chunk++) tr.push(null);
        long second = chunk;
        for (int i = 0; i < 25; i++, chunk++) tr.push(vf.push(b.chunk(), Pcm.CHUNK));
        for (int i = 0; i < 5; i++, chunk++) tr.push(null);
        assertEquals(0, tr.at(first * 100 + 1_200));
        assertEquals(1, tr.at(second * 100 + 1_200));
        assertTrue(tr.stretchAt(first * 100 + 1_200) != tr.stretchAt(second * 100 + 1_200));
        assertEquals(2, tr.count());
    }

    @Test public void musicAndACrowdAreNoOne() {
        SpeakerTracker tr = new SpeakerTracker();
        VoiceFeatures vf = new VoiceFeatures();
        long chunk = 0;
        // A held note with its harmonics, three seconds: pitched, but no one talking.
        for (int i = 0; i < 30; i++, chunk++) {
            short[] s = new short[Pcm.CHUNK];
            for (int k = 0; k < s.length; k++) {
                double t = (chunk * Pcm.CHUNK + k) / 16_000.0, v = 0;
                for (int h = 1; h <= 6; h++) v += Math.sin(2 * Math.PI * 220 * h * t) / h;
                s[k] = (short) Math.round(v * 3_000);
            }
            tr.push(vf.push(s, s.length));
        }
        // A crowd: noise, no pitch to it.
        Random r = new Random(11);
        for (int i = 0; i < 30; i++, chunk++) {
            short[] s = new short[Pcm.CHUNK];
            for (int k = 0; k < s.length; k++) s[k] = (short) (r.nextGaussian() * 3_000);
            assertNull(vf.push(s, s.length));
            tr.push(null);
        }
        for (int i = 0; i < 5; i++, chunk++) tr.push(null);
        assertEquals(0, tr.count());
        assertEquals(-1, tr.at(4_000));
        // A voice after it is the first speaker.
        MadeUpVoice a = new MadeUpVoice(WHO[0][0], WHO[0][1], WHO[0][2], 1);
        long from = chunk;
        for (int i = 0; i < 20; i++, chunk++) tr.push(vf.push(a.chunk(), Pcm.CHUNK));
        for (int i = 0; i < 5; i++, chunk++) tr.push(null);
        assertEquals(0, tr.at(from * 100 + 1_000));
        assertEquals(1, tr.count());
    }

    @Test public void tooLittleVoiceKeepsTheLastSpeaker() {
        SpeakerTracker tr = new SpeakerTracker();
        VoiceFeatures vf = new VoiceFeatures();
        MadeUpVoice a = new MadeUpVoice(WHO[0][0], WHO[0][1], WHO[0][2], 1), b = new MadeUpVoice(WHO[1][0], WHO[1][1], WHO[1][2], 2);
        long chunk = 0;
        for (int i = 0; i < 20; i++, chunk++) tr.push(vf.push(a.chunk(), Pcm.CHUNK));
        for (int i = 0; i < 5; i++, chunk++) tr.push(null);
        // A grunt of a fifth of a second from someone else: not enough to say who.
        long from = chunk;
        for (int i = 0; i < 2; i++, chunk++) tr.push(vf.push(b.chunk(), Pcm.CHUNK));
        for (int i = 0; i < 5; i++, chunk++) tr.push(null);
        assertEquals(0, tr.at(from * 100));
        assertEquals(1, tr.count());
        // Half a second of them is still not enough to make a new speaker of.
        from = chunk;
        for (int i = 0; i < 6; i++, chunk++) tr.push(vf.push(b.chunk(), Pcm.CHUNK));
        for (int i = 0; i < 5; i++, chunk++) tr.push(null);
        assertEquals(1, tr.count());
        assertEquals(0, tr.at(from * 100 + 200));
    }

    @Test public void anotherChannelForgetsEveryoneAndARestartKeepsThem() {
        Talk t = new Talk(2, 10, 20, 5, 3);
        assertEquals(2, t.tracker.count());
        // The recogniser started again: the sound counts from nought, the people are still known.
        t.tracker.restart();
        assertEquals(-1, t.tracker.at(500));
        assertEquals(2, t.tracker.count());
        MadeUpVoice b = t.voices[1];
        for (int i = 0; i < 20; i++) t.tracker.push(t.features.push(b.chunk(), Pcm.CHUNK));
        for (int i = 0; i < 5; i++) t.tracker.push(null);
        int labelOfB = -1;
        for (int k = 0; k < t.said.length; k++) if (t.said[k] == 1) labelOfB = t.fin[k];
        assertEquals(labelOfB, t.tracker.at(1_000));
        t.tracker.clear();
        assertEquals(0, t.tracker.count());
        assertEquals(-1, t.tracker.at(1_000));
    }

    @Test public void pitchIsFoundInAVoice() {
        for (double f0 : new double[]{95, 120, 165, 220, 310}) {
            short[] s = new short[Pcm.CHUNK];
            for (int i = 0; i < s.length; i++) {
                double t = i / 16_000.0, v = 0;
                for (int h = 1; h <= 8; h++) v += Math.sin(2 * Math.PI * f0 * h * t) / h;
                s[i] = (short) Math.round(v * 3_000);
            }
            double got = VoiceFeatures.pitch(s, Pcm.CHUNK);
            assertEquals("f0 " + f0, f0, got, f0 * 0.04);
            float[] f = new VoiceFeatures().push(s, Pcm.CHUNK);
            assertNotNull(f);
            assertEquals(VoiceFeatures.DIM, f.length);
            assertEquals(Math.log(f0 / 100) / Math.log(2), f[0], 0.08);
        }
        Random r = new Random(11);
        short[] noise = new short[Pcm.CHUNK];
        for (int i = 0; i < noise.length; i++) noise[i] = (short) (r.nextGaussian() * 3_000);
        assertEquals(0, VoiceFeatures.pitch(noise, noise.length), 0);
        assertNull(new VoiceFeatures().push(new short[Pcm.CHUNK], Pcm.CHUNK));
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
