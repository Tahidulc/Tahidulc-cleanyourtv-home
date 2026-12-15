package com.gathin.homefieldtv;

import com.gathin.broadcast.OkKey;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.TextPaint;
import android.view.KeyEvent;
import android.view.View;

import com.gathin.broadcast.FamilyPicks;

/**
 * "Predict the score" from the scoreboard's menu (BoardPicks): a small panel at the bottom centre, in the menu's look,
 * for the profile in use. Left and Right choose the side, Up and Down its goals, OK saves, Back leaves it as it was. Only
 * before the kick-off (the menu says so otherwise); the family's other picks are not shown here (hidden until kick-off).
 */
final class PickPanel extends View {
    /** What a save does (BoardPicks): true when it was kept. */
    interface Saver {
        boolean save(int home, int away);
    }

    boolean open;
    int home, away;
    /** The side the remote is on: 0 home, 1 away. */
    int side;
    private String who = "", homeName = "", awayName = "", note = "";
    private long ko;
    private Saver saver;
    private Runnable closed;

    private final TextPaint head = Dark.text(17, Type.SEMIBOLD, 0xB3FFFFFF), club = Dark.text(26, Type.BOLD, 0xFFFFFFFF),
            goals = Dark.text(64, Type.BOLD, 0xFFFFFFFF), line = Dark.text(22, Type.SEMIBOLD, 0xFFFFFFFF),
            small = Dark.text(17, Type.REGULAR, 0x99FFFFFF);
    private final Paint panel = new Paint(Paint.ANTI_ALIAS_FLAG), well = Dark.fill(0x40000000), ring = new Paint(Paint.ANTI_ALIAS_FLAG),
            edge = Dark.line(0x40FFFFFF, 1f), arrow = Dark.line(0xCCFFFFFF, 3f);
    private final RectF r = new RectF(), wr = new RectF();
    private LinearGradient shade;
    private float shadeW, shadeH;

    PickPanel(Context c) {
        super(c);
        head.setLetterSpacing(0.12f);
        club.setTypeface(Dark.outfit);
        club.setFontVariationSettings("'wght' 700");
        goals.setTypeface(Dark.outfit);
        goals.setFontVariationSettings("'wght' 800");
        ring.setStyle(Paint.Style.STROKE);
        ring.setColor(0xFFFFFFFF);
        setVisibility(GONE);
    }

    /** Up for one profile and a game, its pick as kept (or 0–0): saver keeps one, closed runs as it goes. */
    void show(String who, String homeName, String awayName, int home, int away, long ko, String note, Saver saver, Runnable closed) {
        this.who = who == null ? "" : who;
        this.homeName = homeName == null ? "" : homeName;
        this.awayName = awayName == null ? "" : awayName;
        this.home = Math.max(0, home);
        this.away = Math.max(0, away);
        this.ko = ko;
        this.note = note == null ? "" : note;
        this.saver = saver;
        this.closed = closed;
        side = 0;
        open = true;
        setVisibility(VISIBLE);
        invalidate();
    }

    void close() {
        if (!open) return;
        open = false;
        setVisibility(GONE);
        Runnable r = closed;
        closed = null;
        if (r != null) r.run();
    }

