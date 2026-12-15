package com.gathin.homefieldtv;

import com.gathin.broadcast.OkKey;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.text.TextPaint;
import android.view.View;

import com.gathin.broadcast.FamilyPicks;
import com.gathin.broadcast.PreStrip;

import java.util.ArrayList;
import java.util.List;

/**
 * The family's predictions at full time, by the board (BoardPicks): FAMILY PREDICTIONS and the final score at its head,
 * then a line each who picked the game, their pick, a tick or a cross with "exact +3", "result +1" or "no points", and
 * their total for the season, the game's best starred on a lighter line. In the colours of the board's own strip
 * (BoardBug.preStripLook: Team Capsule's deep pill colour, the Sky boards' royal blue). Drawn by hand, a few dozen
 * shapes, only when it changes.
 */
final class PicksCard extends View {
    /** Its width, its head, a line, in design pixels (Ui.f). */
    static final float W = 560f, HEAD = 58f, COLS = 34f, ROW = 56f, PAD = 14f;
    /** At most this many lines (the best first). */
    static final int MAX_ROWS = 6;

    private List<FamilyPicks.Row> rows = new ArrayList<>();
    private String result = "";
    private PreStrip.Look look = new PreStrip.Look();

    private final TextPaint title = Dark.text(19, Type.SEMIBOLD, 0xFFFFFFFF), pill = Dark.text(18, Type.BOLD, 0xFFFFFFFF),
            col = Dark.text(12.5f, Type.SEMIBOLD, 0x99FFFFFF), name = Dark.text(24, Type.BOLD, 0xFFFFFFFF),
            pick = Dark.text(22, Type.BOLD, 0xFFFFFFFF), words = Dark.text(19, Type.MEDIUM, 0xE6FFFFFF),
            plus = Dark.text(19, Type.BOLD, 0xFF34D399), total = Dark.text(26, Type.BOLD, 0xFFFFFFFF),
            letter = Dark.text(19, Type.BOLD, 0xFFFFFFFF);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), mark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Path path = new Path();
    /** The card's shade, made again only when its height or colour changes. */
    private android.graphics.Shader shade;
    private float shadeH;
    private int shadeOf;

    PicksCard(Context c) {
        super(c);
        title.setLetterSpacing(0.12f);
        col.setLetterSpacing(0.14f);
        // the scoreboards' own lettering (Outfit), heavy as the boards draw it
        for (TextPaint p : new TextPaint[]{name, pick, total}) {
            p.setTypeface(Dark.outfit);
            p.setFontVariationSettings("'wght' 700");
        }
        mark.setStyle(Paint.Style.STROKE);
        mark.setStrokeCap(Paint.Cap.ROUND);
        mark.setStrokeJoin(Paint.Join.ROUND);
        setVisibility(GONE);
    }

    /** What it shows: the lines (the best first), the final score, the board's strip colours. */
    void set(List<FamilyPicks.Row> rows, int h, int a, PreStrip.Look look) {
        this.rows = rows.size() > MAX_ROWS ? new ArrayList<>(rows.subList(0, MAX_ROWS)) : rows;
        this.result = "FT  " + FamilyPicks.score(h, a);
        if (look != null) this.look = look;
        invalidate();
    }

    List<FamilyPicks.Row> rows() {
        return rows;
    }

    /** Its size on the screen, in pixels: {width, height}. */
    int[] size() {
        return new int[]{Math.round(Ui.f(W)), Math.round(Ui.f(HEAD + COLS + rows.size() * ROW + PAD))};
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float round = Ui.f(16), pad = Ui.f(PAD);
        int ink = look.ink, dim = look.dim;
        // the card: the strip's ground, a little darker at its foot
        if (shade == null || shadeH != h || shadeOf != look.ground) {
            shade = new android.graphics.LinearGradient(0, 0, 0, h, opaque(look.ground), darker(opaque(look.ground), 0.72f),
                    android.graphics.Shader.TileMode.CLAMP);
            shadeH = h;
            shadeOf = look.ground;
        }
        fill.setShader(shade);
        r.set(0, 0, w, h);
        c.drawRoundRect(r, round, round, fill);
        fill.setShader(null);

        // the head: the family's mark, FAMILY PREDICTIONS, and the final score in its pill
        float headMid = Ui.f(HEAD) / 2f + Ui.f(4);
        float tile = Ui.f(30);
        r.set(pad + Ui.f(4), headMid - tile / 2f, pad + Ui.f(4) + tile, headMid + tile / 2f);
        fill.setColor(0xFFFFB547);
        c.drawRoundRect(r, Ui.f(7), Ui.f(7), fill);
        houseMark(c, r);
        title.setColor(ink);
        float tx = r.right + Ui.f(12);
        OkKey.text(c, "FAMILY PREDICTIONS", tx, baseline(title, headMid), title);
        float pw = pill.measureText(result) + Ui.f(36), ph = Ui.f(32);
        r.set(w - pad - pw, headMid - ph / 2f, w - pad, headMid + ph / 2f);
        fill.setColor(0x26FFFFFF);
        c.drawRoundRect(r, Ui.f(8), Ui.f(8), fill);
        pill.setColor(ink);
        OkKey.text(c, result, r.centerX() - pill.measureText(result) / 2f, baseline(pill, r.centerY()), pill);
        fill.setColor(0x26FFFFFF);
        c.drawRect(pad, Ui.f(HEAD), w - pad, Ui.f(HEAD) + Math.max(1f, Ui.f(1)), fill);

        // the columns' heads
        float pickX = Ui.f(194), gameX = Ui.f(254), totalR = w - pad - Ui.f(10);
        float colMid = Ui.f(HEAD) + Ui.f(COLS) / 2f + Ui.f(2);
        col.setColor(dim);
        centred(c, "PICK", col, pickX, colMid);
        OkKey.text(c, "THIS GAME", gameX + Ui.f(30), baseline(col, colMid), col);
        OkKey.text(c, "TOTAL", totalR - col.measureText("TOTAL"), baseline(col, colMid), col);

        // a line each
        float top = Ui.f(HEAD + COLS);
        for (FamilyPicks.Row row : rows) {
            float mid = top + Ui.f(ROW) / 2f;
            if (row.star) {
                r.set(Ui.f(8), top + Ui.f(3), w - Ui.f(8), top + Ui.f(ROW) - Ui.f(3));
                fill.setColor(0x1FFFFFFF);
                c.drawRoundRect(r, Ui.f(10), Ui.f(10), fill);
            }
            // the avatar: a disc in the person's colour, their letter
            float av = Ui.f(19);
            fill.setColor(row.colour);
            c.drawCircle(pad + Ui.f(4) + av, mid, av, fill);
            centred(c, row.letter(), letter, pad + Ui.f(4) + av, mid);
            name.setColor(ink);
            OkKey.text(c, Ui.fit(row.name, name, pickX - Ui.f(36) - (pad + Ui.f(54))), pad + Ui.f(54), baseline(name, mid), name);
            // the pick in its dark well
            r.set(pickX - Ui.f(32), mid - Ui.f(18), pickX + Ui.f(32), mid + Ui.f(18));
            fill.setColor(0x59000000);
            c.drawRoundRect(r, Ui.f(8), Ui.f(8), fill);
            pick.setColor(ink);
            centred(c, row.pick, pick, pickX, mid);
            // a tick or a cross, and what it scored
            float cx = gameX + Ui.f(15), cr = Ui.f(15);
            fill.setColor(row.right ? 0xFF22C55E : 0xFFEF4444);
            c.drawCircle(cx, mid, cr, fill);
            tickOrCross(c, cx, mid, cr, row.right);
            float wx = cx + cr + Ui.f(9);
            if (row.points > 0) {
                String kind = row.points == FamilyPicks.EXACT ? "exact" : "result", pts = "+" + row.points;
                words.setColor(ink);
                OkKey.text(c, kind, wx, baseline(words, mid), words);
                OkKey.text(c, pts, wx + words.measureText(kind + " "), baseline(plus, mid), plus);
            } else {
                words.setColor(dim);
                OkKey.text(c, row.words, wx, baseline(words, mid), words);
            }
            // the season's total, the game's best starred
            String t = String.valueOf(row.total);
            total.setColor(ink);
            float tw = total.measureText(t);
            float tcx = totalR - Ui.f(14);
            OkKey.text(c, t, tcx - tw / 2f, baseline(total, mid), total);
            if (row.star) star(c, tcx - Math.max(tw / 2f, Ui.f(14)) - Ui.f(22), mid, Ui.f(10));
            top += Ui.f(ROW);
        }
    }

    /** The family's mark on its amber tile: a house with a play triangle in it. */
    private void houseMark(Canvas c, RectF t) {
        float cx = t.centerX(), s = t.width();
        path.reset();
        path.moveTo(cx, t.top + s * 0.2f);
        path.lineTo(t.left + s * 0.2f, t.top + s * 0.46f);
        path.lineTo(t.left + s * 0.2f, t.bottom - s * 0.2f);
        path.lineTo(t.right - s * 0.2f, t.bottom - s * 0.2f);
        path.lineTo(t.right - s * 0.2f, t.top + s * 0.46f);
        path.close();
        fill.setColor(0xFF1E1606);
        c.drawPath(path, fill);
        path.reset();
        path.moveTo(cx - s * 0.08f, t.top + s * 0.5f);
        path.lineTo(cx + s * 0.12f, t.top + s * 0.62f);
        path.lineTo(cx - s * 0.08f, t.top + s * 0.74f);
        path.close();
        fill.setColor(0xFFFFB547);
        c.drawPath(path, fill);
    }

    private void tickOrCross(Canvas c, float cx, float cy, float r, boolean tick) {
        mark.setColor(0xFFFFFFFF);
        mark.setStrokeWidth(Math.max(2f, r * 0.2f));
        path.reset();
        if (tick) {
            path.moveTo(cx - r * 0.42f, cy + r * 0.02f);
            path.lineTo(cx - r * 0.1f, cy + r * 0.34f);
            path.lineTo(cx + r * 0.45f, cy - r * 0.32f);
        } else {
            float d = r * 0.32f;
            path.moveTo(cx - d, cy - d);
            path.lineTo(cx + d, cy + d);
            path.moveTo(cx + d, cy - d);
            path.lineTo(cx - d, cy + d);
        }
        c.drawPath(path, mark);
    }

    /** A five-pointed star, amber. */
    private void star(Canvas c, float cx, float cy, float r) {
        path.reset();
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5;
            float rr = i % 2 == 0 ? r : r * 0.45f;
            float x = cx + (float) (Math.cos(a) * rr), y = cy + (float) (Math.sin(a) * rr);
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        path.close();
        fill.setColor(0xFFFFB547);
        c.drawPath(path, fill);
    }

    private static float baseline(TextPaint p, float mid) {
        Paint.FontMetrics fm = p.getFontMetrics();
        return mid - (fm.ascent + fm.descent) / 2f;
    }

    private static void centred(Canvas c, String s, TextPaint p, float cx, float mid) {
        OkKey.text(c, s, cx - p.measureText(s) / 2f, baseline(p, mid), p);
    }

    static int opaque(int colour) {
        return 0xFF000000 | (colour & 0xFFFFFF);
    }

    static int darker(int colour, float f) {
        int rr = Math.round(((colour >> 16) & 0xFF) * f), gg = Math.round(((colour >> 8) & 0xFF) * f), bb = Math.round((colour & 0xFF) * f);
        return 0xFF000000 | (rr << 16) | (gg << 8) | bb;
    }
}
