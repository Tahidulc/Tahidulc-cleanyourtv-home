package com.gathin.sound;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;

import org.junit.After;
import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Where a channel's sound goes (SoundPath): Dolby and DTS passed through only to a sound system by default, decoded and
 * mixed to two with the centre (the commentary) in both speakers on the TV's own speakers, headphones and Bluetooth;
 * passed through anyway where nothing here decodes it; a track without commentary never taken on its own.
 */
public class SoundPathTest {
    @After public void settingsBack() {
        SoundPath.configure(SoundPath.AUTO, true, false);
    }

    // ---- passthrough or decoded -----------------------------------------------------------------------------------

    @Test public void autoNeverPassesThroughToTheTvsOwnSpeakers() {
        assertFalse(SoundPath.passthrough(SoundPath.AUTO, SoundPath.OUT_SPEAKER, true, true));
        assertFalse(SoundPath.passthrough(SoundPath.AUTO, SoundPath.OUT_HEADPHONES, true, true));
        assertFalse(SoundPath.passthrough(SoundPath.AUTO, SoundPath.OUT_BLUETOOTH, true, true));
        assertFalse(SoundPath.passthrough(SoundPath.AUTO, SoundPath.OUT_UNKNOWN, true, true));
    }

    @Test public void aMomentWithNoWayOutNamedKeepsTheLastOneSoTheSoundNeverFlipsMidStream() {
        // The Streamer: HDMI named, then a moment Android names none while its outputs list a speaker it doesn't have.
        assertEquals(SoundPath.OUT_HDMI, SoundPath.steady(SoundPath.OUT_HDMI, SoundPath.OUT_UNKNOWN, SoundPath.OUT_SPEAKER));
        assertTrue(SoundPath.passthrough(SoundPath.AUTO,
                SoundPath.steady(SoundPath.OUT_HDMI, SoundPath.OUT_UNKNOWN, SoundPath.OUT_SPEAKER), true, true));
        // A real change is taken at once (headphones plugged in).
        assertEquals(SoundPath.OUT_HEADPHONES, SoundPath.steady(SoundPath.OUT_HDMI, SoundPath.OUT_HEADPHONES, SoundPath.OUT_UNKNOWN));
        // Nothing ever named: the guess from the outputs.
        assertEquals(SoundPath.OUT_SPEAKER, SoundPath.steady(SoundPath.OUT_UNKNOWN, SoundPath.OUT_UNKNOWN, SoundPath.OUT_SPEAKER));
    }

    @Test public void autoPassesThroughToASoundSystemThatTakesIt() {
        assertTrue(SoundPath.passthrough(SoundPath.AUTO, SoundPath.OUT_ARC, true, true));
        assertTrue(SoundPath.passthrough(SoundPath.AUTO, SoundPath.OUT_OPTICAL, true, true));
        assertTrue(SoundPath.passthrough(SoundPath.AUTO, SoundPath.OUT_HDMI, true, true));
        // A receiver that doesn't say it takes it: decoded.
        assertFalse(SoundPath.passthrough(SoundPath.AUTO, SoundPath.OUT_ARC, false, true));
    }

    @Test public void offAndOn() {
        assertFalse(SoundPath.passthrough(SoundPath.OFF, SoundPath.OUT_ARC, true, true));
        assertTrue(SoundPath.passthrough(SoundPath.ON, SoundPath.OUT_SPEAKER, true, true));
        assertFalse(SoundPath.passthrough(SoundPath.ON, SoundPath.OUT_SPEAKER, false, true));
    }

    @Test public void noDecoderHereFallsBackToPassthrough() {
        assertTrue(SoundPath.passthrough(SoundPath.AUTO, SoundPath.OUT_SPEAKER, true, false));
        assertTrue(SoundPath.passthrough(SoundPath.OFF, SoundPath.OUT_SPEAKER, true, false));
        // ...but never where the way out doesn't take it.
        assertFalse(SoundPath.passthrough(SoundPath.AUTO, SoundPath.OUT_SPEAKER, false, false));
    }

    @Test public void twoSpeakersOnMeansDecodedEverywhere() {
        SoundPath.configure(SoundPath.ON, true, true);
        assertEquals(SoundPath.OFF, SoundPath.acting());
        SoundPath.configure(SoundPath.ON, true, false);
        assertEquals(SoundPath.ON, SoundPath.acting());
        SoundPath.configure(7, true, false);
        assertEquals(SoundPath.AUTO, SoundPath.mode());
    }

    @Test public void mixedToTwoExceptForASoundSystem() {
        assertTrue(SoundPath.mixToTwo(SoundPath.OUT_SPEAKER, false));
        assertTrue(SoundPath.mixToTwo(SoundPath.OUT_BLUETOOTH, false));
        assertTrue(SoundPath.mixToTwo(SoundPath.OUT_UNKNOWN, false));
        assertFalse(SoundPath.mixToTwo(SoundPath.OUT_ARC, false));
        assertTrue(SoundPath.mixToTwo(SoundPath.OUT_ARC, true));
    }

