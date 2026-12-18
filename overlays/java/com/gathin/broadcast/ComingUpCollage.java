package com.gathin.broadcast;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.TextStyle;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Coming up's collage poster: one game still to come on the family's channels (later today, else the next one),
 * advertised once during a match being watched as a portrait poster at the family's pop-up place (PopUps.at), never more
 * than MOST_SH of the picture's height with its label tab and its bar. The poster (ComingUpCollageArt): the home club's
 * ground in black and white, torn, its two clubs' players from their match photos (exactly Coming up's poster photos,
 * ComingUpPhotos: this season's, the whole head in frame), the clubs' colours as light either side, both crests, the day,
 * the time and the channel. Without both sides' match photos it does not come (never a crest in a player's place). OK (a
 * tap on the phone) sets its reminder as Coming up's panels do; Back closes it; it goes by itself after SHOW_MS.
 *
 * <p>What it shows, its words, its size and when it comes are worked out here (pure, for the tests); ComingUpCollageArt
 * draws the poster off the main thread, ComingUpCollageView shows it.
 */
public final class ComingUpCollage {
    private ComingUpCollage() {}

    /** The poster's own design size (px), portrait 4:5. */
    public static final float W = 1080f, H = 1350f;
    /** The poster's height as a share of the picture's, and the most the whole pop-up (tab, poster, bar) may take. */
    public static final float POSTER_SH = 0.37f, MOST_SH = 0.45f;
    /** The label tab's and the bar's heights, and the gap over the bar, in px at a 1080-high picture. */
    public static final float TAB_H = 28f, BAR_H = 46f, BAR_GAP = 6f;
    /** It comes once a match, no sooner than this long after its kick-off (the match under way, its first moments seen). */
    public static final long AFTER_KO = 20 * 60_000L;
    /** It stays this long; a reminder just set, REMINDED_MS more (its tick seen), then it goes. */
    public static final long SHOW_MS = 16_000L, REMINDED_MS = 3_500L;
    /** It comes in (rising, fading in) and goes out (fading) in these. */
    public static final long IN_MS = 380L, OUT_MS = 280L;
    /** How far it rises as it comes (px at 1080 high). */
    public static final float RISE = 26f;

    // ---- which game --------------------------------------------------------------------------------------------------

    /**
     * Pure of the network: the one game to advertise at now: of all (Coming up's panels), a football game on one of the
     * family's channels still to come (ComingUp.pick: none live, never the one watched), whose two sides both have their
     * match photo (ComingUpPhotos), the soonest (so later today before tomorrow); null for none.
     */
    public static ComingUp.Panel pick(List<ComingUp.Panel> all, String watched, long now) {
        if (all == null) return null;
        Set<String> skip = watched == null ? Collections.emptySet() : Collections.singleton(watched);
        for (ComingUp.Panel p : ComingUp.pick(all, skip, now, Integer.MAX_VALUE)) {
            if (p.live || p.start <= now || !ComingUp.FOOTBALL.equals(p.sport) || p.solo()) continue;
            if (!photos(p)) continue;
            return p;
        }
        return null;
    }

    /** Whether both sides of a game have their match photo now (a club's: only an ESPN match photo, ComingUpPhotos.usable). */
    public static boolean photos(ComingUp.Panel p) {
        if (!ComingUpPhotos.clubs(p)) return false;
        for (boolean away : new boolean[]{false, true}) {
            String key = ComingUpPhotos.sideKey(p, away);
            ComingUpPhotos.Found f = ComingUpPhotos.found(p, away);
            if (key == null || f == null || !ComingUpPhotos.usable(key, f)) return false;
        }
        return true;
    }

    // ---- when -------------------------------------------------------------------------------------------------------

    /** Pure: whether it is the moment for the game watched: under way (live) and AFTER_KO since its kick-off. */
    public static boolean moment(int state, long kickoff, long now) {
        return state == ComingUp.LIVE && kickoff > 0 && now - kickoff >= AFTER_KO;
    }

    /** Once a match watched: whether it came (or was looked for and there was nothing to show). */
    public static final class Gate {
        private final Set<String> had = new HashSet<>();

        /** Due now for the game watched: its moment, the switch on, nothing else out, not had yet. */
        public boolean due(String gameId, int state, long kickoff, long now, boolean on, boolean busy) {
            return gameId != null && !gameId.isEmpty() && on && !busy && moment(state, kickoff, now) && !had.contains(gameId);
        }

        /** It came, or there was nothing: not again for that match. */
        public void had(String gameId) {
            if (gameId != null) had.add(gameId);
        }

        public boolean was(String gameId) {
            return had.contains(gameId);
        }
    }

    // ---- its words ----------------------------------------------------------------------------------------------------

