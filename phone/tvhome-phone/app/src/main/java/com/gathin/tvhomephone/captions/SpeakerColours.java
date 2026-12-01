package com.gathin.tvhomephone.captions;

/** The colours broadcast subtitles give each speaker: white, yellow, cyan, green; in that order, by who spoke first. */
public final class SpeakerColours {
    private SpeakerColours() {}

    public static final int WHITE = 0xFFFFFFFF, YELLOW = 0xFFFFE14D, CYAN = 0xFF5CE6FF, GREEN = 0xFF7CFF6B;
    private static final int[] WHITE_FIRST = {WHITE, YELLOW, CYAN, GREEN};
    private static final int[] YELLOW_FIRST = {YELLOW, WHITE, CYAN, GREEN};

    /** The colour of speaker 0, 1, 2…; where the family's look is yellow, theirs comes first and white takes yellow's place. */
    public static int colour(int speaker, boolean yellowLook) {
        int[] p = yellowLook ? YELLOW_FIRST : WHITE_FIRST;
        return p[Math.floorMod(speaker, p.length)];
    }
}
