package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.gathin.broadcast.PicChoice;
import com.gathin.broadcast.PicFetch;
import com.gathin.broadcast.PicKeywords;
import com.gathin.tvhomephone.R;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/**
 * Change picture's Search by keywords on the phone (PictureSheet): a line with the programme's keywords under its name,
 * a tap opening a field with them, Search listing what they found, each asking where as any picture (kept for the
 * programme or the show), and found again on the way back. Every page made up (PicFetch.fake): nothing is asked of anyone.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w411dp-h891dp-xhdpi")
public class PictureKeywordsTest {
    private Activity act;
    private final Channel two = new Channel("p:9", "BBC Two HD", "UK | Entertainment", "", "http://example.invalid/9", "", "", "", 102);
    private Guide.Schedule ski;

    @Before public void setUp() throws Exception {
        Map<String, String> pages = new HashMap<>();
        JSONArray a = new JSONArray()
                .put(new JSONObject().put("show", new JSONObject().put("name", "Ski School")
                        .put("image", new JSONObject().put("original", "https://img.invalid/maze/school.jpg"))))
                .put(new JSONObject().put("show", new JSONObject().put("name", "Ski Sunday")
                        .put("image", new JSONObject().put("original", "https://img.invalid/maze/ski.jpg"))));
        pages.put(String.format(PicKeywords.TVMAZE_SEARCH, "Ski+Sunday"), a.toString());
        PicFetch.fake = pages;
        PicFetch.fakeMissing = new HashSet<>();
        ActivityController<Activity> ctl = Robolectric.buildActivity(Activity.class);
        ctl.get().setTheme(R.style.Theme_TvHome);
        act = ctl.setup().get();
        PicturePrefs.forgetForTests();
        ProgArt.newSessionForTests(act);
        long t = System.currentTimeMillis() - System.currentTimeMillis() % 3600_000L + 3 * 3600_000L;
        Guide.Builder b = new Guide.Builder();
        b.add(t, t + 3600_000L, "Ski Sunday Special", "");
        ski = b.build();
    }

    @After public void tearDown() {
        PicFetch.fake = null;
        PicFetch.fakeMissing = null;
        PicturePrefs.choices(act).clear();
        PicturePrefs.save(act);
        PicturePrefs.forgetForTests();
        ProgArt.newSessionForTests(act);
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static <T extends View> List<T> all(View v, Class<T> kind, List<T> out) {
        if (kind.isInstance(v)) out.add(kind.cast(v));
        if (v instanceof ViewGroup) for (int k = 0; k < ((ViewGroup) v).getChildCount(); k++) all(((ViewGroup) v).getChildAt(k), kind, out);
        return out;
    }

    private static View block(LinearLayout box) {
        for (int k = 0; k < box.getChildCount(); k++) if (box.getChildAt(k).getTag() instanceof Runnable) return box.getChildAt(k);
        return null;
    }

    private static boolean says(View v, String words) {
        for (TextView t : all(v, TextView.class, new ArrayList<>())) if (t.getText().toString().contains(words)) return true;
        return false;
    }

    @Test public void searchByKeywordsListsWhatTheyFindToChoose() {
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        PictureSheet.list(act, null, box, two, ski, 0);
        idle();
        // Under the programme's name: Search by keywords, with its keywords (its title tidied).
        View block = block(box);
        assertNotNull(block);
        assertEquals(3, box.indexOfChild(block));
        assertTrue(says(block, act.getString(R.string.pic_keywords)));
        assertTrue(says(block, "“Ski Sunday”"));
        // A tap: the field with them, Search.
        ViewGroup b = (ViewGroup) block;
        b.getChildAt(0).performClick();
        View field = b.getChildAt(1);
        assertEquals(View.VISIBLE, field.getVisibility());
        EditText words = all(field, EditText.class, new ArrayList<>()).get(0);
        assertEquals("Ski Sunday", words.getText().toString());
        ((ViewGroup) field).getChildAt(1).performClick();
        idle();
        // What they found, listed under it: Ski Sunday's picture, not Ski School's.
        ViewGroup found = (ViewGroup) b.getChildAt(2);
        assertTrue(says(found, "1 picture for “Ski Sunday”"));
        assertEquals(2, found.getChildCount());
        View row = found.getChildAt(1);
        assertTrue(says(row, PicChoice.label(PicChoice.KEYWORDS)));
        assertTrue(says(row, "Found by its keywords"));
        // A tap asks where, as any picture: every time the show is on.
        row.performClick();
        assertTrue(says(box, act.getString(R.string.pic_where)));
        List<LinearLayout> rows = new ArrayList<>();
        for (LinearLayout l : all(box, LinearLayout.class, new ArrayList<>())) if (says(l, PicChoice.SCOPE_NAMES[1]) && l.hasOnClickListeners()) rows.add(l);
        assertEquals(1, rows.size());
        rows.get(0).performClick();
        idle();
        assertTrue(ProgArt.chosen(act, two, ski, 0));
    }

    @Test public void backFromWhereTheSearchIsThereAgain() {
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        PictureSheet.list(act, null, box, two, ski, 0);
        idle();
        ((Runnable) block(box).getTag()).run();
        idle();
        // The pictures' list again (Back from where): the words searched, and what they found, without a tap.
        PictureSheet.list(act, null, box, two, ski, 0);
        idle();
        ViewGroup b = (ViewGroup) block(box);
        assertEquals(View.VISIBLE, b.getChildAt(1).getVisibility());
        assertEquals(2, ((ViewGroup) b.getChildAt(2)).getChildCount());
        assertEquals("Found by its keywords", PictureSheet.about(PicChoice.KEYWORDS));
    }
}
