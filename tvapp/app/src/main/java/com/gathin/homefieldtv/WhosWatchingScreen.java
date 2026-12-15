package com.gathin.homefieldtv;

import com.gathin.broadcast.OkKey;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.TextPaint;
import android.view.KeyEvent;
import android.view.View;

import com.gathin.homefieldtv.prefs.Profiles;

import java.util.List;

/**
 * Who's watching? (the approved still 11a): Homefield's mark at the top left, the question in the middle, a round
 * avatar for each profile (its name under it; a Kids profile's padlock badge and "PIN to leave"), then Add profile
 * while there are fewer than five, and Manage profiles under them. Left and Right go along the avatars, the remote's
 * one larger with a white ring and its name in white; Down goes to Manage profiles; OK puts a profile in use (a Kids
 * one opens Kids Home), opens Add profile or Settings › Profiles. Back keeps the profile in use.
 *
 * <p>Shown as the app starts when there is more than one profile (and Settings › Profiles › Ask at start is on; never
 * out of a Kids profile, whose way out is the PIN), and from Settings › Profiles and the tab bar's avatar.
 */
final class WhosWatchingScreen extends Screen {
    /** The avatars' size and spacing, the row's middle, and the room the remote's grows to (design px). */
    static final float SIZE = 210f, LIFT = 1.12f, STEP = 300f, ROW_Y = 495f, NAME_Y = 642f, BUTTON_Y = 928f;

    private final boolean atStart;
    private List<Profiles.Profile> list;
    /** Where the remote is: an avatar (the last place being Add profile, while there is room), or Manage profiles. */
    private int at;
    private boolean onManage;
    private Page page;

    WhosWatchingScreen(TvActivity tv, boolean atStart) {
        super(tv);
        this.atStart = atStart;
    }

    @Override View build() {
        list = Profiles.all(tv);
        Profiles.Profile now = Profiles.active(tv);
        for (int i = 0; i < list.size(); i++) if (list.get(i).id == now.id) at = i;
        page = new Page(tv);
        return page;
    }

    @Override boolean opaque() {
        return true;
    }

    @Override boolean overVideo() {
        return true;
    }

    @Override void shown() {
        // The picture hidden behind it; a stream already playing carries on untouched (no stall, no new tune) until a
        // profile is chosen and Home starts that profile's own channel.
        tv.live.place(null);
        // Back from Settings: the profiles as they are now.
        List<Profiles.Profile> l = Profiles.all(tv);
        if (l != list) {
            list = l;
            at = Math.min(at, places() - 1);
        }
        if (page != null) page.invalidate();
    }

    /** The places along the row: every profile, and Add profile while there is room. */
    int places() {
        return list.size() + (list.size() < Profiles.MAX ? 1 : 0);
    }

