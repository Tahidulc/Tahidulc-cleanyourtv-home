package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Typeface;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * Lexend (SIL Open Font Licence; its licence beside it in each app), the lettering of the broadcast pop-ups (BroadcastPop)
 * and the match card (MatchCard). The apps that draw them (Homefield TV and the phone) carry it as res/font/lexend.ttf, the
 * variable font whole; its weights are made from it with Typeface.Builder's font variation settings ("'wght' 600"
 * SemiBold, 400 Regular, 700 Bold), once each and kept. Typeface.Builder reads a file, not a resource, so the font is
 * copied once into the app's own cache and read from there. An app without it (the TV launcher) gets Outfit at the weight.
 */
public final class Lexend {
    private Lexend() {}

    public static final int REGULAR = 400, SEMIBOLD = 600, BOLD = 700;
    /** Its name in each app's res/font, and the copy kept in the cache. */
    static final String RES = "lexend", CACHED = "lexend-wght.ttf";

    private static final Map<Integer, Typeface> FACES = new HashMap<>();
    private static File file;
    private static boolean tried;

    /** Pure: the weight a face is made at (400, 600 or 700; anything else to the nearest). */
    public static int weightOf(int w) {
        if (w >= 650) return BOLD;
        if (w >= 500) return SEMIBOLD;
        return REGULAR;
    }

    /** Lexend at a weight (400, 600, 700), made once and kept; Outfit at it where the app has no Lexend. */
    public static synchronized Typeface at(Context c, int weight) {
        int w = weightOf(weight);
        Typeface t = FACES.get(w);
        if (t != null) return t;
        File f = c == null ? null : font(c);
        if (f != null) {
            try {
                t = new Typeface.Builder(f).setFontVariationSettings("'wght' " + w).build();
            } catch (RuntimeException e) {
                t = null;
            }
        }
        if (t == null) t = c == null ? Typeface.create("sans-serif", w >= BOLD ? Typeface.BOLD : Typeface.NORMAL) : Outfit.at(c, w);
        FACES.put(w, t);
        return t;
    }

    /** The font copied out of res/font once (null: the app has none). */
    private static File font(Context c) {
        if (file != null || tried) return file;
        tried = true;
        Context app = c.getApplicationContext() == null ? c : c.getApplicationContext();
        int id = app.getResources().getIdentifier(RES, "font", app.getPackageName());
        if (id == 0) return null;
        File out = new File(app.getCacheDir(), CACHED);
        try (InputStream in = app.getResources().openRawResource(id)) {
            if (!out.isFile() || out.length() <= 0) {
                File tmp = new File(app.getCacheDir(), CACHED + ".part");
                try (OutputStream o = new FileOutputStream(tmp)) {
                    byte[] buf = new byte[16_384];
                    for (int n; (n = in.read(buf)) > 0; ) o.write(buf, 0, n);
                }
                if (!tmp.renameTo(out)) return null;
            }
            file = out;
        } catch (Exception e) {
            file = null;
        }
        return file;
    }
}
