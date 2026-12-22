package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The pop-up looks (looks.html, PopLooks): the fifteen the menus offer are the fifteen the page draws, each named neutrally
 * with what inspired it and carrying no one's marks; each moment's timeline (a goal's tick after the look is in, its
 * scorer after the tick, the close in good time); its sounds packaged and played on their moments.
 */
public class PopLooksTest {
    private static String text(String path) throws IOException {
        return new String(Files.readAllBytes(StrapLooksTest.overlays(path).toPath()), StandardCharsets.UTF_8);
    }

    /** The quoted words of a page's "const NAME = [...]" list. */
    private static List<String> list(String js, String name) {
        Matcher m = Pattern.compile("const " + name + " = \\[([^\\]]*)\\];").matcher(js);
        assertTrue("no " + name, m.find());
        List<String> out = new ArrayList<>();
        Matcher q = Pattern.compile("'([a-z]+)'").matcher(m.group(1));
        while (q.find()) out.add(q.group(1));
        return out;
    }

    /** A page's table of moments' times: {kind: {tick, scorer, out, end}}. */
    private static Map<String, double[]> times(String js, String name) {
        Matcher m = Pattern.compile("const " + name + " = \\{\\n(.*?)\\n  \\};", Pattern.DOTALL).matcher(js);
        assertTrue("no " + name, m.find());
        Map<String, double[]> out = new LinkedHashMap<>();
        Matcher r = Pattern.compile("([a-z]+): \\{ tick: (-?[0-9.]+), scorer: (-?[0-9.]+), out: ([0-9.]+), end: ([0-9.]+) \\}").matcher(m.group(1));
        while (r.find()) {
            out.put(r.group(1), new double[]{Double.parseDouble(r.group(2)), Double.parseDouble(r.group(3)), Double.parseDouble(r.group(4)),
                    Double.parseDouble(r.group(5))});
        }
        return out;
    }

    @Test
    public void theMenusLooksAreThePagesWithTheSameIds() throws IOException {
        String js = text("src/looks/looks.js"), css = text("src/looks/looks.css");
        assertEquals(15, PopLooks.LOOKS.length);
        assertEquals(Arrays.asList(PopLooks.LOOKS), list(js, "LOOKS"));
        // each drawn: the two part by part, the thirteen by their block of looks.css (and a pace each)
        assertTrue(js.contains("function buildAngled()") && js.contains("function buildGlossy()"));
        Matcher sp = Pattern.compile("const SPEED = \\{([^}]*)\\};").matcher(js);
        assertTrue(sp.find());
        for (String l : PopLooks.LOOKS) {
            if ("angled".equals(l) || "glossy".equals(l)) {
                assertTrue(l, css.contains(".look-" + l + " {"));
                continue;
            }
            assertTrue(l + " has no block", css.contains(".look-" + l + ".lt {"));
            assertTrue(l + " has no pace", sp.group(1).contains(l + ": "));
        }
    }