    /** Pure: the day in the label's words: "LATER TODAY", "TOMORROW", a weekday this week ("SATURDAY"), else "SAT 26 DEC". */
    public static String day(long start, long now, ZoneId zone) {
        ZonedDateTime at = Instant.ofEpochMilli(start).atZone(zone);
        LocalDate today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate(), d = at.toLocalDate();
        long days = d.toEpochDay() - today.toEpochDay();
        if (days <= 0) return "LATER TODAY";
        if (days == 1) return "TOMORROW";
        if (days < 7) return at.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.UK).toUpperCase(Locale.ROOT);
        return (at.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.UK) + " " + d.getDayOfMonth() + " "
                + d.getMonth().getDisplayName(TextStyle.SHORT, Locale.UK)).toUpperCase(Locale.ROOT);
    }

    /** Pure: a side's three letters: its code as given (up to four letters), else its name's first three. */
    public static String code(String given, String name) {
        String g = given == null ? "" : given.trim();
        if (!g.isEmpty() && g.length() <= 4 && g.matches("[\\p{L}\\d]+")) return g.toUpperCase(Locale.ROOT);
        String n = name == null ? "" : name.replaceAll("[^\\p{L}]", "");
        return (n.length() > 3 ? n.substring(0, 3) : n).toUpperCase(Locale.ROOT);
    }

    /** Pure: the label tab's two parts: {"COMING UP LATER TODAY", "LIV v TOT"} (drawn with a dot between). */
    public static String[] label(ComingUp.Panel p, long now, ZoneId zone) {
        return new String[]{"COMING UP " + day(p.start, now, zone), code(p.homeCode, p.home) + " v " + code(p.awayCode, p.away)};
    }

    /** Pure: the pill's day, no date: "TODAY", "TOMORROW", else the weekday short ("SAT"). */
    public static String when(long start, long now, ZoneId zone) {
        ZonedDateTime at = Instant.ofEpochMilli(start).atZone(zone);
        long days = at.toLocalDate().toEpochDay() - Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toEpochDay();
        if (days <= 0) return "TODAY";
        if (days == 1) return "TOMORROW";
        return at.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.UK).toUpperCase(Locale.ROOT);
    }

    /** Pure: the bar's words: "Press [OK] to set a reminder" (the TV's key drawn), "Tap to set a reminder", "Reminder set · 17:30". */
    public static String bar(boolean tv, boolean set, long start, ZoneId zone) {
        if (set) return "Reminder set \u00b7 " + ComingUp.clock(start, zone);
        return tv ? "Press " + OkKey.TOKEN + " to set a reminder" : "Tap to set a reminder";
    }

    /** Pure: a club's colour as the light on its side of the poster: a near-white or near-black kit lit cold blue. */
    public static int light(int kit) {
        if (kit == 0) return ICE;
        int r = (kit >> 16) & 0xFF, g = (kit >> 8) & 0xFF, b = kit & 0xFF;
        float lum = (0.3f * r + 0.59f * g + 0.11f * b) / 255f;
        int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        if (lum > 0.78f || max < 40 || max - min < 24) return ICE;
        return 0xFF000000 | kit;
    }

    /** The cold blue a white or black kit's side is lit with. */
    public static final int ICE = 0xFF78AAE6;

    // ---- its size ----------------------------------------------------------------------------------------------------

    /**
     * Pure: the pop-up's parts on a picture fh px high, {poster width, poster height, tab height, gap over the bar, bar
     * height, the whole height}: the poster POSTER_SH of the height (4:5), the tab and the bar at their sizes, the whole
     * never more than MOST_SH of it (the poster made smaller if it would be).
     */
    public static int[] size(int fh) {
        float u = fh / 1080f;
        int tab = Math.round(TAB_H * u), gap = Math.round(BAR_GAP * u), bar = Math.round(BAR_H * u);
        int ph = Math.round(POSTER_SH * fh);
        int most = (int) Math.floor(MOST_SH * fh) - tab - gap - bar;
        ph = Math.max(1, Math.min(ph, most));
        int pw = Math.max(1, Math.round(ph * W / H));
        return new int[]{pw, ph, tab, gap, bar, tab + ph + gap + bar};
    }

    // ---- how it moves -------------------------------------------------------------------------------------------------

    /** Pure: coming in at t ms, 0 to 1 (eased out). */
    public static float in(long t) {
        float k = Math.max(0f, Math.min(1f, t / (float) IN_MS));
        float u = 1f - k;
        return 1f - u * u * u;
    }

    /** Pure: going out at t ms, 1 to 0. */
    public static float out(long t) {
        float k = Math.max(0f, Math.min(1f, t / (float) OUT_MS));
        return 1f - k * k;
    }
}
