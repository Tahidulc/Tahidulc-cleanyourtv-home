package com.gathin.broadcast;

/**
 * Where the scoreboard's notifications show, as Homefield TV and the phone both have it (each in its board settings, the
 * same three settings synced between them): popping out of the board as they always have (the default, OUT), or popping
 * up on the screen (SCREEN) as the board's own pop-out strip, exactly what slides out of the board in its look, detached
 * and standing apart from it: round at both ends, half as big again unless the family chose the board's size or twice
 * (SIZES), a goal and full time saying both crests round the score as another game's do. Every kind of notification goes
 * the same way: goals, cards, substitutions, kick-off, half and full time, the minutes added, VAR and the rest (the
 * line-ups keep their own bar). No big centre pop-up.
 *
 * <p>Where a pop-up goes follows the board's place on its own: with the board in the top half, the lower-third centre
 * unless the family chose under the board (a gap between) or the corner opposite; with it in the bottom half, above the
 * board (a gap between) unless they chose a banner at the top centre or the corner opposite. The two choices are kept
 * apart, one for a board at the top and one for a board at the bottom. Wherever it goes it stays in the 5 % safe area and
 * clear of the board.
 *
 * <p>It comes and goes flat (no glow, no blur): unfolding from its own edge over UNFOLD_MS as the board's pop-outs slide
 * out from under it (far end first), from the screen's edge a corner stands against, else from its left (crest) end
 * (unfoldsFromRight), with the board's swish; held HOLD_MS; folding back to that edge with the swish again. One at a time,
 * the next waiting its turn (the hosts' queues). On the lighter tiers a plain fade, nothing moving: in over IN_MS, out over
 * OUT_MS.
 *
 * <p>Pure: no Android here, so both apps and their tests share it.
 */
public final class PopUps {
    private PopUps() {}

    /** The setting's two choices: out of the board (as before, the default), or up on the screen. */
    public static final String OUT = "out", SCREEN = "screen";
    public static final String[] MODES = {OUT, SCREEN};

    /** Where a pop-up goes. A board at the top: LOWER_THIRD (the default), UNDER, CORNER; at the bottom: ABOVE (the default), BANNER, CORNER. */
    public static final String LOWER_THIRD = "lower_third", UNDER = "under", ABOVE = "above", BANNER = "banner", CORNER = "corner";
    /** Any corner the family picks (kept clear of the board: moved off it when the board stands there). */
    public static final String BOTTOM_LEFT = "bottom_left", BOTTOM_RIGHT = "bottom_right", TOP_LEFT = "top_left", TOP_RIGHT = "top_right";
    public static final String[] TOP = {LOWER_THIRD, UNDER, BOTTOM_LEFT, BOTTOM_RIGHT, TOP_LEFT, TOP_RIGHT, CORNER},
            BOTTOM = {ABOVE, BANNER, BOTTOM_LEFT, BOTTOM_RIGHT, TOP_LEFT, TOP_RIGHT, CORNER};

    /** The settings' names as the family's devices sync them (SYNC.md), each a string. */
    public static final String SYNC_MODE = "board.notify", SYNC_TOP = "board.notify.top", SYNC_BOTTOM = "board.notify.bottom";
    /** The keys both apps keep them under, in their scoreboard's preferences. */
    public static final String KEY_MODE = "notify", KEY_TOP = "notify_top", KEY_BOTTOM = "notify_bottom";
    /** How big a pop-up on screen is against the board's own strip (SIZES), synced as board.notify.size. */
    public static final String SYNC_SIZE = "board.notify.size", KEY_SIZE = "notify_size";
    /** The sizes: the board's own strip's, half as big again (the default), twice. */
    public static final String SIZE_BOARD = "1", SIZE_HALF = "1.5", SIZE_TWICE = "2";
    public static final String[] SIZES = {SIZE_BOARD, SIZE_HALF, SIZE_TWICE};
    /** Unfolding from its edge, and folding back, in ms: as the board's pop-outs slide out from under it. */
    public static final long UNFOLD_MS = 420L;
    /** VAR's explanation under its strip: on screen a second for every four of its words longer, 3 to 10 s more. */
    public static final long READ_MIN_MS = 3_000L, READ_MAX_MS = 10_000L, READ_PER_WORD_MS = 250L;

    /** In, held, out, in ms. */
    public static final long IN_MS = 300L, HOLD_MS = 6_000L, OUT_MS = 250L;
    /** The safe area's margin, a share of the screen's width and height. */
    public static final float SAFE = 0.05f;
    /** How far it slides as it comes in, a share of its own height (about 26 px for a 1080p pop-up). */
    public static final float SLIDE = 0.55f;

