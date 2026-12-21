package com.gathin.broadcast;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Coming up: the games and events still to come (or on now) on the family's own channels, as panels side by side, the
 * same on Homefield TV and the phone. A pop-up over the match being watched in its build-up (a quarter of an hour to a few
 * minutes before its kick-off, once the pre-match facts and line-ups have had their turn) and after it (once the
 * full-time cards and stats are done), never over anything else; and a row on Sports' front page. OK on a panel (a tap on
 * the phone) sets a reminder for it or takes it off; on a game already on, it watches it. What is shown, its words, when
 * it comes and how it moves are worked out here (pure, for the tests); ComingUpArt draws it, ComingUpView shows it.
 * Made-up names only in the tests; the channel's logo shown is the family's own playlist's.
 */
public final class ComingUp {
    private ComingUp() {}

    /** Its switch, on unless off (each app's scoreboard settings), and the name every device syncs it by. */
    public static final String KEY = "coming_up", SYNC = "board.comingup";

    // ---- its look ---------------------------------------------------------------------------------------------------

    /**
     * How its panels look ("Coming up look", each app's scoreboard settings, synced from the phone): COLLAGE, the default,
     * ComingUpCollageArt's (the players' match photos in a black-and-white collage of the home ground, both crests, the
     * day, the time and the channel's logo; a panel whose collage cannot be made, POSTER's instead); POSTER,
     * ComingUpPoster's: two players' faces either side of a centre column; or COMPACT, the light panels with the two crests.
     */
    public static final String COMPACT = "compact", POSTER = "poster", COLLAGE = "collage";
    public static final String[] LOOKS = PosterTheme.choices();
    /**
     * Its preference key (each app's scoreboard file) and the sync's setting name (SYNC.md). New keys with the collage:
     * every device comes to it once, whatever it had (the old coming_up_look is no longer read), then keeps what is chosen.
     */
    public static final String LOOK_KEY = "coming_up_style", LOOK_SYNC = "board.comingup_style";

    /** Pure: a look as saved (anything else: the default, COLLAGE). */
    public static String look(String v) {
        if (PosterTheme.active(v)) return v;
        if (COMPACT.equals(v)) return COMPACT;
        return POSTER.equals(v) ? POSTER : COLLAGE;
    }

    /** Pure: whether a look as saved shows the players' photos (the poster's or the collage's). */
    public static boolean poster(String v) {
        return !COMPACT.equals(look(v));
    }

    /** Pure: whether a look as saved is the collage's. */
    public static boolean collage(String v) {
        return COLLAGE.equals(look(v));
    }

    /** Pure: a look in the menus' words. */
    public static String lookWords(String v) {
        if (PosterTheme.ROTATE.equals(v)) return "Rotate per competition";
        PosterTheme theme = PosterTheme.resolve(v, "");
        if (theme != null) return theme.label;
        switch (look(v)) {
            case COMPACT: return "Compact";
            case POSTER: return "Poster";
            default: return "Collage";
        }
    }

    /** Pure: the look step looks along (either way, round). */
    public static String stepLook(String v, int step) {
        int i = java.util.Arrays.asList(LOOKS).indexOf(look(v)), n = LOOKS.length;
        return LOOKS[((i + step) % n + n) % n];
    }

    /** A game's state, as both apps' Game has it. */
    public static final int LIVE = 0, PRE = 1, POST = 2;

    /** How long the pop-up stays (from the last key or touch); Back sooner. */
    public static final long SHOW_MS = 20_000L;
    /** The build-up's window before the watched game's kick-off: from BEFORE_FROM to BEFORE_TO before it. */
    public static final long BEFORE_FROM = 15 * 60_000L, BEFORE_TO = 4 * 60_000L;
    /** After the watched game: from AFTER_WAIT after its full time was seen (its cards and stats first) to AFTER_TO. */
    public static final long AFTER_WAIT = 90_000L, AFTER_TO = 15 * 60_000L;
    /** How far ahead a panel's start may be, and how many panels at most. */
    public static final long AHEAD_MS = 7L * 24 * 3_600_000L;
    public static final int MAX = 8;
    /** Panels across at once in the TV's pop-up (more slide into sight as the remote moves). */
    public static final int ACROSS = 3;
    /**
     * The TV's pop-up sits in the picture's bottom-left corner, out of the way: its panels at POP_SCALE of their full size,
     * the row's left edge and its foot MARGIN design px (at 1080 high) in from the screen's left and bottom edges.
     */
    public static final float POP_SCALE = 0.58f, MARGIN = 48f;
    /** The gap between two panels' rings, in a panel's own design px. */
    public static final float GAP = 28f;
    /** A reminder's card comes this long before the start ("Starting in 5 min"). */
    public static final long LEAD_MS = 5 * 60_000L;

