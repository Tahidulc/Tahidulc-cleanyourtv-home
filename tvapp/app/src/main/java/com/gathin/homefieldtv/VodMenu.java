package com.gathin.homefieldtv;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;

import androidx.annotation.OptIn;
import androidx.media3.common.util.UnstableApi;

import com.gathin.homefieldtv.prefs.Enhance;
import com.gathin.homefieldtv.prefs.PlayerPrefs;
import com.gathin.homefieldtv.subs.Langs;
import com.gathin.homefieldtv.subs.SubsPrefs;

import java.util.ArrayList;
import java.util.List;

/**
 * The Glass player's pop-up menus (the family's picture: "focusing subtitles opens a frosted, translucent rounded panel"):
 * over the round button the remote is on, a frosted panel with its name small and grey in capitals and its choices
 * under it, the one in use ticked; the remote's row a white pill with dark words (and the tick), the others quiet.
 *
 * <pre>
 *   Subtitles   Off, the copy's own tracks (by language and name), the OpenSubtitles file in use; More… (the full
 *               Subtitles page: Find on OpenSubtitles, the timing, the look: VodPanels)
 *   Audio       the copy's sound tracks (language, channels, codec); Sound delay… (VodPanels' Audio, 50 ms a press)
 *   Speed       0.75× to 2×, for the sitting
 *   Picture     Fit, Fill, Zoom and the rest of the Display mode (one for every film)
 * </pre>
 *
 * It shows as soon as the remote rests on its button (seen, not entered: the one in use is the pill); Up or OK goes into
 * it on the one in use, Up and Down along it, OK chooses (the menu stays, its tick moved), Down past its foot or Back goes
 * back to the button. Its rows are made when it opens or changes, never while drawing.
 */
@OptIn(markerClass = UnstableApi.class)
final class VodMenu {
    /** The panel (design px): its width, a row's height, its heading's, the padding, the rows shown at most, its corner. */
    static final float W = 420f, ROW_H = 56f, HEAD_H = 50f, PAD = 10f, RADIUS = 26f, GAP = 22f;
    static final int MOST = 8;

    /** One choice: what OK on it does (its tag), its words, whether it is the one in use, whether it can be chosen. */
    static final class Row {
        final String tag, words;
        final boolean checked, enabled;
        String fit = "";

        Row(String tag, String words, boolean checked, boolean enabled) {
            this.tag = tag;
            this.words = words;
            this.checked = checked;
            this.enabled = enabled;
        }
    }

    /** The film player (null for live TV's IMAX and Enhance menus), and what IMAX and Enhance work on. */
    private final VodActivity a;
    private final GlassMarks.Picture pic;
    /** The button whose menu shows (VodActivity.B_*), or -1. */
    private int kind = -1;
    private boolean inside;
    private int focus, first;
    private final List<Row> rows = new ArrayList<>();
    private final TextPaint headP = Type.label(16f, 0x99FFFFFF), rowP = Type.paint(24f, Type.MEDIUM, 0xFFFFFFFF),
            onP = Type.paint(24f, Type.SEMIBOLD, Look07.INK);
    private final Paint pill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private String head = "";

    VodMenu(VodActivity a) {
        this.a = a;
        this.pic = a;
        pill.setColor(Look07.FOCUS_FILL);
    }

    /** Live TV's (PlayerBar): IMAX's and Enhance's menus only, for the channel playing. */
    VodMenu(GlassMarks.Picture pic) {
        this.a = null;
        this.pic = pic;
        pill.setColor(Look07.FOCUS_FILL);
    }

    /** Whether a button has a menu (Sources opens its own list). */
    boolean hasMenuHere(int button) {
        return a != null ? hasMenu(button) : button == VodActivity.B_IMAX || button == VodActivity.B_ENHANCE;
    }

    static boolean hasMenu(int button) {
        return button == VodActivity.B_SUBTITLES || button == VodActivity.B_AUDIO || button == VodActivity.B_SPEED
                || button == VodActivity.B_PICTURE || button == VodActivity.B_IMAX || button == VodActivity.B_ENHANCE;
    }

    int kind() {
        return kind;
    }

    boolean showing() {
        return kind >= 0;
    }

    boolean inside() {
        return kind >= 0 && inside;
    }

    int focus() {
        return focus;
    }

    List<Row> rows() {
        return rows;
    }

    /** The menu of a button shown (seen, not entered); -1 or a button without one hides it. */
    void show(int button) {
        if (!hasMenuHere(button)) {
            hide();
            return;
        }
        if (button != kind) inside = false;
        kind = button;
        build();
        focus = checked();
        place();
    }