    @Test
    public void theStylesAreTheStrapClassicTheLooksAndOff() {
        String[] s = PopLooks.styles();
        assertEquals(33, s.length);
        assertEquals("strap", s[0]);
        assertEquals("classic", s[1]);
        assertEquals("look_angled", s[2]);
        assertEquals("look_mint", s[16]);
        // the two live plates drawn in the app, after the looks
        assertEquals("banner", s[17]);
        assertEquals("trophy", s[18]);
        // the card poster's looks (PosterPops): the fixture poster, the eleven matchday looks, Auto; off stays last
        assertEquals("poster_poster", s[19]);
        assertEquals("poster_editorial_chesterfield", s[20]);
        assertEquals("poster_auto", s[31]);
        assertEquals("off", s[32]);
        assertTrue(PopLooks.isPoster("poster_editorial_chesterfield"));
        assertFalse(PopLooks.isPoster("banner"));
        assertFalse(PopLooks.isPlate("poster_poster"));
        assertFalse(PopLooks.isLook("poster_poster"));
        assertEquals("poster_auto", PopLooks.known("poster_auto"));
        assertNull(PopLooks.known("poster_classic"));
        assertEquals("Studio sofa poster", PopLooks.words("poster_editorial_chesterfield"));
        assertTrue(PopLooks.isPlate("banner"));
        assertTrue(PopLooks.isPlate("trophy"));
        assertFalse(PopLooks.isPlate("look_angled"));
        assertFalse(PopLooks.isLook("banner"));
        assertEquals("banner", PopLooks.known("banner"));
        assertEquals("trophy", PopLooks.known("trophy"));
        assertEquals("Diagonal banner (live score, both clubs' players)", PopLooks.words("banner"));
        assertEquals("Trophy goal alert (six clubs' players, gold)", PopLooks.words("trophy"));
        for (String l : PopLooks.LOOKS) {
            assertEquals(l, PopLooks.lookOf(PopLooks.style(l)));
            assertTrue(PopLooks.isLook("look_" + l));
            assertEquals("look_" + l, PopLooks.known("look_" + l));
        }
        assertFalse(PopLooks.isLook("strap"));
        assertFalse(PopLooks.isLook("look_unknown"));
        assertNull(PopLooks.lookOf(null));
        assertNull(PopLooks.known("look_unknown"));
        assertNull(PopLooks.known(null));
        assertEquals("classic", PopLooks.known("classic"));
        // round them all, both ways
        assertEquals("classic", PopLooks.step("strap", 1));
        assertEquals("look_angled", PopLooks.step("classic", 1));
        assertEquals("banner", PopLooks.step("look_mint", 1));
        assertEquals("trophy", PopLooks.step("banner", 1));
        assertEquals("poster_poster", PopLooks.step("trophy", 1));
        assertEquals("off", PopLooks.step("poster_auto", 1));
        assertEquals("poster_auto", PopLooks.step("off", -1));
        assertEquals("strap", PopLooks.step("off", 1));
        assertEquals("off", PopLooks.step("strap", -1));
        assertEquals("classic", PopLooks.step("look_angled", -1));
        assertEquals("board.popup", PopLooks.SYNC);
    }

    @Test
    public void eachIsNamedForWhatItLooksLikeThenWhatInspiredIt() {
        Set<String> seen = new HashSet<>();
        for (String l : PopLooks.LOOKS) {
            String w = PopLooks.words(PopLooks.style(l));
            assertTrue(l + ": " + w, w != null && w.matches("[A-Z][A-Za-z0-9 ,]+ \\([A-Za-z0-9+ ]+ style\\)"));
            assertTrue(w, seen.add(w));
            assertFalse(w, w.matches(".*[™®©].*"));
        }
        assertEquals("Angled yellow (BT Sport style)", PopLooks.words("look_angled"));
        assertEquals("Glossy red (ESPN style)", PopLooks.words("look_glossy"));
        assertNull(PopLooks.words("strap"));
    }

    @Test
    public void theGraphicsCarryNoOnesMarks() throws IOException {
        for (String f : new String[]{"src/looks/looks.js", "src/looks/looks.css", "src/host/looks.html", "src/host/looks-host.js"}) {
            String s = text(f);
            assertFalse(f + ": a trademark sign", s.matches("(?s).*[™®©].*"));
            // nothing fetched: pictures are the crests the app gives, and the looks' own shapes
            assertFalse(f + ": something fetched", s.matches("(?s).*url\\(['\"]?https?:.*") || s.contains("src=\"http"));
        }
        // no broadcaster's or league's name drawn: the names are in the menus' words only
        String js = text("src/looks/looks.js").replaceAll("//[^\\n]*", ""), css = text("src/looks/looks.css").replaceAll("/\\*.*?\\*/", "");
        for (String name : new String[]{"BT Sport", "ESPN", "Setanta", "ITV", "BBC", "TNT", "Prime", "Sky", "Bundesliga", "LaLiga", "Canal",
                "beIN", "Champions", "World Cup", "Premier"}) {
            assertFalse("looks.js draws " + name, js.contains(name));
            assertFalse("looks.css draws " + name, css.contains(name));
        }
    }

