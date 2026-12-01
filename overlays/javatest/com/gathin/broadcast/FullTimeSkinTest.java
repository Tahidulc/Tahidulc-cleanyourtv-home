package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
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
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The full-time graphics dressed as the chosen scoreboard look (FullTimeSkin, fulltime.js), the ink rule kept on every skin. */
public class FullTimeSkinTest {
    /** Every look a board offers by its Style name: the strap's thirty-five, By competition and Tiles. */
    static List<String> allLooks() {
        List<String> l = new ArrayList<>(Arrays.asList(BroadcastData.STRAP_LOOKS));
        l.add("COMPETITION");
        l.add("TILES");
        return l;
    }

    private static final CompBug.Kind[] GAMES = {null, CompBug.Kind.PL, CompBug.Kind.LALIGA, CompBug.Kind.SERIEA, CompBug.Kind.BUNDESLIGA, CompBug.Kind.UCL};

    @Test
    public void everyLookHasASkinOfItsOwnAndAnUnknownOneTheDefault() {
        Set<String> ids = new HashSet<>();
        for (String look : allLooks()) {
            FullTimeSkin.Skin s = FullTimeSkin.of(look, CompBug.Kind.PL);
            assertTrue(look, !s.id.isEmpty());
            assertNotEquals(look + " has no skin of its own", FullTimeSkin.DEFAULT, s.id);
            if (!look.equals("COMPETITION")) ids.add(s.id);
        }
        // the looks are not all one skin: thirty-five and Tiles, each its own (Premier League's look is By competition's here)
        assertTrue(ids.size() >= 30);
        // a name this does not know, or none: the default (the page as it was)
        for (String unknown : new String[]{"NEON", "", null, "  ", "kits3d"}) assertEquals(String.valueOf(unknown), FullTimeSkin.DEFAULT, FullTimeSkin.of(unknown, CompBug.Kind.PL).id);
        assertEquals(0xFF0B1736, FullTimeSkin.standard().ground);
        assertEquals(0xFFFFD43B, FullTimeSkin.standard().tab);
    }

    @Test
    public void changingTheLookChangesTheSkin() {
        String a = FullTimeSkin.of("CLASSIC", CompBug.Kind.PL).id, b = FullTimeSkin.of("TILES", CompBug.Kind.PL).id, c = FullTimeSkin.of("LALIGA", CompBug.Kind.PL).id,
                d = FullTimeSkin.of("CARD", CompBug.Kind.PL).id;
        assertEquals(4, new HashSet<>(Arrays.asList(a, b, c, d)).size());
        // and what it carries: Tiles' header in the competition's colour with the logo behind and kit blocks; Classic's own navy
        FullTimeSkin.Skin tiles = FullTimeSkin.of("TILES", CompBug.Kind.LALIGA), classic = FullTimeSkin.of("CLASSIC", CompBug.Kind.LALIGA);
        assertEquals(0xFF000000 | TilesBoard.compColour(CompBug.Kind.LALIGA), tiles.head);
        assertTrue(tiles.mark && tiles.kits && tiles.grad && tiles.radius >= 12);
        // the colour is the competition's whatever the look: the same box for both; the look keeps its typeface, shape, ways
        assertEquals(tiles.panelTop, classic.panelTop);
        assertEquals(tiles.panelFoot, classic.panelFoot);
        assertFalse(classic.mark || classic.kits);
        assertNotEquals(tiles.enter, classic.enter);
        assertNotEquals(tiles.radius, classic.radius);
        // By competition: the competition's colour in the header, its logo behind, the game's own look; Classic's for a game with none
        FullTimeSkin.Skin comp = FullTimeSkin.of("COMPETITION", CompBug.Kind.BUNDESLIGA);
        assertEquals(0xFF000000 | TilesBoard.compColour(CompBug.Kind.BUNDESLIGA), comp.head);
        assertTrue(comp.mark);
        assertNotEquals(FullTimeSkin.of("COMPETITION", CompBug.Kind.PL).id, comp.id);
        assertEquals("classic", FullTimeSkin.of("COMPETITION", null).id);
        // the competition's own look is the same whatever the game
        assertEquals(FullTimeSkin.of("PL_WORLD", CompBug.Kind.LALIGA).id, FullTimeSkin.of("PL_WORLD", null).id);
        // the Lab looks that halve the board halve the header
        assertTrue(FullTimeSkin.of("CLUB", null).split && FullTimeSkin.of("SPLITKIT", null).split && FullTimeSkin.of("DUO", null).split);
        // each its own way on and off
        Set<String> enters = new HashSet<>();
        for (String look : allLooks()) enters.add(FullTimeSkin.of(look, CompBug.Kind.PL).enter);
        assertTrue(enters.containsAll(Arrays.asList("rise", "fade", "wipe", "pop")));
        // and its typeface, one of the bundled
        Set<String> fonts = new HashSet<>();
        for (String look : allLooks()) fonts.add(FullTimeSkin.of(look, CompBug.Kind.PL).font);
        assertTrue(fonts.size() >= 5);
    }

