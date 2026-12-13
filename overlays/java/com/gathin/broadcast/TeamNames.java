package com.gathin.broadcast;

/**
 * The clubs' names on a board that has room for more than their codes: each side's longest form that fits its name's room at
 * the board's own size, its full name ("Manchester United"), else the short one the scores give ("Man Utd"), else its code
 * ("MUN"). Never set smaller to fit and never cut short ("Manch…"): a form that does not fit is not used. A board along one
 * row shows both sides the same way (both full, both short, or both codes) so it stays balanced; a board with a row a club
 * (Sky Stack) lets each row take its own name, but codes are never mixed with names (one side's code puts both on codes).
 * <p>
 * The choice is measured only when what it depends on changes (the board, its size and width, the room, the names): a Fit
 * keeps the last one, so a frame draws with no measuring and nothing made.
 */
public final class TeamNames {
    private TeamNames() { }

    /** A side's forms: its full name, its short name, its code. */
    public static final int FULL = 0, SHORT = 1, CODE = 2;

    /** How a board's words are measured at its own size, weight and spacing (the width a form takes drawn). */
    public interface Measure {
        float width(String s);
    }

    /**
     * Pure: a side's three forms, {full, short, code}: of the names given (its full one, the board's own name for it, the short
     * one), the widest as its full name and the narrowest as its short (the same name for both when there is one); the code
     * for both when there is none. Names no different from the code are left out.
     */
    public static String[] forms(String full, String name, String shortName, String code, Measure m) {
        String c = code == null ? "" : code.trim();
        String wide = null, narrow = null;
        float ww = -1f, nw = Float.MAX_VALUE;
        String[] given = {full, name, shortName};
        for (String g : given) {
            if (g == null) continue;
            String t = g.trim();
            if (t.isEmpty() || t.equalsIgnoreCase(c)) continue;
            float w = m.width(t);
            if (w > ww) {
                ww = w;
                wide = t;
            }
            if (w < nw) {
                nw = w;
                narrow = t;
            }
        }
        if (wide == null) return new String[]{c, c, c};
        return new String[]{wide, narrow, c};
    }

    /** Pure: the longest of a side's forms ({full, short, code}) no wider than room: FULL, SHORT or CODE (CODE also when none fits). */
    public static int longest(String[] forms, float room, Measure m) {
        if (!forms[FULL].equals(forms[CODE]) && m.width(forms[FULL]) <= room) return FULL;
        if (!forms[SHORT].equals(forms[CODE]) && m.width(forms[SHORT]) <= room) return SHORT;
        return CODE;
    }

    /**
     * Pure: the forms the two sides are shown in, {home's, away's}, each FULL, SHORT or CODE. One row (rows false): both the
     * same, the longer form both fit. A row a club (rows true): each its own longest, but both codes when either is one.
     */
    public static int[] pick(String[] home, String[] away, float homeRoom, float awayRoom, boolean rows, Measure m) {
        int h = longest(home, homeRoom, m), a = longest(away, awayRoom, m);
        if (h == CODE || a == CODE) return new int[]{CODE, CODE};
        if (rows) return new int[]{h, a};
        int both = Math.max(h, a);
        return new int[]{both, both};
    }

    /**
     * One board's names as last chosen, chosen again only when what they depend on changes: the board (any key: its look),
     * the words' size, the rooms (its size and width), whether it is a row a club, and the names and codes. home and away are
     * what to draw.
     */
    public static final class Fit {
        public String home = "", away = "";
        private Object key;
        private float size = -1f, homeRoom = -1f, awayRoom = -1f;
        private boolean rows, made;
        private String hf, hn, hs, hc, af, an, as, ac;

        /**
         * The names to draw (home, away) for a board: key its look, size its words' size, the rooms each name has, rows a row
         * a club; each side's full name, the board's name for it, its short name and its code.
         * Measured (m, at size) only when one of these is not as last time; true when it was chosen again.
         */
        public boolean choose(Object key, float size, float homeRoom, float awayRoom, boolean rows,
                String homeFull, String homeName, String homeShort, String homeCode,
                String awayFull, String awayName, String awayShort, String awayCode, Measure m) {
            if (made && key == this.key && size == this.size && homeRoom == this.homeRoom && awayRoom == this.awayRoom
                    && rows == this.rows && same(hf, homeFull) && same(hn, homeName) && same(hs, homeShort)
                    && same(hc, homeCode) && same(af, awayFull) && same(an, awayName) && same(as, awayShort) && same(ac, awayCode)) {
                return false;
            }
            this.key = key;
            this.size = size;
            this.homeRoom = homeRoom;
            this.awayRoom = awayRoom;
            this.rows = rows;
            hf = homeFull; hn = homeName; hs = homeShort; hc = homeCode;
            af = awayFull; an = awayName; as = awayShort; ac = awayCode;
            made = true;
            String[] hf3 = forms(homeFull, homeName, homeShort, homeCode, m), af3 = forms(awayFull, awayName, awayShort, awayCode, m);
            int[] at = pick(hf3, af3, homeRoom, awayRoom, rows, m);
            home = hf3[at[0]];
            away = af3[at[1]];
            return true;
        }

        private static boolean same(String a, String b) {
            return a == null ? b == null : a.equals(b);
        }
    }
}