    @Test
    public void eachMomentsTimelineTicksAfterItIsInAndClosesInGoodTime() throws IOException {
        String js = text("src/looks/looks.js");
        Map<String, double[]> shared = times(js, "SHARED_T"), parts = times(js, "PARTS_T");
        Matcher st = Pattern.compile("const STATE = \\{([^}]*)\\};").matcher(js);
        assertTrue(st.find());
        for (String k : Moments.KINDS) {
            assertTrue(k, shared.containsKey(k) && parts.containsKey(k));
            assertTrue(k, st.group(1).contains(k + ": '"));
        }
        // the shared looks are in by 2 g + d (g 0.12, d 0.42 at their pace); the slowest pace
        double slowest = 0;
        Matcher sp = Pattern.compile("([a-z]+): ([0-9.]+)").matcher(js.substring(js.indexOf("const SPEED = {"), js.indexOf("};", js.indexOf("const SPEED = {"))));
        while (sp.find()) slowest = Math.max(slowest, Double.parseDouble(sp.group(2)));
        double sharedIn = (2 * 0.12 + 0.42) * slowest, partsIn = 1.02;
        for (Map.Entry<String, double[]> e : shared.entrySet()) check("shared " + e.getKey(), e.getValue(), sharedIn, e.getKey());
        for (Map.Entry<String, double[]> e : parts.entrySet()) check("angled, glossy " + e.getKey(), e.getValue(), partsIn, e.getKey());
        // lighter motion: the whole fades out after the close, within the end
        Matcher fade = Pattern.compile("const FADE = ([0-9.]+);").matcher(js);
        assertTrue(fade.find());
        for (double[] t : shared.values()) assertTrue(t[3] - t[2] >= Double.parseDouble(fade.group(1)));
    }

    private static void check(String what, double[] t, double in, String kind) {
        double tick = t[0], scorer = t[1], out = t[2], end = t[3];
        if ("restart".equals(kind)) {
            assertTrue(what + ": ticks after it is in (" + tick + " after " + in + ")", tick > in);
            assertTrue(what + ": its scorer after the tick", scorer > tick + 0.4);
            assertTrue(what + ": the scorer up a while before the close", out - scorer >= 1.5);
            // handed back to the board about as soon as the classic's quick goal (4.96 s)
            assertTrue(what + ": the hand-back in time (" + out + ")", out >= 4.0 && out <= 5.0);
        } else {
            assertTrue(what + ": no tick", tick < 0 && scorer < 0);
            assertTrue(what + ": up a while", out - in >= 2.0);
        }
        assertTrue(what + ": its close (" + (end - out) + " s)", end - out >= 0.6 && end - out <= 1.2);
        assertTrue(what + ": all of it under 6 s", end <= 6.0);
    }

    @Test
    public void itsSoundIsTheClassicsAsItComesIn() throws IOException {
        assertEquals(Arrays.asList("popup-kickoff", "popup-second"), Arrays.asList(PopLooks.SOUNDS));
        for (String s : PopLooks.SOUNDS) {
            for (String dir : new String[]{"src/sfx/", "assets/broadcast/sfx/"}) {
                assertTrue(dir + s, StrapLooksTest.overlays(dir + s + ".ogg").length() > 2_000);
            }
        }
        String host = text("src/host/looks-host.js");
        assertTrue(host.contains("const SOUND = { kickoff: '" + PopLooks.SOUND_KICKOFF + "', restart: '" + PopLooks.SOUND_MOMENT
                + "', second: '" + PopLooks.SOUND_MOMENT + "', full: '" + PopLooks.SOUND_MOMENT + "' };"));
        // once, as it comes in; off when the app says, at the app's level otherwise
        assertEquals(host.indexOf("sound();"), host.lastIndexOf("sound();"));
        assertTrue(host.contains("if (cfg.sound !== false) BX.sound(s, cfg.volume == null ? 1 : cfg.volume, 0);"));
        // and the hand-back to the board at the close, the page ending itself otherwise
        assertTrue(host.contains("if (cfg.handback && t >= times.out) {"));
        assertTrue(host.contains("BX.handback(r.x, r.y, r.w, r.h);"));
        assertTrue(host.contains("if (t >= times.end) { finish(); return; }"));
    }

