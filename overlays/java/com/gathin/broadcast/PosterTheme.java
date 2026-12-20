package com.gathin.broadcast;

import java.util.Locale;

/** The enum names are stable wire values shared by both board menus. */
public enum PosterTheme {
    SPLIT_PANEL_CHIAROSCURO("Five panels"),
    SPLIT_GRUNGE_PROFILE("Split grunge"),
    MONOCHROME_FACEOFF("Bronze face-off"),
    NEON_ENERGY_BEAM("Neon beam"),
    BOKEH_TIERED_COLLAGE("Bokeh collage"),
    DIAGONAL_SIX_SLICE("Six slices"),
    ARENA_SPOTLIGHT_DUEL("Arena duel"),
    EDITORIAL_CHESTERFIELD("Chesterfield"),
    STADIUM_RIVALRY("Stadium rivalry");

    public static final String ROTATE = "rotate_competition";
    private static final PosterTheme[] ALL = values();
    public final String label;
    PosterTheme(String label) { this.label = label; }

    static String[] choices() {
        String[] keys = new String[ALL.length + 4];
        keys[0] = ComingUp.COLLAGE;
        keys[1] = ComingUp.POSTER;
        keys[2] = ComingUp.COMPACT;
        keys[3] = ROTATE;
        for (int i = 0; i < ALL.length; i++) keys[4 + i] = ALL[i].name();
        return keys;
    }

    public static PosterTheme resolve(String key, String competition) {
        if (ROTATE.equals(key)) {
            String id = competition == null ? "" : competition.trim().toLowerCase(Locale.ROOT);
            return ALL[Math.floorMod(id.hashCode(), ALL.length)];
        }
        for (PosterTheme theme : ALL) if (theme.name().equals(key)) return theme;
        return null;
    }

    public static boolean active(String key) { return resolve(key, "") != null; }
    public float height() { return this == STADIUM_RIVALRY ? 1152f / 883f : this == MONOCHROME_FACEOFF ? 1.5f : 1.25f; }

    static String start(String sport, String comp) {
        String id = sport.toLowerCase(Locale.ROOT);
        if (id.equals("fight") && comp.toLowerCase(Locale.ROOT).matches(".*(ufc|mma).*")) return "MAIN CARD";
        switch (id) {
            case "football": case "soccer": case "rugby": return "KICK OFF";
            case "nba": case "basketball": return "TIP OFF";
            case "f1": case "motogp": case "motorsport": return "LIGHTS OUT";
            case "boxing": case "fight": return "RINGWALKS";
            case "mma": case "ufc": return "MAIN CARD";
            case "tennis": return "FIRST SERVE";
            case "nfl": return "KICKOFF";
            case "golf": return "TEE OFF";
            case "icehockey": case "ice hockey": case "nhl": case "hockey": return "PUCK DROP";
            default: return "LIVE START";
        }
    }
}
