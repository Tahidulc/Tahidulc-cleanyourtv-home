package com.gathin.broadcast;

/**
 * The stacked boards' layout, pure (no Android): a competition header across the top, a row a club under it (a crest
 * section on the left, the club's code, a thin vertical rule, the score in its own column on the right), and the clock in
 * a tab docked under the rows at the bottom left. Holographic Cyber Glass draws it (CyberGlass). Every measure comes from
 * the board's own width and height as drawn (the menu's Height and Width each change one of them), never a fixed pixel:
 * the header, rows and tab share the height, the crest and score columns are shares of a row (never more than a share of
 * the width), the words are sized from their row and set smaller to fit their room (fit), never cut or wrapped.
 */
public final class StackedBoard {
    private StackedBoard() {}

    /** How many rows high the board is drawn at its standard size (its box: the header, two rows, the clock's tab). */
    public static final float TALL = 2.6f;
    /** The header's, each club row's and the clock tab's share of the panel's height (1 between them). */
    public static final float HEAD = 0.25f, ROW = 0.285f, TAB = 0.18f;
    /** The crest section and the score column as shares of a row's height, and the most of the width either may take. */
    public static final float CREST = 1.25f, SCORE = 1.2f, MOST = 0.32f;
    /** The words' sizes as shares of their part's height: the code and score of a row, the header's name, the clock. */
    public static final float CODE_SIZE = 0.5f, SCORE_SIZE = 0.72f, HEAD_SIZE = 0.46f, CLOCK_SIZE = 0.56f, LOGO = 0.66f;
    /** The smallest a word is ever set to fit (a share of its own size): below it, it is let run to its room's edge. */
    public static final float MIN_FIT = 0.35f;

    /** Where the parts of a board w x h go, in its own pixels. */
    public static final class Geo {
        /** The panel's outer box (the tab's foot is its bottom), inside the room kept for a look's shadow. */
        public float l, t, r, b;
        /** The header's foot, the first row's foot, the second row's foot (the panel's, where the tab hangs from). */
        public float headB, row1B, row2B;
        public float headH, rowH, tabH;
        /** The crest section's right edge, the vertical rule's x, the code's room from codeL to codeR, the score's middle. */
        public float crestR, ruleX, codeL, codeR, scoreCx;
        /** The room round words, the corners' radius, a hairline's width. */
        public float pad, radius, hair;
        /** The words' sizes before fitting: the code, the score, the header's name, the clock; the logo's height. */
        public float codeSize, scoreSize, headSize, clockSize, logoH;
        /** The most the clock's tab may be wide. */
        public float tabMost;

        /** A club row's top and foot (side 1 home, 2 away). */
        public float rowTop(int side) {
            return side == 1 ? headB : row1B;
        }

        public float rowFoot(int side) {
            return side == 1 ? row1B : row2B;
        }
    }

    /**
     * Pure: the layout of a board w x h. edge: the room either side and under it kept for its shadow (a share of h; 0 for
     * none); round: its corners' radius as a share of h.
     */
    public static Geo geo(float w, float h, float edge, float round) {
        Geo g = new Geo();
        float e = Math.max(0f, h * edge);
        g.l = e;
        g.r = Math.max(e + 1f, w - e);
        g.t = e * 0.4f;
        g.b = Math.max(g.t + 1f, h - e * 1.4f);
        float ph = g.b - g.t, pw = g.r - g.l;
        g.headH = ph * HEAD;
        g.rowH = ph * ROW;
        g.tabH = ph - g.headH - g.rowH * 2f;
        g.headB = g.t + g.headH;
        g.row1B = g.headB + g.rowH;
        g.row2B = g.row1B + g.rowH;
        g.pad = Math.min(g.rowH * 0.18f, pw * 0.03f);
        g.crestR = g.l + Math.min(g.rowH * CREST, pw * MOST);
        float score = Math.min(g.rowH * SCORE, pw * MOST * 0.9f);
        g.ruleX = g.r - score;
        g.scoreCx = (g.ruleX + g.r) / 2f;
        g.codeL = g.crestR + g.pad;
        g.codeR = Math.max(g.codeL, g.ruleX - g.pad);
        g.radius = h * round;
        g.hair = Math.max(1f, h * 0.008f);
        g.codeSize = g.rowH * CODE_SIZE;
        g.scoreSize = g.rowH * SCORE_SIZE;
        g.headSize = g.headH * HEAD_SIZE;
        g.clockSize = g.tabH * CLOCK_SIZE;
        g.logoH = Math.min(g.headH * LOGO, pw * 0.11f);
        g.tabMost = pw * 0.75f;
        return g;
    }