    @Test public void theWayOutFromTheConnectedOutputs() {
        int speaker = SoundPath.T_BUILTIN_SPEAKER, hdmi = SoundPath.T_HDMI, arc = SoundPath.T_HDMI_ARC;
        // A TV lists a speaker and often an HDMI output: its speaker.
        assertEquals(SoundPath.OUT_SPEAKER, SoundPath.pick(new int[]{hdmi, speaker}));
        // A soundbar on ARC or eARC, or optical.
        assertEquals(SoundPath.OUT_ARC, SoundPath.pick(new int[]{speaker, arc}));
        assertEquals(SoundPath.OUT_ARC, SoundPath.pick(new int[]{speaker, SoundPath.T_HDMI_EARC}));
        assertEquals(SoundPath.OUT_OPTICAL, SoundPath.pick(new int[]{speaker, SoundPath.T_LINE_DIGITAL}));
        // Bluetooth headphones over all of it; a call's SCO link alone isn't media's way out.
        assertEquals(SoundPath.OUT_BLUETOOTH, SoundPath.pick(new int[]{speaker, arc, SoundPath.T_BLUETOOTH_A2DP}));
        assertEquals(SoundPath.OUT_SPEAKER, SoundPath.pick(new int[]{speaker, SoundPath.T_BLUETOOTH_SCO}));
        // A box with HDMI only.
        assertEquals(SoundPath.OUT_HDMI, SoundPath.pick(new int[]{hdmi}));
        assertEquals(SoundPath.OUT_UNKNOWN, SoundPath.pick(new int[0]));
        assertEquals(SoundPath.OUT_UNKNOWN, SoundPath.pick(null));
    }

    @Test public void surroundKinds() {
        for (String m : Arrays.asList("audio/ac3", "audio/eac3", "audio/eac3-joc", "audio/ac4", "audio/vnd.dts", "audio/vnd.dts.hd")) {
            assertTrue(m, SoundPath.encoded(m));
        }
        assertFalse(SoundPath.encoded("audio/mp4a-latm"));
        assertFalse(SoundPath.encoded("audio/raw"));
        assertFalse(SoundPath.encoded(null));
        assertEquals("E-AC-3-JOC", SoundPath.kind("audio/eac3-joc"));
        assertEquals("E-AC-3-JOC 6ch → decoded to PCM 2ch (stereo mix, clear dialogue) → speaker",
                SoundPath.describe("E-AC-3-JOC", 6, false, 2, true, SoundPath.OUT_SPEAKER));
        assertEquals("E-AC-3 6ch → passthrough → hdmi-arc", SoundPath.describe("E-AC-3", 6, true, 6, true, SoundPath.OUT_ARC));
    }

    // ---- the mix to two -------------------------------------------------------------------------------------------

    private static float k(float[] m, int in, int out) {
        return m[in * 2 + out];
    }

    @Test public void fivePointOneIsItuStyle() {
        float[] m = SoundPath.toStereo(6, 1f);
        // L' = L + 0.707·C + 0.707·Ls (scaled together), nothing of the right in the left, no low frequencies.
        assertEquals(0.7071f, k(m, 2, 0) / k(m, 0, 0), 0.001f);
        assertEquals(0.7071f, k(m, 4, 0) / k(m, 0, 0), 0.001f);
        assertEquals(0f, k(m, 1, 0), 0f);
        assertEquals(0f, k(m, 5, 0), 0f);
        assertEquals(0f, k(m, 3, 0), 0f);
        assertEquals(0f, k(m, 3, 1), 0f);
        // The centre equally in both.
        assertEquals(k(m, 2, 0), k(m, 2, 1), 0f);
        assertEquals(0.7071f, k(m, 5, 1) / k(m, 1, 1), 0.001f);
    }

    @Test public void clearDialogueLiftsTheCentre() {
        float[] plain = SoundPath.toStereo(6, SoundPath.centreGain(false));
        float[] clear = SoundPath.toStereo(6, SoundPath.centreGain(true));
        float liftDb = (float) (20 * Math.log10((k(clear, 2, 0) / k(clear, 0, 0)) / (k(plain, 2, 0) / k(plain, 0, 0))));
        assertEquals(3f, liftDb, 0.1f);
        for (int n = 1; n <= 8; n++) {
            for (boolean c : new boolean[]{false, true}) {
                float[] m = SoundPath.toStereo(n, SoundPath.centreGain(c));
                for (int out = 0; out < 2; out++) {
                    float sum = 0f;
                    for (int in = 0; in < n; in++) sum += k(m, in, out);
                    assertTrue("n=" + n, sum <= 1.0001f && sum > 0f);
                }
            }
        }
    }

