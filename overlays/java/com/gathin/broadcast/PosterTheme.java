package com.gathin.broadcast;

/**
 * The poster engine's looks, the same on the TV and the phone, and in the poster worker (poster-worker/CONTRACT.md): the
 * names are what the worker's manifest uses, so they never change. Each look has its shape (4:5 posters, a 2:3 face-off,
 * the 21:9 banner and the 16:9 goal alert), how many players each side shows, and where they stand: the artwork behind
 * (a plate from the worker, else one the app draws) keeps those places clear, and the app puts the real photos and all the
 * words on top. No look ever has a generated person in it.
 *
 * <p>Places are fractions of the poster, {left, top, right, bottom}, side A (the home side, or the first named) then
 * side B, the lead player first.
 */
public enum PosterTheme {
    SPLIT_PANEL_CHIAROSCURO("Split panels", 4, 5, 2,
            new float[][]{{0.00f, 0.04f, 0.20f, 0.70f}, {0.20f, 0.04f, 0.40f, 0.70f}},
            new float[][]{{0.60f, 0.04f, 0.80f, 0.70f}, {0.80f, 0.04f, 1.00f, 0.70f}}),
    SPLIT_GRUNGE_PROFILE("Grunge profiles", 4, 5, 1,
            new float[][]{{0.00f, 0.04f, 0.50f, 0.78f}},
            new float[][]{{0.50f, 0.04f, 1.00f, 0.78f}}),
    MONOCHROME_FACEOFF("Monochrome face-off", 2, 3, 2,
            new float[][]{{-0.08f, 0.06f, 0.46f, 0.70f}, {0.20f, 0.10f, 0.44f, 0.52f}},
            new float[][]{{0.54f, 0.06f, 1.08f, 0.70f}, {0.56f, 0.10f, 0.80f, 0.52f}}),
    EDITORIAL_CHESTERFIELD("Studio sofa", 4, 5, 1,
            new float[][]{{0.06f, 0.30f, 0.48f, 0.86f}},
            new float[][]{{0.52f, 0.30f, 0.94f, 0.86f}}),
    WPAP_POP_ART("Pop art", 4, 5, 4,
            new float[][]{{0.00f, 0.16f, 0.40f, 0.40f}, {0.00f, 0.30f, 0.40f, 0.54f}, {0.00f, 0.44f, 0.40f, 0.68f},
                    {0.00f, 0.58f, 0.40f, 0.84f}},
            new float[][]{{0.60f, 0.16f, 1.00f, 0.40f}, {0.60f, 0.30f, 1.00f, 0.54f}, {0.60f, 0.44f, 1.00f, 0.68f},
                    {0.60f, 0.58f, 1.00f, 0.84f}}),
    BROADCAST_CHEVRON("Chevron glow", 4, 5, 1,
            new float[][]{{0.00f, 0.06f, 0.50f, 0.70f}},
            new float[][]{{0.50f, 0.06f, 1.00f, 0.70f}}),
    NEON_ENERGY_BEAM("Neon beam", 4, 5, 1,
            new float[][]{{0.02f, 0.12f, 0.50f, 0.78f}},
            new float[][]{{0.50f, 0.12f, 0.98f, 0.78f}}),
    BOKEH_TIERED_COLLAGE("Bokeh layers", 4, 5, 3,
            new float[][]{{0.00f, 0.30f, 0.48f, 0.78f}, {0.06f, 0.16f, 0.38f, 0.50f}, {0.16f, 0.04f, 0.42f, 0.36f}},
            new float[][]{{0.52f, 0.30f, 1.00f, 0.78f}, {0.62f, 0.16f, 0.94f, 0.50f}, {0.58f, 0.04f, 0.84f, 0.36f}}),
    DIAGONAL_SIX_SLICE("Six slices", 4, 5, 3,
            new float[][]{{-0.04f, 0.04f, 0.21f, 0.82f}, {0.13f, 0.04f, 0.38f, 0.82f}, {0.30f, 0.04f, 0.55f, 0.82f}},
            new float[][]{{0.45f, 0.04f, 0.70f, 0.82f}, {0.62f, 0.04f, 0.87f, 0.82f}, {0.79f, 0.04f, 1.04f, 0.82f}}),
    ARENA_SPOTLIGHT_DUEL("Arena spotlights", 4, 5, 1,
            new float[][]{{0.04f, 0.15f, 0.50f, 0.82f}},
            new float[][]{{0.50f, 0.15f, 0.96f, 0.82f}}),
    /** The matchday glow: two big portraits facing in, red and blue glow over a dark ground, crests stacked between. */
    MATCHDAY_GLOW_SPLIT("Matchday glow", 4, 5, 1,
            new float[][]{{-0.02f, 0.30f, 0.54f, 1.00f}},
            new float[][]{{0.46f, 0.30f, 1.02f, 1.00f}}),
    SCOREBOARD_DIAGONAL_BANNER("Diagonal banner", 21, 9, 1,
            new float[][]{{0.12f, 0.00f, 0.34f, 1.00f}},
            new float[][]{{0.66f, 0.00f, 0.88f, 1.00f}}),
    /** The goal alert: six players from six different clubs in the competition, one each, not two sides. */
    SCOREBOARD_TROPHY_GOAL_POPUP("Trophy goal", 16, 9, 0,
            new float[][]{{0.50f, 0.52f, 0.66f, 1.00f}, {0.58f, 0.44f, 0.74f, 0.96f}, {0.66f, 0.40f, 0.82f, 0.92f},
                    {0.74f, 0.42f, 0.90f, 0.94f}, {0.82f, 0.46f, 0.98f, 1.00f}, {0.66f, 0.60f, 0.86f, 1.00f}},
            new float[0][]);