    /** The arrows: Left and Right the side, Up and Down its goals. */
    boolean key(int code) {
        if (!open) return false;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT: side = 0; break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: side = 1; break;
            case KeyEvent.KEYCODE_DPAD_UP: step(1); break;
            case KeyEvent.KEYCODE_DPAD_DOWN: step(-1); break;
            default: return false;
        }
        invalidate();
        return true;
    }

    void step(int by) {
        if (side == 0) home = Math.max(0, Math.min(FamilyPicks.MAX_GOALS, home + by));
        else away = Math.max(0, Math.min(FamilyPicks.MAX_GOALS, away + by));
    }

    /** OK: the pick kept (true), the panel away. */
    boolean ok() {
        if (!open) return false;
        boolean kept = saver != null && saver.save(home, away);
        close();
        return kept;
    }

    /** What the line under the score says now. */
    String pickLine() {
        return FamilyPicks.pickWords(homeName, awayName, home, away);
    }

    @Override protected void onDraw(Canvas c) {
        if (!open) return;
        float w = getWidth(), h = getHeight(), pad = Ui.f(26);
        float bw = Math.min(w - Ui.f(48), Ui.f(860)), bh = Ui.f(400);
        float left = (w - bw) / 2f, top = h - h * 0.08f - bh;
        r.set(left, top, left + bw, top + bh);
        if (shade == null || shadeW != bw || shadeH != bh) {
            shade = new LinearGradient(r.left, r.top, r.right, r.bottom, 0xFF141B3A, 0xFF0A0E22, Shader.TileMode.CLAMP);
            shadeW = bw;
            shadeH = bh;
            panel.setShader(shade);
        }
        c.drawRoundRect(r, Ui.f(28), Ui.f(28), panel);
        c.drawRoundRect(r, Ui.f(28), Ui.f(28), edge);
        float cx = r.centerX(), y = r.top + pad;
        String title = "PREDICT THE SCORE  ·  " + who.toUpperCase(java.util.Locale.getDefault());
        OkKey.text(c, Ui.fit(title, head, bw - 2 * pad), cx - Math.min(bw - 2 * pad, head.measureText(title)) / 2f, y - head.getFontMetrics().top, head);
        // the two wells, each side's name over it
        float wellW = Ui.f(200), wellH = Ui.f(150), gap = Ui.f(90), wellTop = y + Ui.f(78);
        for (int s = 0; s < 2; s++) {
            float wl = s == 0 ? cx - gap / 2f - wellW : cx + gap / 2f;
            String name = Ui.fit(s == 0 ? homeName : awayName, club, wellW + Ui.f(60));
            OkKey.text(c, name, wl + wellW / 2f - club.measureText(name) / 2f, wellTop - Ui.f(14), club);
            wr.set(wl, wellTop, wl + wellW, wellTop + wellH);
            c.drawRoundRect(wr, Ui.f(22), Ui.f(22), well);
            if (s == side) {
                float rw = Math.max(2f, Math.round(Ui.f(3)));
                ring.setStrokeWidth(rw);
                wr.inset(rw / 2f, rw / 2f);
                c.drawRoundRect(wr, Ui.f(22), Ui.f(22), ring);
                Ui.chevron(c, wr.centerX(), wr.top + Ui.f(16), Ui.f(12), Ui.UP, arrow);
                Ui.chevron(c, wr.centerX(), wr.bottom - Ui.f(16), Ui.f(12), Ui.DOWN, arrow);
            }
            String n = String.valueOf(s == 0 ? home : away);
            Paint.FontMetrics fm = goals.getFontMetrics();
            OkKey.text(c, n, wr.centerX() - goals.measureText(n) / 2f, wr.centerY() - (fm.ascent + fm.descent) / 2f, goals);
        }
        String dash = "–";
        Paint.FontMetrics fm = goals.getFontMetrics();
        OkKey.text(c, dash, cx - goals.measureText(dash) / 2f, wellTop + wellH / 2f - (fm.ascent + fm.descent) / 2f, goals);
        float ly = wellTop + wellH + Ui.f(22);
        String pl = pickLine();
        OkKey.text(c, pl, cx - line.measureText(pl) / 2f, ly - line.getFontMetrics().top, line);
        ly += Ui.f(36);
        String lock = "Locks at kick-off · " + FamilyPicks.untilWords(ko, System.currentTimeMillis()) + (note.isEmpty() ? "" : "  ·  " + note);
        lock = Ui.fit(lock, small, bw - 2 * pad);
        OkKey.text(c, lock, cx - small.measureText(lock) / 2f, ly - small.getFontMetrics().top, small);
        ly += Ui.f(30);
        String hint = Ui.fit("Left and Right: the side  ·  Up and Down: the goals  ·  OK: save  ·  Back: as it was", small, bw - 2 * pad);
        OkKey.text(c, hint, cx - small.measureText(hint) / 2f, ly - small.getFontMetrics().top, small);
    }
}
