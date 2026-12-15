package com.gathin.homefieldtv;

import com.gathin.broadcast.OkKey;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.TextPaint;
import android.view.KeyEvent;
import android.view.View;

import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.Resume;
import com.gathin.homefieldtv.prefs.Kids;
import com.gathin.homefieldtv.prefs.Parental;
import com.gathin.homefieldtv.prefs.Profiles;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Kids Home (the approved still 11b), all a Kids profile sees: a bright page, Homefield's mark with a green Kids pill,
 * the tabs Shows, Films and Channels in a pill in the middle, Exit at the top right (the parents' PIN, then Who's
 * watching?). Under "Hi …! What shall we watch?" a row of large square cards (the remote's one larger, with a white
 * ring, its name and a line under it) and under that the allowed channels with what is on them now.
 *
 * <p>Only what the profile allows (prefs.Kids) is here: series and films in children's categories (or with a family
 * genre), and the allowed live channels. OK plays a channel full screen (channel up and down stay among the allowed
 * ones), a film from where it was left, a series from its episodes. Up goes to the tabs, Back from a row too; Back on
 * the tabs stays (the way out is Exit). The rows are found off the main thread as it opens and when the channels or the
 * catalogue change. A card without its picture yet is drawn: a bright ground, a sun and a wave, never a photo.
 */
final class KidsHomeScreen extends Screen {
    static final String[] TABS = {"Shows", "Films", "Channels"};
    static final int SHOWS = 0, FILMS = 1, CHANNELS = 2;
    /** The most cards a row has. */
    static final int ROW_MAX = 40;
    /** The large cards (the remote's one grows to LARGE), the wide channel tiles, their gaps (design px). */
    static final float CARD = 330f, LARGE = 420f, GAP = 30f, ROW1_Y = 262f, ROW2_TITLE_Y = 884f, ROW2_Y = 912f, WIDE_W = 300f,
            WIDE_H = 150f, MARGIN = 90f;

    /** One card: a title, a channel, its words and its picture. */
    static final class Tile {
        final String name, sub, picture;
        final Catalog.Title title;
        final Channel channel;

        Tile(String name, String sub, String picture, Catalog.Title title, Channel channel) {
            this.name = name == null ? "" : name;
            this.sub = sub == null ? "" : sub;
            this.picture = picture == null ? "" : picture;
            this.title = title;
            this.channel = channel;
        }
    }

    private volatile List<Tile> shows = Collections.emptyList(), films = Collections.emptyList(), channels = Collections.emptyList();
    private int tab = SHOWS;
    /** Where the remote is: 0 the top (the tabs, then Exit), 1 the large cards, 2 the channels under them. */
    private int row = 1;
    private final int[] at = new int[3];
    private Page page;
    private boolean finding;

    KidsHomeScreen(TvActivity tv) {
        super(tv);
    }

    @Override View build() {
        page = new Page(tv);
        return page;
    }

    @Override boolean opaque() {
        return true;
    }

    @Override void shown() {
        // Nothing plays behind it; whatever the PIN opened is locked again.
        tv.live.stop();
        tv.live.place(null);
        Parental.relock();
        ProfileFlow.parentHere = false;
        find();
    }

    @Override void channelsChanged() {
        find();
    }

    @Override void catalogChanged() {
        find();
    }

    @Override void tick() {
        find();
    }

    /** The rows found again off the main thread (at once in a preview), then drawn. */
    private void find() {
        if (finding) return;
        finding = true;
        Library lib = Library.get(tv);
        Catalog cat = Catalog.get(tv);
        Kids.Rules rules = Kids.rules(tv);
        long now = System.currentTimeMillis();
        Exec.work(() -> {
            List<Tile> s = titles(cat, true, rules), f = titles(cat, false, rules), ch = channels(lib, rules, now);
            Exec.main(() -> {
                finding = false;
                shows = s;
                films = f;
                channels = ch;
                for (int i = 0; i < 3; i++) at[i] = Math.max(0, Math.min(at[i], Math.max(0, count(i) - 1)));
                if (page != null) page.invalidate();
            });
        });
    }

