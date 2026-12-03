package com.gathin.broadcast;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

/**
 * The new goal animations (GoalLooks' Club animations and Generic), one solid colour (the scoring club's main colour) in
 * a strip that comes out of the scoring team's side (from behind their tile or crest, the area the board gives it
 * starting there; a home goal's slides out to the right, an away goal's to the left), in five stages:
 * <ol>
 *   <li>the strip slides out of the scorers' side across its area;</li>
 *   <li>their crest appears edge-on in the middle and turns round to face us, then slides beside their letters;</li>
 *   <li>what the club is known by comes in on the rest of the strip: a silhouette (an emoji drawn in the device's own
 *   emoji font and tinted, or one of GoalShapes), or a phrase, letter by letter;</li>
 *   <li>it turns into GOAL!: the motif goes as the letters come in spread wide and pull together, a small burst, held;</li>
 *   <li>the whole strip slides back into the scorers' side (the way it came), uncovering the board as it was, already
 *   showing the new score (the board draws the old one under the animation until it begins to go: newScore).</li>
 * </ol>
 * The timeline is data (the constants below, pure functions of t for the tests); one instance per board, its paints,
 * shaders, paths, the motif's picture and every word's measure made once per goal (prepare), nothing made per frame.
 * The goal's sound and when it plays are the boards' as ever (Sfx, the goal shown when it reaches the picture).
 */
public final class GoalReveal {
    // ---- the timeline, in ms from the goal ------------------------------------------------------------------------------

    /**
     * Stage 1: the strip comes out of the scorers' side (from behind their tile or crest), sliding across the board by
     * ENTER_MS (ENTER_LITE_MS on a Lite tier).
     */
    public static final long ENTER_MS = 630, ENTER_LITE_MS = 380;
    /** Stage 2: the crest edge-on from CREST_FROM, a line growing to its height by CREST_EDGE, then turning to face us by CREST_FACED. */
    public static final long CREST_FROM = 420, CREST_EDGE = 730, CREST_FACED = 1540;
    /** The sweep moving off as the strip goes dark again, the crest sliding beside the letters meanwhile. */
    public static final long DARK_FROM = 1750, DARK_MS = 645;
    /** Stage 3: the motif coming in. */
    public static final long MOTIF_FROM = 2240, MOTIF_MS = 910;
    /** Stage 4: the motif going, GOAL!'s letters coming in spread and pulling together, its panel lighting, the burst. */
    public static final long MORPH_FROM = 3850, MORPH_MS = 420, LETTERS_FROM = 4060, LETTERS_MS = 610, PANEL_MS = 530,
            BURST_FROM = 4620, BURST_MS = 630;
    /**
     * Stage 5: once GOAL! and its burst are done the whole strip slides off to the left over EXIT_MS (EXIT_LITE_MS on a Lite
     * tier), the board's new score under it from the slide's start (SCORE_AT).
     */
    public static final long EXIT_FROM = 5950, EXIT_MS = 700, EXIT_LITE_MS = 400, DIM_FROM = EXIT_FROM, SCORE_AT = EXIT_FROM;
    /** The whole animation. */
    public static final long TOTAL_MS = EXIT_FROM + EXIT_MS;

    /** The stages, and where each begins. */
    public static final int STAGE_SWEEP = 0, STAGE_CREST = 1, STAGE_MOTIF = 2, STAGE_GOAL = 3, STAGE_OUT = 4, STAGE_DONE = 5;
    private static final long[] STAGES = {0, CREST_FROM, MOTIF_FROM, MORPH_FROM, DIM_FROM, TOTAL_MS};

    /** Pure: the stage t ms into the goal (STAGE_DONE after it, and before it). */
    public static int stage(long t) {
        if (t < 0 || t >= TOTAL_MS) return STAGE_DONE;
        int s = 0;
        for (int i = 0; i < STAGES.length; i++) if (t >= STAGES[i]) s = i;
        return s;
    }

