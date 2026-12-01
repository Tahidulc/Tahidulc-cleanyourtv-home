package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.gathin.homefieldtv.prefs.Enhance;

import org.junit.Test;

/** Enhance picture: when it is on, how big it works, when it turns itself off, and the shaders' text and numbers. */
public class EnhanceTest {
    private static final int OFF = Enhance.OFF, AUTO = Enhance.AUTO, STRONG = Enhance.STRONG;

    private static Enhance.Plan plan(int mode, int sw, int sh, int screenW, int screenH) {
        return Enhance.decide(mode, sw, sh, screenW, screenH, false, false, false, false);
    }

    // ---- the decision table --------------------------------------------------------------------------------------------

    @Test public void offIsOff() {
        Enhance.Plan p = plan(OFF, 1280, 720, 3840, 2160);
        assertFalse(p.on);
        assertEquals("", p.why);
    }

    @Test public void aSmallerPictureOnABiggerScreenIsEnhanced() {
        // 720p on 4K: upscaled to the 1080p budget (the TV's own scaler does the rest), then sharpened.
        Enhance.Plan p = plan(AUTO, 1280, 720, 3840, 2160);
        assertTrue(p.on);
        assertEquals(2, p.passes);
        assertEquals(1920, p.outW);
        assertEquals(1080, p.outH);
        // 720p on 1080p: up to the screen.
        Enhance.Plan q = plan(AUTO, 1280, 720, 1920, 1080);
        assertTrue(q.on);
        assertEquals(1920, q.outW);
        assertEquals(1080, q.outH);
        // SD on 1080p and on 4K.
        assertTrue(plan(AUTO, 720, 576, 1920, 1080).on);
        Enhance.Plan sd = plan(AUTO, 720, 576, 3840, 2160);
        assertTrue(sd.on);
        assertEquals(2, sd.passes);
        assertTrue((long) sd.outW * sd.outH <= 1920L * 1080L * 1.01);
        assertEquals(0, sd.outW % 2);
        assertEquals(0, sd.outH % 2);
    }

    @Test public void fullHdOnA4kScreenIsOnlySharpenedInAutoAndGrownInStrong() {
        Enhance.Plan a = plan(AUTO, 1920, 1080, 3840, 2160);
        assertTrue(a.on);
        assertEquals(1, a.passes);
        assertEquals(1920, a.outW);
        assertEquals(1080, a.outH);
        Enhance.Plan s = plan(STRONG, 1920, 1080, 3840, 2160);
        assertTrue(s.on);
        assertEquals(2, s.passes);
        assertEquals(2560, s.outW);
        assertEquals(1440, s.outH);
        assertTrue(s.sharp > a.sharp);
    }

    @Test public void notWhereItDoesntHelp() {
        // 1080p on a 1080p screen, 4K on 4K, a scope film as wide as the screen.
        assertFalse(plan(AUTO, 1920, 1080, 1920, 1080).on);
        assertTrue(plan(AUTO, 1920, 1080, 1920, 1080).why.startsWith("Not needed"));
        assertFalse(plan(STRONG, 3840, 2160, 3840, 2160).on);
        assertFalse(plan(STRONG, 3840, 1600, 3840, 2160).on);
        assertFalse(plan(AUTO, 3840, 2160, 3840, 2160).on);
        assertTrue(plan(AUTO, 3840, 2160, 3840, 2160).why.contains("4K"));
        // A picture bigger than a 1080p screen.
        assertFalse(plan(STRONG, 2560, 1440, 1920, 1080).on);
        // Size not known yet.
        assertFalse(plan(AUTO, 0, 0, 3840, 2160).on);
    }

    @Test public void notForHdrOrTunnelledPlayback() {
        Enhance.Plan hdr = Enhance.decide(AUTO, 1920, 1080, 3840, 2160, true, false, false, false);
        assertFalse(hdr.on);
        assertEquals("Enhance not available for HDR", hdr.why);
        Enhance.Plan tun = Enhance.decide(STRONG, 1280, 720, 3840, 2160, false, true, false, false);
        assertFalse(tun.on);
        assertTrue(tun.why.contains("tunneled"));
        // HDR beats everything, and Off says nothing.
        assertEquals("Enhance not available for HDR", Enhance.decide(STRONG, 1280, 720, 3840, 2160, true, true, true, true).why);
        assertEquals("", Enhance.decide(OFF, 1280, 720, 3840, 2160, true, true, true, true).why);
        assertEquals("Auto - Enhance not available for HDR", Enhance.value(AUTO, hdr.why));
        assertEquals("Auto", Enhance.value(AUTO, ""));
        assertEquals("Off", Enhance.value(OFF, "Enhance not available for HDR"));
    }