    @Test public void commentaryOnlyInTheCentreIsHeardInBothSpeakers() {
        float[] m = SoundPath.toStereo(6, SoundPath.CLEAR_GAIN);
        short[] voice = {0, 0, 20000, 0, 0, 0};
        short l = SoundPath.mix16(voice, m, 0), r = SoundPath.mix16(voice, m, 1);
        assertTrue(l > 5000);
        assertEquals(l, r);
        short[] left = {20000, 0, 0, 0, 0, 0};
        assertEquals(0, SoundPath.mix16(left, m, 1));
        // A frame at full scale everywhere doesn't wrap round.
        short[] loud = {32767, 32767, 32767, 32767, 32767, 32767};
        assertTrue(SoundPath.mix16(loud, m, 0) > 30000);
    }

    @Test public void theProcessorMixesSixToTwoForTheSpeakers() throws Exception {
        StereoMix p = new StereoMix(null);
        p.forcedOut = SoundPath.OUT_SPEAKER;
        AudioProcessor.AudioFormat out = p.configure(new AudioProcessor.AudioFormat(48000, 6, C.ENCODING_PCM_16BIT));
        assertTrue(p.isActive());
        assertEquals(2, out.channelCount);
        p.flush();
        ByteBuffer in = ByteBuffer.allocateDirect(6 * 2 * 4).order(ByteOrder.nativeOrder());
        for (int f = 0; f < 4; f++) for (int ch = 0; ch < 6; ch++) in.putShort((short) (ch == 2 ? 16000 : 0));
        in.flip();
        p.queueInput(in);
        ByteBuffer o = p.getOutput();
        assertEquals(4 * 2 * 2, o.remaining());
        short l = o.getShort(), r = o.getShort();
        assertTrue(l > 0);
        assertEquals(l, r);
        assertFalse(in.hasRemaining());
    }

    @Test public void theProcessorLeavesASoundSystemAndStereoAlone() throws Exception {
        StereoMix p = new StereoMix(null);
        p.forcedOut = SoundPath.OUT_ARC;
        p.configure(new AudioProcessor.AudioFormat(48000, 6, C.ENCODING_PCM_16BIT));
        assertFalse(p.isActive());
        p.forcedOut = SoundPath.OUT_SPEAKER;
        p.configure(new AudioProcessor.AudioFormat(48000, 2, C.ENCODING_PCM_16BIT));
        assertFalse(p.isActive());
        SoundPath.configure(SoundPath.AUTO, true, true);
        p.forcedOut = SoundPath.OUT_ARC;
        p.configure(new AudioProcessor.AudioFormat(48000, 6, C.ENCODING_PCM_FLOAT));
        assertTrue(p.isActive());
    }

    // ---- which track ----------------------------------------------------------------------------------------------

    @Test public void tracksWithoutCommentary() {
        for (String l : Arrays.asList("Clean feed", "Ambient", "Stadium ambience", "No commentary", "NAT", "Nat sound",
                "International", "INTL", "Int'l feed", "M&E", "Music and effects", "World feed", "Without commentary")) {
            assertTrue(l, SoundPath.avoided(l));
        }
        for (String l : Arrays.asList("English", "Main", "Commentary", "English commentary", "Dolby Atmos", "Stereo",
                "Nationwide", "Natalie's audio", "5.1", "", null)) {
            assertFalse(String.valueOf(l), SoundPath.avoided(l));
        }
    }

    @Test public void theWantedLanguageAndTheMainTrackFirst() {
        List<String> wanted = Collections.singletonList("en");
        int english = SoundPath.score("eng", "English", SoundPath.ROLE_MAIN, 0, wanted, "en");
        int spanish = SoundPath.score("es", "Español", SoundPath.ROLE_MAIN, SoundPath.SELECTION_DEFAULT, wanted, "en");
        int clean = SoundPath.score("en", "Clean feed", SoundPath.ROLE_MAIN, SoundPath.SELECTION_DEFAULT, wanted, "en");
        int englishAlt = SoundPath.score("en-GB", "English 2", 0, 0, wanted, "en");
        assertTrue(english > spanish);
        assertTrue(english > englishAlt);
        assertTrue(englishAlt > spanish);
        assertEquals(-1, clean);
        // Nothing wanted: the device's language.
        assertTrue(SoundPath.score("de", "", 0, 0, null, "de") > SoundPath.score("fr", "", 0, 0, null, "de"));
        assertEquals("de", SoundPath.lang("ger"));
        assertEquals("en", SoundPath.lang("EN_gb"));
        assertEquals("", SoundPath.lang("und"));
    }
}