    /** When it comes: not now, in the watched game's build-up, after it. */
    public static final int NONE = 0, BEFORE = 1, AFTER = 2;

    /** Coming in: each panel rises and fades in IN_MS, one after another, all of them in within ALL_IN_MS; out together. */
    public static final long IN_MS = 380L, ALL_IN_MS = 600L, OUT_MS = 280L;
    /** How far a panel rises as it comes in (design px at 1080 high). */
    public static final float RISE = 140f;

    /** The sports a panel can be of (its art and its words). */
    public static final String FOOTBALL = "football", F1 = "f1", TENNIS = "tennis", FIGHT = "fight", NBA = "nba", NFL = "nfl",
            GOLF = "golf", CRICKET = "cricket", RUGBY = "rugby";

    /** Pure: a sport of clubs or teams, whose panels show the two crests (else the competition's logo, its own mark). */
    public static boolean teams(String sport) {
        return FOOTBALL.equals(sport) || NBA.equals(sport) || NFL.equals(sport) || RUGBY.equals(sport) || CRICKET.equals(sport);
    }

    /** One panel: a game, a race, a match or a fight on one of the family's channels. */
    public static final class Panel {
        public String fixtureId = "", city = "";
        public String fullHome = "", fullAway = "";
        public String constructorA = "", constructorB = "", familyA = "", familyB = "";

        public void teams(String venueName, String place, String colorA, String colorB, String altB, String x, String y) {
            venue = venueName;
            city = place;
            homeKit = Worn.hex(colorA);
            awayKit = FixtureKitResolver.select(homeKit, Worn.hex(colorB), Worn.hex(altB), 0);
            String phase = status == null ? "" : status.trim().replace("-", "").replace(" ", "");
            half = "HT".equalsIgnoreCase(phase) || "halftime".equalsIgnoreCase(phase);
            try {
                scoreA = Integer.parseInt(x == null ? "" : x.trim());
                scoreB = Integer.parseInt(y == null ? "" : y.trim());
            } catch (NumberFormatException ignored) { scoreA = scoreB = -1; }
        }
        /** Use the same verified sides and completed sets as the live scoreboard. */
        public void board(SportBoard board) {
            homeKit = board.a.colour;
            awayKit = board.b.colour;
            live = board.live();
            over = board.over();
            half = false;
            scoreA = scoreB = -1;
            status = "";
            if (board.sport == SportBoard.TENNIS || TENNIS.equals(sport)) {
                if (live && board.set > 0) status = "Set " + board.set;
                if ((live || over) && board.a.games.length > 0 &&
                        board.a.games.length == board.b.games.length) {
                    // A retirement or a partial feed must not turn an unfinished set into a win.
                    for (int i = 0; i < board.a.games.length; i++) {
                        int x = board.a.games[i], y = board.b.games[i];
                        if (x < 0 || y < 0) return;
                    }
                    int n = board.a.games.length;
                    if (over && !SportBoard.setDone(board.a.games, board.b.games, n-1, n)) return;
                    int[] sets = board.sets();
                    scoreA = sets[0];
                    scoreB = sets[1];
                }
            } else if (live && board.round > 0) {
                status = (board.resting ? "End of round " : "Round ") + board.round;
            }
        }

        public boolean half;
        public int scoreA = -1, scoreB = -1;
        /** Its key (the reminder's: "football:704321", "f1:2026-22"), its sport, its competition and that's logo's address. */
        public String key = "", sport = FOOTBALL, comp = "", compLogo = "";
        public long start;
        /** On now (OK watches it), over; how far on ("67'", "Lap 31", "Set 2"), "" before it. */
        public boolean live, over;
        public String status = "";
        /** Two sides (a team, a player, a fighter); a race's or a tournament's has none: away "" and its name in event. */
        public String home = "", away = "", event = "";
        /** Each side's short code as its feed gives it ("LIV"; "" for none: its name's first letters) and the ground (the collage poster's). */
        public String homeCode = "", awayCode = "", venue = "";
        /** Each side's colour (0: none): its crest's stand-in while it has no crest (a shield in it, the side's initials). */
        public int homeKit, awayKit;
        /**
         * Each side's crest or logo (a club's, a team's), the picture's two halves: home at the left, away at the right. ""
         * for none (its shield). A sport of people rather than teams (tennis, fights, a race) has none: its competition's
         * logo stands in the middle instead, else its own mark. The compact look never shows a player's photo; the poster
         * look shows one each side where one is found (homePhoto), else this crest in that half. A race's in the poster
         * look: each driver's team's logo.
         */
        public String homeCrest = "", awayCrest = "";
        /** The channel it is on, as the family's playlist names it, and its logo there ("": none, its name on a tag). */
        public String channel = "", channelLogo = "";
        /** What the app made it from (its item, its game), never drawn. */
        public Object tag;

