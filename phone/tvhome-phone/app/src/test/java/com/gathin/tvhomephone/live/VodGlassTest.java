package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The phone's Glass film player (VodGlass) with a made-up film and series and no stream: the overlay's layout (the
 * title at the bottom left over the bar, the round buttons at the right over it, the tabs under it), Episodes only for a
 * series, the frosted menus, the Info sheet's story, facts, marks and both buttons, IMAX and Enhance's buttons, and the
 * shade's readability.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w800dp-h360dp-land")
public class VodGlassTest {
    private final Context c = RuntimeEnvironment.getApplication();

    /** A host that plays nothing, counting what it is asked. */
    private static final class Fake implements VodGlass.Host {
        final boolean series;
        boolean imax, played;
        int enhance, tabbed = -1;
        long seek = -1;

        Fake(boolean series) {
            this.series = series;
        }

        @Override public String title() { return series ? "The Quiet Coast" : "Glass Harbour"; }
        @Override public String kicker() { return series ? "S1 E2  ·  The Lamp" : "2024"; }
        @Override public long position() { return 32 * 60_000L; }
        @Override public long duration() { return 98 * 60_000L; }
        @Override public long buffered() { return 34 * 60_000L; }
        @Override public boolean playing() { return true; }
        @Override public void toggle() { played = !played; }
        @Override public void seekTo(long ms) { seek = ms; }
        @Override public void subtitles() {}
        @Override public void audio() {}
        @Override public boolean pipAvailable() { return true; }
        @Override public void pip() {}
        @Override public void more() {}
        @Override public boolean imaxOn() { return imax; }
        @Override public void imax() { imax = !imax; }
        @Override public void imaxMenu() {}
        @Override public boolean enhanceOn() { return enhance > 0; }
        @Override public void enhance() { enhance = VodGlass.nextEnhance(enhance); }
        @Override public boolean series() { return series; }
        @Override public void tab(int which) { tabbed = which; }
    }

