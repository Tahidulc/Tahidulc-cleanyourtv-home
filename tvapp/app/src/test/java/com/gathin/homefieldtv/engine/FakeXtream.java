package com.gathin.homefieldtv.engine;

import android.content.Context;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A made-up Xtream Codes provider's film and series answers (get_vod_categories, get_vod_streams, get_series_categories,
 * get_series), read as Catalog reads a real one into the rows of its catalogue file: three film categories and one for
 * adults, two series categories. Every name and number here is invented. Also the family's TorBox as if it had answered.
 */
public final class FakeXtream {
    private FakeXtream() {}

    /** The film categories in the provider's order (the adult one among them, which never shows). */
    public static final String[] FILM_CATS = {"Action Movies", "XXX Adults", "Family Films", "Comedy"};
    public static final String[] SHOW_CATS = {"Crime Drama", "Kids TV"};
    /** The film categories that show, in order; the series ones. */
    public static final List<String> FILMS_SHOWN = Arrays.asList("Action Movies", "Family Films", "Comedy");
    public static final List<String> SHOWS_SHOWN = Arrays.asList("Crime Drama", "Kids TV");

    public static final String VOD_CATEGORIES = "[{\"category_id\":\"11\",\"category_name\":\"Action Movies\",\"parent_id\":0},"
            + "{\"category_id\":\"66\",\"category_name\":\"XXX Adults\",\"parent_id\":0},"
            + "{\"category_id\":\"12\",\"category_name\":\"Family Films\",\"parent_id\":0},"
            + "{\"category_id\":\"13\",\"category_name\":\"Comedy\",\"parent_id\":0}]";
    public static final String SERIES_CATEGORIES = "[{\"category_id\":\"21\",\"category_name\":\"Crime Drama\",\"parent_id\":0},"
            + "{\"category_id\":\"22\",\"category_name\":\"Kids TV\",\"parent_id\":0}]";

    /** {stream id, name, category id, year}. */
    public static final String[][] FILMS = {
            {"101", "Ember Road (2018)", "11", "2018"}, {"102", "Iron Bay (2019)", "11", "2019"}, {"103", "Northbound (2016)", "11", "2016"},
            {"104", "Late Velvet (2020)", "66", "2020"},
            {"105", "Paper Kites (2022)", "12", "2022"}, {"106", "Fern Hollow (2021)", "12", "2021"},
            {"107", "Lantern Street (2015)", "13", "2015"}, {"108", "Salt & Starlight (2023)", "13", "2023"}};
    /** {series id, name, category id, year}. */
    public static final String[][] SHOWS = {
            {"201", "Signal Lost", "21", "2020"}, {"202", "The Quiet County", "21", "2021"},
            {"203", "Fern & Fable", "22", "2022"}, {"204", "Kitchen Table", "22", "2019"}};

    public static String vodStreams() {
        StringBuilder b = new StringBuilder("[");
        long added = System.currentTimeMillis() / 1000;
        for (int i = 0; i < FILMS.length; i++) {
            String[] f = FILMS[i];
            if (i > 0) b.append(',');
            b.append("{\"num\":").append(i + 1).append(",\"name\":\"").append(f[1]).append("\",\"stream_type\":\"movie\",\"stream_id\":")
                    .append(f[0]).append(",\"stream_icon\":\"file:/nowhere/").append(f[0]).append(".jpg\",\"rating\":\"7.2\",\"added\":\"")
                    .append(added - i * 3600L).append("\",\"is_adult\":\"").append(f[2].equals("66") ? 1 : 0).append("\",\"category_id\":\"")
                    .append(f[2]).append("\",\"container_extension\":\"mkv\",\"year\":\"").append(f[3]).append("\"}");
        }
        return b.append(']').toString();
    }

    public static String series() {
        StringBuilder b = new StringBuilder("[");
        long added = System.currentTimeMillis() / 1000;
        for (int i = 0; i < SHOWS.length; i++) {
            String[] s = SHOWS[i];
            if (i > 0) b.append(',');
            b.append("{\"num\":").append(i + 1).append(",\"name\":\"").append(s[1]).append("\",\"series_id\":").append(s[0])
                    .append(",\"cover\":\"\",\"plot\":\"A made-up story.\",\"rating\":\"7.5\",\"last_modified\":\"").append(added - i * 7200L)
                    .append("\",\"category_id\":\"").append(s[2]).append("\",\"releaseDate\":\"").append(s[3]).append("-01-01\"}");
        }
        return b.append(']').toString();
    }

    /** The four answers read as Catalog reads them: the catalogue file's rows (its header aside), in its order. */
    public static List<String> rows() throws IOException {
        StringWriter w = new StringWriter();
        Catalog.categoriesFrom(VOD_CATEGORIES, "m", w);
        Catalog.categoriesFrom(SERIES_CATEGORIES, "s", w);
        Catalog.readList(new ByteArrayInputStream(vodStreams().getBytes(StandardCharsets.UTF_8)), false, w);
        Catalog.readList(new ByteArrayInputStream(series().getBytes(StandardCharsets.UTF_8)), true, w);
        List<String> out = new ArrayList<>();
        for (String line : w.toString().split("\n")) if (!line.isEmpty()) out.add(line);
        return out;
    }

    /** The family's TorBox, as if it had answered: a made-up key saved here (never a real one) and these files in it. */
    public static void torbox(Context c, String... names) {
        TorBox.setKey(c, "made-up-test-key");
        List<TorBox.File> files = new ArrayList<>();
        int id = 1;
        for (String n : names) {
            files.add(new TorBox.File("torrent", 900 + id, 1, n, n, n.replaceAll("\\.mkv$", ""), 6L * 1024 * 1024 * 1024));
            id++;
        }
        TorBox.useLibraryForPreview(c, files);
    }

    public static void noTorbox(Context c) {
        TorBox.forget(c);
    }
}
