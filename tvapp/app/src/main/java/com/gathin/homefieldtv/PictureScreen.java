package com.gathin.homefieldtv;

import com.gathin.broadcast.OkKey;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Toast;

import com.gathin.broadcast.PicChoice;
import com.gathin.broadcast.PicFinder;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.prefs.ChannelEdits;

import java.util.ArrayList;
import java.util.List;

/**
 * Change picture, from a programme's menu (the guide's OK held and its OK on a cell, Home's Live now card held, the
 * player's Channel options): a frosted card beside the menu, as Change logo's (from x 760, the whole height, the 07
 * look: rounded 36, "CHANGE PICTURE" over the programme's name and its channel and time), in two steps:
 *
 * <pre>
 *   Pictures   every picture found for the programme, from every source and every version of its channel (the guide,
 *              Sky, Freeview, Virgin Media, the series picture, the match picture, the title search, the generic
 *              picture: ProgrammePictures.candidates), best first in the family's order, each as a 16:9 thumbnail with
 *              its source in words; the one shown now ticked; Reset to automatic at the foot once one was chosen.
 *              Search by keywords at the top: OK opens the on-screen keyboard (RenameScreen) with the programme's
 *              keywords in it (its title tidied: PicFinder.keywordsOf), to change or keep; Done searches by them
 *              (ProgrammePictures.searchKeywords) and the pictures found are listed under it, to choose as any other
 *   Where      This programme (this airing, on every version of the channel) or Every time this show is on (its title,
 *              on any channel): OK keeps it (PicturePrefs), the card closes and every screen shows it at once
 * </pre>
 *
 * Up and Down move, OK picks; Back from Where goes back to the pictures, and from them closes the card as it was.
 * Laid out in design pixels (1920 x 1080): the same at 720p and 1080p.
 */
final class PictureScreen extends Screen {
    static final float CARD_LEFT = 760f, CARD_TOP = 48f, CARD_W = 1112f, CARD_H = 984f, PAD = 28f;
    /** Its head (CHANGE PICTURE, the title, the channel and time), then the list. */
    static final float HEAD = 150f;
    /** A picture's line and its 16:9 thumbnail; a choice's line (Where). */
    static final float ROW = 132f, THUMB_W = 208f, THUMB_H = 117f, CHOICE = 96f;
    static final int BASE = 0xE60E0E12, THUMB_GROUND = 0xFF20232B;
    static final String RESET = "reset", SEARCH = "search";
    static final int PICTURES = 0, WHERE = 1;

    private final Channel ch;
    private final Guide.Schedule s;
    private final int i;
    /** Opened beside the guide's menu, which stays on screen with its scrim: no scrim of its own then. */
    boolean overMenu;
    private Card card;

    /** The pictures offered (null while they are looked for), the one shown now, and the rows: a picture each, then Reset. */
    private List<PicFinder.Candidate> offered;
    private String shown = "";
    private final List<Object> rows = new ArrayList<>();
    private int step = PICTURES, focus, where;
    private float scroll;
    private PicFinder.Candidate picked;
    /** Search by keywords: the words (the title tidied at first), what they found (null: not searched), whether it looks. */
    private String keywords;
    private List<PicFinder.Candidate> searched;
    private boolean searching;

    PictureScreen(TvActivity tv, Channel ch, Guide.Schedule s, int i) {
        super(tv);
        this.ch = ch;
        this.s = s;
        this.i = i;
    }

    /** Whether programme i of a channel's guide can have its picture changed (a programme, not an empty slot). */
    static boolean can(Channel ch, Guide.Schedule s, int i) {
        return ch != null && s != null && i >= 0 && i < s.start.length && s.title[i] != null && !s.title[i].isEmpty();
    }

    @Override View build() {
        card = new Card(tv);
        return card;
    }

    @Override boolean overlay() {
        return true;
    }

    @Override boolean overVideo() {
        return true;
    }

    @Override void shown() {
        if (offered != null) return;
        layOut();
        // Every source asked off the main thread (each picture checked): a few seconds at most, the rows as they come.
        ProgrammePictures.candidates(tv, ch, s, i, (all, now) -> {
            offered = all;
            shown = now == null ? "" : now;
            layOut();
            // The remote on the one shown now (else the first picture, past Search by keywords).
            focus = rows.size() > 1 && rows.get(1) instanceof PicFinder.Candidate ? 1 : 0;
            for (int k = 0; k < rows.size(); k++) {
                if (rows.get(k) instanceof PicFinder.Candidate && ((PicFinder.Candidate) rows.get(k)).url.equals(shown)) focus = k;
            }
            settle();
            if (card != null) card.invalidate();
        });
    }