    @Override boolean key(int code, KeyEvent e) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (!onManage && at > 0) at--;
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (!onManage && at < places() - 1) at++;
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                onManage = true;
                break;
            case KeyEvent.KEYCODE_DPAD_UP:
                onManage = false;
                break;
            default:
                return true;
        }
        page.invalidate();
        return true;
    }

    @Override void ok() {
        if (onManage || at >= list.size()) {
            // Settings › Profiles (Add profile's own line there when it was Add profile).
            ProfileFlow.manage(tv, at >= list.size() && !onManage);
            return;
        }
        Profiles.Profile p = list.get(at);
        tv.pop();
        ProfileFlow.switchTo(tv, p, atStart);
    }

    @Override boolean back() {
        // The profile in use stays (as it starts, the last one).
        tv.pop();
        if (atStart) ProfileFlow.switchTo(tv, Profiles.active(tv), true);
        return true;
    }

    /** Tests and previews: where the remote is. */
    int at() {
        return onManage ? -1 : at;
    }

    private final class Page extends View {
        private final Paint ground = new Paint(), glow = new Paint(Paint.ANTI_ALIAS_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG),
                dash = new Paint(Paint.ANTI_ALIAS_FLAG), mark = new Paint(Paint.ANTI_ALIAS_FLAG), markInk = new Paint(Paint.ANTI_ALIAS_FLAG),
                plus = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint brand = Type.paint(Type.BRAND, Type.BOLD, Look07.L1), title = Type.paint(84f, Type.BOLD, Look07.L1),
                name = Type.paint(30f, Type.MEDIUM, Look07.L2), nameOn = Type.paint(34f, Type.SEMIBOLD, Look07.L1),
                sub = Type.paint(20f, Type.MEDIUM, Look07.L3), add = Type.paint(30f, Type.MEDIUM, Look07.L3);
        private final RectF r = new RectF();
        private int shadedFor = -1;

        Page(Context c) {
            super(c);
            mark.setColor(Look07.AMBER);
            markInk.setColor(Look07.AMBER_INK);
            title.setLetterSpacing(-0.02f);
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            // The ground: a deep grey lit softly from the top, falling to the 07 ground at the foot.
            // Made once a size, never a frame.
            if (shadedFor != (int) w * 10_000 + (int) h) {
                shadedFor = (int) w * 10_000 + (int) h;
                ground.setShader(new LinearGradient(0, 0, 0, h, 0xFF22222B, Look07.GROUND, Shader.TileMode.CLAMP));
                glow.setShader(new RadialGradient(w / 2f, Ui.f(300f), Ui.f(900f), 0x1CFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            }
            c.drawRect(0, 0, w, h, ground);
            c.drawRect(0, 0, w, h, glow);
            float ms = Ui.f(Look07.MARK), mx = Ui.f(Look07.BRAND_X), my = Ui.f(56f);
            Dark.mark(c, mx, my, ms, mark, markInk);
            OkKey.text(c, "Homefield", mx + ms + Ui.f(Look07.BRAND_GAP), Type.centred(brand, my + ms / 2f), brand);
            String q = "Who's watching?";
            OkKey.text(c, q, w / 2f - title.measureText(q) / 2f, Type.centred(title, Ui.f(270f)), title);

            int n = places();
            float first = 960f - (n - 1) * STEP / 2f;
            for (int i = 0; i < n; i++) {
                float cx = Ui.f(first + i * STEP), cy = Ui.f(ROW_Y);
                boolean on = !onManage && i == at;
                float rad = Ui.f(SIZE / 2f) * (on ? LIFT : 1f);
                if (i >= list.size()) {
                    addTile(c, cx, cy, Ui.f(SIZE / 2f), on);
                    continue;
                }
                Profiles.Profile p = list.get(i);
                if (on) {
                    ring.setStyle(Paint.Style.STROKE);
                    ring.setStrokeWidth(Ui.f(6f));
                    ring.setColor(Look07.L1);
                    c.drawCircle(cx, cy, rad + Ui.f(12f), ring);
                }
                Avatars.draw(c, p, cx, cy, rad, 255);
                TextPaint np = on ? nameOn : name;
                String label = Ui.fit(p.name, np, Ui.f(STEP - 24f));
                float ny = on ? NAME_Y + 38f : NAME_Y;
                OkKey.text(c, label, cx - np.measureText(label) / 2f, Type.centred(np, Ui.f(ny)), np);
                if (p.kids) {
                    String s = "PIN to leave";
                    OkKey.text(c, s, cx - sub.measureText(s) / 2f, Type.centred(sub, Ui.f(ny + 38f)), sub);
                }
            }
            // Manage profiles.
            String m = "Manage profiles";
            float bw = Pills.buttonWidth(m, Icons07.PENCIL, false);
            Pills.button(c, Ui.f(960f) - bw / 2f, Ui.f(BUTTON_Y), m, Icons07.PENCIL, onManage, false);
        }

        private void addTile(Canvas c, float cx, float cy, float rad, boolean on) {
            dash.setStyle(Paint.Style.STROKE);
            dash.setStrokeWidth(Ui.f(3f));
            dash.setColor(on ? Look07.L1 : Look07.L4);
            dash.setPathEffect(new DashPathEffect(new float[]{Ui.f(9f), Ui.f(8f)}, 0f));
            c.drawCircle(cx, cy, on ? rad * LIFT : rad, dash);
            plus.setStyle(Paint.Style.STROKE);
            plus.setStrokeCap(Paint.Cap.ROUND);
            plus.setStrokeWidth(Ui.f(4f));
            plus.setColor(on ? Look07.L1 : Look07.L3);
            float a = Ui.f(24f);
            c.drawLine(cx - a, cy, cx + a, cy, plus);
            c.drawLine(cx, cy - a, cx, cy + a, plus);
            TextPaint p = on ? nameOn : add;
            String s = "Add profile";
            OkKey.text(c, s, cx - p.measureText(s) / 2f, Type.centred(p, Ui.f(on ? NAME_Y + 38f : NAME_Y)), p);
        }
    }
}