    @Test
    public void thePageIsGivenTheSkinOfTheLookChosen() throws Exception {
        BroadcastData.Match m = new BroadcastData.Match();
        m.homeName = "Whitebrook";
        m.awayName = "Riverside";
        m.compId = "esp.1";
        m.compName = "LaLiga";
        JSONObject tiles = FullTime.page(m, new int[]{2, 1}, null, FullTime.stats(null, null, ""), "TILES").optJSONObject("skin");
        JSONObject classic = FullTime.page(m, new int[]{2, 1}, null, FullTime.stats(null, null, ""), "CLASSIC").optJSONObject("skin");
        JSONObject none = FullTime.page(m, new int[]{2, 1}, null, FullTime.stats(null, null, "")).optJSONObject("skin");
        assertEquals("tiles", tiles.getString("id"));
        assertEquals("classic", classic.getString("id"));
        assertEquals(FullTimeSkin.DEFAULT, none.getString("id"));
        assertEquals(tiles.getString("head"), classic.getString("head"));
        assertNotEquals(tiles.getString("id"), classic.getString("id"));
        assertEquals(String.format("#%06X", TilesBoard.compColour(CompBug.Kind.LALIGA) & 0xFFFFFF), tiles.getString("head"));
        // By competition on a game of La Liga: La Liga's
        m.compName = "Spanish LaLiga";
        assertEquals("comp-laliga", FullTime.page(m, new int[]{0, 0}, null, FullTime.stats(null, null, ""), "COMPETITION").getJSONObject("skin").getString("id"));
    }

