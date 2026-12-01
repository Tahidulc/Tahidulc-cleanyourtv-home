package com.gathin.tvhomephone.live;

import java.util.ArrayDeque;

/**
 * Enhance picture (AI-style upscaling): a graphics-chip upscaler for video that is smaller than the screen, in the style
 * of AMD's FidelityFX Super Resolution 1: an edge-adaptive upscale (EASU: twelve taps, a kernel stretched along the edge
 * it finds, held between the four nearest pixels so it can't ring) and then a contrast-adaptive sharpen (RCAS: five taps,
 * the sharpening backed off where the picture is already at black or white). It is not a neural network (none runs in
 * real time on these TVs) and it can't add detail that was never filmed: it makes edges cleaner and the picture crisper.
 *
 * <p>This class is the pure part: when it is on (decide), how big its picture is (Plan), when it switches itself off
 * because frames drop (Guard) and the two shaders' text and numbers (the player's effect, EnhanceGl, only uploads them).
 *
 * <pre>
 *   Enhance.decide(mode, srcW, srcH, screenW, screenH, hdr, tunnelled, lite, tripped)   -> Plan (on, or why not)
 *   new Enhance.Guard(startMs).onDropped(nowMs, count)                                  -> true once it should go off
 * </pre>
 *
 * <p>Cost is bounded by design: at most two passes, both at the output size, which is held to a pixel budget
 * (1080p for Auto and on a weaker device, 1440p for Strong), so a big screen is fed 1080p-class pictures for its own
 * scaler to finish; shader maths is mediump (half precision) on 8-bit textures; and the Guard turns it off by itself.
 */
public final class Enhance {
    private Enhance() {}

    public static final int OFF = 0, AUTO = 1, STRONG = 2;
    public static final String[] NAMES = {"Off", "Auto", "Strong"};
    public static final String TITLE = "Enhance picture (AI-style upscaling)";
    public static final String ABOUT = "Sharpens and upscales lower-resolution video on this phone. It can't add detail that was never filmed.";
    public static final String[] ABOUT_EACH = {
            "The picture as it comes; the phone's own scaler does the rest",
            "On where the picture is smaller than the screen and it helps; off for 4K and HDR",
            "Stronger sharpening and a bigger upscale, for a picture that is soft; harder work for the phone"};

    /** Where Auto stops on a weaker device (Lite): standard definition only. */
    static final int SD_MAX_HEIGHT = 576;
    /** A source this wide is 4K: nothing to gain. */
    static final int UHD_WIDTH = 3000;
    /** The picture is "below the screen's" when the screen could show it this much bigger. */
    static final float BELOW_SCREEN = 1.05f;
    /** A grow smaller than this is not worth the first pass: the picture is only sharpened. */
    static final float MIN_GROW = 1.2f;
    static final float MAX_GROW = 4f;
    /** The most pixels a pass is made at. */
    static final long BUDGET_AUTO = 1920L * 1080L, BUDGET_STRONG = 2560L * 1440L;
    /** Frames a second the cost is bounded for. */
    static final int COST_FPS = 60;
    /** Texture reads a pixel costs: the upscale's twelve, the sharpen's five. */
    public static final int TAPS_EASU = 12, TAPS_RCAS = 5;
    /** The sharpen's strength by mode (0 to 1: how much of RCAS's limit its lobe may use). */
    static final float SHARP_AUTO = 0.55f, SHARP_STRONG = 0.9f;

    /** What Enhance does with a picture: on at an output size, or off and why ("" for no need to say). */
    public static final class Plan {
        public final boolean on;
        /** Off: the words for why, as the setting shows them (empty when it is simply off or not needed). */
        public final String why;
        public final int outW, outH, passes;
        public final float sharp;

        Plan(boolean on, String why, int outW, int outH, int passes, float sharp) {
            this.on = on;
            this.why = why;
            this.outW = outW;
            this.outH = outH;
            this.passes = passes;
            this.sharp = sharp;
        }

        static Plan off(String why) {
            return new Plan(false, why, 0, 0, 0, 0f);
        }

        /** Texture reads a second at COST_FPS frames: the bound on the chip's work. */
        public long tapsPerSecond() {
            long px = (long) outW * outH;
            return px * (passes == 2 ? TAPS_EASU + TAPS_RCAS : TAPS_RCAS) * COST_FPS;
        }

        @Override public boolean equals(Object o) {
            if (!(o instanceof Plan)) return false;
            Plan p = (Plan) o;
            return on == p.on && outW == p.outW && outH == p.outH && passes == p.passes && sharp == p.sharp;
        }

