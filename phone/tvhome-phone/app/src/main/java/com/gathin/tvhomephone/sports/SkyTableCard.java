package com.gathin.tvhomephone.sports;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.TextPaint;
import android.util.TypedValue;
import android.view.View;
import android.widget.LinearLayout;

import com.gathin.broadcast.Lexend;
import com.gathin.broadcast.SkyTable;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A competition's table on the phone in the Sky look (SkyTable, as the live table's pop-up and the match centre draw it):
 * its header (the competition's logo in white and its name, Pld, Pts and Gd), a row a club, the clubs lit white with the
 * competition's colour for their words (yours on the Sports page, the game's two in the match centre), the rows left out a
 * gap, a cup's group by its name. It is built as a column of small parts, one a row, each drawing its own slice of the
 * table's ground (the gradient, the chevrons and the dots across the whole table), so that each row is a button of its own
 * (it opens the club's page) and reads its words to TalkBack; the page scrolls them as anything else on it. Its scale
 * follows its width: the pop-up's geometry across the page.
 */
final class SkyTableCard extends LinearLayout {
    /** A row tapped: its table row ({rank, id, name, logo, played, gd, points, group, won, drawn, lost}). */
    interface Tap {
        void row(String[] r);
    }

    private static final int HEAD = 0, ROW = 1, GAP = 2, GROUP = 3, FOOT = 4;
    /** A group's name over its rows, in rows. */
    private static final float GROUP_ROWS = 0.8f;

    private final SkyTable.Painter painter;
    private final SkyTable.Data data = new SkyTable.Data();
    private final int[] colours;
    private final TextPaint groupP = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private View firstLit;

    /**
     * The table: rows (as Espn.table has them), the ones shown (their indexes, in order: a gap where they skip), the clubs
     * lit (their ids), the competition's slug, name and logo's address; tap: a row tapped (null: the rows are not buttons).
     */
    SkyTableCard(Context c, String slug, String name, String logoUrl, List<String[]> rows, List<Integer> shown, Set<String> lit, Tap tap) {
        super(c);
        setOrientation(VERTICAL);
        painter = new SkyTable.Painter(c);
        data.slug = slug == null ? "" : slug;
        data.name = name == null ? "" : name;
        if (lit != null) data.lit.addAll(lit);
        colours = SkyTable.colours(data.slug, data.name);
        groupP.setTypeface(Lexend.at(c, Lexend.SEMIBOLD));
        groupP.setColor(0xE6FFFFFF);
        groupP.setLetterSpacing(0.08f);
        addView(new Part(c, HEAD, null));
        int last = -1;
        String group = null;
        for (int i : shown) {
            if (i < 0 || i >= rows.size()) continue;
            String[] r = rows.get(i);
            String g = r.length > 7 && r[7] != null ? r[7] : "";
            if (!g.isEmpty() && !g.equals(group)) {
                group = g;
                Part gp = new Part(c, GROUP, null);
                gp.words = g.toUpperCase(Locale.ROOT);
                addView(gp);
            } else if (last >= 0 && i != last + 1) {
                addView(new Part(c, GAP, null));
            }
            SkyTable.Row sr = SkyTable.ofEspn(r, 0, 1, 2, 3, 4, 5, 6, 7);
            Part p = new Part(c, ROW, sr);
            String[] n = SportsScreen.numbersOf(r);
            p.setContentDescription(r[0] + ", " + r[2] + ": played " + n[0] + (n[1].isEmpty() ? "" : ", won " + n[1] + ", drawn " + n[2]
                    + ", lost " + n[3]) + ", goal difference " + n[4] + ", " + n[5] + " points" + (tap == null ? "." : ". Opens the club's page."));
            if (tap != null) {
                p.setOnClickListener(x -> tap.row(r));
                TypedValue tv = new TypedValue();
                if (c.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true) && tv.resourceId != 0) {
                    p.setForeground(c.getDrawable(tv.resourceId));
                }
            }
            if (firstLit == null && data.lit.contains(sr.id)) firstLit = p;
            addView(p);
            last = i;
        }
        addView(new Part(c, FOOT, null));
        // the competition's logo, white in the header once it is read (the picture cache: read once, kept)
        int px = Math.round(SkyTable.HEAD * 1.6f);
        Bitmap logo = SkyTable.Crests.peek(logoUrl, px);
        if (logo != null) data.logo = logo;
        else SkyTable.Crests.ask(c, logoUrl, px, () -> {
            data.logo = SkyTable.Crests.peek(logoUrl, px);
            redraw();
        });
    }

    /** The first lit row (the match centre scrolls to it), null with none. */
    View firstLit() {
        return firstLit;
    }

    private void redraw() {
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).invalidate();
    }

    /** The scale at a width: the pop-up's geometry across it. */
    static float scaleAt(int width) {
        return width <= 0 ? 1f : width / SkyTable.width(1f);
    }

    /** One part of the table: its header, a row, a gap, a group's name or its foot, with its slice of the ground under it. */
    private final class Part extends View {
        final int kind;
        final SkyTable.Row row;
        String words = "";

        Part(Context c, int kind, SkyTable.Row row) {
            super(c);
            this.kind = kind;
            this.row = row;
            setWillNotDraw(false);
            if (kind != ROW) setImportantForAccessibility(kind == HEAD ? IMPORTANT_FOR_ACCESSIBILITY_YES : IMPORTANT_FOR_ACCESSIBILITY_NO);
            if (kind == HEAD) setContentDescription(data.name + " table");
        }

        private float rows() {
            switch (kind) {
                case HEAD: return SkyTable.HEAD / SkyTable.ROW;
                case GAP: return SkyTable.GAP_ROWS;
                case GROUP: return GROUP_ROWS;
                case FOOT: return SkyTable.FOOT / SkyTable.ROW;
                default: return 1f;
            }
        }

        @Override protected void onMeasure(int wSpec, int hSpec) {
            int w = MeasureSpec.getSize(wSpec);
            setMeasuredDimension(w, Math.max(1, Math.round(rows() * SkyTable.ROW * scaleAt(w))));
        }

        @Override protected void onDraw(Canvas cv) {
            int w = getWidth(), top = getTop(), total = SkyTableCard.this.getHeight();
            if (w <= 0 || total <= 0) return;
            float k = scaleAt(w);
            cv.save();
            cv.translate(0, -top);
            painter.ground(cv, 0, 0, w, total, k, colours);
            switch (kind) {
                case HEAD:
                    painter.head(cv, 0, 0, w, k, data.name, data.whiteLogo());
                    break;
                case ROW: {
                    int px = Math.max(16, Math.round(SkyTable.ROW * k * 0.78f));
                    Bitmap crest = SkyTable.Crests.peek(row.logo, px);
                    if (crest == null) SkyTable.Crests.ask(getContext(), row.logo, px, this::invalidate);
                    painter.row(cv, row, crest, 0, top, w, k, data.lit.contains(row.id), 0f, colours);
                    break;
                }
                case GAP:
                    painter.gap(cv, 0, top, w, k);
                    break;
                case GROUP:
                    groupP.setTextSize(15f * k);
                    Paint.FontMetrics m = groupP.getFontMetrics();
                    cv.drawText(words, (SkyTable.STRIP + 26f) * k, top + getHeight() / 2f - (m.ascent + m.descent) / 2f, groupP);
                    break;
                default:
                    break;
            }
            cv.restore();
        }
    }
}
