package com.gathin.broadcast;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Assume;
import org.junit.Test;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The full-time box: one size for the table and the stats, zones, the competition's colour, the swish once in and once out. */
public class FullTimeBoxTest {
    private static String page(String name) throws IOException {
        return new String(Files.readAllBytes(StrapLooksTest.overlays("src/host/" + name).toPath()), StandardCharsets.UTF_8);
    }

    // ---- zones ---------------------------------------------------------------------------------------------------------

    private static List<Integer> lines(String slug, int size) {
        List<Integer> out = new ArrayList<>();
        for (int r = 1; r < size; r++) if (FullTime.zoneLine(slug, r, r + 1)) out.add(r);
        return out;
    }

    @Test
    public void theZonesAreTheLeagueMakesThem() {
        // Premier League, La Liga, Serie A: 1-4, 5-6, 7, 18-20: a line after 4, 6 and 7 and above 18
        for (String slug : new String[]{"eng.1", "esp.1", "ita.1"}) {
            assertEquals(slug, java.util.Arrays.asList(4, 6, 7, 17), lines(slug, 20));
            assertEquals(1, FullTime.zoneOf(slug, 1));
            assertEquals(1, FullTime.zoneOf(slug, 4));
            assertEquals(2, FullTime.zoneOf(slug, 5));
            assertEquals(2, FullTime.zoneOf(slug, 6));
            assertEquals(3, FullTime.zoneOf(slug, 7));
            assertEquals(0, FullTime.zoneOf(slug, 12));
            assertEquals(9, FullTime.zoneOf(slug, 18));
            assertEquals(9, FullTime.zoneOf(slug, 20));
        }
        // the Bundesliga (eighteen): relegation from 16
        assertEquals(java.util.Arrays.asList(4, 6, 7, 15), lines("ger.1", 18));
        // not known: no lines, a competition's cup or one with no zones kept
        assertEquals(-1, FullTime.zoneOf("uefa.champions", 3));
        assertEquals(-1, FullTime.zoneOf("fifa.friendly", 3));
        assertEquals(-1, FullTime.zoneOf(null, 3));
        assertEquals(-1, FullTime.zoneOf("eng.1", 21));
        assertTrue(lines("fra.1", 18).isEmpty());
        assertFalse(FullTime.zoneLine("eng.1", 9, 10));
    }

    @Test
    public void aRowCarriesItsZoneOnlyWhereTheCompetitionHasThem() throws Exception {
        FullTime.Club c = new FullTime.Club();
        c.id = "x";
        c.name = "Whitebrook";
        c.rank = 5;
        assertEquals(2, FullTime.row(c, "x", "y", "eng.1").getInt("zone"));
        assertFalse(FullTime.row(c, "x", "y", "uefa.europa").has("zone"));
        assertFalse(FullTime.row(c, "x", "y").has("zone"));
        String js = page("fulltime.js");
        assertTrue(js.contains("' zl'"));
        assertTrue(page("fulltime.html").contains(".row.zl { border-top: 1px dashed"));
    }

    // ---- the box -------------------------------------------------------------------------------------------------------