    private VodGlass laidOut(Fake f, int w, int h) {
        VodGlass g = new VodGlass(c, f);
        g.show(true);
        g.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        g.layout(0, 0, w, h);
        g.draw(new Canvas(Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)));
        return g;
    }

    @Test public void theOverlaysLayout() {
        VodGlass g = laidOut(new Fake(false), 2400, 1080);
        assertTrue(g.shown());
        // The round buttons at the right, over the bar; the tabs at the left under it.
        View icons = g.iconsView(), tabs = g.tabsView();
        assertTrue(icons.getRight() > 2400 - Ui.dp(c, 40));
        assertTrue(icons.getLeft() > 1200);
        assertTrue(tabs.getLeft() < Ui.dp(c, 24));
        int bar = 1080 - Ui.dp(c, VodGlass.Foot.BAR_DP);
        assertTrue("the buttons over the bar", icons.getBottom() < bar);
        assertTrue("the tabs under it", tabs.getTop() > bar);
        assertEquals(Arrays.asList("Subtitles", "Audio", "IMAX", "Enhance", "Small window", "Picture, sleep timer and sources"), g.buttons());
        // A tap on the picture's glass takes it away.
        g.performClick();
        assertFalse(g.shown());
        assertEquals("-1:05:55", VodGlass.left(3_955_000L));
    }

    @Test public void episodesOnlyForASeriesAndTheTabsOpenTheSheet() {
        Fake film = new Fake(false), series = new Fake(true);
        VodGlass f = laidOut(film, 2400, 1080), s = laidOut(series, 2400, 1080);
        assertEquals(Arrays.asList(VodGlass.INFO, VodGlass.MORE), f.tabs());
        assertEquals(Arrays.asList(VodGlass.INFO, VodGlass.EPISODES, VodGlass.MORE), s.tabs());
        ((ViewGroup) s.tabsView()).getChildAt(1).performClick();
        assertEquals(VodGlass.EPISODES, series.tabbed);
    }

    private static List<String> texts(View v) {
        List<String> out = new ArrayList<>();
        if (v instanceof TextView) out.add(String.valueOf(((TextView) v).getText()));
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) out.addAll(texts(((ViewGroup) v).getChildAt(i)));
        return out;
    }

    @Test public void theInfoSheet() {
        VodGlass.Sheet s = new VodGlass.Sheet();
        s.name = "Glass Harbour";
        s.story = "A made-up story of a harbour and its lamps.";
        s.meta = "Drama · 2024 · 2h 5m · ★ 7.8";
        TextView mark = new TextView(c);
        mark.setText("4K UHD");
        s.marks = mark;
        boolean[] did = new boolean[2];
        s.beginning = () -> did[0] = true;
        s.details = () -> did[1] = true;
        ViewGroup v = VodGlass.sheetView(c, s, VodGlass.INFO, Arrays.asList(VodGlass.INFO, VodGlass.MORE), t -> {});
        List<String> words = texts(v);
        assertTrue(words.toString(), words.containsAll(Arrays.asList("Info", "More Like This", "Glass Harbour", s.story, "MORE", s.meta,
                "4K UHD", "▶  From Beginning", "View Details")));
        assertFalse("a film: no Episodes", words.contains("Episodes"));
        // MORE opens the whole story; both buttons do what they say.
        TextView more = v.findViewWithTag("more"), story = v.findViewWithTag("story");
        assertEquals(3, story.getMaxLines());
        more.performClick();
        assertTrue(story.getMaxLines() > 3);
        click(v, "▶  From Beginning");
        click(v, "View Details");
        assertTrue(did[0] && did[1]);
        // A series' Episodes: its seasons and the season's episodes, the one playing marked; a tap plays one.
        s.episodes.add(new int[]{1, 1});
        s.episodeTitles.add("Arrival");
        s.episodes.add(new int[]{1, 2});
        s.episodeTitles.add("The Lamp");
        s.episodes.add(new int[]{2, 1});
        s.episodeTitles.add("Fog");
        s.playingSeason = 1;
        s.playingNumber = 2;
        int[] played = new int[2];
        s.playEpisode = (a, b) -> {
            played[0] = a;
            played[1] = b;
        };
        ViewGroup e = VodGlass.sheetView(c, s, VodGlass.EPISODES, Arrays.asList(VodGlass.INFO, VodGlass.EPISODES, VodGlass.MORE), t -> {});
        List<String> ew = texts(e);
        assertTrue(ew.toString(), ew.containsAll(Arrays.asList("Season 1", "Season 2", "Arrival", "E2  ·  Playing")));
        click(e, "Arrival");
        assertEquals(1, played[0]);
        assertEquals(1, played[1]);
    }

    /** Taps the card or button holding these words. */
    private static void click(View root, String words) {
        View v = find(root, words);
        assertNotNull(words, v);
        while (v != null && !v.hasOnClickListeners()) v = (View) v.getParent();
        assertNotNull(words, v);
        v.performClick();
    }

    private static View find(View v, String words) {
        if (v instanceof TextView && words.equals(String.valueOf(((TextView) v).getText()))) return v;
        if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                View f = find(((ViewGroup) v).getChildAt(i), words);
                if (f != null) return f;
            }
        }
        return null;
    }

    @Test public void theMenusAreFrostedWithTheOneInUseTicked() {
        boolean[] chose = new boolean[1];
        List<VodGlass.Row> rows = Arrays.asList(new VodGlass.Row("Off", "", false, null),
                new VodGlass.Row("English", "From the film", true, null), new VodGlass.Row("French", "", false, () -> chose[0] = true));
        ViewGroup m = VodGlass.menuView(c, "Subtitles", rows, null);
        List<String> w = texts(m);
        assertEquals("SUBTITLES", w.get(0));
        assertTrue(w.toString(), w.containsAll(Arrays.asList("Off", "English", "From the film", "French", "✓")));
        assertEquals("one tick, on the one in use", 1, w.stream().filter("✓"::equals).count());
        click(m, "French");
        assertTrue(chose[0]);
    }

    @Test public void imaxAndEnhanceButtons() {
        Fake f = new Fake(false);
        VodGlass g = laidOut(f, 2400, 1080);
        ViewGroup icons = (ViewGroup) g.iconsView();
        VodGlass.Glyph imax = (VodGlass.Glyph) icons.getChildAt(2), enhance = (VodGlass.Glyph) icons.getChildAt(3);
        assertFalse(imax.isOn());
        imax.performClick();
        assertTrue(f.imax);
        g.lights();
        assertTrue("its dot", imax.isOn());
        imax.performClick();
        assertFalse(f.imax);
        // Enhance: Off, Auto, Strong and round; its words, and HDR keeping it off with why.
        enhance.performClick();
        assertEquals(Enhance.AUTO, f.enhance);
        g.lights();
        assertTrue(enhance.isOn());
        enhance.performClick();
        enhance.performClick();
        assertEquals(Enhance.OFF, f.enhance);
        assertEquals("Enhance: Auto", VodGlass.enhanceWords(Enhance.AUTO, true, ""));
        assertEquals("Enhance: Off", VodGlass.enhanceWords(Enhance.OFF, false, "anything"));
        Enhance.Plan hdr = Enhance.decide(Enhance.AUTO, 1280, 720, 2400, 1080, true, false, false, false);
        assertFalse(hdr.on);
        assertEquals("Enhance not available for HDR", VodGlass.enhanceWords(Enhance.AUTO, hdr.on, hdr.why));
        // The brief frosted word over the player.
        FrameLayout root = new FrameLayout(c);
        TextView t = VodGlass.toast(root, "IMAX on");
        assertEquals("IMAX on", t.getText().toString());
        assertEquals(t, VodGlass.toast(root, "IMAX off"));
    }

    @Test public void theShadeKeepsWhiteReadableOnAnyPicture() {
        // White at WCAG's 4.5:1 over the whitest picture where the words sit (the shade's middle and foot).
        assertTrue(VodGlass.onWhite(VodGlass.SHADE_MID >>> 24) >= 4.5);
        assertTrue(VodGlass.onWhite(VodGlass.SHADE_FOOT >>> 24) >= 4.5);
        assertFalse(VodGlass.onWhite(0x40) >= 4.5);
    }
}