    void hide() {
        kind = -1;
        inside = false;
        rows.clear();
    }

    /** Into the menu, the remote on the one in use. */
    void enter() {
        if (kind < 0 || rows.isEmpty()) return;
        inside = true;
        focus = checked();
        if (!rows.get(focus).enabled) focus = next(focus, 1);
        place();
    }

    /** Back to its button (the menu still showing). */
    void leave() {
        inside = false;
        focus = checked();
        place();
    }

    /** Up or Down inside: false when Down went past the foot (back to the button). */
    boolean move(int dir) {
        int to = next(focus, dir);
        if (to == focus) {
            if (dir > 0) {
                leave();
                return false;
            }
            return true;
        }
        focus = to;
        place();
        return true;
    }

    private int next(int from, int dir) {
        for (int i = from + dir; i >= 0 && i < rows.size(); i += dir) if (rows.get(i).enabled) return i;
        return from;
    }

    private int checked() {
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).checked) return i;
        return 0;
    }

    private void place() {
        if (focus < first) first = focus;
        if (focus >= first + MOST) first = focus - MOST + 1;
        first = Math.max(0, Math.min(first, Math.max(0, rows.size() - MOST)));
    }

    /** The rows made again (a choice changed, the tracks came), the remote kept on the same place. */
    void refresh() {
        if (kind < 0) return;
        int at = focus;
        build();
        focus = Math.max(0, Math.min(rows.size() - 1, at));
        place();
    }

    // ---- the rows ---------------------------------------------------------------------------------------------------

    private void build() {
        rows.clear();
        switch (kind) {
            case VodActivity.B_SUBTITLES: {
                head = "SUBTITLES";
                VodSubs s = a.subs();
                int now = s.kind();
                rows.add(new Row("off", "Off", now == SubsPrefs.Choice.OFF, true));
                List<VodSubs.Own> own = s.ownTracks();
                int chosen = s.ownChosen();
                for (int i = 0; i < own.size(); i++) rows.add(new Row("own:" + i, own.get(i).words, now == SubsPrefs.Choice.OWN && i == chosen, true));
                if (now == SubsPrefs.Choice.FOUND) rows.add(new Row("found", Langs.name(s.choice().lang) + "  ·  OpenSubtitles", true, true));
                rows.add(new Row("more", "More…", false, true));
                break;
            }
            case VodActivity.B_AUDIO: {
                head = "AUDIO";
                List<String> words = new ArrayList<>();
                int chosen = VodPanels.audioTracks(a.player(), words, null);
                for (int i = 0; i < words.size(); i++) rows.add(new Row("audio:" + i, words.get(i), i == chosen, true));
                if (words.isEmpty()) rows.add(new Row("", a.ready() ? "The film's sound" : "Its sound tracks show once it plays", true, false));
                int d = PlayerPrefs.delayMs(a);
                rows.add(new Row("delay", "Sound delay  ·  " + PlayerPrefs.offsetWords(d), false, true));
                break;
            }
            case VodActivity.B_SPEED:
                head = "SPEED";
                for (int i = 0; i < VodPanels.SPEEDS.length; i++) {
                    rows.add(new Row("speed:" + i, VodPanels.SPEED_NAMES[i], VodPanels.speedAt(a.speed()) == i, true));
                }
                break;
            case VodActivity.B_PICTURE: {
                head = "PICTURE";
                int now = PlayerPrefs.vodAspectFor(a, a.title() == null ? null : a.title().key);
                for (int mode : PlayerPrefs.DISPLAY_ORDER) rows.add(new Row("aspect:" + mode, VodPanels.aspectName(mode), mode == now, true));
                break;
            }
            case VodActivity.B_IMAX: {
                head = "IMAX";
                int now = pic.aspectNow();
                rows.add(new Row("imax:off", "Off", !PlayerPrefs.isImax(now), true));
                rows.add(new Row("imax:" + PlayerPrefs.IMAX, "IMAX", now == PlayerPrefs.IMAX, true));
                rows.add(new Row("imax:" + PlayerPrefs.IMAX_FULL, "IMAX Full", now == PlayerPrefs.IMAX_FULL, true));
                break;
            }
            case VodActivity.B_ENHANCE: {
                head = "ENHANCE";
                int now = pic.enhanceNow();
                for (int i = Enhance.OFF; i <= Enhance.STRONG; i++) rows.add(new Row("enhance:" + i, Enhance.NAMES[i], i == now, true));
                break;
            }
            default:
                head = "";
                break;
        }
        float room = Ui.f(W - 2 * PAD - 2 * 22f - 40f);
        for (Row row : rows) row.fit = Ui.fit(row.words, row.checked ? onP : rowP, room);
    }

    /** OK on the remote's row: the choice made (the menu stays, its tick moved), or the full page opened. */
    void pick() {
        if (!inside() || focus < 0 || focus >= rows.size()) return;
        Row row = rows.get(focus);
        if (!row.enabled) return;
        String tag = row.tag;
        int n = number(tag);
        if (tag.startsWith("imax:") || tag.startsWith("enhance:")) {
            if (tag.equals("imax:off")) {
                if (PlayerPrefs.isImax(pic.aspectNow())) GlassMarks.toggleImax(pic);
            } else if (tag.startsWith("imax:")) {
                pic.chooseImax(n);
            } else {
                pic.chooseEnhance(n);
            }
            ticked(tag);
            return;
        }
        VodSubs s = a.subs();
        if (tag.equals("off")) {
            s.chooseOff();
        } else if (tag.startsWith("own:")) {
            s.chooseOwn(n);
        } else if (tag.equals("more")) {
            a.openPanelFromMenu(VodPanels.SUBS);
            return;
        } else if (tag.equals("delay")) {
            a.openPanelFromMenu(VodPanels.AUDIO);
            return;
        } else if (tag.startsWith("audio:")) {
            a.chooseAudio(n);
        } else if (tag.startsWith("speed:")) {
            if (n >= 0 && n < VodPanels.SPEEDS.length) a.setSpeed(VodPanels.SPEEDS[n]);
        } else if (tag.startsWith("aspect:")) {
            a.setAspect(n);
        }
        ticked(tag);
    }

    /** The rows again after a choice, the tick (and the remote) where it was chosen. */
    private void ticked(String tag) {
        refresh();
        // The tick where it is chosen.
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).tag.equals(tag)) {
                focus = i;
                break;
            }
        }
        place();
    }

    private static int number(String tag) {
        int colon = tag.indexOf(':');
        if (colon < 0) return -1;
        try {
            return Integer.parseInt(tag.substring(colon + 1));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    // ---- drawing ----------------------------------------------------------------------------------------------------

    /** Its height (design px) for the rows it shows. */
    float height() {
        int n = Math.min(MOST, rows.size());
        return HEAD_H + n * ROW_H + PAD * 2;
    }

    /** The panel with its foot at bottom (screen px), its right edge at right, on glass; the screen sw x sh. */
    void draw(Canvas c, VodGlass glass, float right, float bottom, int sw, int sh) {
        if (kind < 0 || rows.isEmpty()) return;
        float w = Ui.f(W), h = Ui.f(height()), x = right - w, top = bottom - h;
        r.set(x, top, right, bottom);
        Shadows.draw(c, r, Ui.f(RADIUS), Look07.SH_PANEL, 0.8f);
        glass.panel(c, r, Ui.f(RADIUS), sw, sh, 1f);
        float pad = Ui.f(PAD);
        c.drawText(head, x + pad + Ui.f(22f), top + pad + Ui.f(HEAD_H * 0.62f), headP);
        float y = top + pad + Ui.f(HEAD_H);
        // The pill: the remote's row inside, else the one in use (as it shows before it is entered).
        int lit = inside ? focus : checked();
        for (int i = first; i < rows.size() && i < first + MOST; i++) {
            Row row = rows.get(i);
            boolean on = i == lit;
            float cy = y + Ui.f(ROW_H) / 2f;
            if (on) {
                r.set(x + pad, y + Ui.f(3f), right - pad, y + Ui.f(ROW_H - 3f));
                c.drawRoundRect(r, Ui.f(16f), Ui.f(16f), pill);
            }
            TextPaint p = on ? onP : rowP;
            int ink = on ? Look07.INK : !row.enabled ? 0x80FFFFFF : row.checked ? 0xFFFFFFFF : 0xC2FFFFFF;
            p.setColor(ink);
            c.drawText(row.fit, x + pad + Ui.f(22f), Type.centred(p, cy), p);
            if (row.checked && row.enabled) Icons07.draw(c, Icons07.CHECK, right - pad - Ui.f(30f), cy, Ui.f(24f), on ? Look07.INK : 0xFFFFFFFF);
            y += Ui.f(ROW_H);
        }
        // More under the last row shown: a quiet chevron.
        if (first + MOST < rows.size()) Icons07.draw(c, Icons07.DOWN, x + w / 2f, bottom - Ui.f(PAD) / 2f - Ui.f(2f), Ui.f(16f), 0x99FFFFFF);
    }

    /** Tests: its heading. */
    String head() {
        return head;
    }
}