    @Test
    public void theTableAndTheStatsAreTheOneBoxAFifthSmallerThanItWas() throws Exception {
        String html = page("fulltime.html"), js = page("fulltime.js");
        // one rule for the box, used by both
        Matcher m = Pattern.compile("\\.lt \\{([^}]*)\\}").matcher(html);
        assertTrue(m.find());
        String rule = m.group(1);
        assertFalse("one rule for the box", m.find());
        Matcher w = Pattern.compile("width: (\\d+)px").matcher(rule);
        assertTrue(w.find());
        int width = Integer.parseInt(w.group(1));
        // it was 1240 wide: 15 to 20 % smaller
        assertTrue("width " + width, width <= 1240 * 0.85 && width >= 1240 * 0.78);
        assertTrue(rule.contains("height: var(--boxh)"));
        assertTrue(rule.contains("left: 96px") && rule.contains("bottom: 60px"));
        assertTrue(rule.contains("border-radius: var(--pr)"));
        assertTrue(rule.contains("linear-gradient(180deg, var(--ptop), var(--pfoot))"));
        // both built as that box, with the same header; nothing sizes a box of its own
        assertEquals(2, count(js, "el('div', 'lt')"));
        assertFalse(html.contains(".lt.stats") || html.contains(".lt.table"));
        assertTrue(js.contains("v('--boxh'"));
        assertTrue(js.contains("v('--pr'"));
        // the row's height fits its box: the box holds its rows, so does the stats' grid (flexing to what is left)
        assertTrue(html.contains("flex: 1; min-height: 0; display: grid"));
        assertEquals(7, FullTime.BOX_ROWS);
        // from the table to the stats the box stays: only the content changes; it rises with the first part, goes with the last
        assertTrue(js.contains("const last = idx === segs.length - 1;"));
        assertTrue(js.contains("idx === 0 && t < IN"));
        assertTrue(js.contains("last && t > s.show"));
        // the compact rows: a Pld / GD / Pts label over the numbers, bold points
        assertTrue(js.contains("'Pld', 'GD', 'Pts'"));
        assertTrue(html.contains(".pts { font-weight: 800"));
        assertTrue(html.contains("font-variant-numeric: tabular-nums"));
    }

    private static int count(String s, String what) {
        int n = 0;
        for (int i = s.indexOf(what); i >= 0; i = s.indexOf(what, i + 1)) n++;
        return n;
    }

    // ---- the competition's colour --------------------------------------------------------------------------------------

    @Test
    public void bothBoxesTakeTheWatchedCompetitionsColourOnEverySkin() throws Exception {
        CompBug.Kind[] comps = {CompBug.Kind.PL, CompBug.Kind.LALIGA, CompBug.Kind.SERIEA, CompBug.Kind.BUNDESLIGA, CompBug.Kind.UCL};
        for (CompBug.Kind k : comps) {
            int[] want = FullTimeSkin.panel(k);
            int c = 0xFF000000 | TilesBoard.compColour(k);
            // the competition's own colour (deepened where it is light), white reading on every part of it, deeper at the foot
            assertTrue(k.name(), BoardColours.contrast(0xFFFFFFFF, want[0]) >= TextInk.MIN);
            assertTrue(k.name(), BoardColours.luminance(want[1]) < BoardColours.luminance(want[0]));
            assertTrue(k.name(), BoardColours.hueGap(BoardColours.hsv(c)[0], BoardColours.hsv(want[0])[0]) < 12f);
            for (String look : FullTimeSkinTest.allLooks()) {
                FullTimeSkin.Skin s = FullTimeSkin.of(look, k);
                // the table's skin and the stats' are the one skin: the same box colour; the look keeps its typeface and shape
                assertEquals(look + " on " + k, want[0], s.panelTop);
                assertEquals(look + " on " + k, want[1], s.panelFoot);
                assertEquals(look + " on " + k, c, s.head);
                JSONObject j = s.toJson();
                assertEquals(String.format("#%06X", want[0] & 0xFFFFFF), j.getString("panelTop"));
                assertEquals(String.format("#%06X", want[1] & 0xFFFFFF), j.getString("panelFoot"));
            }
        }
        // two competitions, two colours; the same competition under two looks, the same
        assertNotEquals(FullTimeSkin.panel(CompBug.Kind.PL)[0], FullTimeSkin.panel(CompBug.Kind.LALIGA)[0]);
        assertNotEquals(FullTimeSkin.panel(CompBug.Kind.SERIEA)[1], FullTimeSkin.panel(CompBug.Kind.BUNDESLIGA)[1]);
        assertEquals(FullTimeSkin.of("CLASSIC", CompBug.Kind.PL).panelTop, FullTimeSkin.of("TILES", CompBug.Kind.PL).panelTop);
        // not known (none, or an international's none): the default navy, on every look
        assertArrayEquals(new int[]{FullTimeSkin.NAVY_TOP, FullTimeSkin.NAVY_FOOT}, FullTimeSkin.panel(null));
        for (String look : FullTimeSkinTest.allLooks()) {
            assertEquals(look, FullTimeSkin.NAVY_TOP, FullTimeSkin.of(look, null).panelTop);
            assertEquals(look, FullTimeSkin.NAVY_FOOT, FullTimeSkin.of(look, null).panelFoot);
        }
        // the page for two games of two competitions: each its own
        BroadcastData.Match a = new BroadcastData.Match(), b = new BroadcastData.Match();
        a.compId = "eng.1";
        a.compName = "English Premier League";
        b.compId = "esp.1";
        b.compName = "LaLiga";
        JSONObject sa = FullTime.page(a, new int[]{1, 0}, null, FullTime.stats(null, null, ""), "CLASSIC").getJSONObject("skin");
        JSONObject sb = FullTime.page(b, new int[]{1, 0}, null, FullTime.stats(null, null, ""), "CLASSIC").getJSONObject("skin");
        assertNotEquals(sa.getString("panelTop"), sb.getString("panelTop"));
        assertEquals(String.format("#%06X", FullTimeSkin.panel(CompBug.Kind.PL)[0] & 0xFFFFFF), sa.getString("panelTop"));
        assertEquals(String.format("#%06X", FullTimeSkin.panel(CompBug.Kind.LALIGA)[0] & 0xFFFFFF), sb.getString("panelTop"));
    }