        @Override public int hashCode() {
            return (on ? 1 : 0) + 31 * (outW + 31 * (outH + 31 * passes));
        }
    }

    /**
     * Pure: whether Enhance is on for a picture srcW by srcH on a screen of screenW by screenH, and at what size.
     * hdr and tunnelled (an HDR stream, tunnelled playback) always keep it off: the effect can't be applied there.
     * lite: a weaker device, where Auto keeps it off beyond standard definition. tripped: the Guard has turned it off.
     */
    public static Plan decide(int mode, int srcW, int srcH, int screenW, int screenH, boolean hdr, boolean tunnelled,
                              boolean lite, boolean tripped) {
        if (mode <= OFF) return Plan.off("");
        if (hdr) return Plan.off("Enhance not available for HDR");
        if (tunnelled) return Plan.off("Enhance not available with tunneled playback");
        if (srcW <= 0 || srcH <= 0 || screenW <= 0 || screenH <= 0) return Plan.off("");
        if (tripped) return Plan.off("Turned itself off: the phone couldn't keep up");
        if (srcW >= UHD_WIDTH) return Plan.off("Not needed: 4K picture");
        float fit = Math.min(screenW / (float) srcW, screenH / (float) srcH);
        if (fit < BELOW_SCREEN) return Plan.off("Not needed: the picture is as big as the screen");
        boolean strong = mode >= STRONG;
        if (!strong && lite && srcH > SD_MAX_HEIGHT) return Plan.off("Auto leaves it off on this phone for HD; Strong turns it on");
        long budget = strong && !lite ? BUDGET_STRONG : BUDGET_AUTO;
        float grow = Math.min(Math.min(fit, MAX_GROW), (float) Math.sqrt(budget / (double) ((long) srcW * srcH)));
        if (grow < MIN_GROW) {
            // Sharpened at its own size (the phone's scaler grows it after).
            return new Plan(true, "", srcW, srcH, 1, strong ? SHARP_STRONG : SHARP_AUTO);
        }
        return new Plan(true, "", even(srcW * grow), even(srcH * grow), 2, strong ? SHARP_STRONG : SHARP_AUTO);
    }

    private static int even(float v) {
        return Math.max(2, Math.round(v / 2f) * 2);
    }

    /** Pure: the setting's value as the family reads it: the mode, and (while on and not applied) why not. */
    public static String value(int mode, String why) {
        String n = NAMES[Math.max(OFF, Math.min(STRONG, mode))];
        return mode > OFF && why != null && !why.isEmpty() ? n + " - " + why : n;
    }

    /** Pure: the note under Enhance picture's choices: what it does, and whether it is on for this picture or why not. */
    public static String noteFor(int mode, boolean applied, String why) {
        String state = mode <= OFF ? "" : applied ? " On for this picture." : why == null || why.isEmpty() ? "" : " " + why + ".";
        return ABOUT + state;
    }

    // ---- frames dropping ----------------------------------------------------------------------------------------------

    /**
     * Turns Enhance off for the rest of the sitting when the phone can't keep up: video frames dropped (Media3's analytics),
     * or the app's own frames running late (FrameStats). The first seconds after it starts are ignored (a codec warming
     * up drops some).
     */
    public static final class Guard {
        static final long SETTLE_MS = 4_000L, WINDOW_MS = 10_000L;
        /** Dropped frames in a window that mean it is too much (about 8% of a 30 a second picture). */
        static final int DROPS = 25;
        /** The app's frames over 20 ms, as a share of at least UI_MIN of them, that mean the same. */
        static final float UI_SHARE = 0.5f;
        static final int UI_MIN = 90;

        private final long startedAt;
        private final ArrayDeque<long[]> drops = new ArrayDeque<>();
        private boolean tripped;

        public Guard(long startMs) {
            startedAt = startMs;
        }

        public boolean tripped() {
            return tripped;
        }

        /** Frames dropped (count, at nowMs). Returns true once it has tripped. */
        public boolean onDropped(long nowMs, int count) {
            if (tripped || nowMs - startedAt < SETTLE_MS || count <= 0) return tripped;
            drops.addLast(new long[]{nowMs, count});
            long sum = 0;
            for (java.util.Iterator<long[]> it = drops.iterator(); it.hasNext(); ) {
                long[] d = it.next();
                if (nowMs - d[0] > WINDOW_MS) it.remove();
                else sum += d[1];
            }
            if (sum >= DROPS) tripped = true;
            return tripped;
        }

        /** The app's frames: the share over 20 ms of n of them (FrameStats). Returns true once it has tripped. */
        public boolean onUi(long nowMs, float over20Share, int n) {
            if (!tripped && nowMs - startedAt >= SETTLE_MS && n >= UI_MIN && over20Share >= UI_SHARE) tripped = true;
            return tripped;
        }
    }

