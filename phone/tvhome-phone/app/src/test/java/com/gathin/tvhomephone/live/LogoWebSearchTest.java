package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.gathin.broadcast.LogoPacks;
import com.gathin.broadcast.LogoSearch;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowAlertDialog;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The phone's Search the web in the logo picker (LogoPicker, LogoSearch as Homefield TV's): the results in a row a source,
 * a tap shows the logo big with where it is from, Use this logo keeps it as a hand-picked logo (ChannelLogos, laid over
 * the playlist's own), Back keeps nothing, and quiet words when nothing is found or the internet can't be reached.
 * Invented channels and made-up sources; nothing is fetched.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w411dp-h891dp-xhdpi")
public class LogoWebSearchTest {
    private static final String COMMONS = "https://thumb.wikimedia.org/k/400px-Kestrel_One_logo.svg.png";
    private Activity a;
    private Channel ch;

    @Before public void setUp() {
        a = Robolectric.buildActivity(Activity.class).setup().get();
        ch = new Channel("k1", "UK: Kestrel One FHD", "UK", "", "http://example.invalid/1", "", null, null, 0);
        a.getSharedPreferences("channel_logos", Context.MODE_PRIVATE).edit().clear().commit();
    }

    @After public void after() {
        a.getSharedPreferences("channel_logos", Context.MODE_PRIVATE).edit().clear().commit();
        LogoPicker.given = null;
    }

    private static LogoSearch.Result found() {
        LogoSearch.Given g = (p, w) -> {
            if (p == LogoPacks.Pack.COMMONS) {
                return Arrays.asList(new LogoPacks.Logo(p, "Kestrel One logo", "", COMMONS, null, 400, 160),
                        new LogoPacks.Logo(p, "Kestrel One (2009)", "", "https://thumb.wikimedia.org/k/2009.jpg", null, 400, 300));
            }
            if (p == LogoPacks.Pack.IPTV_ORG) return Collections.singletonList(new LogoPacks.Logo(p, "Kestrel One", "uk", "https://logos.invalid/k1.png"));
            return new ArrayList<>();
        };
        return LogoSearch.run(new File("unused"), LogoSearch.clean("UK: Kestrel One FHD"), 12, g);
    }

    private static List<String> texts(View v, List<String> out) {
        if (v instanceof TextView) out.add(((TextView) v).getText().toString());
        if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) texts(((ViewGroup) v).getChildAt(i), out);
        }
        return out;
    }

    private static View cell(View v, String name) {
        if (name.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription())) return v;
        if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                View got = cell(((ViewGroup) v).getChildAt(i), name);
                if (got != null) return got;
            }
        }
        return null;
    }

    @Test public void theResultsComeInARowASourceThenOneIsShownBigAndKept() {
        LinearLayout results = new LinearLayout(a);
        int[] used = {0};
        LogoPicker.showResults(a, found(), "Kestrel One", results, ch, () -> used[0]++);
        List<String> t = texts(results, new ArrayList<>());
        assertTrue(t.toString(), t.contains("iptv-org  ·  1"));
        assertTrue(t.toString(), t.contains("Wikimedia Commons  ·  2"));
        // A tap: shown big with where it is from; nothing kept yet.
        cell(results, "Kestrel One logo").performClick();
        shadowOf(Looper.getMainLooper()).idle();
        AlertDialog d = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(d);
        assertTrue(texts(d.getWindow().getDecorView(), new ArrayList<>()).contains("From Wikimedia Commons · 400 × 160"));
        assertNull(ChannelLogos.picked(a, ch));
        // Back: nothing kept.
        d.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertNull(ChannelLogos.picked(a, ch));
        assertEquals(0, used[0]);
        // Use this logo: kept as a hand-picked logo (the catalogue's way), laid over the playlist's own everywhere.
        AlertDialog again = LogoPicker.preview(a, ch, found().found.get(LogoPacks.Pack.COMMONS).get(0), () -> used[0]++);
        again.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(COMMONS, ChannelLogos.picked(a, ch));
        assertEquals(1, used[0]);
        Map<String, String> own = new HashMap<>();
        List<Channel> shown = ChannelLogos.apply(a, Collections.singletonList(ch), own);
        assertEquals(COMMONS, shown.get(0).logo);
        assertEquals("", own.get(ch.key));
        // The playlist's own back, as before.
        ChannelLogos.reset(a, ch);
        assertNull(ChannelLogos.picked(a, ch));
    }

    @Test public void nothingFoundOrNoInternetIsSaidQuietly() {
        LinearLayout results = new LinearLayout(a);
        LogoSearch.Result none = LogoSearch.run(new File("unused"), "Zzqx", 12, (p, w) -> new ArrayList<>());
        LogoPicker.showResults(a, none, "Zzqx", results, ch, () -> {});
        assertEquals("No logos found for \"Zzqx\". Try fewer words, or make your own below.", texts(results, new ArrayList<>()).get(0));
        LogoSearch.Result off = LogoSearch.run(new File("unused"), "Kestrel One", 12, (p, w) -> null);
        LogoPicker.showResults(a, off, "Kestrel One", results, ch, () -> {});
        assertEquals("Couldn't reach the internet. Try again later, or make your own below.", texts(results, new ArrayList<>()).get(0));
    }
}
