package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assume.assumeTrue;
import static org.robolectric.Shadows.shadowOf;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;

import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.sports.Espn;
import com.gathin.homefieldtv.sports.Matching;
import com.gathin.homefieldtv.sports.SportsData;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * Previews (with -Dpreview.out, PREVIEW_OUT) of the Sports page's Tables in the Sky look, the page itself at 1920 x 1080:
 * the Premier League's, the Champions League's and LaLiga's from ESPN's real standings that a shell step put in
 * &lt;preview.out&gt;/pics (st-&lt;slug&gt;.json, the clubs' crests crest-&lt;id&gt;.png, the leagues' logos league-&lt;slug&gt;.png;
 * never kept in the repository), and the remote on a row. Skipped otherwise.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class SkyTablesPreviewTest {
    private ActivityController<TvActivity> controller;
    private TvActivity a;
    private File out, pics;

    @After public void after() {
        if (controller != null) controller.pause().stop().destroy();
        Exec.inline = false;
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void press(int code) {
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0));
        idle();
    }

    @Test public void theSportsPagesTablesInTheSkyLook() throws Exception {
        String dir = System.getProperty("preview.out", "");
        assumeTrue(!dir.isEmpty());
        out = new File(dir);
        pics = new File(out, "pics");
        assumeTrue(new File(pics, "st-eng.1.json").isFile());
        Exec.inline = true;
        controller = Robolectric.buildActivity(TvActivity.class).setup();
        a = controller.get();
        idle();
        SportsScreen hub = new SportsScreen(a);
        a.push(hub);
        idle();
        hub.preview(new ArrayList<SportsData.Item>(), new HashMap<String, List<Matching.Row>>());
        String[] slugs = {"eng.1", "uefa.champions", "esp.1"};
        for (String slug : slugs) {
            if (!new File(pics, "st-" + slug + ".json").isFile()) continue;
            hub.previewTable(slug, rows(new JSONObject(read("st-" + slug + ".json"))), teams(slug));
            Bitmap logo = BitmapFactory.decodeFile(new File(pics, "league-" + slug + ".png").getPath());
            if (logo != null) hub.previewCompLogos.put(slug, logo);
        }
        // Up to the pills, Right to Tables, Down to the leagues: the Premier League's table beside them
        for (int i = 0; i < 3 && hub.zone != SportsScreen.PILLS; i++) press(KeyEvent.KEYCODE_DPAD_UP);
        for (int i = 0; i < 8 && hub.section != SportsScreen.TABLES; i++) press(KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(SportsScreen.TABLES, hub.section);
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(SportsScreen.LEAGUES, hub.zone);
        shot("tv-sports-table-pl");
        // into the table, the remote down it: its row lifted white, the list kept in sight round it
        press(KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(SportsScreen.TABLE, hub.zone);
        for (int i = 0; i < 9; i++) press(KeyEvent.KEYCODE_DPAD_DOWN);
        shot("tv-sports-table-pl-remote");
        press(KeyEvent.KEYCODE_BACK);
        // the Champions League's (its league's place in the list), then LaLiga's
        for (int i = 0; i < 12 && !"uefa.champions".equals(Espn.TABLES[hub.league][0]); i++) press(KeyEvent.KEYCODE_DPAD_DOWN);
        shot("tv-sports-table-ucl");
        for (int i = 0; i < 12 && !"esp.1".equals(Espn.TABLES[hub.league][0]); i++) press(KeyEvent.KEYCODE_DPAD_DOWN);
        shot("tv-sports-table-laliga");
    }

    /** A table's rows as Espn.table reads ESPN's standings, the crests' addresses the files in pics. */
    private List<String[]> rows(JSONObject root) {
        List<String[]> out = new ArrayList<>();
        JSONArray children = root.optJSONArray("children");
        if (children == null) children = new JSONArray().put(root);
        for (int c = 0; c < children.length(); c++) {
            JSONObject child = children.optJSONObject(c);
            String group = children.length() > 1 ? child.optString("name", "") : "";
            JSONObject st = child.optJSONObject("standings");
            JSONArray entries = st == null ? null : st.optJSONArray("entries");
            for (int i = 0; entries != null && i < entries.length(); i++) {
                JSONObject en = entries.optJSONObject(i), t = en.optJSONObject("team");
                HashMap<String, String> v = new HashMap<>();
                JSONArray stats = en.optJSONArray("stats");
                for (int k = 0; stats != null && k < stats.length(); k++) {
                    v.put(stats.optJSONObject(k).optString("name"), stats.optJSONObject(k).optString("displayValue"));
                }
                String id = t.optString("id");
                File crest = new File(pics, "crest-" + id + ".png");
                JSONObject note = en.optJSONObject("note");
                out.add(new String[]{v.getOrDefault("rank", String.valueOf(i + 1)), id, t.optString("shortDisplayName", t.optString("displayName")),
                        crest.isFile() ? "file:" + crest.getPath() : "", v.getOrDefault("gamesPlayed", ""), v.getOrDefault("pointDifferential", ""),
                        v.getOrDefault("points", ""), group, v.getOrDefault("wins", ""), v.getOrDefault("ties", ""), v.getOrDefault("losses", ""),
                        t.optString("displayName"), note == null ? "" : note.optString("description", "")});
            }
        }
        out.sort((x, y) -> x[Espn.T_GROUP].equals(y[Espn.T_GROUP]) ? Integer.compare(num(x[Espn.T_RANK]), num(y[Espn.T_RANK]))
                : x[Espn.T_GROUP].compareTo(y[Espn.T_GROUP]));
        return out;
    }

    /** The clubs (their colours) as Espn.teams reads them: {id, name, logo, colour, second colour}. */
    private List<String[]> teams(String slug) throws Exception {
        List<String[]> out = new ArrayList<>();
        File f = new File(pics, "teams-" + slug + ".json");
        if (!f.isFile()) return out;
        JSONArray sports = new JSONObject(read(f.getName())).optJSONArray("sports");
        JSONArray leagues = sports == null || sports.length() == 0 ? null : sports.optJSONObject(0).optJSONArray("leagues");
        JSONArray list = leagues == null || leagues.length() == 0 ? null : leagues.optJSONObject(0).optJSONArray("teams");
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject t = list.optJSONObject(i).optJSONObject("team");
            if (t == null) continue;
            out.add(new String[]{t.optString("id"), t.optString("displayName"), "", t.optString("color"), t.optString("alternateColor")});
        }
        return out;
    }

    private static int num(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private String read(String name) throws Exception {
        return new String(Files.readAllBytes(new File(pics, name).toPath()), StandardCharsets.UTF_8);
    }

    private void shot(String name) throws Exception {
        idle();
        View root = a.getWindow().getDecorView();
        root.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 1920, 1080);
        Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        // twice: the crests that came in during the first draw are in the second
        root.draw(new Canvas(b));
        idle();
        b.eraseColor(0);
        root.draw(new Canvas(b));
        try (FileOutputStream o = new FileOutputStream(new File(out, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }
}