    /**
     * Pure: the size words wide at size are set at to fit room: their own where they fit, else smaller in proportion, never
     * under MIN_FIT of it.
     */
    public static float fit(float size, float wide, float room) {
        if (wide <= 0f || room <= 0f || wide <= room) return size;
        return size * Math.max(MIN_FIT, room / wide);
    }

    /**
     * Pure: its width for a height h (its edge's room as geo has it), from its words' widths at size 1 (em: a width over its
     * size): the widest of the codes (never under three wide letters), and the competition's name in the header. The rows'
     * need, widened for the header's name up to half as much again (a longer name is set smaller: fit). A clock's tick, a
     * goal or a red card never changes it.
     */
    public static float natural(float h, float edge, float codeEm, float nameEm) {
        Geo g = geo(1000f, h, edge, 0f);
        float e = Math.max(0f, h * edge);
        float rows = g.rowH * CREST + g.pad + codeEm * g.codeSize + g.pad * 2f + g.rowH * SCORE;
        float head = g.headH * 0.3f + g.logoH * 1.25f + g.headH * 0.3f + nameEm * g.headSize + g.headH * 0.45f;
        return 2f * e + Math.max(rows, Math.min(head, rows * 1.5f));
    }

    /** The deep blue-black a kit's colour is taken toward until white reads on it (glassTint). */
    public static final int DEEP = 0xFF0A0E1A;
    /** The contrast white's large heavy words need on a row's glass (WCAG's 3 to 1 for large bold text). */
    public static final float LARGE = 3f;

    /**
     * Pure: a row's glass colour from its kit's body: the kit's own colour (a red side's crimson, a light blue side's sky
     * blue), taken toward the deep blue-black only as far as white's large heavy words need to read on it at 3 to 1 (a white kit a
     * silver-grey glass, a yellow one an amber); opaque.
     */
    public static int glassTint(int body) {
        int c = 0xFF000000 | body;
        for (int i = 1; i <= 20 && BoardColours.contrast(0xFFFFFFFF, c) < LARGE; i++) {
            c = BoardColours.mix(0xFF000000 | body, DEEP, i * 0.05f);
        }
        return c;
    }

    /** Pure: the clock tab's width for words content wide (its room either side), at least the crest section's, at most tabMost. */
    public static float tabWidth(Geo g, float content) {
        return Math.max(g.crestR - g.l, Math.min(g.tabMost, content + g.tabH * 0.7f));
    }

    /**
     * Pure: words' colour on a ground: white where it reads at min (white first, as the broadcasts set their words), else
     * the near-black where that does, else pure black (a middling grey's: white or black always reads at 4.5 to 1).
     */
    public static int inkOn(int ground, double min) {
        int g = 0xFF000000 | ground;
        double w = BoardColours.contrast(TextInk.WHITE, g), k = BoardColours.contrast(TextInk.NEAR_BLACK, g);
        if (w >= min) return TextInk.WHITE;
        if (k >= min) return TextInk.NEAR_BLACK;
        // a middling grey: pure black (one of white and black always reads at 4.5 to 1)
        return BoardColours.contrast(0xFF000000, g) >= w ? 0xFF000000 : TextInk.WHITE;
    }

    /**
     * Pure: the header's ground for a competition's colour (KitBoards.skyColour: the Premier League's Sky blue, the others
     * their own): the colour itself, taken toward black only as far as its white name and icon need to read on it at 4.5 to
     * 1 (LaLiga's coral a deeper red, a light colour a darker one of its hue); opaque.
     */
    public static int headGround(int colour) {
        int base = 0xFF000000 | colour, c = base;
        for (int i = 1; i <= 20 && BoardColours.contrast(TextInk.WHITE, c) < TextInk.MIN; i++) c = BoardColours.mix(base, 0xFF000000, i * 0.05f);
        return c;
    }
}