    /** The name the menus show. */
    public final String label;
    /** The shape, width to height. */
    public final int aspectW, aspectH;
    /** How many players each side shows (0 for the goal alert's cluster of six). */
    public final int perSide;
    private final float[][] slotsA, slotsB;

    PosterTheme(String label, int aspectW, int aspectH, int perSide, float[][] slotsA, float[][] slotsB) {
        this.label = label;
        this.aspectW = aspectW;
        this.aspectH = aspectH;
        this.perSide = perSide;
        this.slotsA = slotsA;
        this.slotsB = slotsB;
    }

    /** The eleven poster looks (the two scoreboard plates are the live pop-ups', not posters). */
    public static final PosterTheme[] POSTERS = {
            SPLIT_PANEL_CHIAROSCURO, SPLIT_GRUNGE_PROFILE, MONOCHROME_FACEOFF, EDITORIAL_CHESTERFIELD, WPAP_POP_ART,
            BROADCAST_CHEVRON, NEON_ENERGY_BEAM, BOKEH_TIERED_COLLAGE, DIAGONAL_SIX_SLICE, ARENA_SPOTLIGHT_DUEL,
            MATCHDAY_GLOW_SPLIT};

    /** Players in the goal alert's cluster: six clubs, one player each. */
    public static final int CLUSTER = 6;

    /** True for the eleven poster looks. */
    public boolean poster() {
        return this != SCOREBOARD_DIAGONAL_BANNER && this != SCOREBOARD_TROPHY_GOAL_POPUP;
    }

    /** How many players the look shows in all. */
    public int players() {
        return this == SCOREBOARD_TROPHY_GOAL_POPUP ? CLUSTER : perSide * 2;
    }

    /** Height for a width, in the look's shape. */
    public int heightFor(int width) {
        return Math.round(width * (float) aspectH / aspectW);
    }

    /** Pure: where side A's (0) or side B's (1) player i stands, {left, top, right, bottom} as fractions; null if none. */
    public float[] slot(int side, int i) {
        float[][] s = side == 0 ? slotsA : slotsB;
        return i >= 0 && i < s.length ? s[i].clone() : null;
    }

    /** Pure: the look for a wire name ("NEON_ENERGY_BEAM"), or null for none or an unknown one (a newer worker's). */
    public static PosterTheme of(String name) {
        if (name == null || name.isEmpty()) return null;
        for (PosterTheme t : values()) if (t.name().equals(name)) return t;
        return null;
    }
}