    @Test
    public void onlyTransformAndOpacityMove() throws IOException {
        // the moving custom properties feed transforms and opacities only
        String css = text("src/looks/looks.css").replaceAll("/\\*.*?\\*/", "");
        Matcher d = Pattern.compile("([a-z-]+)\\s*:\\s*[^;{}]*var\\(--(a|b|c|s|f|p|r)\\b").matcher(css);
        while (d.find()) assertTrue(d.group(0), Arrays.asList("transform", "opacity").contains(d.group(1)));
        // and the two drawn part by part set nothing else as they play
        String js = text("src/looks/looks.js");
        String draw = js.substring(js.indexOf("function drawAngled"), js.indexOf("// ---- Glossy red"))
                + js.substring(js.indexOf("function drawGlossy"), js.indexOf("const R = look === 'angled'"));
        Matcher set = Pattern.compile("\\.style\\.([a-zA-Z]+) =").matcher(draw);
        while (set.find()) assertTrue(set.group(0), Arrays.asList("transform", "opacity").contains(set.group(1)));
        assertFalse(draw.contains("setProperty") || draw.contains("textContent"));
    }

    @Test
    public void aLooksSettings() throws Exception {
        BroadcastData.Match m = new BroadcastData.Match();
        m.homeName = "Harbourside Athletic";
        m.awayName = "Millbrook United";
        m.compName = "Top Flight";
        // a goal for the away side: opening on the score before it
        JSONObject o = PopLooks.cfg(BroadcastData.kickoff("restart", m, new int[]{1, 1}, "Ayo Bennett (pen)", "67'"), "look_neon", 2,
                " K. Osei ", true, true);
        assertEquals("neon", o.getString("look"));
        assertEquals(2, o.getInt("side"));
        assertEquals("[1,0]", o.getJSONArray("prev").toString());
        assertEquals("[1,1]", o.getJSONArray("score").toString());
        assertEquals("Ayo Bennett", o.getString("scorer"));
        assertEquals("pen", o.getString("goalMark"));
        assertEquals("K. Osei", o.getString("assist"));
        assertTrue(o.getBoolean("light") && o.getBoolean("handback") && o.getBoolean("sound"));
        // the side not known: no tick; no hand-back (the phone's); its sound as the classic's
        JSONObject p = PopLooks.cfg(BroadcastData.kickoff("restart", m, new int[]{1, 0}, "", ""), "look_angled", 0, null, false, false);
        assertFalse(p.has("side") || p.has("prev") || p.has("handback") || p.has("assist"));
        assertEquals(BroadcastData.kickoff("restart", m, new int[]{1, 0}, "", "").getBoolean("sound"), p.getBoolean("sound"));
        // a kick-off: nothing of a goal
        JSONObject k = PopLooks.cfg(BroadcastData.kickoff("kickoff", m, null, null, null), "look_mint", 1, "x", false, true);
        assertEquals("mint", k.getString("look"));
        assertFalse(k.has("side") || k.has("assist"));
        assertEquals("[1,0]", Arrays.toString(PopLooks.before(new int[]{2, 0}, 1)).replace(" ", ""));
        assertNull(PopLooks.before(new int[]{0, 0}, 1));
        assertNull(PopLooks.before(new int[]{1, 0}, 0));
    }
}