    /** Pure: when each stage begins, in ms. */
    public static long stageAt(int stage) {
        return STAGES[Math.max(0, Math.min(STAGES.length - 1, stage))];
    }

    /** Pure: whether the board shows the new score t ms in: not under the animation until the strip begins to slide off. */
    public static boolean newScore(long t) {
        return t < 0 || t >= SCORE_AT;
    }

    /**
     * Pure: whether the strip's middle is under the animation t ms in (a sweep over it, or the dark strip): a look's own
     * score standing out of its row over its middle (the Premier League's world feed) is left out meanwhile, so nothing of
     * the score shows round the animation, and the new one comes as the last sweep passes.
     */
    public static boolean middleCovered(long t) {
        if (t < 0 || t >= TOTAL_MS) return false;
        // the strip is across the middle (and the score's room) once it has come out most of the way, and until it begins to slide back (the board's own
        // score is drawn under it from then, uncovered as it goes)
        return t < EXIT_FROM && enter(t, false) >= 0.8f;
    }

    /** Pure: how far the strip has gone back into the scorers' side (0 across the board, 1 gone), eased out: a fast start, a gentle stop. */
    public static float exit(long t, boolean lite) {
        return out(span(t, EXIT_FROM, EXIT_FROM + exitMs(lite)));
    }

    /** Pure: how long the strip takes to go back in. */
    public static long exitMs(boolean lite) {
        return lite ? EXIT_LITE_MS : EXIT_MS;
    }

    /** Pure: how far the strip is out of the scorers' side at t (0 hidden, 1 across), eased out: a fast start, a gentle stop. */
    public static float enter(long t, boolean lite) {
        return out(span(t, 0, enterMs(lite)));
    }

    /** Pure: how long the strip takes to come out. */
    public static long enterMs(boolean lite) {
        return lite ? ENTER_LITE_MS : ENTER_MS;
    }

    /** Pure: how far the strip is out at t in all (0 hidden, 1 across the area): coming out, held, then going back in. */
    public static float out(long t, boolean lite) {
        return t < EXIT_FROM ? enter(t, lite) : 1f - exit(t, lite);
    }

    /** Pure: how far GOAL!'s strip is down: from the start until it has gone back in. */
    public static boolean dark(long t) {
        return t >= 0 && t < TOTAL_MS;
    }

    /** Pure: how far the edge-on crest's line has grown (0 to 1). */
    public static float crestEdge(long t) {
        return span(t, CREST_FROM, CREST_EDGE);
    }

    /** Pure: the crest's turn in degrees, 90 edge-on to 0 facing us (past it a little, and back). */
    public static float crestTurn(long t) {
        if (t < CREST_EDGE) return 90f;
        return 90f * (1f - back(span(t, CREST_EDGE, CREST_FACED)));
    }

    /** Pure: the crest on its way from the middle (0) to beside the letters (1). */
    public static float crestSlide(long t) {
        return inOut(span(t, DARK_FROM, DARK_FROM + DARK_MS - 40));
    }

    /** Pure: how far the motif has come in (0 to 1). */
    public static float motifIn(long t) {
        return span(t, MOTIF_FROM, MOTIF_FROM + MOTIF_MS);
    }

    /** Pure: how far the motif has gone (0 to 1, turning into GOAL!). */
    public static float motifOut(long t) {
        return span(t, MORPH_FROM, MORPH_FROM + MORPH_MS);
    }

    /** Pure: how far GOAL!'s letters have pulled together (0 spread wide, 1 together). */
    public static float letters(long t) {
        return span(t, LETTERS_FROM, LETTERS_FROM + LETTERS_MS);
    }

    /** Pure: the spread between GOAL!'s letters at a stage of their pull (1 wide; past 0 a little, then 0). */
    public static float spread(float pull) {
        return 1f - back(pull);
    }

    /** Pure: how far GOAL!'s panel is lit, out from its middle (0 to 1). */
    public static float panel(long t) {
        return out(span(t, LETTERS_FROM, LETTERS_FROM + PANEL_MS));
    }