    // ---- the shaders --------------------------------------------------------------------------------------------------

    /** Both passes' vertex shader: Media3's own shape (the frame's corners, its two matrices). */
    public static final String VERTEX =
            "attribute vec4 aFramePosition;\n"
                    + "uniform mat4 uTransformationMatrix;\n"
                    + "uniform mat4 uTexTransformationMatrix;\n"
                    + "varying vec2 vTexSamplingCoord;\n"
                    + "void main() {\n"
                    + "  gl_Position = uTransformationMatrix * aFramePosition;\n"
                    + "  vec4 texturePosition = vec4(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5, 0.0, 1.0);\n"
                    + "  vTexSamplingCoord = (uTexTransformationMatrix * texturePosition).xy;\n"
                    + "}\n";

    /** Pass one: the edge-adaptive upscale (EASU's twelve taps, a kernel stretched along the edge, held between the nearest four). */
    public static final String EASU =
            "precision mediump float;\n"
                    + "varying vec2 vTexSamplingCoord;\n"
                    + "uniform sampler2D uTexSampler;\n"
                    + "uniform vec2 uSrcSize;\n"
                    + "float luma(vec3 c) { return c.g + 0.5 * (c.r + c.b); }\n"
                    + "vec3 tap(vec2 ip, float dx, float dy) {\n"
                    + "  return texture2D(uTexSampler, (ip + vec2(dx, dy) + 0.5) / uSrcSize).rgb;\n"
                    + "}\n"
                    + "float kern(float x2, float lob) {\n"
                    + "  x2 = min(x2, 1.0 / lob);\n"
                    + "  float wB = 0.4 * x2 - 1.0;\n"
                    + "  float wA = lob * x2 - 1.0;\n"
                    + "  return (1.5625 * wB * wB - 0.5625) * wA * wA;\n"
                    + "}\n"
                    + "void main() {\n"
                    + "  vec2 p = vTexSamplingCoord * uSrcSize - 0.5;\n"
                    + "  vec2 ip = floor(p);\n"
                    + "  vec2 fp = p - ip;\n"
                    + "  vec3 b = tap(ip, 0.0, -1.0); vec3 c = tap(ip, 1.0, -1.0);\n"
                    + "  vec3 e = tap(ip, -1.0, 0.0); vec3 f = tap(ip, 0.0, 0.0); vec3 g = tap(ip, 1.0, 0.0); vec3 h = tap(ip, 2.0, 0.0);\n"
                    + "  vec3 i = tap(ip, -1.0, 1.0); vec3 j = tap(ip, 0.0, 1.0); vec3 k = tap(ip, 1.0, 1.0); vec3 l = tap(ip, 2.0, 1.0);\n"
                    + "  vec3 n = tap(ip, 0.0, 2.0); vec3 o = tap(ip, 1.0, 2.0);\n"
                    + "  float lb = luma(b); float lc = luma(c); float le = luma(e); float lf = luma(f); float lg = luma(g);\n"
                    + "  float lh = luma(h); float li = luma(i); float lj = luma(j); float lk = luma(k); float ll = luma(l);\n"
                    + "  float ln = luma(n); float lo = luma(o);\n"
                    // A gradient for each of the four pixels round the sample (from the taps beside it), blended by where the
                    // sample lies between them and kept as a structure tensor, so the two sides of a line don't cancel and
                    // the direction can't jump from one source pixel to the next (that made a dotted fringe on edges).
                    + "  vec2 dF = vec2(lg - le, lj - lb); vec2 dG = vec2(lh - lf, lk - lc);\n"
                    + "  vec2 dJ = vec2(lk - li, ln - lf); vec2 dK = vec2(ll - lj, lo - lg);\n"
                    + "  float wf = (1.0 - fp.x) * (1.0 - fp.y); float wg = fp.x * (1.0 - fp.y);\n"
                    + "  float wj = (1.0 - fp.x) * fp.y; float wk = fp.x * fp.y;\n"
                    + "  float ta = wf * dF.x * dF.x + wg * dG.x * dG.x + wj * dJ.x * dJ.x + wk * dK.x * dK.x;\n"
                    + "  float tb = wf * dF.y * dF.y + wg * dG.y * dG.y + wj * dJ.y * dJ.y + wk * dK.y * dK.y;\n"
                    + "  float tc = wf * dF.x * dF.y + wg * dG.x * dG.y + wj * dJ.x * dJ.y + wk * dK.x * dK.y;\n"
                    + "  float td = sqrt((ta - tb) * (ta - tb) + 4.0 * tc * tc);\n"
                    + "  float l1 = 0.5 * (ta + tb + td); float l2 = 0.5 * (ta + tb - td);\n"
                    + "  vec2 v1 = vec2(l1 - tb, tc); vec2 v2 = vec2(tc, l1 - ta);\n"
                    + "  vec2 dir = length(v1) > 0.001 ? v1 : (length(v2) > 0.001 ? v2 : vec2(1.0, 0.0));\n"
                    + "  dir = dir / length(dir);\n"
                    + "  vec2 tang = vec2(-dir.y, dir.x);\n"
                    + "  float coh = (l1 - l2) / (l1 + l2 + 0.0001);\n"
                    + "  float edge = clamp(sqrt(max(l1, 0.0)) * 1.5, 0.0, 1.0) * coh;\n"
                    + "  float lob = mix(0.5, 0.25, edge);\n"
                    + "  float across = 1.0 + 0.2 * edge;\n"
                    + "  float along = 1.0 / (1.0 + 0.8 * edge);\n"
                    + "  vec3 sum = vec3(0.0); float wsum = 0.0;\n"
                    + "#define ADD(col, dx, dy) { vec2 d = vec2(dx, dy) - fp; float u = dot(d, dir) * across; float v = dot(d, tang) * along;"
                    + " float w = kern(u * u + v * v, lob); sum += w * col; wsum += w; }\n"
                    + "  ADD(b, 0.0, -1.0) ADD(c, 1.0, -1.0)\n"
                    + "  ADD(e, -1.0, 0.0) ADD(f, 0.0, 0.0) ADD(g, 1.0, 0.0) ADD(h, 2.0, 0.0)\n"
                    + "  ADD(i, -1.0, 1.0) ADD(j, 0.0, 1.0) ADD(k, 1.0, 1.0) ADD(l, 2.0, 1.0)\n"
                    + "  ADD(n, 0.0, 2.0) ADD(o, 1.0, 2.0)\n"
                    + "  vec3 mn = min(min(f, g), min(j, k));\n"
                    + "  vec3 mx = max(max(f, g), max(j, k));\n"
                    + "  vec3 res = clamp(sum / max(wsum, 0.0001), mn, mx);\n"
                    + "  gl_FragColor = vec4(res, 1.0);\n"
                    + "}\n";

