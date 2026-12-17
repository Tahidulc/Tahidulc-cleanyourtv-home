package com.gathin.broadcast;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The full-time table and stats (fulltime.html) dressed as the scoreboard look the family has chosen (BoardBug.Style's and
 * OverlayBug.Style's names, the same on the TV and the phone): each look has a skin, a small set of tokens the page lays over
 * the same layout and data: its typeface (one of the bundled fonts), corner radius, ground, row and header colours (or the
 * two clubs' halves), accent, how its blocks come on and off, and whether the competition's logo stands faint in the header
 * and the club blocks are the kits as worn. A competition's look (and By competition, for the game's own) takes its
 * competition's colour in the header; Tiles the competition-coloured header with the logo behind and kit-coloured club
 * blocks; Classic its own navy. A look with no skin (a name this does not know) gets the default, the page as it was.
 * The text colour on every ground is not here: the page chooses it by contrast (ink.js, as TextInk does). Pure Java.
 */
public final class FullTimeSkin {
    private FullTimeSkin() { }

    /** The page as it was before the skins: its navy, its yellow tab. */
    public static final String DEFAULT = "default";

    /** One skin's tokens. Colours are opaque ARGB. */
    public static final class Skin {
        public final String id;
        /** One of the bundled typefaces by the family name the page declares: Outfit, Montserrat, BarlowCondensed, BarlowSemi, Inter, Rubik, mono. */
        public String font = "Outfit";
        public int weight = 600;
        /** The corner radius of the blocks, px on the page's 1920 x 1080. */
        public int radius;
        /** The page's ground, its rows' and stats' blocks, the header, the tab ("FULL TIME"), the accent. */
        public int ground = 0xFF0B1736, row = 0xFF16295A, head = 0xFF0B1736, tab = 0xFFFFD43B, accent = 0xFFFFD43B;
        /** The box's vertical gradient, top to foot: the watched competition's colour (the default navy where it is not known). */
        public int panelTop = 0xFF16295A, panelFoot = 0xFF0B1736;
        /** The header in the two clubs' colours, half each (Club colours, Split kit, Duo pills). */
        public boolean split;
        /** The competition's logo faint in the header; the club blocks as the kits are worn (rounded tiles). */
        public boolean mark, kits;
        /** A soft gradient on the blocks (lit from the top). */
        public boolean grad;
        /** A text colour the look keeps where it already reads at 4.5:1 (the LED board's amber); 0: the plain rule's. */
        public int prefer;
        /** How the blocks come on and off: "rise" (from the bottom), "fade", "wipe" (from the left) or "pop" (scaling in). */
        public String enter = "rise";

        Skin(String id) {
            this.id = id;
        }

        private static String hex(int c) {
            return String.format(Locale.ROOT, "#%06X", c & 0xFFFFFF);
        }

        /** The page's tokens. */
        public JSONObject toJson() throws JSONException {
            JSONObject o = new JSONObject();
            o.put("id", id).put("font", font).put("weight", weight).put("radius", radius).put("ground", hex(ground)).put("row", hex(row))
                    .put("head", hex(head)).put("tab", hex(tab)).put("accent", hex(accent)).put("split", split).put("mark", mark)
                    .put("kits", kits).put("grad", grad).put("enter", enter).put("panelTop", hex(panelTop)).put("panelFoot", hex(panelFoot));
            if (prefer != 0) o.put("prefer", hex(prefer));
            return o;
        }
    }

    private static Skin make(String id, String font, int weight, int radius, int ground, int row, int head, int tab, int accent, String enter) {
        Skin s = new Skin(id);
        s.font = font;
        s.weight = weight;
        s.radius = radius;
        s.ground = 0xFF000000 | ground;
        s.row = 0xFF000000 | row;
        s.head = 0xFF000000 | head;
        s.tab = 0xFF000000 | tab;
        s.accent = 0xFF000000 | accent;
        s.enter = enter;
        return s;
    }

    /** The skins of the board's own looks, by the look's name (Style's). */
    private static Skin own(String look) {
        switch (look) {
            case "CLASSIC": return make("classic", "Outfit", 600, 0, 0x0B1640, 0x142A78, 0x0B1640, 0x2443B4, 0xE8A33D, "rise");
            case "GLASS": {
                Skin s = make("glass", "Montserrat", 600, 22, 0x1A2342, 0x243056, 0x1A2342, 0x5B7CFA, 0x8FB0FF, "fade");
                s.grad = true;
                return s;
            }
            case "FROSTED": {
                Skin s = make("frosted", "Montserrat", 600, 18, 0x232C4B, 0x2E3963, 0x232C4B, 0x7B93E0, 0xB7C6F5, "fade");
                s.grad = true;
                return s;
            }
            case "LIGHT": return make("light", "Outfit", 600, 8, 0xEEF1F6, 0xDDE3EE, 0xEEF1F6, 0x2A3DC9, 0x2A3DC9, "rise");
            case "CLUB": {
                Skin s = make("club", "Outfit", 700, 0, 0x0E1330, 0x1A2150, 0x0E1330, 0xFFFFFF, 0xFFFFFF, "wipe");
                s.split = true;
                return s;
            }
            case "MINIMAL": return make("minimal", "Inter", 600, 0, 0x070912, 0x0E1220, 0x070912, 0x2A3150, 0x5B6486, "fade");
            case "CRESTS": return make("crests", "Montserrat", 700, 10, 0x0A1238, 0x131E55, 0x0A1238, 0x2E5BFF, 0x6C8CFF, "rise");
            case "STACKED": return make("stacked", "Outfit", 700, 12, 0x0E1330, 0x1A2150, 0x0E1330, 0xE8A33D, 0xE8A33D, "rise");
            case "CARD": return make("card", "Outfit", 700, 14, 0xF1F3F7, 0xD3D8E1, 0x2A3DC9, 0xD7192F, 0x2A3DC9, "rise");
            case "KITS": return make("kits", "Outfit", 700, 6, 0x10185A, 0x1B2A8F, 0x10185A, 0xF5C518, 0xF5C518, "pop");
            case "FLOODLIGHT": return make("floodlight", "Outfit", 700, 6, 0xF6F7FA, 0xE4E7EE, 0xF6F7FA, 0x0B0E16, 0x4A5470, "fade");
            case "SPLITKIT": {
                Skin s = make("splitkit", "Outfit", 800, 4, 0x0B0E16, 0x161B2A, 0x0B0E16, 0x6D28F2, 0x6D28F2, "wipe");
                s.split = true;
                return s;
            }
            case "TICKER": {
                Skin s = make("ticker", "Outfit", 800, 2, 0x080A10, 0x12151E, 0x080A10, 0x6D28F2, 0xFF6B6B, "wipe");
                s.grad = true;
                return s;
            }
            case "DUO": {
                Skin s = make("duo", "Outfit", 700, 22, 0x080A10, 0x141824, 0x080A10, 0xFFFFFF, 0xFFFFFF, "pop");
                s.split = true;
                return s;
            }
            case "LED": {
                Skin s = make("led", "mono", 700, 2, 0x050505, 0x111111, 0x050505, 0xFFB21E, 0xFF5A3C, "wipe");
                s.prefer = 0xFFFFB21E;
                return s;
            }
            case "TILES": return null;   // by the game's competition: tiles(kind)
            default: return null;
        }
    }

    private static String fontOf(CompBug.Kind k) {
        switch (k) {
            case PL: case PL_US: case R2016: case UCL: case UEL: case UECL: case LIGAMX: case LIGAPORTUGAL: return "Montserrat";
            case LALIGA: return "BarlowCondensed";
            case BUNDESLIGA: case R2004: case R2008: case R2012: return "BarlowSemi";
            case EFL: return "Rubik";
            case MLS: case EREDIVISIE: case SPFL: case LIGUE1: return "Inter";
            default: return "Outfit";
        }
    }

    /** A competition's own skin: its dark ground and accent, its colour in the header with its logo faint behind. */
    private static Skin competition(CompBug.Kind k) {
        int[] st = CompBug.strip(k);
        int head = TilesBoard.compColour(k);
        Skin s = make("comp-" + k.name().toLowerCase(Locale.ROOT), fontOf(k), 700, k == CompBug.Kind.MLS || k == CompBug.Kind.LIGAMX ? 6 : 0,
                st[0], BoardColours.mix(0xFF000000 | st[0], 0xFFFFFFFF, 0.09f), head, st[3], st[3], "wipe");
        s.mark = true;
        return s;
    }

    /** Tiles: the competition-coloured header with its logo behind, kit-coloured rounded club blocks. */
    private static Skin tiles(CompBug.Kind watched) {
        int c = 0xFF000000 | TilesBoard.compColour(watched);
        Skin s = make("tiles", "Outfit", 800, 16, BoardColours.mix(c, 0xFF000000, 0.55f) & 0xFFFFFF, BoardColours.mix(c, 0xFF000000, 0.38f) & 0xFFFFFF,
                c & 0xFFFFFF, 0xFFFFFF, BoardColours.mix(c, 0xFFFFFFFF, 0.35f) & 0xFFFFFF, "pop");
        s.mark = true;
        s.kits = true;
        s.grad = true;
        return s;
    }

    /**
     * The kit boards (KitBoards): Tiles' header and kit-coloured club blocks in their own shapes: Tiles V2 slanted and
     * popping as Tiles, the Stacked card's 14 corners rising, the Broadcast Bar's 12 wiping in, Team Capsule's round 18
     * popping as V2 does; the card's and the bar's rows matte charcoal, V2's and the capsule's the competition's, deepened.
     */
    private static Skin kitBoard(String look, CompBug.Kind watched) {
        int c = KitBoards.compColour(watched, null);
        Skin s;
        if ("TILES_V2".equals(look) || "TEAM_CAPSULE".equals(look)) {
            boolean capsule = "TEAM_CAPSULE".equals(look);
            s = make(capsule ? "team-capsule" : "tiles-v2", "Outfit", 800, capsule ? 18 : 10, BoardColours.mix(c, 0xFF000000, 0.55f) & 0xFFFFFF,
                    BoardColours.mix(c, 0xFF000000, 0.38f) & 0xFFFFFF, c & 0xFFFFFF, 0xFFFFFF, BoardColours.mix(c, 0xFFFFFFFF, 0.35f) & 0xFFFFFF, "pop");
        } else {
            boolean card = "STACK_CARD".equals(look);
            s = make(card ? "stack-card" : "broadcast-bar", "Outfit", 800, card ? 14 : 12, KitBoards.CHARCOAL_FOOT & 0xFFFFFF,
                    KitBoards.CHARCOAL_TOP & 0xFFFFFF, c & 0xFFFFFF, 0xFFFFFF, BoardColours.mix(c, 0xFFFFFFFF, 0.35f) & 0xFFFFFF, card ? "rise" : "wipe");
        }
        s.mark = true;
        s.kits = true;
        return s;
    }

    /**
     * Sky Stack and Sky Ribbon: the Stacked card's and the Broadcast Bar's skins (their corners, how they come on) in the Sky
     * boards' own blue, whatever the competition (the box electric to royal, white reading on all of it), the tab white as
     * their panels, the competition's logo faint in the header and the club blocks the kits as worn.
     */
    private static Skin sky(String look) {
        boolean stack = "SKY_STACK".equals(look);
        Skin s = make(stack ? "sky-stack" : "sky-ribbon", "Outfit", 800, stack ? 14 : 12, KitBoards.SKY_ROYAL & 0xFFFFFF,
                BoardColours.mix(KitBoards.SKY_ELECTRIC, KitBoards.SKY_ROYAL, 0.5f) & 0xFFFFFF, KitBoards.SKY_ROYAL & 0xFFFFFF,
                KitBoards.SKY_PANEL & 0xFFFFFF, KitBoards.SKY_WELL_TOP & 0xFFFFFF, stack ? "rise" : "wipe");
        s.panelTop = KitBoards.SKY_ELECTRIC;
        s.panelFoot = KitBoards.SKY_ROYAL;
        s.mark = true;
        s.kits = true;
        return s;
    }

    /**
     * Holographic Cyber Glass: its dark glass for the box (opaque), the header in the competition's colour as the board has
     * it (Sky's blue for the Premier League), a cyan accent, popping in; the crests' blocks the kits as worn.
     */
    private static Skin cyber(CompBug.Kind watched) {
        int head = KitBoards.skyColour(watched, null, null);
        Skin s = make("cyber-glass", "Outfit", 800, 16, CyberGlass.BASE_FOOT & 0xFFFFFF, CyberGlass.BASE_TOP & 0xFFFFFF, head & 0xFFFFFF,
                0xFFFFFF, 0x7FE7FF, "pop");
        s.panelTop = BoardColours.mix(CyberGlass.BASE_TOP, head, 0.18f);
        s.panelFoot = CyberGlass.BASE_FOOT;
        s.grad = true;
        s.mark = true;
        s.kits = true;
        return s;
    }

    /** The other stacked boards (StackedLooks.Pop): their dark ground for the box, the header's colour, white words. */
    private static Skin stacked(CompBug.Kind look, CompBug.Kind watched) {
        StackedLooks.Pop p = StackedLooks.pop(look);
        int head = StackedLooks.head(watched, null, null);
        Skin s = make(p.key.replace('_', '-'), p.font, 800, Math.round(p.radius), p.foot & 0xFFFFFF, p.top & 0xFFFFFF, head & 0xFFFFFF, 0xFFFFFF,
                0xFFFFFF, p.gloss > 0f ? "pop" : "wipe");
        s.panelTop = BoardColours.mix(p.top, head, 0.12f);
        s.panelFoot = p.foot;
        s.grad = p.gloss > 0f;
        s.mark = true;
        s.kits = true;
        return s;
    }

    /** Pure: a look whose skin keeps its own colours whatever the competition (the Sky boards' blue). */
    private static boolean ownColours(String look) {
        String l = look == null ? "" : look.trim().toUpperCase(Locale.ROOT);
        return "SKY_STACK".equals(l) || "SKY_RIBBON".equals(l) || StackedLooks.of(l) != null;
    }

    /** The default skin: the page as it was (its box rounded, in the default navy). */
    public static Skin standard() {
        Skin s = new Skin(DEFAULT);
        s.radius = 18;
        return s;
    }

    /** The default navy's top and foot, for a competition the board does not know. */
    public static final int NAVY_TOP = 0xFF16295A, NAVY_FOOT = 0xFF0B1736;

    /**
     * Pure: the box's gradient {top, foot} for the competition watched (CompBug.forGame's look, null for none): its colour as
     * the Tiles panel has it, white reading on all of it; the default navy for none.
     */
    public static int[] panel(CompBug.Kind watched) {
        CompBug.Kind k = watched != null && !watched.lab() ? watched : null;
        if (k == null) return new int[]{NAVY_TOP, NAVY_FOOT};
        int c = 0xFF000000 | TilesBoard.compColour(k);
        // a touch lighter at the top, deeper toward the foot; a light colour (coral, orange) deepened until white reads on all of it
        int top = BoardColours.mix(c, 0xFFFFFFFF, 0.05f);
        for (int i = 0; i < 10 && BoardColours.contrast(0xFFFFFFFF, top) < TextInk.MIN; i++) top = BoardColours.mix(top, 0xFF000000, 0.1f);
        return new int[]{top, BoardColours.mix(top, 0xFF000000, 0.45f)};
    }

    /**
     * The colour from the competition watched, whatever the look but the Sky boards' (their own blue): the box's gradient, the header, the tab and the
     * accent; the skin keeps its typeface, shapes and how it comes and goes. Unknown: the default navy.
     */
    private static Skin recolour(Skin s, CompBug.Kind watched) {
        int[] p = panel(watched);
        s.panelTop = p[0];
        s.panelFoot = p[1];
        s.ground = p[1];
        s.row = BoardColours.mix(p[0], p[1], 0.5f);
        CompBug.Kind k = watched != null && !watched.lab() ? watched : null;
        if (k != null) {
            int c = 0xFF000000 | TilesBoard.compColour(k);
            s.head = c;
            s.tab = BoardColours.mix(c, 0xFFFFFFFF, 0.82f);
            s.accent = BoardColours.mix(c, 0xFFFFFFFF, 0.45f);
        } else {
            s.head = p[0];
        }
        return s;
    }

    /**
     * Pure: the skin for a look (BoardBug.Style's or OverlayBug.Style's name) in a game of a competition (CompBug.forGame's
     * look, null for none). By competition: the game's own competition's skin, Classic's for a game with none. The
     * competitions' looks and the retro boards: their competition's. Anything else, or nothing: the default.
     */
    public static Skin of(String look, CompBug.Kind game) {
        Skin s = ofLook(look, game);
        return ownColours(look) ? s : recolour(s, game);
    }

    private static Skin ofLook(String look, CompBug.Kind game) {
        String l = look == null ? "" : look.trim().toUpperCase(Locale.ROOT);
        if ("COMPETITION".equals(l)) {
            if (game == null || game.lab()) return own("CLASSIC");
            return competition(game);
        }
        if ("TILES".equals(l)) return tiles(game != null && !game.lab() ? game : null);
        if ("TILES_V2".equals(l) || "STACK_CARD".equals(l) || "BROADCAST_BAR".equals(l) || "TEAM_CAPSULE".equals(l)) return kitBoard(l, game != null && !game.lab() ? game : null);
        if ("SKY_STACK".equals(l) || "SKY_RIBBON".equals(l)) return sky(l);
        if ("CYBER_GLASS".equals(l)) return cyber(game != null && !game.lab() ? game : null);
        CompBug.Kind stack = StackedLooks.of(l);
        if (stack != null) return stacked(stack, game != null && !game.lab() ? game : null);
        Skin s = own(l);
        if (s != null) return s;
        CompBug.Kind k = BroadcastData.kindOf(l);
        if (k != null && !k.lab()) return competition(k);
        return standard();
    }

    /** Pure: every look a board offers (BoardPrefs.looks()'s names) and the skin ids they give for a Premier League game. */
    public static List<String> ids(List<String> looks, CompBug.Kind game) {
        List<String> out = new ArrayList<>();
        for (String l : looks) out.add(of(l, game).id);
        return out;
    }

    /** The page's settings with the skin for a look put in ("skin"). */
    public static JSONObject put(JSONObject page, String look, CompBug.Kind game) throws JSONException {
        return page.put("skin", of(look, game).toJson());
    }
}