        /**
         * The poster look's lookups (ComingUpPhotos): the competition's ESPN slug ("eng.1": its colour, and the league its
         * news is read in) and each side's ESPN team id (a football club: its best-known players' photos are looked for).
         */
        public String compSlug = "", homeTeam = "", awayTeam = "";
        /**
         * A side that is one person's (a race's two leading drivers in the poster look): his name and his own photos to
         * try, the best first (the app's usual ones for him); "" and none for a club's side.
         */
        public String homeWho = "", awayWho = "";
        public final List<String> homeOwn = new ArrayList<>(), awayOwn = new ArrayList<>();
        /**
         * Each side's photo as found (ComingUpPhotos.Found, put on the panel on the main thread), null while there is
         * none: a football game is then left off the posters (ComingUpPhotos.ready), another's crest stands in its half.
         */
        public Object homePhoto, awayPhoto;

        /** A race's, a tournament's: no two sides. */
        public boolean solo() {
            return away == null || away.isEmpty();
        }

        /** "Home v Away", or the event's name. */
        public String title() {
            if (solo()) return event == null || event.isEmpty() ? home : event;
            return home + " v " + away;
        }
    }

    // ---- which ------------------------------------------------------------------------------------------------------

    /**
     * Pure: the panels to show at now: only those on a channel of the family's, not over, on now or still to come (within
     * AHEAD_MS), none of exclude (the game being watched), each once; what is on now first, then the soonest; at most max.
     */
    public static List<Panel> pick(List<Panel> all, Collection<String> exclude, long now, int max) {
        List<Panel> out = new ArrayList<>();
        Map<String, Integer> position = new HashMap<>();
        if (all == null) return out;
        for (Panel p : all) {
            if (p == null || p.key == null || p.key.isEmpty() || p.channel == null || p.channel.trim().isEmpty() || p.over) continue;
            if (exclude != null && exclude.contains(p.key)) continue;
            if (!p.live && (p.start <= now || p.start > now + AHEAD_MS)) continue;
            Integer index = position.get(p.key);
            if (index != null) {
                Panel prior = out.get(index);
                if (p.live && !prior.live || p.live == prior.live && feedRank(p) > feedRank(prior))
                    out.set(index, p);
                continue;
            }
            position.put(p.key, out.size());
            out.add(p);
        }
        out.sort((a, b) -> a.live != b.live ? (a.live ? -1 : 1) : Long.compare(a.start, b.start));
        return out.size() > max ? new ArrayList<>(out.subList(0, Math.max(0, max))) : out;
    }

    private static int feedRank(Panel p) {
        String name = p.channel.toLowerCase(Locale.ROOT);
        return (name.contains("uhd") || name.contains("4k") || name.contains("2160p") ? 2 : 0)
                + (name.contains("main event") ? 1 : 0);
    }

    // ---- the words --------------------------------------------------------------------------------------------------