    // ---- the swish ---------------------------------------------------------------------------------------------------

    @Test
    public void theSwishPlaysOnceAsTheBoxComesInAndOnceAsItGoesOut() throws Exception {
        List<FullTime.Seg> both = FullTime.run(true, true), table = FullTime.run(true, false), stats = FullTime.run(false, true);
        // in at the start; out as the last part begins to go (never at each part, nor per row)
        assertArrayEquals(new long[]{0, 12900 + 12000}, FullTime.swishes(both));
        assertArrayEquals(new long[]{0, 12000}, FullTime.swishes(table));
        assertArrayEquals(new long[]{0, 12000}, FullTime.swishes(stats));
        assertEquals(0, FullTime.swishes(null).length);
        BroadcastData.Match mm = new BroadcastData.Match();
        mm.compId = "eng.1";
        FullTime.Club club = new FullTime.Club();
        club.id = "x";
        club.name = "Whitebrook";
        club.rank = 1;
        JSONObject page = FullTime.page(mm, new int[]{1, 0}, java.util.Collections.singletonList(club), null);
        assertEquals(2, page.getJSONArray("swish").length());
        // the page plays swish-tab (the family's tab swish, loaded as the line-ups' swishes are), through the sound's own scale
        String js = page("fulltime.js");
        assertTrue(js.contains("BX.sound(n, 0.7, 0)"));
        assertTrue(js.contains("'swish-tab'"));
        assertTrue(StrapLooksTest.overlays("assets/broadcast/sfx/swish-tab.ogg").exists());
        // one more thing, run for real: stepped through a whole run, two swishes and no more; none when the sound is off
        File ft = StrapLooksTest.overlays("src/host/fulltime.js"), ink = StrapLooksTest.overlays("src/host/ink.js");
        Process probe;
        try {
            probe = new ProcessBuilder("node", "--version").redirectErrorStream(true).start();
        } catch (IOException e) {
            Assume.assumeNoException("no Node to run the page's own sums", e);
            return;
        }
        probe.waitFor();
        String script = "global.window=global;global.INK=require(process.argv[1]);global.document={documentElement:{classList:{contains:()=>false}}};"
                + "require(process.argv[2]);const F=window.FT;"
                + "const run=(cfg)=>{F.plan(cfg);let n=0,at=[];for(let ms=0;ms<=26000;ms+=40){const s=F.soundStep(ms);n+=s.length;s.forEach(x=>at.push(ms+x));}return n+' '+at.join(',');};"
                + "const seq=[{kind:'table',at:0,show:12000,out:600},{kind:'stats',at:12900,show:12000,out:600}];"
                + "console.log(run({seq,sound:true}));console.log(run({seq,sound:false}));console.log(run({seq,freeze:4000}));console.log(run({seq:[seq[0]]}));";
        Process p = new ProcessBuilder("node", "-e", script, ink.getAbsolutePath(), ft.getAbsolutePath()).redirectErrorStream(true).start();
        List<String> out = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) out.add(line);
        }
        assertEquals(String.join("\n", out), 0, p.waitFor());
        assertEquals("2 0swish-tab,24920swish-tab", out.get(0));
        assertEquals("0 ", out.get(1));
        assertEquals("0 ", out.get(2));
        assertTrue(out.get(3), out.get(3).startsWith("2 "));
    }

    // ---- the header: the logo, big, and the name once ------------------------------------------------------------------

    @Test
    public void theHeaderIsTheLogoBigAndTheNameOnceNeverTwice() throws Exception {
        String html = page("fulltime.html"), js = page("fulltime.js");
        // nothing else in it: no pill, no label, no watermark, no small wordmark
        String header = js.substring(js.indexOf("function header(cfg)"), js.indexOf("function table("));
        for (String gone : new String[]{"FULL TIME", "LEAGUE TABLE", "MATCH STATS", "'tab'", "'ttl'", "'wm", "watermark"}) {
            assertFalse(gone, header.contains(gone));
        }
        assertFalse(js.contains("'FULL TIME'") || js.contains("LEAGUE TABLE") || js.contains("MATCH STATS"));
        for (String gone : new String[]{".tab {", ".ttl {", ".wm {", ".hd .wm"}) assertFalse(gone, html.contains(gone));
        // the logo large and fully opaque, at least 56 px tall on the 1080p stage (scaled with it on the phone); the name bold, 30 to 34
        Matcher m = Pattern.compile("\\.comp img\\.lg \\{([^}]*)\\}").matcher(html);
        assertTrue(m.find());
        Matcher hh = Pattern.compile("height: (\\d+)px").matcher(m.group(1));
        assertTrue(hh.find());
        int logo = Integer.parseInt(hh.group(1));
        assertTrue("logo " + logo, logo >= 56 && logo <= 64);
        assertFalse(m.group(1).contains("opacity"));
        Matcher nm = Pattern.compile("\\.comp \\.cn \\{([^}]*)\\}").matcher(html);
        assertTrue(nm.find());
        Matcher fs = Pattern.compile("font-size: (\\d+)px").matcher(nm.group(1));
        assertTrue(fs.find());
        int size = Integer.parseInt(fs.group(1));
        assertTrue("name " + size, size >= 30 && size <= 34);
        assertTrue(nm.group(1).contains("font-weight: 800"));
        assertTrue(nm.group(1).contains("color: var(--ink-head)"));
        // the header is tall enough for the logo, the logo and the name centred on each other, in the one box for both
        Matcher hd = Pattern.compile("\\.hd \\{([^}]*)\\}").matcher(html);
        assertTrue(hd.find());
        Matcher hdh = Pattern.compile("height: (\\d+)px").matcher(hd.group(1));
        assertTrue(hdh.find());
        assertTrue(Integer.parseInt(hdh.group(1)) >= logo + 8);
        assertTrue(hd.group(1).contains("justify-content: center") && hd.group(1).contains("align-items: center"));
        assertEquals(3, count(js, "header(cfg)"));
        // a wordmark is the name; an emblem gets the name beside it
        assertTrue(FullTime.wordmark(600, 105));      // the Premier League's
        assertTrue(FullTime.wordmark(349, 92));       // La Liga's
        assertTrue(FullTime.wordmark(970, 100));      // the Champions League's
        assertFalse(FullTime.wordmark(100, 100));
        assertFalse(FullTime.wordmark(120, 100));
        assertFalse(FullTime.wordmark(0, 0));
        assertTrue(js.contains("WORDMARK_ASPECT = " + FullTime.WORDMARK_ASPECT));
    }

    @Test
    public void theHeaderHoldsTheNameAtMostOnceCountingAWordmarkAsTheName() throws Exception {
        File ft = StrapLooksTest.overlays("src/host/fulltime.js"), ink = StrapLooksTest.overlays("src/host/ink.js");
        Process probe;
        try {
            probe = new ProcessBuilder("node", "--version").redirectErrorStream(true).start();
        } catch (IOException e) {
            Assume.assumeNoException("no Node to run the page's own sums", e);
            return;
        }
        probe.waitFor();
        String script = "global.window=global;global.INK=require(process.argv[1]);global.document={documentElement:{classList:{contains:()=>false}}};"
                + "require(process.argv[2]);const P=window.FT.headerPlan;"
                + "const show=(c)=>{const p=P(c);const words=(p.logo&&p.name!==false&&false?1:0);"
                + "return [c.compLogoAspect,p.logo,p.name, (p.logo&&c.compLogoAspect>=1.7?1:0)+(p.name===true?1:0)].join(' ');};"
                + "const base={compName:'Premier League',compLogo:'x'};"
                + "console.log(show(Object.assign({},base,{compLogoAspect:5.7})));"      // a wordmark: the logo alone
                + "console.log(show(Object.assign({},base,{compLogoAspect:2.6})));"
                + "console.log(show(Object.assign({},base,{compLogoAspect:1.0})));"      // an emblem: the name beside it
                + "console.log(show(Object.assign({},base,{compLogoAspect:0.9})));"
                + "console.log(JSON.stringify(P({compName:'Serie A'})));"                 // no logo: the name alone
                + "console.log(JSON.stringify(P({compName:'Serie A',compLogo:''})));"
                + "console.log(JSON.stringify(P(base)));"                                  // shape not known yet: decided on load
                + "console.log(JSON.stringify(P({compLogo:'x',compLogoAspect:1})));"       // no name to give
                + "console.log(JSON.stringify(P({})));";
        Process p = new ProcessBuilder("node", "-e", script, ink.getAbsolutePath(), ft.getAbsolutePath()).redirectErrorStream(true).start();
        List<String> out = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) out.add(line);
        }
        assertEquals(String.join("\n", out), 0, p.waitFor());
        // logo, name, how many times the wording appears (a wordmark counts as the name): always one
        assertEquals("5.7 true false 1", out.get(0));
        assertEquals("2.6 true false 1", out.get(1));
        assertEquals("1 true true 1", out.get(2));
        assertEquals("0.9 true true 1", out.get(3));
        assertEquals("{\"logo\":false,\"name\":true}", out.get(4));
        assertEquals("{\"logo\":false,\"name\":true}", out.get(5));
        assertEquals("{\"logo\":true,\"name\":null}", out.get(6));
        assertEquals("{\"logo\":true,\"name\":false}", out.get(7));
        assertEquals("{\"logo\":false,\"name\":false}", out.get(8));
    }

    @Test
    public void theTablesClubCrestsAreBareWithNoDiscPlateOrCircle() throws Exception {
        String html = page("fulltime.html"), js = page("fulltime.js");
        java.util.regex.Matcher plate = java.util.regex.Pattern.compile("\\.plate \\{([^}]*)\\}").matcher(html);
        assertTrue(plate.find());
        // no white plate, no round one
        assertFalse(plate.group(1), plate.group(1).contains("#FFFFFF") || plate.group(1).contains("border-radius"));
        assertTrue(plate.group(1).contains("background: none"));
        // the code with no crest on its own: no coin, no circle
        assertFalse(html.contains(".coin"));
        assertFalse(js.contains("'coin'"));
        java.util.regex.Matcher code = java.util.regex.Pattern.compile("\\.code \\{([^}]*)\\}").matcher(html);
        assertTrue(code.find());
        assertFalse(code.group(1).contains("border-radius") || code.group(1).contains("background"));
        // a lit row's crest where it might sink: a soft glow round its shape (a filter), never a plate behind it
        assertTrue(js.contains("drop-shadow("));
    }
}
