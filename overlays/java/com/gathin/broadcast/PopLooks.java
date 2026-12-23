package com.gathin.broadcast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The pop-up looks (looks.html): fifteen more choices for the match moments' pop-up (the kick-off, after a goal, the
 * second half, full time) beside In my scoreboard's look (the strap) and Classic, the same values and words on Homefield
 * TV and the phone. Each is a lower third in a style of its own, named by what it looks like and what inspired it; none
 * carries a broadcaster's or league's logo or wordmark. A goal's opens on the score before it, the scoring side's
 * number ticking over with the look's flash, then the scorer, the minute and any assist. Each plays the classic pop-up's
 * sound for its moment as it comes in (SOUNDS).
 *
 * <p>The style is kept as it always was (popup_style: "strap", "classic", "off", now also "look_" and a look); the one
 * the family picks is also kept as a pick (KEY_PICK), the setting synced between the devices (SYNC), so a device only
 * changes when someone picks: nothing changes for anyone until then.
 *
 * <p>Pure: no Android here (org.json only), so both apps and their tests share it.
 */
public final class PopLooks {
    private PopLooks() {}

    /** The looks, in the menus' order (looks.js has the same list). */
    public static final String[] LOOKS = {"angled", "glossy", "silver", "blocks", "clean", "neon", "minimal", "chrome", "panels",
            "pills", "gold", "purple", "stars", "pattern", "mint"};
    /** Each look's words in the menus: what it looks like, then what inspired it. */
    private static final String[] WORDS = {"Angled yellow (BT Sport style)", "Glossy red (ESPN style)",
            "Blue and silver glass (Setanta style)", "Bold colour blocks (ITV tournament style)", "Clean and light (BBC style)",
            "Dark with neon pink (TNT Sports style)", "Dark minimal, blue accent (Prime Video style)",
            "Glossy bars, 3D crests (Sky Italia style)", "Bold flat panels (Bundesliga style)", "White on colour pills (LaLiga style)",
            "Black and gold (Canal+ style)", "Purple, angled crest cards (beIN style)", "Navy and stars (Champions League feed style)",
            "Bold pattern (World Cup feed style)", "Purple and green (Premier League feed style)"};

    /** A look's value as the pop-up style keeps it: "look_" and the look. */
    public static final String PREFIX = "look_";
    /** The other styles, as both apps keep them. */
    public static final String STRAP = "strap", CLASSIC = "classic", OFF = "off";
    /** The page that plays them. */
    public static final String PAGE = "looks";
    /**
     * Its sounds (sfx/), for now the classic pop-up's: the kick-off's, and the second half's for a goal, the second half
     * and full time, played as it comes in (looks-host.js: SOUND, one per moment, so another can be dropped in).
     */
    public static final String SOUND_KICKOFF = "popup-kickoff", SOUND_MOMENT = "popup-second";
    public static final String[] SOUNDS = {SOUND_KICKOFF, SOUND_MOMENT};
    /** The pop-up style picked, by the name the family's devices sync it under (SYNC.md), and the key it is kept under. */
    public static final String SYNC = "board.popup", KEY_PICK = "popup_pick";

    /**
     * Every style in the order OK and the arrows step through them: the strap, the classic, the fifteen looks, the two
     * live plates drawn in the app (LivePopUpPlates: the diagonal banner, the trophy goal alert), the card poster's looks
     * (PosterPops: the fixture poster, the eleven matchday looks, Auto), off.
     */
    public static String[] styles() {
        String[] posters = PosterPops.styles();
        String[] out = new String[LOOKS.length + 3 + LivePopUpPlates.STYLES.length + posters.length];
        out[0] = STRAP;
        out[1] = CLASSIC;
        int n = 2;
        for (String look : LOOKS) out[n++] = PREFIX + look;
        for (String plate : LivePopUpPlates.STYLES) out[n++] = plate;
        for (String poster : posters) out[n++] = poster;
        out[n] = OFF;
        return out;
    }

    /** Pure: whether a style is one of the card poster's looks (PosterPops), drawn in the app as the live plates are. */
    public static boolean isPoster(String style) {
        return PosterPops.isPoster(style);
    }

    /** Pure: the style of a look ("angled": "look_angled"). */
    public static String style(String look) {
        return PREFIX + look;
    }

    /** Pure: the look a style names ("look_angled": "angled"), or null for any other style (or one not known). */
    public static String lookOf(String style) {
        if (style == null || !style.startsWith(PREFIX)) return null;
        String l = style.substring(PREFIX.length());
        for (String k : LOOKS) if (k.equals(l)) return k;
        return null;
    }

    /** Pure: whether a style is one of the looks (played by looks.html). */
    public static boolean isLook(String style) {
        return lookOf(style) != null;
    }

    /** Pure: a style as kept, when it is one of styles(); else null. */
    public static String known(String kept) {
        if (kept == null) return null;
        for (String s : styles()) if (s.equals(kept)) return s;
        return null;
    }

    /** Pure: the style step away from now (1 the next, -1 the one before), round all of them. */
    public static String step(String now, int step) {
        String[] all = styles();
        int at = 0;
        for (int i = 0; i < all.length; i++) if (all[i].equals(now)) at = i;
        int n = all.length;
        return all[((at + step) % n + n) % n];
    }

    /** Pure: whether a style is one of the live plates (drawn in the app: LivePopUpPlates), not a page's. */
    public static boolean isPlate(String style) {
        return LivePopUpPlates.isPlate(style);
    }

    /** Pure: a look's words ("Angled yellow (BT Sport style)"), a live plate's or a poster's ("Studio sofa poster"); null for any other style. */
    public static String words(String style) {
        String plate = LivePopUpPlates.words(style);
        if (plate != null) return plate;
        String poster = PosterPops.words(style);
        if (poster != null) return poster;
        String l = lookOf(style);
        if (l == null) return null;
        for (int i = 0; i < LOOKS.length; i++) if (LOOKS[i].equals(l)) return WORDS[i];
        return null;
    }

    /** Pure: the score before a goal for side (1 home, 2 away) that made score; null when it cannot be told. */
    public static int[] before(int[] score, int side) {
        if (score == null || score.length != 2 || side != 1 && side != 2 || score[side - 1] <= 0) return null;
        int[] b = score.clone();
        b[side - 1]--;
        return b;
    }

    /**
     * A look's settings for looks.html from a moment's (BroadcastData.kickoff: the kind, the sides with their crests, the
     * competition's name, the score, a goal's scorer, minute and mark), into it and returned: the look, the side that
     * scored (1 home, 2 away; 0 not known: no tick) and the score before, the assist ("" or null when not known), lighter
     * motion and whether the app takes the bar back into its board at the close (handback). Its sound stays as the moment's
     * has it, as the classic pop-up's does.
     */
    public static JSONObject cfg(JSONObject o, String style, int side, String assist, boolean light, boolean handback)
            throws JSONException {
        String look = lookOf(style);
        o.put("look", look == null ? LOOKS[0] : look);
        boolean goal = "restart".equals(o.optString("kind"));
        JSONArray s = o.optJSONArray("score");
        int[] score = s == null || s.length() != 2 ? null : new int[]{s.optInt(0), s.optInt(1)};
        int[] prev = goal ? before(score, side) : null;
        if (prev != null) {
            o.put("side", side);
            o.put("prev", new JSONArray().put(prev[0]).put(prev[1]));
        }
        if (goal && assist != null && !assist.trim().isEmpty()) o.put("assist", assist.trim());
        o.put("light", light);
        if (handback) o.put("handback", true); else o.remove("handback");
        return o;
    }
}
