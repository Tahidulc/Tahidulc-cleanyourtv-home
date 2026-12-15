package com.gathin.homefieldtv;

import com.gathin.broadcast.OkKey;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;

import java.util.Locale;

/**
 * The colours, words and icons the screens drawn before the colour themes' tokens (Palette, Type) still use: the
 * theme's ground, panels and accent (Theme.apply sets them to the theme's: Homefield • Amber, 07's, until then), white
 * writing with the theme's greys under it, Inter throughout (text() is Type's), the rings round where the remote is,
 * line icons drawn as paths (the menu's among them), Homefield's mark, and a person's initials in a circle where there is
 * no photo. Sizes are design pixels of a 1920 x 1080 screen (Ui.f).
 */
final class Dark {
    private Dark() {}

    // The theme's colours (Theme sets them as the app starts; Homefield • Amber's until then).
    static int GROUND = 0xFF0B0B0F, RAIL = 0xFF1D1D22, PANEL = 0xFF1D1D22, CARD = 0xFF1D1D22, CARD_HI = 0xFF2A2A31;
    static final int TEXT = 0xFFFFFFFF, LINE = 0x1FFFFFFF;
    /** The greys under white writing: white at 80 %, then 07's second and third labels, over the theme's ground. */
    static int SOFT = 0xFFCECECF, MUTED = 0xFFB1B1BA, FAINT = 0xFF808087;
    /** The accent: the page the rail is on, the button the remote is on, the stars; the writing on it. */
    static int ACCENT = 0xFFFFB547, ACCENT_INK = 0xFF1E1606;
    /** The light accent (the part of a programme already shown); the New badge; the rings round where the remote is. */
    static int ACCENT_SOFT = 0xFFFFD08A, BADGE = 0xFFFFB547, RING = 0xFFFFFFFF;
    /** The guide's programme colours, picked by title. */
    static final int[] DEEP = Theme.DEEP.clone();

    /** Pure: a colour at an opacity (0 to 255). */
    static int alpha(int colour, int a) {
        return (colour & 0x00FFFFFF) | (Math.max(0, Math.min(255, a)) << 24);
    }

    /** Outfit: the scoreboards' own lettering (BoardPrefs). The screens write in Inter (Type). */
    static Typeface outfit = Typeface.DEFAULT;

    static void init(Context c) {
        Type.init(c);
        try {
            outfit = c.getResources().getFont(R.font.outfit);
        } catch (RuntimeException e) {
            outfit = Typeface.DEFAULT;
        }
    }

    /** Writing in Inter at a weight (Type.paint), size in design pixels. */
    static TextPaint text(float size, int weight, int color) {
        return Type.paint(size, weight, color);
    }

    static Paint fill(int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        return p;
    }

