package com.gathin.tvhomephone.live;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.gathin.broadcast.PicChoice;
import com.gathin.tvhomephone.R;

import java.util.List;

/**
 * Settings › Appearance › Programme pictures, as Homefield TV's: which pictures the family prefers, for every version
 * of every channel (PicChoice.Prefs, kept by PicturePrefs): Prefer (Automatic as it comes, broadcasters' pictures, the
 * guide's own, match pictures for football, or My own order once arranged), the Order of the sources (each with an up and
 * a down arrow: an order of the family's own from then on), and the pictures chosen by hand (how many, Forget them). A
 * change lets go of what was found before (ProgArt.prefsChanged), so the guide shows the new order at once.
 */
final class PictureSettings {
    private PictureSettings() {}

    /** The section, made again as it changes. */
    static View build(Context c) {
        LinearLayout block = new LinearLayout(c);
        block.setOrientation(LinearLayout.VERTICAL);
        fill(c, block);
        return block;
    }

    static void fill(Context c, LinearLayout block) {
        block.removeAllViews();
        PicChoice.Prefs p = PicturePrefs.prefs(c);
        TextView head = Ui.text(c, c.getString(R.string.pic_settings), 17, Ui.TEXT, true);
        head.setPadding(0, Ui.dp(c, 22), 0, 0);
        block.addView(head);
        block.addView(LiveTvSettings.label(c, c.getString(R.string.pic_settings_prefer)));
        int n = p.preset == PicChoice.CUSTOM ? PicChoice.PRESET_NAMES.length : PicChoice.CUSTOM;
        String[] names = new String[n];
        System.arraycopy(PicChoice.PRESET_NAMES, 0, names, 0, n);
        View chips = LiveTvSettings.choices(c, names, p.preset, k -> {
            if (k == PicChoice.CUSTOM) return;
            apply(c, PicChoice.Prefs.of(k, ""));
            block.post(() -> fill(c, block));
        });
        block.addView(chips);
        // The chip lit in sight (My own order is the last).
        int lit = p.preset;
        chips.post(() -> {
            View row = ((android.view.ViewGroup) chips).getChildAt(0);
            if (row instanceof android.view.ViewGroup && lit < ((android.view.ViewGroup) row).getChildCount()) {
                View chip = ((android.view.ViewGroup) row).getChildAt(lit);
                chips.scrollTo(Math.max(0, chip.getLeft() - Ui.dp(c, 8)), 0);
            }
        });
        block.addView(line(c, PicChoice.PRESET_LINES[p.preset]));
        block.addView(LiveTvSettings.label(c, c.getString(R.string.pic_settings_order)));
        List<String> order = p.order;
        for (int k = 0; k < order.size(); k++) block.addView(orderRow(c, block, order, k));
        block.addView(line(c, c.getString(R.string.pic_settings_order_line)));
        block.addView(LiveTvSettings.label(c, c.getString(R.string.pic_settings_chosen)));
        int chosen = PicturePrefs.choices(c).size();
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(c, 48));
        row.addView(Ui.text(c, chosen == 0 ? c.getString(R.string.pic_settings_chosen_none) : c.getResources().getQuantityString(R.plurals.pic_settings_chosen_some, chosen, chosen),
                15, Ui.TEXT, false), new LinearLayout.LayoutParams(0, -2, 1));
        if (chosen > 0) {
            TextView forget = LiveTvSettings.pill(c, c.getString(R.string.pic_settings_forget), false);
            forget.setOnClickListener(v -> {
                PicturePrefs.choices(c).clear();
                PicturePrefs.save(c);
                ProgArt.choicesChanged();
                Toast.makeText(c, R.string.pic_settings_forgotten, Toast.LENGTH_SHORT).show();
                fill(c, block);
            });
            row.addView(forget);
        }
        block.addView(row);
    }

    /** A source's line in the order: its place and name, and an arrow up and down. */
    private static View orderRow(Context c, LinearLayout block, List<String> order, int k) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(c, 46));
        TextView name = Ui.text(c, (k + 1) + ".  " + PicChoice.label(order.get(k)), 15, Ui.TEXT, false);
        row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(arrow(c, R.drawable.live_ic_down, 180f, R.string.pic_up, k > 0, () -> {
            apply(c, PicChoice.Prefs.custom(PicChoice.move(order, k, k - 1)));
            fill(c, block);
        }));
        row.addView(arrow(c, R.drawable.live_ic_down, 0f, R.string.pic_down, k < order.size() - 1, () -> {
            apply(c, PicChoice.Prefs.custom(PicChoice.move(order, k, k + 1)));
            fill(c, block);
        }));
        return row;
    }

    private static View arrow(Context c, int icon, float turn, int label, boolean on, Runnable r) {
        ImageView i = new ImageView(c);
        i.setImageResource(icon);
        i.setRotation(turn);
        i.setImageTintList(ColorStateList.valueOf(on ? Ui.TEXT : 0x33FFFFFF));
        int p = Ui.dp(c, 10);
        i.setPadding(p, p, p, p);
        i.setBackground(Ui.touch(c, false, 0, 20));
        i.setContentDescription(c.getString(label));
        i.setEnabled(on);
        if (on) i.setOnClickListener(v -> r.run());
        i.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(c, 44), Ui.dp(c, 44)));
        return i;
    }

    private static TextView line(Context c, String words) {
        TextView t = Ui.text(c, words, 13, Ui.DIM, false);
        t.setPadding(0, Ui.dp(c, 6), 0, Ui.dp(c, 4));
        return t;
    }

    /** A new preference kept and used at once (what was found before let go). */
    static void apply(Context c, PicChoice.Prefs p) {
        if (p.equals(PicturePrefs.prefs(c))) return;
        ProgArt.prefsChanged(c, p);
    }
}
