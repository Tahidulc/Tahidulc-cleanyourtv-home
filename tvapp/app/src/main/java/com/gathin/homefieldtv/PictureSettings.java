package com.gathin.homefieldtv;

import android.content.Context;

import com.gathin.broadcast.PicChoice;
import com.gathin.homefieldtv.prefs.PicturePrefs;

import java.util.ArrayList;
import java.util.List;

/**
 * Settings › Appearance › Programme pictures: which pictures the family prefers, for every version of every channel
 * (PicChoice.Prefs, kept by PicturePrefs):
 *
 * <pre>
 *   Prefer         Automatic (as it comes), broadcasters' pictures (Sky, Freeview, Virgin Media), the guide's own,
 *                  match pictures for football, or My own order (once arranged)
 *   Order          the sources in the order pictures are ranked by: OK picks one up, OK on another line puts it
 *                  there (an order of the family's own from then on)
 *   Pictures you chose   how many programmes and shows have a picture chosen by hand (Change picture), Forget them all
 * </pre>
 *
 * A change lets go of the pictures found before (ProgrammePictures.prefsChanged), so every screen shows the new order at
 * once; the sources are named in words only.
 */
final class PictureSettings implements SettingsScreen.Pages {
    static final String PAGE = "appearance.pictures";

    private final SettingsScreen s;
    private final Context c;
    /** The source picked up to move (Order), -1 for none. */
    private static int moving = -1;

    private PictureSettings(SettingsScreen s, Context c) {
        this.s = s;
        this.c = c;
    }

    static PictureSettings of(SettingsScreen s, Context c) {
        return new PictureSettings(s, c);
    }

    static boolean ownsPage(String page) {
        return page.equals(PAGE);
    }

    /** The line on Appearance that opens it. */
    static RowList.Row row(Context c) {
        return RowList.Row.item("page:" + PAGE, "Programme pictures", value(c));
    }

    /** "Automatic", or the preset's name, or "My own order: Sky first". */
    static String value(Context c) {
        PicChoice.Prefs p = PicturePrefs.prefs(c);
        if (p.preset == PicChoice.CUSTOM) return "My own order: " + PicChoice.label(p.order.get(0)) + " first";
        return PicChoice.PRESET_NAMES[p.preset];
    }

    @Override public boolean owns(String page) {
        return ownsPage(page);
    }

    @Override public String title(String page) {
        return "Programme pictures";
    }

    @Override public List<RowList.Row> rows(String page) {
        List<RowList.Row> out = new ArrayList<>();
        PicChoice.Prefs p = PicturePrefs.prefs(c);
        out.add(RowList.Row.header("Prefer"));
        for (int k = 0; k < PicChoice.CUSTOM; k++) out.add(RowList.Row.radio("preset:" + k, PicChoice.PRESET_NAMES[k], p.preset == k));
        if (p.preset == PicChoice.CUSTOM) out.add(RowList.Row.radio("preset:" + PicChoice.CUSTOM, PicChoice.PRESET_NAMES[PicChoice.CUSTOM], true));
        out.add(RowList.Row.note(PicChoice.PRESET_LINES[p.preset]));
        out.add(RowList.Row.header("Order"));
        for (int k = 0; k < p.order.size(); k++) {
            String src = p.order.get(k);
            String v = moving == k ? "Picked up: OK on its new place" : moving >= 0 ? "OK: put it here" : PictureScreen.about(src);
            out.add(RowList.Row.item("order:" + k, (k + 1) + ".  " + PicChoice.label(src), v));
        }
        out.add(RowList.Row.note("Every version of a channel (HD, UHD, 4K, backup, +1) gets the same picture: the first found in "
                + "this order. OK on a source picks it up, OK on another line puts it there."));
        int n = PicturePrefs.choices(c).size();
        out.add(RowList.Row.header("Pictures you chose"));
        out.add(RowList.Row.item("forget", n == 0 ? "None chosen yet" : n == 1 ? "1 programme or show" : n + " programmes and shows",
                n == 0 ? "A programme's menu: Change picture" : "OK: forget them all (automatic again)"));
        return out;
    }

    @Override public void chosen(String page, RowList.Row row) {
        String tag = row.tag instanceof String ? (String) row.tag : "";
        PicChoice.Prefs now = PicturePrefs.prefs(c);
        if (tag.startsWith("preset:")) {
            int k = Integer.parseInt(tag.substring(7));
            moving = -1;
            if (k == PicChoice.CUSTOM) return;
            apply(PicChoice.Prefs.of(k, ""));
            s.refreshOn(tag);
            return;
        }
        if (tag.startsWith("order:")) {
            int k = Integer.parseInt(tag.substring(6));
            if (moving < 0) {
                moving = k;
            } else {
                int from = moving;
                moving = -1;
                if (from != k) apply(PicChoice.Prefs.custom(PicChoice.move(now.order, from, k)));
            }
            s.refreshOn(tag);
            return;
        }
        if (tag.equals("forget") && !PicturePrefs.choices(c).isEmpty()) {
            PicturePrefs.choices(c).clear();
            PicturePrefs.save(c);
            ProgrammePictures.choicesChanged();
            s.toast("The pictures you chose are forgotten: automatic again");
            s.refresh();
        }
    }

    /** A new preference kept and used at once (what was found before let go). */
    private void apply(PicChoice.Prefs p) {
        if (p.equals(PicturePrefs.prefs(c))) return;
        ProgrammePictures.prefsChanged(c, p);
    }

    /** Previews and tests: nothing picked up. */
    static void forgetMoving() {
        moving = -1;
    }

    @Override public SettingsScreen.Picker picker(String key) {
        return null;
    }

    @Override public void picked(String key, int index) {}

    @Override public String value(String field) {
        return "";
    }

    @Override public void typed(String field, String text) {}
}