    static Paint line(int color, float width) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, Ui.f(width)));
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(color);
        return p;
    }

    /** The ring round where the remote is: white, just outside r, its corners following r's. */
    static void ring(Canvas c, RectF r, float radius, Paint ring) {
        float k = ring.getStrokeWidth() / 2f + Ui.f(3);
        c.drawRoundRect(r.left - k, r.top - k, r.right + k, r.bottom + k, radius + k, radius + k, ring);
    }

    private static final Path REPLAY = new Path();
    private static final RectF REPLAY_OVAL = new RectF();

    /**
     * Catch-up's mark: a circle arrow turning back (anticlockwise), open at the top, its head at half past one pointing
     * up and to the left, centred on (cx, cy) with radius r (screen pixels); the arc in stroke, the head in fill.
     */
    static void replay(Canvas c, float cx, float cy, float r, Paint stroke, Paint fill) {
        REPLAY_OVAL.set(cx - r, cy - r, cx + r, cy + r);
        c.drawArc(REPLAY_OVAL, 315f, 270f, false, stroke);
        float px = cx + r * 0.707f, py = cy - r * 0.707f, dx = -0.707f, dy = -0.707f, a = r * 0.8f;
        float nx = -dy, ny = dx;
        REPLAY.reset();
        REPLAY.moveTo(px + dx * a * 1.2f, py + dy * a * 1.2f);
        REPLAY.lineTo(px - dx * a * 0.4f + nx * a * 0.65f, py - dy * a * 0.4f + ny * a * 0.65f);
        REPLAY.lineTo(px - dx * a * 0.4f - nx * a * 0.65f, py - dy * a * 0.4f - ny * a * 0.65f);
        REPLAY.close();
        c.drawPath(REPLAY, fill);
    }

    private static final Path BELL = new Path();
    private static final RectF BELL_DOME = new RectF();

    /**
     * A reminder's mark: a bell, filled, centred on (cx, cy) and about 2r tall (screen pixels): its dome and flared
     * body, the rim across its foot, the clapper under it and the little knob on top.
     */
    static void bell(Canvas c, float cx, float cy, float r, Paint fill) {
        BELL.reset();
        BELL_DOME.set(cx - r * 0.62f, cy - r * 0.86f, cx + r * 0.62f, cy + r * 0.36f);
        BELL.moveTo(cx - r * 0.86f, cy + r * 0.52f);
        BELL.lineTo(cx - r * 0.62f, cy + r * 0.22f);
        BELL.lineTo(cx - r * 0.62f, cy - r * 0.24f);
        BELL.arcTo(BELL_DOME, 180f, 180f, false);
        BELL.lineTo(cx + r * 0.62f, cy + r * 0.22f);
        BELL.lineTo(cx + r * 0.86f, cy + r * 0.52f);
        BELL.close();
        c.drawPath(BELL, fill);
        c.drawCircle(cx, cy + r * 0.74f, r * 0.2f, fill);
        c.drawCircle(cx, cy - r * 0.9f, r * 0.13f, fill);
    }

    // ---- people ---------------------------------------------------------------------------------------------------

    private static final int[] FACES = {0xFF5B6CFF, 0xFFE0703A, 0xFF2E9D72, 0xFF9B5DE5, 0xFF1F9AA8, 0xFFC0485A, 0xFFB08A1E, 0xFF5E7186};

    /** Pure: "Liam Neeson" as "LN", "Cher" as "C". */
    static String initials(String name) {
        if (name == null) return "";
        String[] w = name.trim().split("\\s+");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < w.length; i++) {
            String s = w[i];
            if (s.isEmpty()) continue;
            int cp = s.codePointAt(0);
            if (!Character.isLetter(cp)) continue;
            // The first name's letter, then the last name's.
            if (b.length() == 0 || i == w.length - 1) b.appendCodePoint(Character.toUpperCase(cp));
            if (b.length() >= 2) break;
        }
        return b.toString();
    }

    /** Pure: a person's circle colour, the same for the same name. */
    static int face(String name) {
        int h = name == null ? 0 : name.trim().toLowerCase(Locale.ROOT).hashCode();
        return FACES[Math.floorMod(h, FACES.length)];
    }

    /** A person with no photo: their initials in a circle of their own colour. */
    static void avatar(Canvas c, float cx, float cy, float r, String name, Paint disc, TextPaint ink) {
        disc.setColor(face(name));
        c.drawCircle(cx, cy, r, disc);
        String s = initials(name);
        float w = ink.measureText(s);
        Paint.FontMetrics fm = ink.getFontMetrics();
        OkKey.text(c, s, cx - w / 2f, cy - (fm.ascent + fm.descent) / 2f, ink);
    }

    // ---- icons, drawn in a box of side s centred on (cx, cy) -----------------------------------------------------

    static final int HOME = 0, GUIDE = 1, FILMS = 2, SHOWS = 3, SEARCH = 4, SETTINGS = 5, HEART = 6, HEART_FULL = 7,
            RESTART = 8, PLAY = 9, INFO = 10, LIST = 11, GRID = 12, RESUME = 13, STAR = 14, FOLDER = 15, LIVE = 16;
    /** The menu's: a TV with a play shape (the guide), a clapperboard (Movies), stacked screens (TV shows), record, a
     *  bookmark (My list), a cogwheel (Settings); and a tick and an outline star. */
    static final int TV = 17, CLAPPER = 18, STACK = 19, RECORD = 20, BOOKMARK = 21, CHECK = 22, STAR_LINE = 23, GEAR = 24;
    /**
     * The player's: a clock with an arrow round it (History, a programme from the archive), a camera (the picture), a
     * speaker (the sound), the sound's offset (◀ • ▶), CC, the picture's shape, the sleep timer (struck through while
     * off), a TV with a cog (the channel's options), the way out, a bin, the TV guide's sheet, and the transport's skips,
     * rewind, pause and fast forward.
     */
    static final int HISTORY = 25, VIDEO = 26, SPEAKER = 27, OFFSET = 28, CAPTIONS = 29, SHAPE = 30, TIMER = 31,
            TIMER_OFF = 32, OPTIONS = 33, EXIT = 34, BIN = 35, SHEET = 36, SKIP_BACK = 37, REWIND = 38, PAUSE = 39,
            FORWARD = 40, SKIP_NEXT = 41;

    private static final Path P = new Path();
    private static final RectF ARC = new RectF();

    static void icon(Canvas c, int kind, float cx, float cy, float s, Paint stroke, Paint solid) {
        float h = s / 2f;
        Path p = P;
        p.reset();
        switch (kind) {
            case HOME:
                p.moveTo(cx - h * 0.78f, cy - h * 0.05f);
                p.lineTo(cx, cy - h * 0.8f);
                p.lineTo(cx + h * 0.78f, cy - h * 0.05f);
                c.drawPath(p, stroke);
                p.reset();
                p.moveTo(cx - h * 0.58f, cy - h * 0.2f);
                p.lineTo(cx - h * 0.58f, cy + h * 0.78f);
                p.lineTo(cx + h * 0.58f, cy + h * 0.78f);
                p.lineTo(cx + h * 0.58f, cy - h * 0.2f);
                c.drawPath(p, stroke);
                c.drawLine(cx - h * 0.18f, cy + h * 0.78f, cx - h * 0.18f, cy + h * 0.3f, stroke);
                c.drawLine(cx - h * 0.18f, cy + h * 0.3f, cx + h * 0.18f, cy + h * 0.3f, stroke);
                c.drawLine(cx + h * 0.18f, cy + h * 0.3f, cx + h * 0.18f, cy + h * 0.78f, stroke);
                break;
            case GUIDE:
                // An open book of programmes: two pages.
                p.moveTo(cx, cy - h * 0.55f);
                p.quadTo(cx - h * 0.45f, cy - h * 0.8f, cx - h * 0.85f, cy - h * 0.62f);
                p.lineTo(cx - h * 0.85f, cy + h * 0.68f);
                p.quadTo(cx - h * 0.45f, cy + h * 0.52f, cx, cy + h * 0.78f);
                p.quadTo(cx + h * 0.45f, cy + h * 0.52f, cx + h * 0.85f, cy + h * 0.68f);
                p.lineTo(cx + h * 0.85f, cy - h * 0.62f);
                p.quadTo(cx + h * 0.45f, cy - h * 0.8f, cx, cy - h * 0.55f);
                c.drawPath(p, stroke);
                c.drawLine(cx, cy - h * 0.55f, cx, cy + h * 0.78f, stroke);
                break;
            case LIVE:
                // A mast sending out waves.
                c.drawCircle(cx, cy - h * 0.15f, h * 0.12f, solid);
                c.drawLine(cx, cy - h * 0.05f, cx - h * 0.35f, cy + h * 0.8f, stroke);
                c.drawLine(cx, cy - h * 0.05f, cx + h * 0.35f, cy + h * 0.8f, stroke);
                ARC.set(cx - h * 0.5f, cy - h * 0.65f, cx + h * 0.5f, cy + h * 0.35f);
                c.drawArc(ARC, 200, 50, false, stroke);
                c.drawArc(ARC, 290, 50, false, stroke);
                ARC.set(cx - h * 0.85f, cy - h * 1.0f, cx + h * 0.85f, cy + h * 0.7f);
                c.drawArc(ARC, 200, 45, false, stroke);
                c.drawArc(ARC, 295, 45, false, stroke);
                break;
            case FILMS:
                // A strip of film.
                c.drawRoundRect(cx - h * 0.7f, cy - h * 0.85f, cx + h * 0.7f, cy + h * 0.85f, h * 0.15f, h * 0.15f, stroke);
                c.drawLine(cx - h * 0.35f, cy - h * 0.85f, cx - h * 0.35f, cy + h * 0.85f, stroke);
                c.drawLine(cx + h * 0.35f, cy - h * 0.85f, cx + h * 0.35f, cy + h * 0.85f, stroke);
                c.drawLine(cx - h * 0.35f, cy, cx + h * 0.35f, cy, stroke);
                for (int i = -1; i <= 1; i += 2) {
                    c.drawLine(cx - h * 0.7f, cy + i * h * 0.42f, cx - h * 0.35f, cy + i * h * 0.42f, stroke);
                    c.drawLine(cx + h * 0.35f, cy + i * h * 0.42f, cx + h * 0.7f, cy + i * h * 0.42f, stroke);
                }
                break;
            case SHOWS:
                // A screen on a stand.
                c.drawRoundRect(cx - h * 0.85f, cy - h * 0.7f, cx + h * 0.85f, cy + h * 0.45f, h * 0.15f, h * 0.15f, stroke);
                c.drawLine(cx - h * 0.35f, cy + h * 0.82f, cx + h * 0.35f, cy + h * 0.82f, stroke);
                c.drawLine(cx, cy + h * 0.45f, cx, cy + h * 0.82f, stroke);
                break;
            case SEARCH:
                c.drawCircle(cx - h * 0.15f, cy - h * 0.15f, h * 0.55f, stroke);
                c.drawLine(cx + h * 0.25f, cy + h * 0.25f, cx + h * 0.75f, cy + h * 0.75f, stroke);
                break;
            case SETTINGS: {
                c.drawCircle(cx, cy, h * 0.28f, stroke);
                for (int i = 0; i < 8; i++) {
                    double ang = Math.PI * i / 4;
                    float x0 = cx + (float) Math.cos(ang) * h * 0.55f, y0 = cy + (float) Math.sin(ang) * h * 0.55f;
                    float x1 = cx + (float) Math.cos(ang) * h * 0.82f, y1 = cy + (float) Math.sin(ang) * h * 0.82f;
                    c.drawLine(x0, y0, x1, y1, stroke);
                }
                c.drawCircle(cx, cy, h * 0.58f, stroke);
                break;
            }
            case HEART:
            case HEART_FULL:
                p.moveTo(cx, cy + h * 0.72f);
                p.cubicTo(cx - h * 1.05f, cy, cx - h * 0.62f, cy - h * 0.95f, cx, cy - h * 0.38f);
                p.cubicTo(cx + h * 0.62f, cy - h * 0.95f, cx + h * 1.05f, cy, cx, cy + h * 0.72f);
                p.close();
                c.drawPath(p, kind == HEART_FULL ? solid : stroke);
                break;
            case RESTART: {
                ARC.set(cx - h * 0.62f, cy - h * 0.62f, cx + h * 0.62f, cy + h * 0.62f);
                c.drawArc(ARC, -60, 300, false, stroke);
                float tx = cx + (float) Math.cos(Math.toRadians(-60)) * h * 0.62f, ty = cy + (float) Math.sin(Math.toRadians(-60)) * h * 0.62f;
                p.moveTo(tx - h * 0.32f, ty - h * 0.12f);
                p.lineTo(tx + h * 0.06f, ty + h * 0.02f);
                p.lineTo(tx - h * 0.02f, ty + h * 0.4f);
                c.drawPath(p, stroke);
                break;
            }
            case PLAY:
                p.moveTo(cx - h * 0.45f, cy - h * 0.7f);
                p.lineTo(cx + h * 0.7f, cy);
                p.lineTo(cx - h * 0.45f, cy + h * 0.7f);
                p.close();
                c.drawPath(p, solid);
                break;
            case INFO:
                c.drawCircle(cx, cy, h * 0.78f, stroke);
                c.drawLine(cx, cy - h * 0.08f, cx, cy + h * 0.4f, stroke);
                c.drawCircle(cx, cy - h * 0.38f, Math.max(1f, stroke.getStrokeWidth() * 0.7f), solid);
                break;
            case LIST:
                for (int i = -1; i <= 1; i++) {
                    c.drawCircle(cx - h * 0.62f, cy + i * h * 0.5f, Math.max(1f, stroke.getStrokeWidth() * 0.7f), solid);
                    c.drawLine(cx - h * 0.3f, cy + i * h * 0.5f, cx + h * 0.75f, cy + i * h * 0.5f, stroke);
                }
                break;
            case GRID:
                for (int i = -1; i <= 1; i++) {
                    for (int j = -1; j <= 1; j++) {
                        float x = cx + i * h * 0.55f, y = cy + j * h * 0.55f, q = h * 0.17f;
                        c.drawRect(x - q, y - q, x + q, y + q, stroke);
                    }
                }
                break;
            case RESUME:
                c.drawRoundRect(cx - h * 0.8f, cy - h * 0.62f, cx + h * 0.8f, cy + h * 0.62f, h * 0.14f, h * 0.14f, stroke);
                p.moveTo(cx - h * 0.2f, cy - h * 0.3f);
                p.lineTo(cx + h * 0.32f, cy);
                p.lineTo(cx - h * 0.2f, cy + h * 0.3f);
                p.close();
                c.drawPath(p, solid);
                break;
            case STAR:
                Ui.drawStar(c, cx, cy, h * 0.9f, solid);
                break;
            case FOLDER:
                p.moveTo(cx - h * 0.85f, cy - h * 0.55f);
                p.lineTo(cx - h * 0.25f, cy - h * 0.55f);
                p.lineTo(cx - h * 0.1f, cy - h * 0.38f);
                p.lineTo(cx + h * 0.85f, cy - h * 0.38f);
                p.lineTo(cx + h * 0.85f, cy + h * 0.62f);
                p.lineTo(cx - h * 0.85f, cy + h * 0.62f);
                p.close();
                c.drawPath(p, stroke);
                break;
            case TV:
                c.drawRoundRect(cx - h * 0.88f, cy - h * 0.72f, cx + h * 0.88f, cy + h * 0.5f, h * 0.14f, h * 0.14f, stroke);
                c.drawLine(cx - h * 0.4f, cy + h * 0.84f, cx + h * 0.4f, cy + h * 0.84f, stroke);
                p.moveTo(cx - h * 0.18f, cy - h * 0.4f);
                p.lineTo(cx + h * 0.32f, cy - h * 0.11f);
                p.lineTo(cx - h * 0.18f, cy + h * 0.18f);
                p.close();
                c.drawPath(p, solid);
                break;
            case CLAPPER:
                c.drawRoundRect(cx - h * 0.85f, cy - h * 0.36f, cx + h * 0.85f, cy + h * 0.8f, h * 0.1f, h * 0.1f, stroke);
                c.drawRect(cx - h * 0.85f, cy - h * 0.78f, cx + h * 0.85f, cy - h * 0.36f, stroke);
                for (int i = -1; i <= 1; i++) {
                    c.drawLine(cx + i * h * 0.55f - h * 0.12f, cy - h * 0.78f, cx + i * h * 0.55f + h * 0.12f, cy - h * 0.36f, stroke);
                }
                break;
            case STACK:
                c.drawRoundRect(cx - h * 0.85f, cy - h * 0.3f, cx + h * 0.85f, cy + h * 0.82f, h * 0.12f, h * 0.12f, stroke);
                c.drawLine(cx - h * 0.62f, cy - h * 0.56f, cx + h * 0.62f, cy - h * 0.56f, stroke);
                c.drawLine(cx - h * 0.38f, cy - h * 0.82f, cx + h * 0.38f, cy - h * 0.82f, stroke);
                p.moveTo(cx - h * 0.16f, cy - h * 0.02f);
                p.lineTo(cx + h * 0.28f, cy + h * 0.26f);
                p.lineTo(cx - h * 0.16f, cy + h * 0.54f);
                p.close();
                c.drawPath(p, solid);
                break;
            case RECORD:
                c.drawCircle(cx, cy, h * 0.82f, stroke);
                c.drawCircle(cx, cy, h * 0.36f, solid);
                break;
            case BOOKMARK:
                p.moveTo(cx - h * 0.56f, cy - h * 0.82f);
                p.lineTo(cx + h * 0.56f, cy - h * 0.82f);
                p.lineTo(cx + h * 0.56f, cy + h * 0.86f);
                p.lineTo(cx, cy + h * 0.42f);
                p.lineTo(cx - h * 0.56f, cy + h * 0.86f);
                p.close();
                c.drawPath(p, stroke);
                break;
            case CHECK:
                p.moveTo(cx - h * 0.62f, cy + h * 0.02f);
                p.lineTo(cx - h * 0.18f, cy + h * 0.46f);
                p.lineTo(cx + h * 0.66f, cy - h * 0.42f);
                c.drawPath(p, stroke);
                break;
            case STAR_LINE:
                Ui.drawStar(c, cx, cy, h * 0.9f, stroke);
                break;
            case GEAR: {
                // Eight teeth round the wheel, a hole in its middle.
                float body = h * 0.6f, tip = h * 0.88f;
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI * i / 4;
                    for (int k = 0; k < 4; k++) {
                        double at = a + Math.toRadians(k == 0 ? -17 : k == 1 ? -9 : k == 2 ? 9 : 17);
                        float rad = k == 0 || k == 3 ? body : tip;
                        float x = cx + (float) Math.cos(at) * rad, y = cy + (float) Math.sin(at) * rad;
                        if (i == 0 && k == 0) p.moveTo(x, y);
                        else p.lineTo(x, y);
                    }
                }
                p.close();
                c.drawPath(p, stroke);
                c.drawCircle(cx, cy, h * 0.28f, stroke);
                break;
            }
            default:
                player(c, kind, cx, cy, h, p, stroke, solid);
                break;
        }
    }

    /** The player's icons (HISTORY … SKIP_NEXT), in the same box and strokes as the rest. */
    private static void player(Canvas c, int kind, float cx, float cy, float h, Path p, Paint stroke, Paint solid) {
        switch (kind) {
            case HISTORY: {
                // A clock face, an arrow running back round it from the left.
                ARC.set(cx - h * 0.72f, cy - h * 0.72f, cx + h * 0.72f, cy + h * 0.72f);
                c.drawArc(ARC, 150, 300, false, stroke);
                float ax = cx + (float) Math.cos(Math.toRadians(150)) * h * 0.72f, ay = cy + (float) Math.sin(Math.toRadians(150)) * h * 0.72f;
                p.moveTo(ax - h * 0.3f, ay - h * 0.18f);
                p.lineTo(ax, ay + h * 0.02f);
                p.lineTo(ax + h * 0.2f, ay - h * 0.28f);
                c.drawPath(p, stroke);
                c.drawLine(cx, cy - h * 0.38f, cx, cy, stroke);
                c.drawLine(cx, cy, cx + h * 0.28f, cy + h * 0.2f, stroke);
                break;
            }
            case VIDEO:
                c.drawRoundRect(cx - h * 0.85f, cy - h * 0.5f, cx + h * 0.32f, cy + h * 0.5f, h * 0.1f, h * 0.1f, stroke);
                p.moveTo(cx + h * 0.32f, cy - h * 0.12f);
                p.lineTo(cx + h * 0.82f, cy - h * 0.42f);
                p.lineTo(cx + h * 0.82f, cy + h * 0.42f);
                p.lineTo(cx + h * 0.32f, cy + h * 0.12f);
                p.close();
                c.drawPath(p, solid);
                break;
            case SPEAKER:
                p.moveTo(cx - h * 0.82f, cy - h * 0.26f);
                p.lineTo(cx - h * 0.46f, cy - h * 0.26f);
                p.lineTo(cx - h * 0.02f, cy - h * 0.66f);
                p.lineTo(cx - h * 0.02f, cy + h * 0.66f);
                p.lineTo(cx - h * 0.46f, cy + h * 0.26f);
                p.lineTo(cx - h * 0.82f, cy + h * 0.26f);
                p.close();
                c.drawPath(p, stroke);
                ARC.set(cx - h * 0.2f, cy - h * 0.36f, cx + h * 0.36f, cy + h * 0.36f);
                c.drawArc(ARC, -55, 110, false, stroke);
                ARC.set(cx - h * 0.3f, cy - h * 0.72f, cx + h * 0.78f, cy + h * 0.72f);
                c.drawArc(ARC, -55, 110, false, stroke);
                break;
            case OFFSET:
                // ◀ • ▶
                p.moveTo(cx - h * 0.88f, cy);
                p.lineTo(cx - h * 0.42f, cy - h * 0.36f);
                p.lineTo(cx - h * 0.42f, cy + h * 0.36f);
                p.close();
                p.moveTo(cx + h * 0.88f, cy);
                p.lineTo(cx + h * 0.42f, cy - h * 0.36f);
                p.lineTo(cx + h * 0.42f, cy + h * 0.36f);
                p.close();
                c.drawPath(p, solid);
                c.drawCircle(cx, cy, h * 0.16f, solid);
                break;
            case CAPTIONS: {
                c.drawRoundRect(cx - h * 0.86f, cy - h * 0.62f, cx + h * 0.86f, cy + h * 0.62f, h * 0.14f, h * 0.14f, stroke);
                // Two Cs.
                for (int i = -1; i <= 1; i += 2) {
                    float ox = cx + i * h * 0.34f;
                    ARC.set(ox - h * 0.26f, cy - h * 0.26f, ox + h * 0.26f, cy + h * 0.26f);
                    c.drawArc(ARC, 45, 270, false, stroke);
                }
                break;
            }
            case SHAPE: {
                c.drawRoundRect(cx - h * 0.86f, cy - h * 0.66f, cx + h * 0.86f, cy + h * 0.66f, h * 0.12f, h * 0.12f, stroke);
                float k = h * 0.3f, x0 = cx - h * 0.56f, y0 = cy - h * 0.36f, x1 = cx + h * 0.56f, y1 = cy + h * 0.36f;
                c.drawLine(x0, y0, x0 + k, y0, stroke);
                c.drawLine(x0, y0, x0, y0 + k, stroke);
                c.drawLine(x1, y1, x1 - k, y1, stroke);
                c.drawLine(x1, y1, x1, y1 - k, stroke);
                break;
            }
            case TIMER:
            case TIMER_OFF:
                c.drawCircle(cx, cy + h * 0.1f, h * 0.68f, stroke);
                c.drawLine(cx - h * 0.2f, cy - h * 0.82f, cx + h * 0.2f, cy - h * 0.82f, stroke);
                c.drawLine(cx, cy - h * 0.82f, cx, cy - h * 0.58f, stroke);
                c.drawLine(cx, cy + h * 0.1f, cx, cy - h * 0.3f, stroke);
                if (kind == TIMER_OFF) c.drawLine(cx - h * 0.78f, cy - h * 0.62f, cx + h * 0.78f, cy + h * 0.86f, stroke);
                break;
            case OPTIONS: {
                c.drawRoundRect(cx - h * 0.88f, cy - h * 0.66f, cx + h * 0.88f, cy + h * 0.56f, h * 0.12f, h * 0.12f, stroke);
                c.drawLine(cx - h * 0.4f, cy + h * 0.84f, cx + h * 0.4f, cy + h * 0.84f, stroke);
                // A small cog in the screen.
                float r = h * 0.26f;
                c.drawCircle(cx, cy - h * 0.05f, r, stroke);
                for (int i = 0; i < 6; i++) {
                    double a = Math.PI * i / 3;
                    float x0 = cx + (float) Math.cos(a) * r, y0 = cy - h * 0.05f + (float) Math.sin(a) * r;
                    float x1 = cx + (float) Math.cos(a) * r * 1.5f, y1 = cy - h * 0.05f + (float) Math.sin(a) * r * 1.5f;
                    c.drawLine(x0, y0, x1, y1, stroke);
                }
                break;
            }
            case EXIT:
                p.moveTo(cx + h * 0.2f, cy - h * 0.82f);
                p.lineTo(cx - h * 0.78f, cy - h * 0.82f);
                p.lineTo(cx - h * 0.78f, cy + h * 0.82f);
                p.lineTo(cx + h * 0.2f, cy + h * 0.82f);
                c.drawPath(p, stroke);
                c.drawLine(cx - h * 0.3f, cy, cx + h * 0.86f, cy, stroke);
                p.reset();
                p.moveTo(cx + h * 0.52f, cy - h * 0.34f);
                p.lineTo(cx + h * 0.86f, cy);
                p.lineTo(cx + h * 0.52f, cy + h * 0.34f);
                c.drawPath(p, stroke);
                break;
            case BIN:
                c.drawLine(cx - h * 0.78f, cy - h * 0.6f, cx + h * 0.78f, cy - h * 0.6f, stroke);
                c.drawLine(cx - h * 0.24f, cy - h * 0.6f, cx - h * 0.24f, cy - h * 0.84f, stroke);
                c.drawLine(cx - h * 0.24f, cy - h * 0.84f, cx + h * 0.24f, cy - h * 0.84f, stroke);
                c.drawLine(cx + h * 0.24f, cy - h * 0.84f, cx + h * 0.24f, cy - h * 0.6f, stroke);
                c.drawRoundRect(cx - h * 0.6f, cy - h * 0.6f, cx + h * 0.6f, cy + h * 0.86f, h * 0.1f, h * 0.1f, stroke);
                c.drawLine(cx - h * 0.2f, cy - h * 0.28f, cx - h * 0.2f, cy + h * 0.56f, stroke);
                c.drawLine(cx + h * 0.2f, cy - h * 0.28f, cx + h * 0.2f, cy + h * 0.56f, stroke);
                break;
            case SHEET:
                // The guide's tile: a sheet with lines of programmes.
                c.drawRoundRect(cx - h * 0.8f, cy - h * 0.8f, cx + h * 0.8f, cy + h * 0.8f, h * 0.14f, h * 0.14f, stroke);
                c.drawLine(cx - h * 0.42f, cy - h * 0.32f, cx + h * 0.42f, cy - h * 0.32f, stroke);
                c.drawLine(cx - h * 0.42f, cy + h * 0.04f, cx + h * 0.16f, cy + h * 0.04f, stroke);
                c.drawLine(cx - h * 0.42f, cy + h * 0.4f, cx + h * 0.02f, cy + h * 0.4f, stroke);
                break;
            case SKIP_BACK:
            case SKIP_NEXT: {
                int d = kind == SKIP_NEXT ? 1 : -1;
                p.moveTo(cx - d * h * 0.42f, cy - h * 0.56f);
                p.lineTo(cx + d * h * 0.42f, cy);
                p.lineTo(cx - d * h * 0.42f, cy + h * 0.56f);
                p.close();
                c.drawPath(p, solid);
                c.drawLine(cx + d * h * 0.56f, cy - h * 0.56f, cx + d * h * 0.56f, cy + h * 0.56f, stroke);
                break;
            }
            case REWIND:
            case FORWARD: {
                // Two triangles side by side, pointing the way it goes.
                int d = kind == FORWARD ? 1 : -1;
                p.moveTo(cx - d * h * 0.58f, cy - h * 0.5f);
                p.lineTo(cx, cy);
                p.lineTo(cx - d * h * 0.58f, cy + h * 0.5f);
                p.close();
                p.moveTo(cx, cy - h * 0.5f);
                p.lineTo(cx + d * h * 0.58f, cy);
                p.lineTo(cx, cy + h * 0.5f);
                p.close();
                c.drawPath(p, solid);
                break;
            }
            case PAUSE:
                c.drawRect(cx - h * 0.44f, cy - h * 0.6f, cx - h * 0.14f, cy + h * 0.6f, solid);
                c.drawRect(cx + h * 0.14f, cy - h * 0.6f, cx + h * 0.44f, cy + h * 0.6f, solid);
                break;
            default:
                break;
        }
    }

    /** Homefield's own mark: an amber rounded square with a house and a play shape cut into it. */
    static void mark(Canvas c, float x, float y, float s, Paint amber, Paint ink) {
        c.drawRoundRect(x, y, x + s, y + s, s * 0.26f, s * 0.26f, amber);
        Path p = P;
        p.reset();
        float cx = x + s / 2f;
        p.moveTo(cx, y + s * 0.2f);
        p.lineTo(x + s * 0.8f, y + s * 0.46f);
        p.lineTo(x + s * 0.8f, y + s * 0.8f);
        p.lineTo(x + s * 0.2f, y + s * 0.8f);
        p.lineTo(x + s * 0.2f, y + s * 0.46f);
        p.close();
        c.drawPath(p, ink);
        p.reset();
        p.moveTo(cx - s * 0.08f, y + s * 0.47f);
        p.lineTo(cx + s * 0.13f, y + s * 0.6f);
        p.lineTo(cx - s * 0.08f, y + s * 0.73f);
        p.close();
        c.drawPath(p, amber);
    }
}