    private void layOut() {
        rows.clear();
        rows.add(SEARCH);
        if (searched != null) rows.addAll(searched);
        if (offered != null) {
            for (PicFinder.Candidate k : offered) {
                boolean twice = false;
                if (searched != null) for (PicFinder.Candidate f : searched) twice |= f.url.equals(k.url);
                if (!twice) rows.add(k);
            }
        }
        if (ProgrammePictures.chosen(tv, ch, s, i)) rows.add(RESET);
        focus = Math.max(0, Math.min(focus, rows.size() - 1));
        settle();
        if (card != null) card.invalidate();
    }

    // ---- the remote -------------------------------------------------------------------------------------------------

    @Override boolean key(int code, KeyEvent e) {
        boolean up = code == KeyEvent.KEYCODE_DPAD_UP, down = code == KeyEvent.KEYCODE_DPAD_DOWN;
        if (step == WHERE) {
            if (up) where = 0;
            else if (down) where = 1;
        } else {
            if (up && focus > 0) focus--;
            else if (down && focus < rows.size() - 1) focus++;
            settle();
        }
        if (card != null) card.invalidate();
        // Nothing reaches the screen under it.
        return true;
    }

    @Override void ok() {
        if (step == WHERE) {
            keep(where == 0 ? PicChoice.THIS_AIRING : PicChoice.EVERY_TIME);
            return;
        }
        if (focus < 0 || focus >= rows.size()) return;
        Object row = rows.get(focus);
        if (SEARCH.equals(row)) {
            if (searching) return;
            tv.push(new RenameScreen(tv, "Search pictures by keywords", keywords(), words -> {
                if (!words.trim().isEmpty()) search(words.trim());
            }));
            return;
        }
        if (RESET.equals(row)) {
            ProgrammePictures.reset(tv, ch, s, i);
            Toast.makeText(tv, "Automatic picture again for " + s.title[i], Toast.LENGTH_SHORT).show();
            tv.pop();
            return;
        }
        picked = (PicFinder.Candidate) row;
        step = WHERE;
        where = 0;
        if (card != null) card.invalidate();
    }

    /** The words Search by keywords starts with: the last searched, else the programme's title tidied. */
    String keywords() {
        if (keywords == null) keywords = ProgrammePictures.keywordsOf(ch, s, i);
        return keywords;
    }

    /** Pictures looked for by these words (off the main thread), listed under Search by keywords as they come. */
    void search(String words) {
        keywords = words;
        searching = true;
        searched = null;
        layOut();
        ProgrammePictures.searchKeywords(tv, ch, s, i, words, found -> {
            searching = false;
            searched = found;
            layOut();
            // The remote on the first found (or on the search again, when none).
            focus = found.isEmpty() ? 0 : 1;
            settle();
            if (card != null) card.invalidate();
        });
    }

    /** Back from Where: the pictures again (the card stays); from the pictures, the card closes. */
    @Override boolean back() {
        if (step != WHERE) return false;
        step = PICTURES;
        if (card != null) card.invalidate();
        return true;
    }

    /** The picture picked kept for this airing or every time the show is on, on every version of the channel. */
    void keep(int scope) {
        if (picked == null) return;
        ProgrammePictures.choose(tv, ch, s, i, picked.url, picked.source, scope);
        Toast.makeText(tv, scope == PicChoice.EVERY_TIME ? "Picture kept for " + s.title[i] + " every time it is on"
                : "Picture kept for this programme", Toast.LENGTH_SHORT).show();
        tv.pop();
    }

    private void settle() {
        float room = CARD_H - HEAD - PAD, y0 = focus * ROW, y1 = y0 + ROW, total = rows.size() * ROW;
        scroll = RowList.scrollFor(scroll, y0, y1, room, total);
    }

    // ---- what the tests and previews look at ------------------------------------------------------------------------

    int count() {
        return rows.size();
    }

    int focus() {
        return focus;
    }

    int step() {
        return step;
    }

    String url(int k) {
        Object r = rows.get(k);
        return r instanceof PicFinder.Candidate ? ((PicFinder.Candidate) r).url : (String) r;
    }