    /** Pure: how far the burst is (0 to 1), -1 when it is not on. */
    public static float burst(long t) {
        return t >= BURST_FROM && t < BURST_FROM + BURST_MS ? span(t, BURST_FROM, BURST_FROM + BURST_MS) : -1f;
    }

    /** Pure: the scorers' letters' strength on the strip: full (they slide off with it, never fading). */
    public static float codeAlpha(long t) {
        return 1f;
    }

    /** Pure: when the family's swish (on its own switch) starts, so its loudest moment lands as the strip finishes sliding off. */
    public static long swishAt() {
        return Math.max(0, EXIT_FROM + EXIT_MS - Sfx.SCORE_PEAK_MS);
    }

    static float span(long t, long a, long b) {
        if (t <= a) return 0f;
        if (t >= b) return 1f;
        return (t - a) / (float) (b - a);
    }

    static float out(float x) {
        float u = 1f - Math.max(0f, Math.min(1f, x));
        return 1f - u * u * u;
    }

    static float inOut(float x) {
        float t = Math.max(0f, Math.min(1f, x));
        return t * t * (3f - 2f * t);
    }

    /** Ease out past the end a little and back (a pull that lands). */
    static float back(float x) {
        float t = Math.max(0f, Math.min(1f, x)) - 1f;
        float c1 = 1.5f, c3 = c1 + 1f;
        return 1f + c3 * t * t * t + c1 * t * t;
    }

    // ---- drawing ----------------------------------------------------------------------------------------------------

