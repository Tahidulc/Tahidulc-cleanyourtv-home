package com.gathin.broadcast;

import java.util.Locale;

/**
 * "My team" on the scoreboards (both apps, the same rule): the one club the family picked in the scoreboard's menu (the TV)
 * or its settings (the phone), synced between them as the setting SYNC. While that club plays on the board, the board, its
 * pop-outs, the strip under it and the pop-ups take the club's colour in place of the competition's (KitBoards reads
 * colour() while it is set; a look of its own reads it through the apps' palettes), a small "FOLLOWING <TEAM>" tag stands by
 * the board, and each of the club's goals, as the picture reaches it, brings a short celebration at the board's edge
 * (MyTeamMark). Off (the default) until a club is picked. Pure but for the colour in use, which the board sets and clears.
 *
 * <p>Kept as "id|name|colour": ESPN's id for the club, its name as the board shows it, its colour as ESPN gives it ("" when
 * none: the board's own kit colour for it then).
 */
public final class MyTeam {
    private MyTeam() {}

    /** Its preference key (each app's scoreboard file) and the sync's setting name (SYNC.md). */
    public static final String KEY = "my_team", SYNC = "board.myteam";
    /** The least contrast the board's white words keep on the club's colour (the score and the clock are large). */
    public static final double LEAST = 3.0;

    /** The club's colour the boards are drawn in now (0: none, the competition's as before). Main thread sets it. */
    private static volatile int now;

    /** The club's colour in use on the boards now, 0 for none. */
    public static int colour() {
        return now;
    }

    /** The club's colour (as boardColour gives it) on the boards from now; 0 back to the competition's. */
    public static void use(int colour) {
        now = colour == 0 ? 0 : 0xFF000000 | colour;
    }

    /** Pure: the setting as kept, {id, name, colour}; null when off or not one. */
    public static String[] parse(String value) {
        if (value == null || value.trim().isEmpty()) return null;
        String[] f = value.split("\\|", -1);
        String id = f[0].trim(), name = f.length > 1 ? f[1].trim() : "", colour = f.length > 2 ? f[2].trim() : "";
        if (id.isEmpty() && name.isEmpty()) return null;
        return new String[]{id, name, colour};
    }

    /** Pure: the setting for a club (its id, name and colour as ESPN gives them). */
    public static String words(String id, String name, String colour) {
        return clean(id) + "|" + clean(name) + "|" + clean(colour);
    }

    private static String clean(String s) {
        return s == null ? "" : s.replace('|', ' ').trim();
    }

    /**
     * Pure: which side of a game the club picked plays on: 1 home, 2 away, 0 neither (or none picked). By ESPN's id where
     * both have one, else by its name (any of the game's names for the side, ignoring case).
     */
    public static int side(String[] team, String homeId, String awayId, String[] homeNames, String[] awayNames) {
        if (team == null) return 0;
        String id = team[0];
        if (!id.isEmpty()) {
            if (id.equals(homeId)) return 1;
            if (id.equals(awayId)) return 2;
            if (homeId != null && !homeId.isEmpty() && awayId != null && !awayId.isEmpty()) return 0;
        }
        String n = norm(team[1]);
        if (n.isEmpty()) return 0;
        if (homeNames != null) for (String h : homeNames) if (n.equals(norm(h))) return 1;
        if (awayNames != null) for (String a : awayNames) if (n.equals(norm(a))) return 2;
        return 0;
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * Pure: the club's colour as the boards draw it: its kit colour where the boards' white words read on it (LEAST), else
     * its second colour where that does, else the kit colour deepened until they do (a yellow kit to a deep gold): the
     * score, the clock and the names always readable.
     */
    public static int boardColour(int kit, int alt) {
        int k = BoardColours.opaque(kit);
        if (BoardColours.contrast(BoardColours.WHITE, k) >= LEAST) return k;
        if (alt != 0 && BoardColours.coloured(alt) && BoardColours.contrast(BoardColours.WHITE, BoardColours.opaque(alt)) >= LEAST) {
            return BoardColours.opaque(alt);
        }
        for (int i = 1; i <= 20; i++) {
            int c = BoardColours.mix(k, 0xFF000000, i / 20f);
            if (BoardColours.contrast(BoardColours.WHITE, c) >= LEAST) return c;
        }
        return 0xFF000000;
    }

    /** Pure: a deeper shade of the club's colour (a ground's foot, a cell). */
    public static int deeper(int c, float k) {
        return BoardColours.mix(BoardColours.opaque(c), 0xFF000000, k);
    }

    /** Pure: the tag's words ("FOLLOWING RIVERSIDE"). */
    public static String tag(String name) {
        return ("Following " + (name == null ? "" : name.trim())).trim().toUpperCase(Locale.ROOT);
    }

    /** Pure: whether a goal is the picked club's (a side of 1 or 2 that is its side). */
    public static boolean ours(int mySide, int goalSide) {
        return mySide != 0 && mySide == goalSide;
    }
}
