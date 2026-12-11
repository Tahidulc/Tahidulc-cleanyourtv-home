package com.gathin.tvhomephone.live;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.text.InputType;
import android.text.TextUtils;
import android.view.inputmethod.EditorInfo;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.widget.NestedScrollView;

import com.gathin.broadcast.PicChoice;
import com.gathin.broadcast.PicFinder;
import com.gathin.tvhomephone.R;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.util.List;

/**
 * Change picture, from a programme's sheet or a channel's long press (its programme on now), as Homefield TV's card:
 * a sheet from the foot (Sheets.open: a card in the middle on a tablet) with the programme's name and its channel, then
 * every picture found for it from every source and every version of its channel (the guide, Sky, Freeview, Virgin
 * Media, the series picture, the match picture, the title search, the generic picture: ProgArt.candidates), best first in
 * the family's order, each as a 16:9 thumbnail with its source in words, the one shown now ticked; Reset to automatic at
 * the foot once one was chosen. Search by keywords at the top: a tap shows the programme's keywords (its title tidied:
 * PicFinder.keywordsOf) in a field to change or keep, Search looks by them (ProgArt.searchKeywords) and lists the pictures
 * found under it, to choose as any other. A tap on one asks where: This programme (this airing, every version of the channel) or
 * Every time this show is on (its title, any channel); the choice is kept (PicturePrefs) and every screen shows it at once.
 */
final class PictureSheet {
    private PictureSheet() {}

    /** The thumbnails (dp). */
    static final int THUMB_W = 128, THUMB_H = 72;
    /** A picture's row in the list, by its address (its tag). */
    static final String PIC = "pic:";