    /** Pure over the catalogue: a Kids profile's series (or films) from the allowed categories, ROW_MAX at most. */
    static List<Tile> titles(Catalog cat, boolean series, Kids.Rules rules) {
        List<Tile> out = new ArrayList<>();
        if (rules == null) return out;
        Set<String> seen = new HashSet<>();
        for (Catalog.Category k : cat.playlistCategories(series)) {
            if (!rules.title(k.name, null)) continue;
            for (Catalog.Title t : cat.titlesOf(k, 0, ROW_MAX)) {
                if (out.size() >= ROW_MAX) return out;
                if (!seen.add(t.key)) continue;
                out.add(new Tile(t.name, series ? "Series" : t.year.isEmpty() ? "Film" : "Film · " + t.year, t.poster, t, null));
            }
        }
        return out;
    }

    /** The allowed channels (the lists already are a Kids profile's), with what is on each now. */
    static List<Tile> channels(Library lib, Kids.Rules rules, long now) {
        List<Tile> out = new ArrayList<>();
        if (rules == null) return out;
        for (Channel c : lib.all()) {
            if (out.size() >= ROW_MAX) break;
            if (!rules.channel(c)) continue;
            Guide.Schedule s = lib.schedule(c.key);
            int i = s == null ? -1 : s.at(now);
            out.add(new Tile(com.gathin.homefieldtv.prefs.ChannelEdits.name(c), i >= 0 ? s.title[i] : "On now", c.logo, null, c));
        }
        return out;
    }

    /** The large cards of the tab: its series, films or channels. */
    List<Tile> big() {
        return tab == SHOWS ? shows : tab == FILMS ? films : channels;
    }

    /** The channels under the large cards (none on Channels, whose cards are the channels). */
    List<Tile> wide() {
        return tab == CHANNELS ? Collections.emptyList() : channels;
    }

    private int count(int r) {
        return r == 0 ? TABS.length + 1 : r == 1 ? big().size() : wide().size();
    }

    // ---- the remote -------------------------------------------------------------------------------------------------