    /**
     * The look of a pop-up on screen (synced as board.notify.look): Broadcast (BroadcastPop: the competition's colours, the
     * frosted tile opening into its panel; the default) or the board's own strip in its look, as before (Match my
     * scoreboard). The line-ups keep their own design either way.
     */
    public static final String LOOK_BROADCAST = "broadcast", LOOK_BOARD = "board";
    public static final String[] LOOKS = {LOOK_BROADCAST, LOOK_BOARD};
    public static final String SYNC_LOOK = "board.notify.look", KEY_LOOK = "notify_look";

    /** Pure: the look as kept (anything else, or nothing: Broadcast). */
    public static String look(String kept) {
        return LOOK_BOARD.equals(kept) ? LOOK_BOARD : LOOK_BROADCAST;
    }

    /** Pure: whether the pop-ups on screen are drawn in the broadcast look. */
    public static boolean broadcast(String kept) {
        return LOOK_BROADCAST.equals(look(kept));
    }

    /** Pure: a look in words. */
    public static String lookWords(String kept) {
        return LOOK_BOARD.equals(look(kept)) ? "Match my scoreboard" : "Broadcast";
    }

    /** Pure: the setting as kept (anything else, or nothing: out of the board, as before). */
    public static String mode(String kept) {
        return SCREEN.equals(kept) ? SCREEN : OUT;
    }

    /** Pure: whether the notifications pop up on the screen. */
    public static boolean onScreen(String kept) {
        return SCREEN.equals(kept);
    }

    /** Pure: the places for a board at the top (true) or the bottom. */
    public static String[] places(boolean boardTop) {
        return boardTop ? TOP : BOTTOM;
    }

    /** Pure: the place unless chosen: the lower-third centre under a board at the top, above a board at the bottom. */
    public static String byDefault(boolean boardTop) {
        return boardTop ? LOWER_THIRD : ABOVE;
    }

    /** Pure: a place as kept, for a board at the top or the bottom (one that isn't among that board's: its default). */
    public static String place(String kept, boolean boardTop) {
        for (String p : places(boardTop)) if (p.equals(kept)) return p;
        return byDefault(boardTop);
    }

    /** Pure: the choice step away from now among all (1 the next, -1 the one before), round them. */
    public static String step(String[] all, String now, int step) {
        int at = 0;
        for (int i = 0; i < all.length; i++) if (all[i].equals(now)) at = i;
        int n = all.length;
        return all[((at + step) % n + n) % n];
    }

    /** Pure: the setting in words. */
    public static String modeWords(String mode) {
        return SCREEN.equals(mode) ? "Pop up on screen" : "Pop out of the board";
    }

    /** Pure: the size as kept (anything else, or nothing: half as big again). */
    public static String size(String kept) {
        for (String z : SIZES) if (z.equals(kept)) return z;
        return SIZE_HALF;
    }

    /** Pure: how many times the board's own strip a pop-up on screen is drawn, for a size as kept. */
    public static float scale(String kept) {
        switch (size(kept)) {
            case SIZE_BOARD: return 1f;
            case SIZE_TWICE: return 2f;
            default: return 1.5f;
        }
    }

    /** Pure: a size in words. */
    public static String sizeWords(String kept) {
        switch (size(kept)) {
            case SIZE_BOARD: return "Board size";
            case SIZE_TWICE: return "2\u00d7";
            default: return "1.5\u00d7";
        }
    }

    /**
     * Pure: whether a pop-up pw wide at x, at its place (as kept, for a board at the top or the bottom), unfolds from its
     * right edge (else its left): a corner from the screen's edge it stands against, the lower-third centre and the banner
     * from their left (crest) end, under, above and the opposite corner from the side of the screen they are on.
     */
    public static boolean unfoldsFromRight(String kept, boolean boardTop, int x, int pw, int sw) {
        switch (place(kept, boardTop)) {
            case LOWER_THIRD:
            case BANNER:
            case BOTTOM_LEFT:
            case TOP_LEFT:
                return false;
            case BOTTOM_RIGHT:
            case TOP_RIGHT:
                return true;
            default:
                return x + pw / 2f > sw / 2f;
        }
    }

    /** The level of a pop-up's own sounds under the programme (its commentary): about -12 dB, as Homefield TV's pop-ups. */
    public static final float LEVEL = 0.25f;

    /** Pure: the gain that plays a pop-up's swish at LEVEL with every board sound scaled by level (Sfx.level). */
    public static float gain(float level) {
        return level <= 0f ? 0f : Math.min(1f, LEVEL / level);
    }

    /** Pure: how much longer an explanation of these words stays on screen: a second for every four, 3 to 10 s. */
    public static long reading(String words) {
        int n = 0;
        boolean in = false;
        if (words != null) {
            for (int i = 0; i < words.length(); i++) {
                boolean w = !Character.isWhitespace(words.charAt(i));
                if (w && !in) n++;
                in = w;
            }
        }
        return Math.max(READ_MIN_MS, Math.min(READ_MAX_MS, n * READ_PER_WORD_MS));
    }

