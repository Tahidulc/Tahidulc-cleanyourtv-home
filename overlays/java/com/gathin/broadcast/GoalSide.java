package com.gathin.broadcast;

import android.graphics.RectF;

/**
 * Where a goal's strip (the new animations', the GOAL band) comes out of and goes back into: the scoring team's side. Tiles
 * (a home goal's from behind the left tile, an away goal's from behind the right one), another board the scoring crest
 * where the look has drawn one, else the scorers' end of the strip's own area. Pure but for the tiles' places.
 */
public final class GoalSide {
    private GoalSide() { }

    /**
     * The strip's area {left, right} on a board: the room it spans, starting where the scorers' side is (a home goal's strip
     * from its left end towards the right, an away goal's from its right end towards the left).
     * boardW and rowH are the board's drawing width and its row's height, xOff where it starts on the canvas, crest the
     * scoring crest's box as the look drew it (null or empty: none known), areaL and areaR the room the animation was
     * given (a whole board, or a part of it).
     */
    public static float[] area(CompBug comp, CompBug.Kind kind, CompBug.Data d, int side, float boardW, float rowH, float xOff,
            RectF crest, float areaL, float areaR) {
        boolean home = side != 2;
        if (kind == CompBug.Kind.TILES && comp != null && d != null && rowH > 0) {
            // from behind the scoring tile: the strip's end tucked a little under it, the tile drawn over it
            float[] e = comp.tileEdges(d, boardW, rowH * CompBug.Kind.TILES.tall);
            float tuck = e[4] * 0.2f;
            return home ? new float[]{Math.max(areaL, xOff + e[1] - tuck), areaR} : new float[]{areaL, Math.min(areaR, xOff + e[2] + tuck)};
        }
        if (crest != null && !crest.isEmpty()) {
            float from = home ? Math.max(areaL, xOff + crest.right) : Math.min(areaR, xOff + crest.left);
            // only where the room left is worth it (a strip as wide as the board is high, at least)
            if (home ? areaR - from >= rowH * 2f : from - areaL >= rowH * 2f) return home ? new float[]{from, areaR} : new float[]{areaL, from};
        }
        return new float[]{areaL, areaR};
    }

    /**
     * The scoring tile's catch pulse t ms into a goal of a set (0 to 1 to 0 over the last 200 ms before the strip has gone back
     * in): the new animations' (their TOTAL_MS), the GOAL band's and the sequence's band's (bandEnd); 0 for the others.
     */
    public static float pulse(int set, long t, long bandEnd) {
        if (set == BoardFx.GOAL_REVEAL) return GoalReveal.catchPulse(t, GoalReveal.TOTAL_MS);
        if (set == BoardFx.GOAL_BAND || set == BoardFx.GOAL_SEQUENCE) return GoalReveal.catchPulse(t, bandEnd);
        return 0f;
    }
}