    @Override boolean key(int code, KeyEvent e) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (at[row] > 0) at[row]--;
                if (row == 0 && at[0] < TABS.length) tab(at[0]);
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (at[row] < count(row) - 1) at[row]++;
                if (row == 0 && at[0] < TABS.length) tab(at[0]);
                break;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (row > 0) row--;
                if (row == 0) at[0] = tab;
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (row == 0 && !big().isEmpty()) row = 1;
                else if (row == 1 && !wide().isEmpty()) row = 2;
                break;
            case KeyEvent.KEYCODE_MENU:
                // The way out is Exit (the parents' PIN).
                at[0] = TABS.length;
                row = 0;
                break;
            default:
                // Channel keys, numbers, the guide's and search's: nothing here (a channel plays from its card).
                return code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN && code != KeyEvent.KEYCODE_VOLUME_MUTE;
        }
        page.invalidate();
        return true;
    }

    private void tab(int t) {
        if (t == tab) return;
        tab = t;
        at[1] = 0;
        at[2] = 0;
    }

    @Override void ok() {
        if (row == 0) {
            if (at[0] >= TABS.length) {
                ProfileFlow.leave(tv);
                return;
            }
            tab(at[0]);
            if (!big().isEmpty()) row = 1;
            page.invalidate();
            return;
        }
        List<Tile> l = row == 1 ? big() : wide();
        if (at[row] >= l.size()) return;
        play(l.get(at[row]));
    }

    private void play(Tile t) {
        if (t.channel != null) {
            tv.watch(t.channel);
        } else if (t.title != null && t.title.series) {
            // Its episodes to choose from (where it was left first).
            tv.play(t.title, null, 0, true);
        } else if (t.title != null) {
            Resume.Point p = Resume.get(tv, t.title.key, "");
            tv.play(t.title, null, p == null ? 0 : p.position, false);
        }
    }

    @Override boolean back() {
        if (row != 0) {
            row = 0;
            at[0] = tab;
            page.invalidate();
        }
        // Never out of Kids Home with Back: Exit asks for the parents' PIN.
        return true;
    }

    /** Tests and previews: the tab, the row and the place the remote is on. */
    int[] where() {
        return new int[]{tab, row, at[row]};
    }

    // ---- drawing ----------------------------------------------------------------------------------------------------

    /** A drawn card's grounds, waves and suns, one set by the card's name. */
    static final int[] GROUNDS = {0xFF5B8DEF, 0xFF12D6A0, 0xFFF68A6A, 0xFF8E7CF0, 0xFFFDB44B};
    static final int[] WAVES = {0xFFEE4B74, 0xFF1690B8, 0xFF7C5CE8, 0xFF3CCFA8, 0xFF4BC8EE};
    static final int[] SUNS = {0xFFFFD166, 0xFFFFD166, 0xFFFFE29A, 0xFFFFC4DD, 0xFFFFEFB8};

    /** Pure: which of the drawn looks a name has (the same name, the same card). */
    static int look(String name) {
        return Math.floorMod(name == null ? 0 : name.hashCode(), GROUNDS.length);
    }

    private final class Page extends View {
        private final Paint ground = new Paint(), fill = new Paint(Paint.ANTI_ALIAS_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG),
                mark = new Paint(Paint.ANTI_ALIAS_FLAG), markInk = new Paint(Paint.ANTI_ALIAS_FLAG), pic = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final TextPaint brand = Type.paint(Type.BRAND, Type.BOLD, Look07.L1), kidsPill = Type.paint(24f, Type.BOLD, 0xFF0E3B2E),
                tabP = Type.paint(28f, Type.SEMIBOLD, 0xD9FFFFFF), tabOn = Type.paint(28f, Type.BOLD, 0xFF1E1B4B),
                hello = Type.paint(52f, Type.BOLD, Look07.L1), name = Type.paint(28f, Type.BOLD, Look07.L1),
                nameBig = Type.paint(32f, Type.BOLD, Look07.L1), sub = Type.paint(22f, Type.MEDIUM, 0xB3FFFFFF),
                head = Type.paint(36f, Type.BOLD, Look07.L1), exit = Type.paint(24f, Type.SEMIBOLD, Look07.AMBER),
                exitOn = Type.paint(24f, Type.SEMIBOLD, Look07.INK), empty = Type.paint(26f, Type.MEDIUM, 0xCCFFFFFF),
                tileName = Type.paint(24f, Type.BOLD, Look07.L1);
        private final RectF r = new RectF(), o = new RectF();
        /** The greeting made once for a name; the tabs' widths (no allocation as a frame draws). */
        private String hi = "", hiFor;
        private final float[] widths = new float[TABS.length];
        private final Path clip = new Path();
        private LinearGradient sky;
        private int skyH;

        Page(Context c) {
            super(c);
            mark.setColor(Look07.AMBER);
            markInk.setColor(Look07.AMBER_INK);
            hello.setLetterSpacing(-0.02f);
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (sky == null || skyH != (int) h) {
                sky = new LinearGradient(0, 0, w * 0.6f, h, new int[]{0xFF22307A, 0xFF2E2470, 0xFF3D1F6B},
                        new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
                skyH = (int) h;
            }
            ground.setShader(sky);
            c.drawRect(0, 0, w, h, ground);
            top(c);
            Profiles.Profile p = Profiles.active(tv);
            if (!p.name.equals(hiFor)) {
                hiFor = p.name;
                hi = Ui.fit("Hi " + p.name + "! What shall we watch?", hello, Ui.f(1740f));
            }
            OkKey.text(c, hi, Ui.f(MARGIN), Type.centred(hello, Ui.f(207f)), hello);
            List<Tile> big = big();
            if (big.isEmpty()) {
                String s = tab == CHANNELS ? "No channels yet. A grown-up can allow some in Settings › Profiles."
                        : "Nothing here yet. A grown-up can allow more in Settings › Profiles.";
                OkKey.text(c, s, Ui.f(MARGIN), Ui.f(ROW1_Y + 60f), empty);
            } else {
                bigRow(c, big);
            }
            List<Tile> wide = wide();
            if (!wide.isEmpty()) wideRow(c, wide);
        }

        /** Homefield's mark, the Kids pill, the tabs in their pill and Exit. */
        private void top(Canvas c) {
            float ms = Ui.f(Look07.MARK), mx = Ui.f(Look07.BRAND_X), my = Ui.f(45f);
            Dark.mark(c, mx, my, ms, mark, markInk);
            float bx = mx + ms + Ui.f(Look07.BRAND_GAP);
            OkKey.text(c, "Homefield", bx, Type.centred(brand, my + ms / 2f), brand);
            float px = bx + brand.measureText("Homefield") + Ui.f(18f), pw = kidsPill.measureText("Kids") + Ui.f(32f), ph = Ui.f(40f);
            r.set(px, my + ms / 2f - ph / 2f, px + pw, my + ms / 2f + ph / 2f);
            fill.setColor(0xFF5CD6A8);
            c.drawRoundRect(r, ph / 2f, ph / 2f, fill);
            OkKey.text(c, "Kids", px + Ui.f(16f), Type.centred(kidsPill, r.centerY()), kidsPill);
            // The tabs: a glass pill across the middle, the tab shown on a white pill (the remote's ringed).
            float pad = Ui.f(10f), gap = Ui.f(8f), th = Ui.f(56f), tw = 0f;
            for (int i = 0; i < TABS.length; i++) {
                widths[i] = Math.max(tabOn.measureText(TABS[i]), tabP.measureText(TABS[i])) + Ui.f(60f);
                tw += widths[i] + (i > 0 ? gap : 0f);
            }
            float barW = tw + 2 * pad, barH = th + 2 * pad, barX = Ui.f(960f) - barW / 2f, barY = Ui.f(42f);
            r.set(barX, barY, barX + barW, barY + barH);
            fill.setColor(0x3D8C8CFF);
            c.drawRoundRect(r, barH / 2f, barH / 2f, fill);
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(Math.max(1f, Ui.f(1.5f)));
            ring.setColor(0x33FFFFFF);
            c.drawRoundRect(r, barH / 2f, barH / 2f, ring);
            float x = barX + pad;
            for (int i = 0; i < TABS.length; i++) {
                r.set(x, barY + pad, x + widths[i], barY + pad + th);
                boolean on = i == tab;
                if (on) {
                    fill.setColor(Look07.L1);
                    c.drawRoundRect(r, th / 2f, th / 2f, fill);
                }
                if (row == 0 && at[0] == i) {
                    ring.setStrokeWidth(Ui.f(4f));
                    ring.setColor(on ? 0xFFFFD166 : Look07.L1);
                    c.drawRoundRect(r, th / 2f, th / 2f, ring);
                }
                TextPaint tp = on ? tabOn : tabP;
                OkKey.text(c, TABS[i], r.centerX() - tp.measureText(TABS[i]) / 2f, Type.centred(tp, r.centerY()), tp);
                x += widths[i] + gap;
            }
            // Exit: a padlock and the word, amber on a quiet pill (white where the remote is).
            boolean on = row == 0 && at[0] == TABS.length;
            TextPaint ep = on ? exitOn : exit;
            float ew = Ui.f(28f) + Ui.f(10f) + ep.measureText("Exit") + Ui.f(40f), eh = Ui.f(46f), ey = barY + barH / 2f;
            float ex = Ui.f(1920f - MARGIN) - ew;
            r.set(ex, ey - eh / 2f, ex + ew, ey + eh / 2f);
            fill.setColor(on ? Look07.L1 : 0x298C8CFF);
            c.drawRoundRect(r, eh / 2f, eh / 2f, fill);
            Avatars.lock(c, ex + Ui.f(20f) + Ui.f(8f), ey + Ui.f(1f), Ui.f(10f), on ? Look07.INK : Look07.AMBER, 255);
            OkKey.text(c, "Exit", ex + Ui.f(20f) + Ui.f(28f), Type.centred(ep, ey), ep);
        }

        /** The large square cards: the remote's one LARGE and ringed, its name under it; the row moves to keep it in view. */
        private void bigRow(Canvas c, List<Tile> l) {
            int focus = Math.min(at[1], l.size() - 1), from = Math.max(0, focus - 1);
            if (focus == 0) from = 0;
            float x = MARGIN;
            for (int i = from; i < l.size() && x < 1920f; i++) {
                boolean on = row == 1 && i == focus;
                float s = on ? LARGE : CARD;
                r.set(Ui.f(x), Ui.f(ROW1_Y), Ui.f(x + s), Ui.f(ROW1_Y + s));
                card(c, r, l.get(i), Ui.f(36f), true);
                if (on) {
                    ring.setStyle(Paint.Style.STROKE);
                    ring.setStrokeWidth(Ui.f(6f));
                    ring.setColor(Look07.L1);
                    o.set(r);
                    o.inset(-Ui.f(9f), -Ui.f(9f));
                    c.drawRoundRect(o, Ui.f(44f), Ui.f(44f), ring);
                }
                TextPaint np = on ? nameBig : name;
                float ny = ROW1_Y + s + (on ? 46f : 38f);
                OkKey.text(c, Ui.fit(l.get(i).name, np, Ui.f(s)), Ui.f(x), Type.centred(np, Ui.f(ny)), np);
                OkKey.text(c, Ui.fit(l.get(i).sub, sub, Ui.f(s)), Ui.f(x), Type.centred(sub, Ui.f(ny + 34f)), sub);
                x += s + GAP;
            }
        }

        /** The channels on now: a heading with LIVE, then wide tiles (the remote's ringed). */
        private void wideRow(Canvas c, List<Tile> l) {
            String t = "On now";
            OkKey.text(c, t, Ui.f(MARGIN), Type.centred(head, Ui.f(ROW2_TITLE_Y - 8f)), head);
            Pills.live(c, Ui.f(MARGIN) + head.measureText(t) + Ui.f(18f), Ui.f(ROW2_TITLE_Y - 8f));
            int focus = Math.min(at[2], l.size() - 1), from = row == 2 ? Math.max(0, focus - 4) : 0;
            float x = MARGIN;
            for (int i = from; i < l.size() && x < 1920f; i++) {
                r.set(Ui.f(x), Ui.f(ROW2_Y), Ui.f(x + WIDE_W), Ui.f(ROW2_Y + WIDE_H));
                card(c, r, l.get(i), Ui.f(28f), false);
                if (row == 2 && i == focus) {
                    ring.setStyle(Paint.Style.STROKE);
                    ring.setStrokeWidth(Ui.f(5f));
                    ring.setColor(Look07.L1);
                    o.set(r);
                    o.inset(-Ui.f(7f), -Ui.f(7f));
                    c.drawRoundRect(o, Ui.f(34f), Ui.f(34f), ring);
                }
                x += WIDE_W + 24f;
            }
        }

        /** One card: its picture (a title's poster, a channel's logo on its bright ground), else the drawn one. */
        private void card(Canvas c, RectF box, Tile t, float rad, boolean square) {
            int look = look(t.name);
            c.save();
            clip.reset();
            clip.addRoundRect(box, rad, rad, Path.Direction.CW);
            c.clipPath(clip);
            Bitmap b = null;
            boolean logo = t.channel != null;
            if (!t.picture.isEmpty() && !logo) {
                b = Pics.get(t.picture, Math.round(box.width()), Math.round(box.height()), Pics.CROP, this::invalidate);
            }
            if (b != null) {
                c.drawBitmap(b, null, box, pic);
            } else {
                drawn(c, box, look, !logo || t.picture.isEmpty());
                if (logo) {
                    // The channel's logo on a soft white disc, or its name.
                    float lw = box.width() * 0.5f, lh = box.height() * (square ? 0.36f : 0.5f);
                    Bitmap lg = t.picture.isEmpty() ? null
                            : Pics.get(t.picture, Math.round(lw), Math.round(lh), Pics.FIT, this::invalidate);
                    if (lg != null) {
                        float sx = box.centerX() - lg.getWidth() / 2f, sy = box.top + box.height() * 0.42f - lg.getHeight() / 2f;
                        c.drawBitmap(lg, sx, sy, pic);
                    }
                    String n = Ui.fit(t.name, tileName, box.width() - Ui.f(32f));
                    fill.setColor(0x59000000);
                    float fh = Ui.f(square ? 0f : 44f);
                    if (!square) {
                        c.drawRect(box.left, box.bottom - fh, box.right, box.bottom, fill);
                        OkKey.text(c, Ui.fit(t.sub, sub, box.width() - Ui.f(32f)), box.left + Ui.f(16f), Type.centred(sub, box.bottom - fh / 2f), sub);
                        if (lg == null) OkKey.text(c, n, box.left + Ui.f(16f), Type.centred(tileName, box.top + Ui.f(34f)), tileName);
                    } else if (lg == null) {
                        OkKey.text(c, n, box.centerX() - tileName.measureText(n) / 2f, Type.centred(tileName, box.top + box.height() * 0.42f), tileName);
                    }
                }
            }
            c.restore();
        }

        /** The drawn card: a bright ground, a sun at the top right, a wave across its foot and (face) a smiling round face. */
        private void drawn(Canvas c, RectF box, int look, boolean face) {
            fill.setColor(GROUNDS[look]);
            c.drawRect(box, fill);
            float s = box.width();
            fill.setColor(SUNS[look]);
            c.drawCircle(box.right - s * 0.22f, box.top + box.height() * 0.24f, Math.min(s, box.height()) * 0.17f, fill);
            clip.reset();
            float wy = box.top + box.height() * 0.66f;
            clip.moveTo(box.left, wy);
            clip.cubicTo(box.left + s * 0.3f, wy - box.height() * 0.12f, box.left + s * 0.6f, wy + box.height() * 0.12f, box.right, wy - box.height() * 0.06f);
            clip.lineTo(box.right, box.bottom);
            clip.lineTo(box.left, box.bottom);
            clip.close();
            fill.setColor(WAVES[look]);
            c.drawPath(clip, fill);
            if (!face) return;
            float fr = Math.min(s, box.height()) * 0.2f, fx = box.left + s * 0.36f, fy = box.top + box.height() * 0.5f;
            fill.setColor(0xFFFFF7E6);
            c.drawCircle(fx, fy, fr, fill);
            fill.setColor(0xFF1B1B22);
            c.drawCircle(fx - fr * 0.36f, fy - fr * 0.12f, fr * 0.14f, fill);
            c.drawCircle(fx + fr * 0.36f, fy - fr * 0.12f, fr * 0.14f, fill);
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeCap(Paint.Cap.ROUND);
            ring.setStrokeWidth(fr * 0.11f);
            ring.setColor(0xFF1B1B22);
            o.set(fx - fr * 0.4f, fy - fr * 0.05f, fx + fr * 0.4f, fy + fr * 0.5f);
            c.drawArc(o, 20f, 140f, false, ring);
        }
    }
}