    @Test
    public void everySkinsTextReadsOnItsGroundsAtFourPointFive() throws Exception {
        File js = StrapLooksTest.overlays("src/host/ink.js");
        Process probe;
        try {
            probe = new ProcessBuilder("node", "--version").redirectErrorStream(true).start();
        } catch (IOException e) {
            Assume.assumeNoException("no Node to run the page's own sums", e);
            return;
        }
        probe.waitFor();
        JSONArray skins = new JSONArray();
        Set<String> seen = new HashSet<>();
        for (String look : allLooks()) {
            for (CompBug.Kind g : GAMES) {
                FullTimeSkin.Skin s = FullTimeSkin.of(look, g);
                if (seen.add(s.id + s.head + s.ground)) skins.put(s.toJson());
            }
        }
        assertTrue(skins.length() > 40);
        File data = File.createTempFile("skins", ".json");
        data.deleteOnExit();
        Files.write(data.toPath(), skins.toString().getBytes(StandardCharsets.UTF_8));
        String script = "const I=require(process.argv[1]),fs=require('fs');const skins=JSON.parse(fs.readFileSync(process.argv[2],'utf8'));"
                + "const pairs=[['#FFFFFF','#111111'],['#F0B323','#8A8F98'],['#C0392B','#42125F'],['#7A7A7A','#9FD3F2']];const bad=[];"
                + "for(const sk of skins)for(const [ha,hb] of pairs){const p=I.palette(sk,ha,hb);"
                + "const chk=(n,ink,gs,sc)=>gs.forEach(g=>{const u=sc?I.mix(g,sc.colour,sc.alpha):g;if(I.contrast(ink,u)<4.5)bad.push(sk.id+' '+n+' '+ink+' on '+u)});"
                + "chk('ink',p.ink,p.on.ground,p.scrim.ground);chk('inkRow',p.inkRow,p.on.row,p.scrim.row);chk('inkHead',p.inkHead,p.on.head,p.scrim.head);"
                + "chk('tabInk',p.tabInk,p.on.tab,p.scrim.tab);chk('dim',p.dim,p.on.ground,null);chk('dimRow',p.dimRow,p.on.row,null);"
                + "chk('dimHead',p.dimHead,p.on.head,p.dimHead===p.inkHead?p.scrim.head:null);chk('up',p.up,p.on.ground,null);chk('dn',p.dn,p.on.ground,null)}"
                + "console.log(bad.join('\\n'));console.log('checked '+skins.length)";
        Process p = new ProcessBuilder("node", "-e", script, js.getAbsolutePath(), data.getAbsolutePath()).redirectErrorStream(true).start();
        StringBuilder out = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) out.append(line).append('\n');
        }
        assertEquals(0, p.waitFor());
        String text = out.toString().trim();
        assertTrue(text, text.equals("checked " + skins.length()));
    }

    @Test
    public void theLookKeepsItsOwnInkOnlyWhereItReads() throws Exception {
        // the LED board's amber on its near-black, and nowhere it would not read
        FullTimeSkin.Skin led = FullTimeSkin.of("LED", null);
        assertEquals(0xFFFFB21E, led.prefer);
        assertTrue(BoardColours.contrast(led.prefer, led.ground) >= TextInk.MIN);
        assertTrue(BoardColours.contrast(led.prefer, led.row) >= TextInk.MIN);
        // the fixed colours of the default skin and the arrows
        int navy = 0xFF0B1736, row = 0xFF16295A;
        assertTrue(BoardColours.contrast(0xFF8FA0C8, navy) >= TextInk.MIN);
        assertTrue(BoardColours.contrast(0xFFAEBBD8, row) >= TextInk.MIN);
        assertTrue(BoardColours.contrast(0xFFC9D3EC, navy) >= TextInk.MIN);
    }

    @Test
    public void thePageAndItsCopyAreOnePage() throws IOException {
        for (String f : new String[]{"fulltime.html", "fulltime.js", "ink.js"}) {
            assertTrue(f, Arrays.equals(Files.readAllBytes(StrapLooksTest.overlays("src/host/" + f).toPath()),
                    Files.readAllBytes(StrapLooksTest.overlays("assets/broadcast/" + f).toPath())));
        }
        String html = new String(Files.readAllBytes(StrapLooksTest.overlays("src/host/fulltime.html").toPath()), StandardCharsets.UTF_8);
        // every typeface a skin names is declared, from the bundled files
        for (String face : new String[]{"Outfit", "Montserrat", "BarlowCondensed", "BarlowSemi", "Inter", "Rubik"}) assertTrue(face, html.contains("font-family: '" + face + "'"));
        java.util.regex.Matcher fonts = java.util.regex.Pattern.compile("url\\('fonts/([^']+)'\\)").matcher(html);
        int n = 0;
        while (fonts.find()) {
            assertTrue(fonts.group(1), StrapLooksTest.overlays("assets/broadcast/fonts/" + fonts.group(1)).exists());
            n++;
        }
        assertTrue(n >= 10);
        String js = new String(Files.readAllBytes(StrapLooksTest.overlays("src/host/fulltime.js").toPath()), StandardCharsets.UTF_8);
        assertTrue(js.contains("INK.palette") && js.contains("cfg.skin"));
        for (String enter : new String[]{"fade", "wipe", "pop"}) assertTrue(enter, js.contains("'" + enter + "'"));
    }
}