    /** Pure: a place in words. */
    public static String placeWords(String place) {
        switch (place == null ? "" : place) {
            case LOWER_THIRD: return "Lower-third centre";
            case UNDER: return "Under the board";
            case ABOVE: return "Above the board";
            case BANNER: return "Top-centre banner";
            case CORNER: return "Opposite corner";
            case BOTTOM_LEFT: return "Bottom-left corner";
            case BOTTOM_RIGHT: return "Bottom-right corner";
            case TOP_LEFT: return "Top-left corner";
            case TOP_RIGHT: return "Top-right corner";
            default: return "";
        }
    }

    /** Pure: whether a board top..top + height stands in the top half of a screen sh high. */
    public static boolean boardAtTop(int top, int height, int sh) {
        return top + height / 2f < sh / 2f;
    }

    /** Pure: the gap between the board and a pop-up ph high beside it. */
    public static int gap(int ph, int sh) {
        return Math.max(Math.round(ph * 0.35f), Math.round(sh * 0.012f));
    }

    /**
     * Pure: where a pop-up pw x ph goes, {left, top}, on a screen sw x sh with the board at (bl, bt), bw x bh: at its place
     * (as kept; for where the board is), inside the 5 % safe area, never over the board (nor within a gap of it).
     */
    public static int[] at(String kept, int sw, int sh, int bl, int bt, int bw, int bh, int pw, int ph) {
        boolean top = boardAtTop(bt, bh, sh), boardLeft = bl + bw / 2f < sw / 2f;
        String place = place(kept, top);
        int mx = Math.round(sw * SAFE), my = Math.round(sh * SAFE), g = gap(ph, sh);
        int x, y;
        switch (place) {
            case UNDER:
                x = boardLeft ? bl : bl + bw - pw;
                y = bt + bh + g;
                break;
            case ABOVE:
                x = boardLeft ? bl : bl + bw - pw;
                y = bt - g - ph;
                break;
            case BANNER:
                x = (sw - pw) / 2;
                y = my;
                break;
            case CORNER:
                // The corner across from the board: the other side, the other half.
                x = boardLeft ? sw - mx - pw : mx;
                y = top ? sh - my - ph : my;
                break;
            case BOTTOM_LEFT: x = mx; y = sh - my - ph; break;
            case BOTTOM_RIGHT: x = sw - mx - pw; y = sh - my - ph; break;
            case TOP_LEFT: x = mx; y = my; break;
            case TOP_RIGHT: x = sw - mx - pw; y = my; break;
            case LOWER_THIRD:
            default:
                x = (sw - pw) / 2;
                y = sh - my - ph;
                break;
        }
        x = pw >= sw - 2 * mx ? (sw - pw) / 2 : Math.max(mx, Math.min(sw - mx - pw, x));
        y = ph >= sh - 2 * my ? (sh - ph) / 2 : Math.max(my, Math.min(sh - my - ph, y));
        // Never over the board: moved off it, away from it in its own direction (down from a board at the top, up from one
        // at the bottom).
        if (overlaps(x, y, pw, ph, bl - g, bt - g, bw + 2 * g, bh + 2 * g)) y = top ? bt + bh + g : bt - g - ph;
        return new int[]{x, y};
    }

    /** Pure: whether two boxes (left, top, width, height) overlap. */
    public static boolean overlaps(int ax, int ay, int aw, int ah, int bx, int by, int bw, int bh) {
        return ax < bx + bw && bx < ax + aw && ay < by + bh && by < ay + ah;
    }

    /** Pure: whether a pop-up at top, ph high, slides up as it comes (in the lower half), else down (in the upper half). */
    public static boolean slidesUp(int top, int ph, int sh) {
        return top + ph / 2f >= sh / 2f;
    }

    /** Pure: how far it slides in, px, for a pop-up ph high. */
    public static float slide(int ph) {
        return Math.max(4f, ph * SLIDE);
    }

    /** Pure: coming in, t of 1 (0 to 1): {alpha, offset px} for a pop-up ph high, sliding up or down; plain: a fade alone. */
    public static float[] in(float t, int ph, boolean up, boolean plain, float[] out) {
        float k = Math.max(0f, Math.min(1f, t)), u = 1f - k, e = 1f - u * u * u;
        out[0] = e;
        out[1] = plain ? 0f : (1f - e) * slide(ph) * (up ? 1f : -1f);
        return out;
    }

    /** Pure: going, t of 1 (0 to 1): its alpha, fading where it is. */
    public static float going(float t) {
        return 1f - Math.max(0f, Math.min(1f, t));
    }

    /** Pure: how long a pop-up is held once it is in (at least HOLD_MS; longer for one whose pages need it). */
    public static long hold(long needed) {
        return Math.max(HOLD_MS, needed);
    }
}