    /** Pure: the panel's day: "Live now", "Today", "Tonight" (from 5pm), "Tomorrow", a weekday this week, else "Sat 20 Dec". */
    public static String day(long start, long now, ZoneId zone, boolean live) {
        if (live) return "Live now";
        ZonedDateTime at = Instant.ofEpochMilli(start).atZone(zone);
        LocalDate today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate(), d = at.toLocalDate();
        long days = d.toEpochDay() - today.toEpochDay();
        if (days == 0) return at.getHour() >= 17 ? "Tonight" : "Today";
        if (days == 1) return "Tomorrow";
        if (days > 1 && days < 7) return at.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.UK);
        return at.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.UK) + " " + d.getDayOfMonth() + " "
                + d.getMonth().getDisplayName(TextStyle.SHORT, Locale.UK);
    }

    /** Pure: the start's time as people say it: "5pm", "6.30pm", "12pm" (noon), "12.05am". */
    public static String time(long start, ZoneId zone) {
        ZonedDateTime at = Instant.ofEpochMilli(start).atZone(zone);
        int h = at.getHour() % 12, m = at.getMinute();
        String hh = String.valueOf(h == 0 ? 12 : h), ap = at.getHour() < 12 ? "am" : "pm";
        return m == 0 ? hh + ap : hh + "." + (m < 10 ? "0" : "") + m + ap;
    }

    /** Pure: the start's time on a 24-hour clock, as the poster look shows it: "16:30", "09:05". */
    public static String clock(long start, ZoneId zone) {
        ZonedDateTime at = Instant.ofEpochMilli(start).atZone(zone);
        int h = at.getHour(), m = at.getMinute();
        return (h < 10 ? "0" : "") + h + ":" + (m < 10 ? "0" : "") + m;
    }

    /** Pure: the panel's line under its title: the start's time, or "LIVE · 67'" on now. */
    public static String when(Panel p, ZoneId zone) {
        if (p.live) return p.status == null || p.status.isEmpty() ? "LIVE" : "LIVE  ·  " + p.status;
        return time(p.start, zone);
    }

    /** Pure: the panel's button: on now, watch it; a reminder set; else set one ("[OK]": the remote's key, drawn). */
    public static String action(boolean live, boolean set, boolean tv) {
        if (live) return tv ? "[OK]  Watch now" : "Tap to watch";
        if (set) return "✓  Reminder set";
        return tv ? "[OK]  Set a reminder" : "Tap to set a reminder";
    }

    /** Pure: the pop-up's hint at the top. */
    public static String hint(boolean tv) {
        return tv ? "◀ ▶  choose   ·   [OK]  set a reminder   ·   [BACK]  close" : "Swipe to choose  ·  tap to set a reminder";
    }

    /** Pure: the reminder card's line about the start: "Starting in 5 min", "Starting now". */
    public static String starting(long start, long now) {
        long left = start - now;
        if (left <= 30_000L) return "Starting now";
        return "Starting in " + Math.max(1L, (left + 30_000L) / 60_000L) + " min";
    }

    // ---- when it comes ----------------------------------------------------------------------------------------------

    /**
     * Pure: whether now is in the watched game's build-up (BEFORE: BEFORE_FROM to BEFORE_TO before its kick-off) or just
     * after it (AFTER: AFTER_WAIT to AFTER_TO after its full time was seen), else NONE.
     */
    public static int window(int state, long kickoff, long ftSeenAt, long now) {
        if (state == PRE && kickoff > 0 && now >= kickoff - BEFORE_FROM && now <= kickoff - BEFORE_TO) return BEFORE;
        if (state == POST && ftSeenAt > 0 && now >= ftSeenAt + AFTER_WAIT && now <= ftSeenAt + AFTER_TO) return AFTER;
        return NONE;
    }

    /**
     * When the pop-up comes for the game being watched: once in its build-up and once after it, only with the switch on
     * and nothing else of the board's out (busy). It remembers each game's full time as first seen, and what it showed.
     */
    public static final class Gate {
        private final Map<String, Integer> shown = new HashMap<>();
        private final Map<String, Long> ftSeen = new HashMap<>();

        /** BEFORE, AFTER or NONE for the game watched at now. */
        public int due(String gameId, int state, long kickoff, long now, boolean on, boolean busy) {
            if (gameId == null || gameId.isEmpty()) return NONE;
            if (state == POST && !ftSeen.containsKey(gameId)) ftSeen.put(gameId, now);
            if (!on || busy) return NONE;
            Long ft = ftSeen.get(gameId);
            int w = window(state, kickoff, ft == null ? 0L : ft, now);
            if (w == NONE) return NONE;
            Integer had = shown.get(gameId);
            return had != null && (had & w) != 0 ? NONE : w;
        }

        /** It came (or there was nothing to show): not again for that part of that game. */
        public void shown(String gameId, int which) {
            if (gameId == null || which == NONE) return;
            Integer had = shown.get(gameId);
            shown.put(gameId, (had == null ? 0 : had) | which);
        }

        /** Whether it came for that part of that game. */
        public boolean was(String gameId, int which) {
            Integer had = shown.get(gameId);
            return had != null && (had & which) != 0;
        }
    }

    // ---- while it is up ---------------------------------------------------------------------------------------------

    /** The pop-up while it is up: the panel the remote is on, how long it stays, Back. */
    public static final class Run {
        public final int count;
        public int focus;
        private long touched;
        private boolean closed;

        public Run(int count, long now) {
            this.count = Math.max(0, count);
            touched = now;
        }

        /** Left (-1) or Right (1): true when it moved; its time starts again. */
        public boolean move(int by, long now) {
            touched = now;
            int to = Math.max(0, Math.min(count - 1, focus + by));
            boolean moved = to != focus;
            focus = to;
            return moved;
        }

        /** A key, a touch: its time starts again. */
        public void touch(long now) {
            touched = now;
        }

        /** Back: away now. */
        public void back() {
            closed = true;
        }

        public boolean closed() {
            return closed;
        }

        /** Its time over (SHOW_MS since the last key or touch), or Back. */
        public boolean over(long now) {
            return closed || now - touched >= SHOW_MS;
        }
    }

    /**
     * Pure: where the TV pop-up's panels are on a screen w by h px, n of them (at most ACROSS in sight), each pw by ph design
     * px at full size with ring design px round each for its focus ring: {left, top, right, bottom} of the panels in sight
     * (their bodies, the rings outside them).
     */
    public static float[] corner(float w, float h, int n, float pw, float ph, float ring) {
        float u = h / 1080f, k = u * POP_SCALE;
        int across = Math.max(1, Math.min(ACROSS, n));
        float left = MARGIN * u, bottom = h - MARGIN * u;
        float right = left + across * pw * k + (across - 1) * (GAP + 2f * ring) * k;
        return new float[]{left, bottom - ph * k, Math.min(w, right), bottom};
    }

    /** Pure: the first panel across the screen so the focused one is in sight, across at once (as few moves as can be). */
    public static int first(int focus, int count, int across, int first) {
        if (count <= across) return 0;
        int f = Math.max(0, Math.min(first, count - across));
        if (focus < f) f = focus;
        if (focus > f + across - 1) f = focus - across + 1;
        return Math.max(0, Math.min(f, count - across));
    }

    // ---- how it moves -----------------------------------------------------------------------------------------------

    /** Pure: panel i of n coming in at t ms since it began, 0 to 1 (eased): one after another, all in by ALL_IN_MS. */
    public static float in(int i, int n, long t) {
        long gap = n <= 1 ? 0 : Math.min(110L, (ALL_IN_MS - IN_MS) / (n - 1));
        float k = (t - i * gap) / (float) IN_MS;
        k = Math.max(0f, Math.min(1f, k));
        float u = 1f - k;
        return 1f - u * u * u;
    }

    /** Pure: every panel going out together at t ms since it began: 1 to 0 (eased). */
    public static float out(long t) {
        float k = Math.max(0f, Math.min(1f, t / (float) OUT_MS));
        return 1f - k * k;
    }

    // ---- the slide between panels --------------------------------------------------------------------------------------

    /** Left and Right glide the focus (its ring, its lift) and the row this long, slowing to a stop. */
    public static final long SLIDE_MS = 220L;
    /** How much bigger the panel the remote is on is drawn. */
    public static final float LIFT = 0.04f;

    /** Pure: the slide's ease, 0 to 1 over 0 to 1: fast at first, slowing to a stop (a decelerate curve). */
    public static float decel(float k) {
        float c = Math.max(0f, Math.min(1f, k));
        float u = 1f - c;
        return 1f - u * u;
    }

    /**
     * Pure: a value gliding to where it is sent (a row's place, the focus's): SLIDE_MS, decelerating, from wherever it is
     * when sent again mid-way, so quick presses never jump. Read once a frame; nothing made as it moves.
     */
    public static final class Slide {
        private float from, to;
        private long at;
        private long ms = SLIDE_MS;

        public Slide(float v) {
            from = to = v;
        }

        /** Its length (the phone's snap after a fling is the same), from the next send. */
        public Slide length(long ms) {
            this.ms = Math.max(1L, ms);
            return this;
        }

        /** Where it is at now. */
        public float at(long now) {
            if (now - at >= ms || from == to) return to;
            return from + (to - from) * decel((now - at) / (float) ms);
        }

        /** Sent to v from where it is at now (nothing when it is going there already). */
        public void to(float v, long now) {
            if (v == to) return;
            from = at(now);
            to = v;
            at = now;
        }

        /** There at once (the lighter tier, a new list, a finger's drag). */
        public void jump(float v) {
            from = to = v;
        }

        /** Where it is going. */
        public float target() {
            return to;
        }

        /** Still on its way at now. */
        public boolean moving(long now) {
            return from != to && now - at < ms;
        }
    }

    /** Pure: how much panel i is the remote's at focus f (a place between two while it glides): 1 on it, 0 a panel away. */
    public static float lit(int i, float f) {
        return Math.max(0f, 1f - Math.abs(f - i));
    }

    /** Pure: when the last panel is in. */
    public static long allIn(int n) {
        long gap = n <= 1 ? 0 : Math.min(110L, (ALL_IN_MS - IN_MS) / (n - 1));
        return Math.max(0, n - 1) * gap + IN_MS;
    }
}
