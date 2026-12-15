package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

import java.util.Random;

/**
 * My team's marks by the board (MyTeam; both apps): the small "♥ FOLLOWING RIVERSIDE" tag at the board's corner (over it
 * when the board is in the bottom half, under it when in the top), and, as one of the club's goals reaches the picture, a
 * short celebration at the board's edge for CELEBRATE_MS: a soft glow of the club's colour round the board and a burst of
 * confetti in its colours from the board's edge facing the picture, kept to the board's corner of the screen, never over
 * the picture's centre. A TV with lighter motion gets the glow alone.
 *
 * <p>The view covers the layer; it draws only the tag (a picture made once for its words) and, while celebrating, the
 * confetti's corner, which alone is drawn again each frame. Nothing is made while drawing.
 */
public final class MyTeamMark extends View {
    public static final long CELEBRATE_MS = 2_500L;
    /** How many pieces of confetti, and how far they fly (in board heights). */
    static final int PIECES = 46;
    static final float REACH = 4.2f;

    private final Paint image = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG), glow = new Paint(), bit = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface inter;
    private final Rect board = new Rect();
    private final RectF area = new RectF(), piece = new RectF();
    private Bitmap tag;
    private String tagWords = "";
    private int colour = 0xFFE3263D, tagX, tagY;
    private boolean tagOn, lightMotion;
    private long celebrateAt = -1;
    /** The confetti, made once: each piece's angle, speed, size, spin, colour. */
    private final float[] ang = new float[PIECES], spd = new float[PIECES], sz = new float[PIECES], spin = new float[PIECES];
    private final int[] col = new int[PIECES];
    /** Celebrations started (the tests). */
    public int celebrations;

    public MyTeamMark(Context c) {
        super(c);
        Typeface t;
        try {
            t = Typeface.createFromAsset(c.getAssets(), "broadcast/fonts/Inter-600.ttf");
        } catch (RuntimeException e) {
            t = Typeface.DEFAULT_BOLD;
        }
        inter = t;
        setWillNotDraw(false);
    }

    /** Lighter motion (the TV's Lite and Light): the glow alone, no confetti. */
    public void lightMotion(boolean on) {
        lightMotion = on;
    }

    /** The board's rectangle on this view (empty: no board). */
    public void board(int l, int t, int r, int b) {
        if (board.left == l && board.top == t && board.right == r && board.bottom == b) return;
        board.set(l, t, r, b);
        placeTag();
        invalidate();
    }

    /** The club's colour (its board colour, MyTeam.boardColour) and its name for the tag; tag shown or not. */
    public void team(int colour, String name, boolean showTag) {
        int c = BoardColours.opaque(colour);
        String w = MyTeam.tag(name);
        boolean changed = c != this.colour || !w.equals(tagWords);
        this.colour = c;
        this.tagWords = w;
        if (changed || tag == null) makeTag();
        if (showTag != tagOn || changed) {
            tagOn = showTag;
            invalidate();
        }
    }

    /** The tag away (the club not playing now). */
    public void tagOff() {
        if (!tagOn) return;
        tagOn = false;
        invalidate();
    }

    public boolean tagShown() {
        return tagOn && tag != null && !board.isEmpty();
    }

    /** Where the tag is drawn now ({left, top, right, bottom}; empty when not). */
    public Rect tagRect() {
        if (!tagShown()) return new Rect();
        return new Rect(tagX, tagY, tagX + tag.getWidth(), tagY + tag.getHeight());
    }

    /** One of the club's goals on the picture now: the celebration at the board's edge. */
    public void celebrate() {
        if (board.isEmpty()) return;
        celebrations++;
        celebrateAt = SystemClock.uptimeMillis();
        Random r = new Random(celebrateAt);
        int[] cols = {colour, colour, 0xFFFFFFFF, 0xFFFFFFFF, BoardColours.mix(colour, 0xFFFFFFFF, 0.7f), MyTeam.deeper(colour, 0.25f)};
        for (int i = 0; i < PIECES; i++) {
            ang[i] = (float) Math.toRadians(195 + r.nextFloat() * 150);
            spd[i] = 0.35f + (float) Math.pow(r.nextFloat(), 0.7) * 0.65f;
            sz[i] = 0.08f + r.nextFloat() * 0.07f;
            spin[i] = r.nextFloat() * 6.28f;
            col[i] = cols[r.nextInt(cols.length)];
        }
        // the glow round the board, made once for this celebration
        float rad = Math.max(board.width(), board.height() * 3f) * 0.9f;
        glow.setShader(new RadialGradient(board.exactCenterX(), board.exactCenterY(), Math.max(1f, rad),
                BoardColours.withAlpha(colour, 120), BoardColours.withAlpha(colour, 0), Shader.TileMode.CLAMP));
        invalidate();
    }

    public boolean celebrating() {
        return celebrateAt >= 0 && SystemClock.uptimeMillis() - celebrateAt < CELEBRATE_MS;
    }

    /** The celebration over now (the board away, another channel). */
    public void stopCelebrating() {
        celebrateAt = -1;
        invalidate();
    }

    /** Pure: whether the board stands in the bottom half of a screen sh high (the tag and the confetti go up then). */
    static boolean low(Rect b, int sh) {
        return b.centerY() > sh / 2;
    }

    /**
     * Pure: where the confetti may fly for a board on a screen sw x sh: from its edge facing the picture out REACH board
     * heights, as wide as the board and a little more, inside the screen; never the picture's centre (the middle half
     * across and down). {left, top, right, bottom}.
     */
    static float[] confettiArea(Rect b, int sw, int sh) {
        float u = b.height(), reach = u * REACH;
        boolean low = low(b, sh);
        float l = Math.max(0, b.left - u * 1.2f), r = Math.min(sw, b.right + u * 0.6f);
        float t = low ? Math.max(0, b.top - reach) : b.bottom, bt = low ? b.top : Math.min(sh, b.bottom + reach);
        // keep out of the centre
        float cl = sw * 0.25f, cr = sw * 0.75f, ct = sh * 0.25f, cb = sh * 0.75f;
        if (r > cl && l < cr) {
            if (low) t = Math.max(t, cb);
            else bt = Math.min(bt, ct);
        }
        if (bt < t) bt = t;
        return new float[]{l, t, r, bt};
    }

    private void makeTag() {
        if (tag != null) tag.recycle();
        tag = null;
        int u = Math.max(12, board.height() > 0 ? Math.round(board.height() * 0.34f) : 30);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        p.setTypeface(inter);
        p.setTextSize(u * 0.44f);
        p.setLetterSpacing(0.08f);
        p.setColor(MyTeam.deeper(colour, 0.1f));
        int w = Math.round(u * 1.25f + p.measureText(tagWords) + u * 0.5f), h = u;
        tag = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(tag);
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
        f.setColor(0xFFFFFFFF);
        c.drawRoundRect(new RectF(0, 0, w, h), u * 0.28f, u * 0.28f, f);
        // the heart
        f.setColor(colour);
        float cx = u * 0.62f, cy = h / 2f, s = u * 0.5f, rr = s * 0.27f;
        c.drawCircle(cx - rr * 0.95f, cy - rr * 0.5f, rr, f);
        c.drawCircle(cx + rr * 0.95f, cy - rr * 0.5f, rr, f);
        Path hp = new Path();
        hp.moveTo(cx - s * 0.5f, cy - rr * 0.25f);
        hp.lineTo(cx + s * 0.5f, cy - rr * 0.25f);
        hp.lineTo(cx, cy + s * 0.48f);
        hp.close();
        c.drawPath(hp, f);
        c.drawText(tagWords, u * 1.12f, cy + p.getTextSize() * 0.36f, p);
        placeTag();
    }

    private void placeTag() {
        if (tag == null || board.isEmpty()) return;
        if (Math.abs(tag.getHeight() - Math.round(board.height() * 0.34f)) > 2 && board.height() > 0) {
            makeTag();
            return;
        }
        int gap = Math.max(4, board.height() / 8), sh = getHeight() > 0 ? getHeight() : 1080, sw = getWidth() > 0 ? getWidth() : 1920;
        // lined up with the board's outer edge (its left on the left half, its right on the right), kept on the screen
        int x = board.centerX() < sw / 2 ? board.left : board.right - tag.getWidth();
        tagX = Math.max(0, Math.min(x, sw - tag.getWidth()));
        tagY = low(board, sh) ? board.top - gap - tag.getHeight() : board.bottom + gap;
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        placeTag();
    }

    @Override protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        boolean on = celebrating();
        int sw = getWidth(), sh = getHeight();
        if (on && !board.isEmpty()) {
            float t = (now - celebrateAt) / (float) CELEBRATE_MS;
            float a = Math.min(1f, Math.min(t / 0.12f, (1f - t) / 0.32f));
            glow.setAlpha(Math.round(255 * Math.max(0f, a)));
            float rad = Math.max(board.width(), board.height() * 3f) * 0.9f;
            float[] ar = confettiArea(board, sw, sh);
            // the glow, kept to the board's corner as the confetti is
            int save = c.save();
            c.clipRect(Math.min(ar[0], board.left - rad * 0.3f), Math.min(ar[1], board.top - rad * 0.3f),
                    Math.max(ar[2], board.right + rad * 0.3f), Math.max(ar[3], board.bottom + rad * 0.3f));
            if (sw > 0) c.clipRect(0, 0, sw, sh);
            c.drawCircle(board.exactCenterX(), board.exactCenterY(), rad, glow);
            c.restoreToCount(save);
            if (!lightMotion) {
                area.set(ar[0], ar[1], ar[2], ar[3]);
                save = c.save();
                c.clipRect(area);
                boolean low = low(board, sh);
                float u = board.height(), ox = board.exactCenterX(), oy = low ? board.top : board.bottom;
                float secs = t * CELEBRATE_MS / 1000f;
                for (int i = 0; i < PIECES; i++) {
                    float d = spd[i] * u * REACH * (1f - (float) Math.pow(1f - Math.min(1f, t * 1.6f), 2));
                    float dir = low ? 1f : -1f;
                    float x = ox + (float) Math.cos(ang[i]) * d * 1.25f, y = oy + dir * (float) Math.sin(ang[i]) * d * 0.9f
                            + u * 0.8f * secs * secs;
                    float s = sz[i] * u * (1.2f - d / (u * REACH * 1.6f));
                    bit.setColor(col[i]);
                    bit.setAlpha(Math.round(255 * Math.max(0f, Math.min(1f, (1f - t) * 2.2f))));
                    c.save();
                    c.rotate((float) Math.toDegrees(spin[i] + secs * 5f), x, y);
                    piece.set(x - s, y - s * 0.45f, x + s, y + s * 0.45f);
                    c.drawRect(piece, bit);
                    c.restore();
                }
                c.restoreToCount(save);
            }
            // the celebration's corner drawn again next frame (only it)
            int pad = Math.round(rad * 0.3f);
            postInvalidateOnAnimation(Math.round(Math.min(ar[0], board.left - pad)), Math.round(Math.min(ar[1], board.top - pad)),
                    Math.round(Math.max(ar[2], board.right + pad)), Math.round(Math.max(ar[3], board.bottom + pad)));
        } else if (celebrateAt >= 0) {
            celebrateAt = -1;
        }
        if (tagShown()) c.drawBitmap(tag, tagX, tagY, image);
    }
}
