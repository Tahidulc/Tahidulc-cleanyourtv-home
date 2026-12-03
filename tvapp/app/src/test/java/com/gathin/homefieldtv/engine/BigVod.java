package com.gathin.homefieldtv.engine;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

/**
 * A made-up provider with a big VOD library, as the family's has: 40,000 films in 120 categories and 10,000 series in 30,
 * each with its poster's address (one that is never there: drawn as a card of its own colour), as the catalogue file's
 * rows. Every name here is invented.
 */
public final class BigVod {
    private BigVod() {}

    public static final int FILMS = 40_000, FILM_CATS = 120, SERIES = 10_000, SERIES_CATS = 30;
    private static final String[] WORDS = {"Harbour", "Meridian", "Ember", "Kites", "Orchard", "Valley", "Starlight", "North",
            "Lantern", "Hollow", "Iron", "Copper", "Glass", "Signal", "County", "Table", "Fable", "Tide", "Road", "River"};

    public static List<String> rows() {
        List<String> out = new ArrayList<>(FILMS + SERIES + FILM_CATS + SERIES_CATS);
        for (int c = 1; c <= FILM_CATS; c++) out.add("c\tm\t" + c + "\tFilms " + c);
        for (int c = 1; c <= SERIES_CATS; c++) out.add("c\ts\t" + c + "\tSeries " + c);
        long added = System.currentTimeMillis() / 1000;
        for (int i = 0; i < FILMS; i++) {
            int year = 1980 + i % 45;
            out.add("m\t" + (i + 1) + "\t" + name(i) + " (" + year + ")\t" + (i % FILM_CATS + 1) + "\tfile:/nowhere/f" + i + ".jpg\t6.8\t"
                    + (added - i * 60L) * 1000L + "\tmkv\t" + year + "\t\t\t");
        }
        for (int i = 0; i < SERIES; i++) {
            out.add("s\t" + (i + 1) + "\t" + name(i + 7) + " Files\t" + (i % SERIES_CATS + 1) + "\tfile:/nowhere/s" + i + ".jpg\t7.1\t"
                    + (added - i * 90L) * 1000L + "\t" + (2000 + i % 25) + "\tA made-up story.\t");
        }
        return out;
    }

    private static String name(int i) {
        return WORDS[i % WORDS.length] + " " + WORDS[(i / WORDS.length) % WORDS.length] + " " + (i / (WORDS.length * WORDS.length) + 1);
    }

    /** The catalogue's light row index read back from its disk copy alone (as a cold start does), forgetting it first. */
    public static boolean coldIndex(Context c) {
        RowIndex.forget();
        return RowIndex.read(c, Catalog.get(c).fingerprint());
    }

    /** Its films' first category as the index has it: {count, first titles}. */
    public static int indexCategories(boolean series) {
        return RowIndex.categories(series).size();
    }

    public static Catalog.Category indexCategory(boolean series, int i) {
        return RowIndex.categories(series).get(i);
    }
}