    @Test public void theWeakerTvOnlyEnhancesStandardDefinitionInAuto() {
        // Lite: Auto is off for 720p and 1080p, on for SD; Strong is the family's choice and works at 1080p's budget at most.
        assertFalse(Enhance.decide(AUTO, 1280, 720, 1920, 1080, false, false, true, false).on);
        assertFalse(Enhance.decide(AUTO, 1920, 1080, 3840, 2160, false, false, true, false).on);
        assertTrue(Enhance.decide(AUTO, 1280, 720, 1920, 1080, false, false, true, false).why.contains("Strong"));
        Enhance.Plan sd = Enhance.decide(AUTO, 720, 576, 1920, 1080, false, false, true, false);
        assertTrue(sd.on);
        Enhance.Plan strong = Enhance.decide(STRONG, 1280, 720, 3840, 2160, false, false, true, false);
        assertTrue(strong.on);
        assertTrue((long) strong.outW * strong.outH <= 1920L * 1080L * 1.01);
        Enhance.Plan strongHd = Enhance.decide(STRONG, 1920, 1080, 3840, 2160, false, false, true, false);
        assertTrue(strongHd.on);
        assertEquals(1, strongHd.passes);
    }

    @Test public void aTrippedGuardKeepsItOff() {
        Enhance.Plan p = Enhance.decide(AUTO, 1280, 720, 1920, 1080, false, false, false, true);
        assertFalse(p.on);
        assertTrue(p.why.contains("couldn't keep up"));
    }

    // ---- the cost, bounded by design -------------------------------------------------------------------------------------

    @Test public void theWorkIsBoundedWhateverThePictureAndScreen() {
        int[][] sources = {{640, 360}, {720, 576}, {1024, 576}, {1280, 720}, {1920, 1080}, {1920, 800}, {2560, 1440}};
        int[][] screens = {{1280, 720}, {1920, 1080}, {2560, 1440}, {3840, 2160}};
        // The most a second asks of the chip: seventeen reads a pixel (both passes) at 60 frames, 1440p for Strong, 1080p else.
        long strongMax = 17L * 2560 * 1440 * 60, autoMax = 17L * 1920 * 1080 * 60;
        for (int[] s : sources) {
            for (int[] d : screens) {
                for (int mode = AUTO; mode <= STRONG; mode++) {
                    for (boolean lite : new boolean[]{false, true}) {
                        Enhance.Plan p = Enhance.decide(mode, s[0], s[1], d[0], d[1], false, false, lite, false);
                        if (!p.on) continue;
                        long limit = mode == STRONG && !lite ? strongMax : autoMax;
                        assertTrue(s[0] + "x" + s[1] + " on " + d[0] + "x" + d[1], p.tapsPerSecond() <= limit * 1.01);
                        assertTrue(p.passes == 1 || p.passes == 2);
                        // Never grown past the screen's own size, never more than four times.
                        assertTrue(p.outW <= Math.max(s[0], d[0]) + 2);
                        assertTrue(p.outW <= s[0] * 4 + 2);
                    }
                }
            }
        }
        // 1080p on 4K in Auto: five reads a pixel at 1080p, 60 a second: about 0.6 billion a second.
        assertEquals(5L * 1920 * 1080 * 60, plan(AUTO, 1920, 1080, 3840, 2160).tapsPerSecond());
    }

    // ---- turning itself off ----------------------------------------------------------------------------------------------

    @Test public void framesDroppingTurnItOff() {
        Enhance.Guard g = new Enhance.Guard(0);
        // The first seconds don't count (a codec warming up).
        assertFalse(g.onDropped(1_000, 200));
        // A few dropped now and then: fine.
        assertFalse(g.onDropped(5_000, 3));
        assertFalse(g.onDropped(9_000, 4));
        // A lot in ten seconds: off.
        assertFalse(g.onDropped(12_000, 10));
        assertTrue(g.onDropped(14_000, 12));
        assertTrue(g.tripped());
        // And it stays off for the sitting.
        assertTrue(g.onDropped(60_000, 0));
    }