    /** Change picture for programme i of a channel's guide (nothing for an empty slot). */
    static BottomSheetDialog open(Context c, Channel ch, Guide.Schedule s, int i) {
        if (ch == null || s == null || i < 0 || i >= s.start.length || s.title[i].isEmpty()) return null;
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(c, 20), Ui.dp(c, 18), Ui.dp(c, 20), Ui.dp(c, 16));
        NestedScrollView scroll = new NestedScrollView(c);
        scroll.addView(box, new FrameLayout.LayoutParams(-1, -2));
        BottomSheetDialog sheet = Sheets.open(c, scroll, true);
        list(c, sheet, box, ch, s, i);
        return sheet;
    }

    /** The pictures' list (again, Back from where). */
    static void list(Context c, BottomSheetDialog sheet, LinearLayout box, Channel ch, Guide.Schedule s, int i) {
        box.removeAllViews();
        head(c, box, ch, s, i);
        box.addView(keywords(c, sheet, box, ch, s, i));
        TextView wait = Ui.text(c, c.getString(R.string.pic_looking), 14, Ui.DIM, false);
        wait.setPadding(0, Ui.dp(c, 12), 0, Ui.dp(c, 12));
        box.addView(wait);
        ProgArt.candidates(c, ch, s, i, (all, shown) -> {
            if (sheet != null && !sheet.isShowing()) return;
            box.removeView(wait);
            fill(c, sheet, box, ch, s, i, all, shown);
        });
    }

    /** The last words searched by (the programme's keywords at first), for the sheet's next look, and what they found. */
    private static String lastWords, lastFor;
    private static final java.util.Set<String> lastFound = new java.util.HashSet<>();

    /**
     * Search by keywords: a line with the words (the programme's title tidied); a tap opens a field with them to change and
     * Search, and the pictures found are listed under it (each one asks where, as any other).
     */
    static View keywords(Context c, BottomSheetDialog sheet, LinearLayout box, Channel ch, Guide.Schedule s, int i) {
        String id = ch.name + "|" + s.start[i] + "|" + s.title[i];
        String start = id.equals(lastFor) && lastWords != null ? lastWords : ProgArt.keywordsOf(ch, s, i);
        LinearLayout block = new LinearLayout(c);
        block.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int p = Ui.dp(c, 6);
        row.setPadding(p, p, p, p);
        row.setBackground(Ui.touch(c, false, 0, 14));
        FrameLayout icon = new FrameLayout(c);
        icon.setBackground(Ui.round(c, Ui.GLASS, 10));
        ImageView glass = new ImageView(c);
        glass.setImageResource(R.drawable.live_ic_search);
        glass.setImageTintList(android.content.res.ColorStateList.valueOf(Ui.TEXT));
        FrameLayout.LayoutParams gl = new FrameLayout.LayoutParams(Ui.dp(c, 28), Ui.dp(c, 28), Gravity.CENTER);
        icon.addView(glass, gl);
        row.addView(icon, new LinearLayout.LayoutParams(Ui.dp(c, THUMB_W), Ui.dp(c, THUMB_H)));
        LinearLayout texts = new LinearLayout(c);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(Ui.dp(c, 14), 0, Ui.dp(c, 8), 0);
        texts.addView(Ui.text(c, c.getString(R.string.pic_keywords), 15, Ui.TEXT, true));
        TextView line = Ui.text(c, c.getString(R.string.pic_keywords_line, start), 13, Ui.DIM, false);
        line.setMaxLines(2);
        line.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(line);
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        block.addView(row, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout field = new LinearLayout(c);
        field.setGravity(Gravity.CENTER_VERTICAL);
        field.setVisibility(View.GONE);
        EditText words = new EditText(c);
        words.setSingleLine(true);
        words.setText(start);
        words.setHint(R.string.pic_keywords_hint);
        words.setHintTextColor(Ui.DIM);
        words.setTextColor(Ui.TEXT);
        words.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        words.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        field.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView go = LiveTvSettings.pill(c, c.getString(R.string.pic_keywords_go), true);
        field.addView(go);
        block.addView(field, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout found = new LinearLayout(c);
        found.setOrientation(LinearLayout.VERTICAL);
        block.addView(found, new LinearLayout.LayoutParams(-1, -2));
        Runnable search = () -> {
            String w = words.getText().toString().trim();
            if (w.isEmpty()) return;
            lastWords = w;
            lastFor = id;
            line.setText(c.getString(R.string.pic_keywords_line, w));
            found.removeAllViews();
            TextView wait = Ui.text(c, c.getString(R.string.pic_keywords_looking, w), 14, Ui.DIM, false);
            wait.setPadding(0, Ui.dp(c, 8), 0, Ui.dp(c, 8));
            found.addView(wait);
            ProgArt.searchKeywords(c, ch, s, i, w, all -> {
                if (sheet != null && !sheet.isShowing()) return;
                showFound(c, sheet, box, found, ch, s, i, w, all);
            });
        };
        row.setOnClickListener(v -> {
            field.setVisibility(View.VISIBLE);
            words.requestFocus();
            words.setSelection(words.getText().length());
        });
        go.setOnClickListener(v -> search.run());
        words.setOnEditorActionListener((v, action, e) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH && action != EditorInfo.IME_ACTION_DONE) return false;
            search.run();
            return true;
        });
        block.setTag(search);
        if (id.equals(lastFor) && lastWords != null) {
            // Back from where: the words searched and what they found again (kept: nothing asked twice).
            field.setVisibility(View.VISIBLE);
            search.run();
        }
        return block;
    }

    /** What Search by keywords found, listed under it (none: a line saying so). */
    static void showFound(Context c, BottomSheetDialog sheet, LinearLayout box, LinearLayout found, Channel ch, Guide.Schedule s, int i,
                          String words, List<PicFinder.Candidate> all) {
        found.removeAllViews();
        lastFound.clear();
        for (PicFinder.Candidate k : all) lastFound.add(k.url);
        for (int n = 0; n < box.getChildCount(); n++) {
            View v = box.getChildAt(n);
            if (v.getTag() instanceof String && ((String) v.getTag()).startsWith(PIC)) {
                v.setVisibility(lastFound.contains(((String) v.getTag()).substring(PIC.length())) ? View.GONE : View.VISIBLE);
            }
        }
        TextView said = Ui.text(c, all.isEmpty() ? c.getString(R.string.pic_keywords_none, words)
                : c.getResources().getQuantityString(R.plurals.pic_keywords_found, all.size(), all.size(), words), 13, Ui.DIM, false);
        said.setPadding(0, Ui.dp(c, 8), 0, Ui.dp(c, 4));
        found.addView(said);
        for (PicFinder.Candidate k : all) {
            View row = row(c, k.url, PicChoice.label(k.source), about(k.source), false);
            row.setOnClickListener(v -> where(c, sheet, box, ch, s, i, k));
            found.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    private static void head(Context c, LinearLayout box, Channel ch, Guide.Schedule s, int i) {
        box.addView(Ui.text(c, c.getString(R.string.pic_change), 20, Ui.TEXT, true));
        TextView t = Ui.text(c, s.title[i], 15, Ui.TEXT, false);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setPadding(0, Ui.dp(c, 4), 0, 0);
        box.addView(t);
        TextView sub = Ui.text(c, ch.name + "  ·  " + Ui.day(c, s.start[i]) + " " + Ui.clock(s.start[i]), 13, Ui.DIM, false);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        sub.setPadding(0, Ui.dp(c, 2), 0, Ui.dp(c, 10));
        box.addView(sub);
    }

    static void fill(Context c, BottomSheetDialog sheet, LinearLayout box, Channel ch, Guide.Schedule s, int i,
                     List<PicFinder.Candidate> all, String shown) {
        if (all.isEmpty()) {
            TextView none = Ui.text(c, c.getString(R.string.pic_none), 14, Ui.DIM, false);
            none.setPadding(0, Ui.dp(c, 8), 0, Ui.dp(c, 8));
            box.addView(none);
        }
        for (PicFinder.Candidate k : all) {
            boolean now = k.url.equals(shown);
            View row = row(c, k.url, PicChoice.label(k.source), now ? c.getString(R.string.pic_shown_now) : about(k.source), now);
            row.setOnClickListener(v -> where(c, sheet, box, ch, s, i, k));
            // Listed once: one Search by keywords found is shown under it.
            row.setTag(PIC + k.url);
            if (lastFound.contains(k.url) && (ch.name + "|" + s.start[i] + "|" + s.title[i]).equals(lastFor)) row.setVisibility(View.GONE);
            box.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        if (ProgArt.chosen(c, ch, s, i)) {
            Sheets.action(c, box, R.drawable.live_ic_replay, c.getString(R.string.pic_reset), () -> {
                ProgArt.reset(c, ch, s, i);
                Toast.makeText(c, c.getString(R.string.pic_reset_done, s.title[i]), Toast.LENGTH_SHORT).show();
                if (sheet != null) sheet.dismiss();
            });
            TextView l = Ui.text(c, c.getString(R.string.pic_reset_line), 12, Ui.DIM, false);
            l.setPadding(Ui.dp(c, 44), 0, 0, Ui.dp(c, 4));
            box.addView(l);
        }
    }

    /** A picture's line: its thumbnail, its source and a line under it, a tick on the one shown now. */
    @SuppressLint("SetTextI18n")
    static View row(Context c, String url, String name, String line, boolean now) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int p = Ui.dp(c, 6);
        row.setPadding(p, p, p, p);
        row.setBackground(Ui.touch(c, now, now ? 0x24FFFFFF : 0, 14));
        row.setSelected(now);
        row.addView(thumb(c, url, THUMB_W, THUMB_H));
        LinearLayout texts = new LinearLayout(c);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(Ui.dp(c, 14), 0, Ui.dp(c, 8), 0);
        TextView n = Ui.text(c, name, 15, Ui.TEXT, true);
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(n);
        TextView l = Ui.text(c, line, 13, now ? Ui.TEXT : Ui.DIM, false);
        l.setMaxLines(2);
        l.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(l);
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        if (now) {
            TextView tick = Ui.text(c, "✓", 18, Ui.G_SELECT, true);
            tick.setPadding(Ui.dp(c, 4), 0, Ui.dp(c, 6), 0);
            row.addView(tick);
        }
        row.setContentDescription(name + ". " + line);
        return row;
    }

    /** A picture at w x h dp, made as the programme panel's are (ProgPics: drawn ones too), on glass while it comes. */
    static View thumb(Context c, String url, int w, int h) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(Ui.round(c, Ui.GLASS, 10));
        f.setClipToOutline(true);
        ImageView img = new ImageView(c);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        f.addView(img, new FrameLayout.LayoutParams(-1, -1));
        int pw = Ui.dp(c, w), ph = Ui.dp(c, h);
        Runnable[] show = new Runnable[1];
        show[0] = () -> {
            ProgPics.Made m = ProgPics.get(c, url, pw, ph, ProgPics.HEADER, show[0]);
            if (m == null) return;
            Bitmap b = m.b;
            if (b != null) img.setImageBitmap(b);
            else if (m.colour != 0) f.setBackground(Ui.round(c, m.colour, 10));
        };
        show[0].run();
        f.setLayoutParams(new LinearLayout.LayoutParams(pw, ph));
        return f;
    }

    /** Where the picture tapped is used: this programme, or every time the show is on; Back to the other pictures. */
    static void where(Context c, BottomSheetDialog sheet, LinearLayout box, Channel ch, Guide.Schedule s, int i, PicFinder.Candidate k) {
        box.removeAllViews();
        head(c, box, ch, s, i);
        View big = thumb(c, k.url, 320, 180);
        box.addView(big);
        TextView src = Ui.text(c, PicChoice.label(k.source), 15, Ui.TEXT, true);
        src.setPadding(0, Ui.dp(c, 8), 0, 0);
        box.addView(src);
        box.addView(LiveTvSettings.label(c, c.getString(R.string.pic_where)));
        for (int scope = 0; scope < 2; scope++) {
            int at = scope;
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(Ui.dp(c, 14), Ui.dp(c, 10), Ui.dp(c, 14), Ui.dp(c, 10));
            row.setBackground(Ui.touch(c, false, Ui.GLASS, 14));
            row.addView(Ui.text(c, PicChoice.SCOPE_NAMES[scope], 15, Ui.TEXT, true));
            row.addView(Ui.text(c, PicChoice.SCOPE_LINES[scope], 13, Ui.DIM, false));
            row.setOnClickListener(v -> {
                ProgArt.choose(c, ch, s, i, k.url, k.source, at);
                Toast.makeText(c, at == PicChoice.EVERY_TIME ? c.getString(R.string.pic_kept_show, s.title[i]) : c.getString(R.string.pic_kept_once),
                        Toast.LENGTH_SHORT).show();
                if (sheet != null) sheet.dismiss();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = Ui.dp(c, 8);
            box.addView(row, lp);
        }
        Sheets.action(c, box, R.drawable.live_ic_back, c.getString(R.string.pic_back), () -> list(c, sheet, box, ch, s, i));
    }

    /** Pure: a source's line under its name. */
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
            default: return "Drawn for its kind";
        }
    }
}