    String source(int k) {
        Object r = rows.get(k);
        return r instanceof PicFinder.Candidate ? ((PicFinder.Candidate) r).source : (String) r;
    }

    /** Tests: the pictures Search by keywords found (null: not searched yet). */
    List<PicFinder.Candidate> searched() {
        return searched;
    }

    String shownNow() {
        return shown;
    }

    /** Previews: the remote on row k (or Where's choice k on that step). */
    void focusAt(int k) {
        if (step == WHERE) where = Math.max(0, Math.min(1, k));
        else focus = Math.max(0, Math.min(rows.size() - 1, k));
        settle();
        if (card != null) card.invalidate();
    }

    // ---- the card ---------------------------------------------------------------------------------------------------

    private final class Card extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG),
                bmp = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        private final TextPaint headP = Type.label(14f, Look07.L3), nameP = Type.paint(26f, Type.BOLD, Look07.L1);
        private final TextPaint lineP = Type.paint(18f, Type.MEDIUM, Look07.L2);
        private final TextPaint titleP = Type.paint(21f, Type.SEMIBOLD, Look07.L1), aboutP = Type.paint(16f, Type.MEDIUM, Look07.L3);
        private final Frost frost = new Frost(Look07.MAT_DARK);
        private final RectF r = new RectF(), box = new RectF();
        private final android.graphics.Path clip = new android.graphics.Path();
        private final Runnable redraw = this::invalidate;

        Card(Context c) {
            super(c);
            ring.setStyle(Paint.Style.STROKE);
            Shadows.prepare(Look07.SH_ROW, 20f);
        }

        @Override protected void onDraw(Canvas c) {
            if (!overMenu) {
                fill.setColor(Look07.SCRIM);
                c.drawRect(0, 0, getWidth(), getHeight(), fill);
            }
            r.set(Ui.f(CARD_LEFT), Ui.f(CARD_TOP), Ui.f(CARD_LEFT + CARD_W), Ui.f(CARD_TOP + CARD_H));
            fill.setColor(BASE);
            c.drawRoundRect(r, Ui.f(Look07.R_LOGO_CARD), Ui.f(Look07.R_LOGO_CARD), fill);
            frost.draw(c, r, Ui.f(Look07.R_LOGO_CARD), 1f);
            float tx = CARD_LEFT + PAD, room = CARD_W - 2 * PAD;
            OkKey.text(c, step == WHERE ? "CHANGE PICTURE  ·  WHERE" : "CHANGE PICTURE", Ui.f(tx), Ui.f(CARD_TOP + PAD + 18f), headP);
            OkKey.text(c, Ui.fit(s.title[i], nameP, Ui.f(room)), Ui.f(tx), Ui.f(CARD_TOP + PAD + 56f), nameP);
            String line = ChannelEdits.name(ch) + "  ·  " + Ui.day(s.start[i], System.currentTimeMillis()) + " " + LiveText.span(s.start[i], s.stop[i]);
            OkKey.text(c, Ui.fit(line, lineP, Ui.f(room)), Ui.f(tx), Ui.f(CARD_TOP + PAD + 88f), lineP);
            float body = CARD_TOP + HEAD;
            c.save();
            c.clipRect(Ui.f(CARD_LEFT), Ui.f(body - 8f), Ui.f(CARD_LEFT + CARD_W), Ui.f(CARD_TOP + CARD_H - 10f));
            if (step == WHERE) drawWhere(c, body);
            else drawPictures(c, body);
            c.restore();
        }

        private void drawPictures(Canvas c, float body) {
            float top = body - scroll;
            for (int k = 0; k < rows.size(); k++) {
                float y = top + k * ROW;
                if (y > CARD_TOP + CARD_H || y + ROW < body - 8f) continue;
                Object row = rows.get(k);
                if (row instanceof PicFinder.Candidate) drawPicture(c, (PicFinder.Candidate) row, y, k == focus);
                else if (SEARCH.equals(row)) drawSearch(c, y, k == focus);
                else drawReset(c, y, k == focus);
            }
            float foot = top + rows.size() * ROW + 40f;
            if (offered == null) {
                OkKey.text(c, "Looking for every picture of it…", Ui.f(CARD_LEFT + PAD), Ui.f(foot), aboutP);
            } else if (offered.isEmpty()) {
                OkKey.text(c, "No pictures found for this programme", Ui.f(CARD_LEFT + PAD), Ui.f(foot), aboutP);
            }
        }

        private void rowGround(Canvas c, float y, float h, boolean lit, boolean now) {
            float left = CARD_LEFT + PAD, right = CARD_LEFT + CARD_W - PAD;
            r.set(Ui.f(left), Ui.f(y), Ui.f(right), Ui.f(y + h - 8f));
            float rad = Ui.f(20f);
            if (lit) {
                Shadows.draw(c, r, rad, Look07.SH_ROW, 1f);
                fill.setColor(Look07.FOCUS_FILL);
                c.drawRoundRect(r, rad, rad, fill);
            } else if (now) {
                fill.setColor(0x24FFFFFF);
                c.drawRoundRect(r, rad, rad, fill);
                float sw = Math.max(1f, Ui.f(2f));
                ring.setStrokeWidth(sw);
                ring.setColor(0xB3FFFFFF);
                c.drawRoundRect(r.left + sw / 2f, r.top + sw / 2f, r.right - sw / 2f, r.bottom - sw / 2f, rad, rad, ring);
            }
        }

        private void drawPicture(Canvas c, PicFinder.Candidate k, float y, boolean lit) {
            boolean now = k.url.equals(shown);
            rowGround(c, y, ROW, lit, now);
            float left = CARD_LEFT + PAD, right = CARD_LEFT + CARD_W - PAD, cy = y + (ROW - 8f) / 2f;
            float tx0 = left + 12f, ty0 = cy - THUMB_H / 2f;
            box.set(Ui.f(tx0), Ui.f(ty0), Ui.f(tx0 + THUMB_W), Ui.f(ty0 + THUMB_H));
            float rad = Ui.f(Look07.R_TILE);
            fill.setColor(THUMB_GROUND);
            c.drawRoundRect(box, rad, rad, fill);
            Bitmap b = Pics.get(k.url, Math.round(box.width()), Math.round(box.height()), Pics.CROP, redraw);
            if (b != null) {
                c.save();
                clip.reset();
                clip.addRoundRect(box, rad, rad, android.graphics.Path.Direction.CW);
                c.clipPath(clip);
                r.set(box);
                c.drawBitmap(b, null, r, bmp);
                c.restore();
            } else if (Pics.failed(k.url)) {
                Icons07.draw(c, Icons07.IMAGE, box.centerX(), box.centerY(), Ui.f(34f), Look07.L3);
            }
            float textX = tx0 + THUMB_W + 22f, room = right - 14f - textX - (now ? 44f : 0f);
            titleP.setColor(lit ? Look07.INK : Look07.L1);
            OkKey.text(c, Ui.fit(PicChoice.label(k.source), titleP, Ui.f(room)), Ui.f(textX), Ui.f(cy - 6f), titleP);
            aboutP.setColor(lit ? Look07.INK2 : Look07.L3);
            OkKey.text(c, Ui.fit(now ? "Shown now" : about(k.source), aboutP, Ui.f(room)), Ui.f(textX), Ui.f(cy + 22f), aboutP);
            if (now) Icons07.draw(c, Icons07.CHECK, Ui.f(right - 34f), Ui.f(cy), Ui.f(26f), lit ? Look07.INK : Look07.GREEN);
            aboutP.setColor(Look07.L3);
        }

        /** Search by keywords: a magnifier where a picture goes, the words to search by under it (or what it found). */
        private void drawSearch(Canvas c, float y, boolean lit) {
            rowGround(c, y, ROW, lit, false);
            float left = CARD_LEFT + PAD, right = CARD_LEFT + CARD_W - PAD, cy = y + (ROW - 8f) / 2f;
            float tx0 = left + 12f, ty0 = cy - THUMB_H / 2f;
            box.set(Ui.f(tx0), Ui.f(ty0), Ui.f(tx0 + THUMB_W), Ui.f(ty0 + THUMB_H));
            float rad = Ui.f(Look07.R_TILE);
            fill.setColor(lit ? 0x33000000 : THUMB_GROUND);
            c.drawRoundRect(box, rad, rad, fill);
            Icons07.draw(c, Icons07.SEARCH, box.centerX(), box.centerY(), Ui.f(36f), lit ? Look07.INK : Look07.L2);
            float textX = tx0 + THUMB_W + 22f, room = right - 14f - textX;
            titleP.setColor(lit ? Look07.INK : Look07.L1);
            OkKey.text(c, "Search by keywords", Ui.f(textX), Ui.f(cy - 6f), titleP);
            aboutP.setColor(lit ? Look07.INK2 : Look07.L3);
            String line = searching ? "Looking for “" + keywords + "”…"
                    : searched == null ? "“" + keywords() + "”  ·  OK to change the words"
                    : searched.isEmpty() ? "Nothing found for “" + keywords + "”: OK to try other words"
                    : searched.size() + (searched.size() == 1 ? " picture" : " pictures") + " for “" + keywords + "”  ·  OK to search again";
            OkKey.text(c, Ui.fit(line, aboutP, Ui.f(room)), Ui.f(textX), Ui.f(cy + 22f), aboutP);
            aboutP.setColor(Look07.L3);
        }

        private void drawReset(Canvas c, float y, boolean lit) {
            rowGround(c, y, ROW, lit, false);
            float left = CARD_LEFT + PAD, cy = y + (ROW - 8f) / 2f;
            Icons07.draw(c, Icons07.REFRESH, Ui.f(left + 12f + THUMB_W / 2f), Ui.f(cy), Ui.f(34f), lit ? Look07.INK : Look07.L2);
            float textX = left + 12f + THUMB_W + 22f;
            titleP.setColor(lit ? Look07.INK : Look07.L1);
            OkKey.text(c, "Reset to automatic", Ui.f(textX), Ui.f(cy - 6f), titleP);
            aboutP.setColor(lit ? Look07.INK2 : Look07.L3);
            OkKey.text(c, "The picture found for it, in your order (Settings › Appearance)", Ui.f(textX), Ui.f(cy + 22f), aboutP);
            aboutP.setColor(Look07.L3);
        }

        private void drawWhere(Canvas c, float body) {
            float left = CARD_LEFT + PAD;
            // The picture picked, big, over the two choices.
            float w = 480f, h = 270f;
            box.set(Ui.f(left), Ui.f(body), Ui.f(left + w), Ui.f(body + h));
            float rad = Ui.f(Look07.R_CARD);
            fill.setColor(THUMB_GROUND);
            c.drawRoundRect(box, rad, rad, fill);
            if (picked != null) {
                Bitmap b = Pics.get(picked.url, Math.round(box.width()), Math.round(box.height()), Pics.CROP, redraw);
                if (b != null) {
                    c.save();
                    clip.reset();
                    clip.addRoundRect(box, rad, rad, android.graphics.Path.Direction.CW);
                    c.clipPath(clip);
                    c.drawBitmap(b, null, box, bmp);
                    c.restore();
                }
                titleP.setColor(Look07.L1);
                OkKey.text(c, PicChoice.label(picked.source), Ui.f(left + w + 28f), Ui.f(body + 40f), titleP);
                OkKey.text(c, "Use it for…", Ui.f(left + w + 28f), Ui.f(body + 76f), aboutP);
            }
            float y = body + h + 36f;
            for (int k = 0; k < 2; k++) {
                boolean lit = k == where;
                rowGround(c, y, CHOICE, lit, false);
                float cy = y + (CHOICE - 8f) / 2f;
                titleP.setColor(lit ? Look07.INK : Look07.L1);
                OkKey.text(c, PicChoice.SCOPE_NAMES[k], Ui.f(left + 28f), Ui.f(cy - 4f), titleP);
                aboutP.setColor(lit ? Look07.INK2 : Look07.L3);
                OkKey.text(c, PicChoice.SCOPE_LINES[k], Ui.f(left + 28f), Ui.f(cy + 24f), aboutP);
                y += CHOICE;
            }
            aboutP.setColor(Look07.L3);
            OkKey.text(c, "Back: the other pictures", Ui.f(left + 4f), Ui.f(y + 40f), aboutP);
        }
    }

    /** Pure: a source's line under its name in the list. */
    static String about(String source) {
        switch (source) {
            case PicChoice.GUIDE: return "The guide's own picture of it";
            case PicChoice.SKY: return "Sky's picture of this episode";
            case PicChoice.FREEVIEW: return "Freeview's picture of it";
            case PicChoice.VIRGIN: return "Virgin Media's picture of it";
            case PicChoice.SERIES: return "The season's or series' picture";
            case PicChoice.MATCH: return "The game's own picture, or its crests";
            case PicChoice.TITLE: return "Found by its title";
            case PicChoice.KEYWORDS: return "Found by its keywords";
            default: return "Drawn for its kind, or the channel's own";
        }
    }
}