    @Test public void droppedFramesSpreadOverALongTimeDoNot() {
        Enhance.Guard g = new Enhance.Guard(0);
        for (int i = 0; i < 20; i++) assertFalse(g.onDropped(5_000 + i * 11_000L, 20));
        assertFalse(g.tripped());
    }

    @Test public void theAppsOwnFramesRunningLateTurnItOff() {
        Enhance.Guard g = new Enhance.Guard(0);
        assertFalse(g.onUi(10_000, 0.9f, 20));
        assertFalse(g.onUi(10_000, 0.2f, 300));
        assertFalse(g.onUi(1_000, 0.9f, 300));
        assertTrue(g.onUi(10_000, 0.6f, 300));
    }

    // ---- the shaders -------------------------------------------------------------------------------------------------------

    private static int count(String s, String of) {
        int n = 0;
        for (int i = s.indexOf(of); i >= 0; i = s.indexOf(of, i + of.length())) n++;
        return n;
    }

    private static void balanced(String src) {
        assertEquals(count(src, "{"), count(src, "}"));
        assertEquals(count(src, "("), count(src, ")"));
    }

    @Test public void theShadersCarryTheirParameters() {
        for (String src : new String[]{Enhance.VERTEX, Enhance.EASU, Enhance.RCAS}) {
            balanced(src);
            assertTrue(src.contains("void main()"));
            assertFalse("no texture2DLod or version lines GLES2 TVs refuse", src.contains("#version") || src.contains("texelFetch"));
        }
        // Half precision maths in both passes (fp16 on the TVs' chips), no full-precision default.
        assertTrue(Enhance.EASU.contains("precision mediump float;"));
        assertTrue(Enhance.RCAS.contains("precision mediump float;"));
        assertFalse(Enhance.EASU.contains("highp"));
        assertFalse(Enhance.RCAS.contains("highp"));
        // Media3's vertex shader names.
        assertTrue(Enhance.VERTEX.contains("aFramePosition"));
        assertTrue(Enhance.VERTEX.contains("uTransformationMatrix"));
        assertTrue(Enhance.VERTEX.contains("uTexTransformationMatrix"));
        assertTrue(Enhance.VERTEX.contains("varying vec2 vTexSamplingCoord"));
        // Every uniform the effect sets is declared, and every one declared is set.
        for (String u : Enhance.EASU_UNIFORMS) assertTrue(u, Enhance.EASU.contains("uniform ") && Enhance.EASU.contains(u));
        for (String u : Enhance.RCAS_UNIFORMS) assertTrue(u, Enhance.RCAS.contains(u));
        assertEquals(Enhance.EASU_UNIFORMS.length, count(Enhance.EASU, "uniform "));
        assertEquals(Enhance.RCAS_UNIFORMS.length, count(Enhance.RCAS, "uniform "));
    }

    @Test public void theUpscaleReadsTwelveTapsAndTheSharpenFive() {
        // EASU: the twelve taps of FSR's layout, added into the kernel; RCAS: the pixel and its four neighbours.
        assertEquals(13, count(Enhance.EASU, "ADD("));   // the macro and its twelve uses
        assertEquals(12, count(Enhance.EASU, "tap(ip, "));
        assertEquals(5, count(Enhance.RCAS, "texture2D("));
        assertEquals(Enhance.TAPS_EASU, 12);
        assertEquals(Enhance.TAPS_RCAS, 5);
        // The sharpen's limit is FSR's (about a fifth of the neighbours' weight at most) and it divides safely.
        assertTrue(Enhance.RCAS.contains("-0.1875"));
        assertTrue(Enhance.RCAS.contains("0.0001"));
        // The upscale holds its result between its four nearest pixels so it can't ring.
        assertTrue(Enhance.EASU.contains("clamp(sum / max(wsum, 0.0001), mn, mx)"));
    }

    @Test public void theWordsAreHonest() {
        assertEquals("Enhance picture (AI-style upscaling)", Enhance.TITLE);
        assertTrue(Enhance.ABOUT.contains("Sharpens and upscales lower-resolution video on this device"));
        assertTrue(Enhance.ABOUT.contains("can't add detail that was never filmed"));
        assertEquals(3, Enhance.NAMES.length);
        assertEquals(3, Enhance.ABOUT_EACH.length);
        assertEquals("Off", Enhance.NAMES[OFF]);
    }
}
