package com.gathin.broadcast;

/**
 * The stacked boards (StackedBoard's layout), one a look: who draws each (StackedPainter), and the colours their pop-ups,
 * line-ups and full-time page take from them (KitBoards.strip, LowerThird, LineupsBar, FullTimeSkin). Holographic Cyber
 * Glass keeps its own skins there; the others take theirs from Pop.
 */
final class StackedLooks {
    private StackedLooks() {
    }

    /** The painter of a stacked board's look. */
    static StackedPainter painter(CompBug c, CompBug.Kind k) {
        if (k == null) return new CyberGlass(c);
        switch (k) {
            case SWISS: return new SwissBoard(c);
            case SKY_STUDIO: return new SkyStudioBoard(c);
            case TNT_PRIME: return new TntBoard(c);
            case LIQUID_GLASS: return new LiquidGlassBoard(c);
            case BROADCAST_SATIN: return new SatinBoard(c);
            case CYBER_GLASS: default: return new CyberGlass(c);
        }
    }

    /**
     * A look's colours off the board: its key and name, its face ("Outfit", "Inter"), its ground's top and foot (dark, opaque),
     * its corners' radius (px at 1080p), its dim words' colour, its gloss.
     */
    static final class Pop {
        final String key, name, font;
        final int top, foot, dim;
        final float radius, gloss;

        Pop(String key, String name, String font, int top, int foot, int dim, float radius, float gloss) {
            this.key = key;
            this.name = name;
            this.font = font;
            this.top = top;
            this.foot = foot;
            this.dim = dim;
            this.radius = radius;
            this.gloss = gloss;
        }
    }

    /** Pure: a stacked look's colours off the board (Holographic Cyber Glass's for any other). */
    static Pop pop(CompBug.Kind k) {
        if (k == null) k = CompBug.Kind.CYBER_GLASS;
        switch (k) {
            case SWISS:
                return new Pop("swiss", k.label, "Inter", SwissBoard.CHARCOAL, SwissBoard.CHARCOAL, 0xFFB9BDC5, 3f, 0f);
            case SKY_STUDIO:
                return new Pop("sky_studio", k.label, "Outfit", SkyStudioBoard.NAVY, SkyStudioBoard.NAVY, 0xFFB9C3D6, 5f, 0.1f);
            case TNT_PRIME:
                return new Pop("tnt_prime", k.label, "Outfit", TntBoard.GRAPHITE_FOOT, TntBoard.OBSIDIAN, 0xFFB5B9C1, 4f, 0f);
            case LIQUID_GLASS:
                return new Pop("liquid_glass", k.label, "Outfit", LiquidGlassBoard.BASE_TOP, LiquidGlassBoard.BASE_FOOT, 0xFFC3CAD6, 18f, 0.2f);
            case BROADCAST_SATIN:
                return new Pop("broadcast_satin", k.label, "Outfit", 0xFF16171A, SatinBoard.BLACK, 0xFFC9CED6, 4f, 0.12f);
            case CYBER_GLASS: default:
                return new Pop("cyber_glass", k.label, "Outfit", CyberGlass.BASE_TOP, CyberGlass.BASE_FOOT, 0xFFB8C6DA, 12f, 0.24f);
        }
    }

    /** Pure: a stacked look by its style's name (the apps' Style enums'), or null for any other. */
    static CompBug.Kind of(String style) {
        if (style == null) return null;
        for (CompBug.Kind k : CompBug.Kind.values()) if (KitBoards.stacked(k) && k.name().equalsIgnoreCase(style.trim())) return k;
        return null;
    }

    /** Pure: a stacked board's header colour for a competition: its colour as the Sky boards have it, deep enough for white. */
    static int head(CompBug.Kind watched, String slug, String name) {
        return StackedBoard.headGround(KitBoards.skyColour(watched, slug, name));
    }
}