    private static final String[] GOAL = {"G", "O", "A", "L", "!"};
    private static final int WHITE = 0xFFFFFFFF;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG),
            image = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Matrix m = new Matrix(), edgeAt = new Matrix();
    private final float[] src = new float[8], dst = new float[8];
    /** The moving edge's light: a soft white streak, moved along by its matrix. */
    private final LinearGradient edgeGlow = new LinearGradient(0, 0, 1, 0, new int[]{0x00FFFFFF, 0x99FFFFFF, 0x00FFFFFF}, null,
            Shader.TileMode.CLAMP);
    private final Path shape = new Path();
    private final Paint.FontMetrics fm = new Paint.FontMetrics();

    // What it was made for (prepare), and what it made.
    private ClubGoals.Club club;
    private String code = "";
    private Bitmap crest, emoji;
    private boolean right;
    private float w, h;
    private Typeface face;
    private LinearGradient lit;
    private float stripW, codeC, codeSize, crestS, crestC, crestBig, regionL, regionR, regionC, goalSize, panelL;
    /**
     * Where the crest settles and the motif and GOAL! stand, up and down; the top of GOAL!'s panel; the room's height for
     * the motif. A strip has them all across its middle; a board nearer square (tall: a competition's two-row look) has the
     * crest settling at the top and the motif and GOAL! across its lower half.
     */
    private float crestY, regionY, panelTop, roomH;
    private boolean tall;
    private final float[] goalX = new float[GOAL.length];
    private float goalHalf;
    private boolean showCode, lite;
    private char kind;
    private float shapeW, shapeH, emojiS, phraseSize;
    private String[] phrase = new String[0];
    private float[] phraseX = new float[0];
    private int main, motifColour, shade;
    /** The soft glow round the crest where it would not stand out from the strip (null: none). */
    private android.graphics.PorterDuffColorFilter crestGlow;
    private String initial = "";

    /**
     * Made ready for a goal: the club's animation (ClubGoals: its own, or the generic), the scorers' letters as the board
     * shows them, their crest (null: a disc in their colours with their initial), the scorers' end on the right (an away
     * side drawn from the right), the area's size and the board's typeface. Kept when called again with the same; the
     * paths, shaders, the motif's picture and the words' measures are made here, never per frame.
     */
    public void prepare(ClubGoals.Club c, String letters, Bitmap crestImage, boolean fromRight, float width, float height,
            Typeface typeface) {
        String l = letters == null ? "" : letters;
        if (c == club && l.equals(code) && crestImage == crest && fromRight == right && Math.abs(width - w) < 0.5f
                && Math.abs(height - h) < 0.5f && typeface == face) return;
        club = c;
        code = l;
        crest = crestImage;
        right = fromRight;
        w = Math.max(1f, width);
        h = Math.max(1f, height);
        face = typeface;
        text.setTypeface(face);
        text.setTextAlign(Paint.Align.CENTER);
        initial = l.isEmpty() ? "" : l.substring(0, 1);
        // One solid colour from the sweep to the end: the club's main colour (its first), with a gloss of the same hue; its
        // ink (GOAL!'s, which reads on it) for the letters, and the motif's own colour where that reads too.
        main = BoardColours.opaque(c.sweep0);
        lit = new LinearGradient(0, 0, 0, h, new int[]{0x26FFFFFF, 0x00FFFFFF, 0x00000000, 0x1F000000},
                new float[]{0f, 0.45f, 0.6f, 1f}, Shader.TileMode.CLAMP);
        int tone = CompBug.toneOf(crestImage);
        crestGlow = tone != 0 && BoardColours.contrast(tone, main) < 2.0
                ? new android.graphics.PorterDuffColorFilter(c.ink, android.graphics.PorterDuff.Mode.SRC_IN) : null;
        motifColour = BoardColours.contrast(BoardColours.opaque(c.motifInk), main) >= 4.5 ? BoardColours.opaque(c.motifInk) : c.ink;
        shade = BoardColours.mix(motifColour, main, 0.55f);
        layout();
        motif();
    }

    /** Where everything sits, measured from the scorers' end (X() turns it round for an away side drawn from the right). */
    private void layout() {
        stripW = h * 0.09f;
        codeSize = h * 0.46f;
        tall = w < h * 2.6f;
        if (tall) {
            tallLayout();
            return;
        }
        crestY = regionY = h / 2f;
        panelTop = 0f;
        roomH = h;
        text.setLetterSpacing(0.02f);
        text.setTextSize(codeSize);
        float codeW = code.isEmpty() ? 0f : text.measureText(code);
        crestS = h * 0.74f;
        crestBig = h * 0.86f;
        showCode = codeW > 0;
        float codeL = stripW + h * 0.2f;
        float crestL = showCode ? codeL + codeW + h * 0.2f : stripW + h * 0.2f;
        regionL = crestL + crestS + h * 0.24f;
        regionR = w - h * 0.24f;
        if (showCode && regionR - regionL < h * 1.6f) {
            // too narrow for the letters as well: the crest stands for them
            showCode = false;
            crestL = stripW + h * 0.2f;
            regionL = crestL + crestS + h * 0.24f;
        }
        codeC = codeL + codeW / 2f;
        crestC = crestL + crestS / 2f;
        regionC = (regionL + Math.max(regionL + 1, regionR)) / 2f;
        float regionW = Math.max(1f, regionR - regionL);
        // GOAL!: each letter's middle from the word's, as big as the room allows
        text.setLetterSpacing(0.06f);
        text.setTextSize(100f);
        float total = text.measureText("GOAL!");
        goalSize = Math.min(h * 0.6f, regionW * 0.86f / Math.max(1f, total) * 100f);
        text.setTextSize(goalSize);
        float at = -text.measureText("GOAL!") / 2f;
        for (int i = 0; i < GOAL.length; i++) {
            float lw = text.measureText(GOAL[i]);
            goalX[i] = at + lw / 2f;
            at += lw;
        }
        goalHalf = -goalX[0] + goalSize * 0.4f;
        panelL = regionL - h * 0.12f;
        text.setLetterSpacing(0f);
    }

    /** A board nearer square: no letters (the board's own show round it), the crest up top, the rest across the lower half. */
    private void tallLayout() {
        showCode = false;
        stripW = Math.min(stripW, w * 0.05f);
        crestBig = Math.min(h * 0.62f, w * 0.5f);
        crestS = Math.min(h * 0.42f, w * 0.4f);
        crestC = w / 2f;
        crestY = h * 0.28f;
        roomH = h * 0.44f;
        regionY = h * 0.75f;
        regionL = stripW + w * 0.06f;
        regionR = w - w * 0.06f;
        regionC = (regionL + regionR) / 2f;
        panelL = 0f;
        panelTop = h * 0.53f;
        float regionW = Math.max(1f, regionR - regionL);
        text.setLetterSpacing(0.06f);
        text.setTextSize(100f);
        float total = text.measureText("GOAL!");
        goalSize = Math.min(roomH * 0.8f, regionW * 0.86f / Math.max(1f, total) * 100f);
        text.setTextSize(goalSize);
        float at = -text.measureText("GOAL!") / 2f;
        for (int i = 0; i < GOAL.length; i++) {
            float lw = text.measureText(GOAL[i]);
            goalX[i] = at + lw / 2f;
            at += lw;
        }
        goalHalf = -goalX[0] + goalSize * 0.4f;
        text.setLetterSpacing(0f);
    }

    /** The motif made for its room: a shape's path, an emoji's tinted picture, a phrase's letters measured. */
    private void motif() {
        ClubGoals.Club c = club;
        float regionW = Math.max(1f, regionR - regionL);
        kind = c.kind();
        String what = c.what();
        if (kind == 'e' && !emojiPicture(what, Math.round(Math.min(roomH * 0.9f, regionW * 0.9f)))) kind = 's';
        if (kind == 'p') {
            text.setLetterSpacing(0.04f);
            text.setTextSize(100f);
            float total = text.measureText(what);
            phraseSize = Math.max(roomH * 0.24f, Math.min(roomH * 0.5f, regionW * 0.92f / Math.max(1f, total) * 100f));
            text.setTextSize(phraseSize);
            int n = what.codePointCount(0, what.length());
            phrase = new String[n];
            phraseX = new float[n];
            float at = -text.measureText(what) / 2f;
            for (int i = 0, k = 0; i < what.length(); k++) {
                int cp = what.codePointAt(i);
                String s = new String(Character.toChars(cp));
                float lw = text.measureText(s);
                phrase[k] = s;
                phraseX[k] = at + lw / 2f;
                at += lw;
                i += Character.charCount(cp);
            }
            text.setLetterSpacing(0f);
        } else if (kind == 's') {
            String name = c.kind() == 's' ? what : "ball";
            float[] size = GoalShapes.fit(GoalShapes.has(name) ? name : "ball", shape, regionW * 0.9f, roomH * 0.88f, right);
            shapeW = size[0];
            shapeH = size[1];
        }
    }

    /**
     * An emoji as a silhouette in the club's colour: drawn once in the device's emoji font (its own colours), then each
     * pixel toned from the motif's colour (its light parts) to a deeper one of it (its dark parts), so it reads as one
     * picture in the club's colour with its features kept. False when the font has none for it.
     */
    private boolean emojiPicture(String codes, int size) {
        StringBuilder sb = new StringBuilder();
        for (String part : codes.split("-")) {
            try {
                sb.appendCodePoint(Integer.parseInt(part, 16));
            } catch (IllegalArgumentException e) {
                return false;
            }
        }
        int first = sb.codePointAt(0);
        if (first < 0x1F000 && sb.indexOf("\uFE0F") < 0) sb.append('\uFE0F');
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTextSize(size * 0.8f);
        p.setTextAlign(Paint.Align.CENTER);
        String s = sb.toString();
        if (!p.hasGlyph(s)) {
            // an older emoji font without the sequence (the black cat): its first picture alone
            s = new String(Character.toChars(first)) + (first < 0x1F000 ? "\uFE0F" : "");
            if (!p.hasGlyph(s)) return false;
        }
        size = Math.max(8, size);
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint.FontMetrics pm = p.getFontMetrics();
        cv.drawText(s, size / 2f, size / 2f - (pm.ascent + pm.descent) / 2f, p);
        int[] px = new int[size * size];
        b.getPixels(px, 0, size, 0, 0, size, size);
        int any = 0, ink = motifColour, deep = shade;
        for (int i = 0; i < px.length; i++) {
            int a = px[i] >>> 24;
            if (a == 0) continue;
            any++;
            int rr = (px[i] >> 16) & 0xFF, gg = (px[i] >> 8) & 0xFF, bb = px[i] & 0xFF;
            float lum = (0.299f * rr + 0.587f * gg + 0.114f * bb) / 255f;
            float k = inOut((lum - 0.1f) / 0.6f);
            px[i] = (a << 24) | (BoardColours.mix(deep, ink, k) & 0xFFFFFF);
        }
        if (any < size) {
            b.recycle();
            return false;
        }
        b.setPixels(px, 0, size, 0, 0, size, size);
        if (emoji != null && emoji != b) emoji.recycle();
        emoji = b;
        emojiS = size;
        return true;
    }

    /** x measured from the scorers' end, on the area. */
    private float X(float u) {
        return right ? w - u : u;
    }

    /** The slide off in its shorter time (a Lite tier). */
    public void lite(boolean on) {
        lite = on;
    }

    /** Drawn into the area at (x, y), t ms into the goal (prepare first); nothing outside it. */
    public void draw(Canvas cv, float x, float y, long t) {
        if (club == null || t < 0 || t >= TOTAL_MS) return;
        cv.save();
        cv.translate(x, y);
        cv.clipRect(0, 0, w, h);
        // out of the scorers' side and back into it: the strip's leading edge crosses the area (a home goal's to the right, an
        // away goal's to the left), its body going with it, clipped so that it comes from and goes into that end
        float vis = out(t, lite);
        if (vis <= 0f) {
            cv.restore();
            return;
        }
        float edge = Math.min(1f, vis) * w;
        if (!right) {
            cv.clipRect(0, 0, edge, h);
            cv.translate(edge - w, 0f);
        } else {
            cv.clipRect(w - edge, 0, w, h);
            cv.translate(w - edge, 0f);
        }
        boolean settled = t >= DARK_FROM + DARK_MS;
        // the club's colour, solid, across the whole strip (its gloss the same hue)
        fill.setShader(null);
        fill.setColor(main);
        cv.drawRect(0, 0, w, h, fill);
        fill.setShader(lit);
        cv.drawRect(0, 0, w, h, fill);
        fill.setShader(null);
        if (showCode && t >= DARK_FROM) {
            text.setTextSize(codeSize);
            text.setLetterSpacing(0.02f);
            text.setColor(club.ink);
            text.setAlpha(Math.round(255 * codeAlpha(t)));
            words(cv, code, X(codeC), h / 2f);
            text.setAlpha(255);
        }
        if (settled) crestAt(cv, t);
        goalPanel(cv, t);
        motifAt(cv, t);
        goalWord(cv, t);
        if (!settled && t >= CREST_FROM) crestAt(cv, t);
        cv.restore();
    }

    /** The crest: edge-on as a line, turning to face us in the middle, sliding beside the letters, then still. */
    private void crestAt(Canvas cv, long t) {
        float slide = crestSlide(t);
        float cx = X(w / 2f + (crestC - w / 2f) * slide);
        float s = crestBig + (crestS - crestBig) * slide, cy = h / 2f + (crestY - h / 2f) * slide;
        float turn = crestTurn(t);
        double rad = Math.toRadians(turn);
        float cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);
        if (Math.abs(cos) < 0.35f && t < CREST_FACED) {
            // its edge, a line growing to the crest's height, in GOAL!'s ink (it reads on the sweep)
            float grow = crestEdge(t), lh = s * 1.1f * grow, lw = Math.max(1.5f, h * 0.05f);
            line.setShader(null);
            line.setColor(club.ink);
            line.setAlpha(Math.round(255 * Math.min(1f, (0.35f - Math.abs(cos)) / 0.2f)));
            cv.drawRect(cx - lw / 2f, cy - lh / 2f, cx + lw / 2f, cy + lh / 2f, line);
            line.setAlpha(255);
        }
        if (Math.abs(cos) < 0.04f) return;
        float half = s / 2f, d = s * 3f;
        // the four corners turned about the upright through its middle, seen in perspective
        for (int i = 0; i < 4; i++) {
            float dx = i == 0 || i == 3 ? -half : half, dy = i < 2 ? -half : half;
            float z = dx * sin, k = d / (d + z);
            src[2 * i] = cx + dx;
            src[2 * i + 1] = cy + dy;
            dst[2 * i] = cx + dx * cos * k;
            dst[2 * i + 1] = cy + dy * k;
        }
        if (!m.setPolyToPoly(src, 0, dst, 0, 4)) return;
        cv.save();
        cv.concat(m);
        if (crest != null) {
            // bare: the crest alone, no disc or ring; a crest in the club's own colour (Liverpool's red on red) gets a soft glow
            // round its own shape in the strip's ink instead
            float k = s / Math.max(crest.getWidth(), crest.getHeight());
            float bw = crest.getWidth() * k, bh = crest.getHeight() * k;
            r.set(cx - bw / 2f, cy - bh / 2f, cx + bw / 2f, cy + bh / 2f);
            if (crestGlow != null) {
                float g = s * 0.03f, l0 = r.left, t0 = r.top, r0 = r.right, b0 = r.bottom;
                image.setColorFilter(crestGlow);
                image.setAlpha(120);
                for (int i = 0; i < 4; i++) {
                    float dx = i == 0 ? -g : i == 1 ? g : 0f, dy = i == 2 ? -g : i == 3 ? g : 0f;
                    r.set(l0 + dx, t0 + dy, r0 + dx, b0 + dy);
                    cv.drawBitmap(crest, null, r, image);
                }
                image.setAlpha(255);
                image.setColorFilter(null);
                r.set(l0, t0, r0, b0);
            }
            cv.drawBitmap(crest, null, r, image);
        } else {
            // no crest loaded: the club's code on its own, in the strip's ink (no circle)
            text.setTextSize(s * 0.42f);
            text.setLetterSpacing(0.02f);
            text.setColor(club.ink);
            words(cv, code.isEmpty() ? initial : code, cx, cy);
            text.setLetterSpacing(0f);
        }
        cv.restore();
    }

    /** GOAL!'s burst: a flash of white across the whole strip (the colour stays one throughout). */
    private void goalPanel(Canvas cv, long t) {
        float b = burst(t);
        if (b < 0f) return;
        r.set(0, panelTop, w, h);
        fill.setShader(null);
        fill.setColor(WHITE);
        fill.setAlpha(Math.round(70 * (1f - b)));
        cv.drawRect(r, fill);
        fill.setAlpha(255);
    }

    /** The motif: coming in from the far side, held with a little life, then going (bigger, fading) into GOAL!. */
    private void motifAt(Canvas cv, long t) {
        float in = motifIn(t), gone = motifOut(t);
        if (in <= 0f || gone >= 1f) return;
        float regionW = Math.max(1f, regionR - regionL), cx = X(regionC), cy = regionY;
        float ease = out(in), alpha = Math.min(1f, in * 1.6f) * (1f - gone) * (1f - gone);
        float away = (right ? -1f : 1f) * (1f - ease) * regionW * 0.45f;
        float held = t > MOTIF_FROM + MOTIF_MS ? (float) Math.sin((t - MOTIF_FROM - MOTIF_MS) / 160.0) * 0.025f : 0f;
        float scale = (0.86f + 0.14f * back(in)) * (1f + 0.22f * gone) + held;
        int colour = BoardColours.mix(motifColour, club.ink, gone);
        if (kind == 'p') {
            text.setTextSize(phraseSize);
            text.setLetterSpacing(0f);
            int n = phrase.length;
            for (int i = 0; i < n; i++) {
                // letter by letter, in from the far side
                float q = Math.max(0f, Math.min(1f, (in - i * 0.5f / Math.max(1, n)) / 0.5f));
                if (q <= 0f) continue;
                float lx = cx + phraseX[i] * scale + (right ? -1f : 1f) * (1f - out(q)) * roomH * 0.7f;
                text.setColor(colour);
                text.setAlpha(Math.round(255 * Math.min(1f, q * 1.5f) * (1f - gone) * (1f - gone)));
                words(cv, phrase[i], lx, cy);
            }
            text.setAlpha(255);
            return;
        }
        cv.save();
        cv.translate(cx + away, cy);
        cv.scale(scale, scale);
        if (kind == 'e' && emoji != null) {
            image.setAlpha(Math.round(255 * alpha));
            float half = emojiS / 2f;
            r.set(-half, -half, half, half);
            if (right) cv.scale(-1f, 1f);
            cv.drawBitmap(emoji, null, r, image);
            image.setAlpha(255);
        } else {
            // the football rolls in; the other shapes slide
            if (club.kind() != 's' || "ball".equals(club.what())) cv.rotate((float) Math.toDegrees(away / Math.max(1f, shapeH / 2f)));
            fill.setShader(null);
            fill.setColor(colour);
            fill.setAlpha(Math.round(255 * alpha));
            cv.drawPath(shape, fill);
            fill.setAlpha(255);
        }
        cv.restore();
    }

    /** GOAL!: its letters spread wide pulling together, the burst round it, then held. */
    private void goalWord(Canvas cv, long t) {
        float pull = letters(t);
        if (pull <= 0f) return;
        float spread = spread(pull), size = 0.72f + 0.28f * out(pull), b = burst(t);
        float pop = b >= 0f ? 1f + 0.1f * (float) Math.sin(Math.PI * b) : 1f;
        float cx = X(regionC), cy = regionY;
        text.setTextSize(goalSize * size * pop);
        text.setLetterSpacing(0f);
        text.setColor(club.ink);
        text.setAlpha(Math.round(255 * Math.min(1f, pull / 0.3f)));
        for (int i = 0; i < GOAL.length; i++) {
            float lx = cx + goalX[i] * size * pop + spread * (i - 2f) * goalSize * 0.9f;
            words(cv, GOAL[i], lx, cy);
        }
        text.setAlpha(255);
        if (b >= 0f) {
            // the burst: short rays out from round the word, fading
            line.setShader(null);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeWidth(Math.max(1.5f, roomH * 0.05f));
            line.setColor(club.ink);
            line.setAlpha(Math.round(230 * (1f - b)));
            float rx = goalHalf + roomH * 0.08f, ry = roomH * 0.36f, k0 = 1f + 0.25f * out(b), len = roomH * 0.2f * (1f - b * 0.6f);
            for (int i = 0; i < 10; i++) {
                double a = Math.PI * 2 * i / 10 + Math.PI / 10;
                float ux = (float) Math.cos(a), uy = (float) Math.sin(a);
                float x0 = cx + ux * rx * k0, y0 = cy + uy * ry * k0;
                cv.drawLine(x0, y0, x0 + ux * len, y0 + uy * len, line);
            }
            line.setAlpha(255);
            line.setStyle(Paint.Style.FILL);
        }
    }

    private void words(Canvas cv, String s, float cx, float cy) {
        text.getFontMetrics(fm);
        cv.drawText(s, cx, cy - (fm.ascent + fm.descent) / 2f, text);
    }

    /** Let go of the motif's picture (the board is gone). */
    public void release() {
        if (emoji != null) emoji.recycle();
        emoji = null;
        club = null;
    }
}