    /** Pass two: the contrast-adaptive sharpen (RCAS's five taps). */
    public static final String RCAS =
            "precision mediump float;\n"
                    + "varying vec2 vTexSamplingCoord;\n"
                    + "uniform sampler2D uTexSampler;\n"
                    + "uniform vec2 uTexel;\n"
                    + "uniform float uSharp;\n"
                    + "void main() {\n"
                    + "  vec3 e = texture2D(uTexSampler, vTexSamplingCoord).rgb;\n"
                    + "  vec3 b = texture2D(uTexSampler, vTexSamplingCoord + vec2(0.0, -uTexel.y)).rgb;\n"
                    + "  vec3 d = texture2D(uTexSampler, vTexSamplingCoord + vec2(-uTexel.x, 0.0)).rgb;\n"
                    + "  vec3 f = texture2D(uTexSampler, vTexSamplingCoord + vec2(uTexel.x, 0.0)).rgb;\n"
                    + "  vec3 h = texture2D(uTexSampler, vTexSamplingCoord + vec2(0.0, uTexel.y)).rgb;\n"
                    + "  vec3 mn4 = min(min(b, d), min(f, h));\n"
                    + "  vec3 mx4 = max(max(b, d), max(f, h));\n"
                    + "  vec3 hitMin = mn4 / (4.0 * mx4 + 0.0001);\n"
                    + "  vec3 hitMax = (1.0 - mx4) / (4.0 * mn4 - 4.0 - 0.0001);\n"
                    + "  vec3 lobeRGB = max(-hitMin, hitMax);\n"
                    + "  float lobe = max(-0.1875, min(max(max(lobeRGB.r, lobeRGB.g), lobeRGB.b), 0.0)) * uSharp;\n"
                    + "  vec3 res = (lobe * (b + d + f + h) + e) / (4.0 * lobe + 1.0);\n"
                    // never beyond the pixel's own neighbourhood: the edge is steepened, no halo is added
                    + "  res = clamp(res, min(mn4, e), max(mx4, e));\n"
                    + "  gl_FragColor = vec4(res, 1.0);\n"
                    + "}\n";

    /** The names the shaders read (the effect sets each by name). */
    public static final String[] EASU_UNIFORMS = {"uTexSampler", "uSrcSize"};
    public static final String[] RCAS_UNIFORMS = {"uTexSampler", "uTexel", "uSharp"};
}
