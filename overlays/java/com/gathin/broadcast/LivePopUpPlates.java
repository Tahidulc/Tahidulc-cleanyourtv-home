package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextPaint;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * The two live pop-up plates the family can choose for the match moments' pop-up (PopLooks' styles, beside In my
 * scoreboard's look and the others), drawn natively over a plate (the poster worker's artwork through PlateSource when
 * the app is given one, else a procedural plate of their own), each into one bitmap off the main thread, shown by
 * LivePopUpView at the family's pop-up place:
 *
 * <ul>
 * <li>The diagonal banner (21:9, PosterTheme.SCOREBOARD_DIAGONAL_BANNER): side A's kit colour on its left half, side B's on
 * the right, bold slanted wings at both ends with each club's crest drawn oversized and clipped inside, each side's lead
 * player (a real photo) in its slot facing in with a soft rim of his club's colour, and the centre (a clean split
 * gradient) with the live score ("MUN 2 – 1 MCI": the codes, the numerals big), the clock or HT / FT, the goal's line
 * ("GOAL · B. Fernandes 63'") and the channel's badge. On a goal the scoring side's photo is the scorer's when his photo
 * is ready within SCORER_WAIT_MS, else the side's lead.</li>
 * <li>The trophy goal alert (16:9, PosterTheme.SCOREBOARD_TROPHY_GOAL_POPUP): a pitch-black smoky studio, a warm golden
 * beam from the top right, gold embers and soft flares, a radiant golden trophy (a generic shape, no real trophy's
 * likeness) at the upper right; at the left, on matte black, the competition's icon, "LIVE · GOAL ALERT", a huge italic
 * "GOAL!", the competition's name in gold, the score with both crests, the scorer and his minute, the channel's badge;
 * at the right six real players from six different clubs of the competition (one a club: both of the match's, then the
 * table's top clubs: six()), a rising cluster toward the beam, each with a gold rim of light.</li>
 * </ul>
 *
 * <p>No person is ever made up: every player is a real photo from the app's own pipeline (ClubLeads: the club's ESPN
 * roster's lead, his ESPN headshot; the scorer's own photo, PlayerFaces), and a club whose player has no photo is left
 * out rather than filled. Plates hold no people (POSTER_CONTRACT).
 */
public final class LivePopUpPlates {
    private LivePopUpPlates() {}

    // ---- the styles -----------------------------------------------------------------------------------------------------

    /** The two styles, as the pop-up style keeps them (PopLooks.styles has them after the looks, before off). */
    public static final String BANNER = "banner", TROPHY = "trophy";
    public static final String[] STYLES = {BANNER, TROPHY};
    /** Their words in the menus. */
    static final String[] WORDS = {"Diagonal banner (live score, both clubs' players)", "Trophy goal alert (six clubs' players, gold)"};

    /** Pure: whether a pop-up style is one of the plates. */
    public static boolean isPlate(String style) {
        return BANNER.equals(style) || TROPHY.equals(style);
    }

    /** Pure: a plate style's words in the menus; null for any other style. */
    public static String words(String style) {
        for (int i = 0; i < STYLES.length; i++) if (STYLES[i].equals(style)) return WORDS[i];
        return null;
    }

    /** Pure: a plate style's poster theme (its shape and slots); null for any other style. */
    public static PosterTheme theme(String style) {
        return BANNER.equals(style) ? PosterTheme.SCOREBOARD_DIAGONAL_BANNER : TROPHY.equals(style) ? PosterTheme.SCOREBOARD_TROPHY_GOAL_POPUP : null;
    }

    // ---- the sports -----------------------------------------------------------------------------------------------------

    /**
     * The sports the banner draws: football (the default), basketball (the NBA), American football (the NFL), tennis, a
     * fight (boxing, UFC: the red corner and the blue) and Formula 1 (two drivers in their teams' colours). The trophy
     * goal alert is football's alone.
     */
    public static final int FOOTBALL = 0, BASKETBALL = 1, GRIDIRON = 2, TENNIS = 3, FIGHT = 4, F1 = 5;

    /**
     * Pure: the plate a pop-up style gives for a sport's moment, or null for the pop-up as it was (the style's own, or
     * the sport's own): the banner for every sport, the trophy goal alert for football only.
     */
    public static String plateFor(String style, int sport) {
        if (BANNER.equals(style)) return sport >= FOOTBALL && sport <= F1 ? BANNER : null;
        if (TROPHY.equals(style)) return sport == FOOTBALL ? TROPHY : null;
        return null;
    }

    // ---- the plates' artwork --------------------------------------------------------------------------------------------

    private static volatile PlateSource source;

    /** Where a plate's artwork comes from (the poster worker's manifest, PosterArt); null: the procedural plates only. */
    public static void plates(PlateSource s) {
        source = s;
    }

    /** The artwork for a plate w by h from the source given, or null (none, or not the right shape): the procedural one then. */
    static Bitmap artwork(PosterTheme t, String fixtureId, String competitionId, int w, int h) {
        PlateSource s = source;
        if (s == null || t == null) return null;
        try {
            Bitmap b = s.plate(t, fixtureId, competitionId, w, h);
            return b != null && !b.isRecycled() && b.getWidth() > 0 && b.getHeight() > 0 ? b : null;
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    // ---- size, place, time (pure) ---------------------------------------------------------------------------------------

    /** Each plate's width against the screen's (the TV's) or the picture's (the phone's: within its pop-ups' widest, 0.6). */
    public static final float TV_BANNER = 0.45f, TV_TROPHY = 0.40f, PHONE_BANNER = 0.5f, PHONE_TROPHY = 0.46f;
    /** The most of the screen's height a plate may take: under half, always. */
    public static final float MOST_H = 0.48f;
    /** A goal's plate's time up; any other moment's, the pop-ups' own. */
    public static final long GOAL_HOLD_MS = 9_000L;

    /** Pure: a plate's size {w, h} on a screen (TV) or picture (phone) sw by sh: its share of the width, its shape, under half the height. */
    public static int[] size(String style, int sw, int sh, boolean phone) {
        PosterTheme t = theme(style);
        if (t == null || sw <= 0 || sh <= 0) return new int[]{0, 0};
        float share = BANNER.equals(style) ? (phone ? PHONE_BANNER : TV_BANNER) : (phone ? PHONE_TROPHY : TV_TROPHY);
        int w = Math.round(sw * share), h = t.heightFor(w);
        if (h > sh * MOST_H) {
            h = (int) Math.floor(sh * MOST_H);
            w = Math.round(h * (float) t.aspectW / t.aspectH);
        }
        return new int[]{w, h};
    }

    /** Pure: where a plate w by h goes: the family's pop-up place (PopUps.at), the board (bl, bt, bw by bh) kept clear. */
    public static int[] place(String place, int sw, int sh, int bl, int bt, int bw, int bh, int w, int h) {
        return PopUps.at(place, sw, sh, bl, bt, bw, bh, w, h);
    }

    /** Pure: the point a plate at x, y (w by h) springs from: its corner nearest the screen's, as fractions of its size. */
    public static float[] pivot(int x, int y, int w, int h, int sw, int sh) {
        return new float[]{x + w / 2f < sw / 2f ? 0f : 1f, y + h / 2f < sh / 2f ? 0f : 1f};
    }

    /** Pure: how long a moment's plate stays up: a goal's GOAL_HOLD_MS, any other the pop-ups' own. */
    public static long hold(String kind) {
        return "restart".equals(kind) ? GOAL_HOLD_MS : PopUps.HOLD_MS;
    }

    /**
     * Pure: the spring the plates come in on, t 0 to 1 (the time in): an underdamped spring's step, a touch over 1 near
     * two thirds of the way, exactly 1 at the end.
     */
    public static float spring(float t) {
        if (t <= 0f) return 0f;
        if (t >= 1f) return 1f;
        double z = 0.55, w = 2 * Math.PI * 1.15, wd = w * Math.sqrt(1 - z * z);
        double x = 1 - Math.exp(-z * w * t) * (Math.cos(wd * t) + z / Math.sqrt(1 - z * z) * Math.sin(wd * t));
        double end = 1 - Math.exp(-z * w) * (Math.cos(wd) + z / Math.sqrt(1 - z * z) * Math.sin(wd));
        return (float) (x + (1 - end) * t);
    }

    // ---- the words (pure) -----------------------------------------------------------------------------------------------

    /**
     * A plate's words: the pill over the score (the clock, HT, FT), the line under it (ticker; drawn as its chip, "GOAL",
     * and the rest, line), the trophy's headline and its kicker; the numbers each side shows (a, b) and what stands
     * between them ("–"; a fight's "VS").
     */
    public static final class Words {
        public String pill = "", ticker = "", headline = "", kicker = "", chip = "", line = "", a = "", b = "", between = "–";
        public boolean live, goal;
    }

    /**
     * Pure: a moment's words: kind as the pop-ups have it ("kickoff", "restart" a goal's, "second", "full"; "half" and
     * "live" for half time and a plain live look), the clock as the board shows it ("63'", "45'+2", "" none), a goal's
     * scorer, his mark ("pen", "og") and minute, the competition's name.
     */
    public static Words words(String kind, String clock, String scorer, String mark, String minute, String compName) {
        Words w = new Words();
        String comp = compName == null ? "" : compName.trim().toUpperCase(Locale.ROOT);
        String ck = clock == null ? "" : clock.trim();
        switch (kind == null ? "" : kind) {
            case "restart":
                w.goal = true;
                w.live = true;
                w.pill = ck.isEmpty() ? "LIVE" : "LIVE · " + ck;
                String line = scorerLine(scorer, mark, minute);
                w.ticker = line.isEmpty() ? "GOAL" : "GOAL · " + line;
                w.headline = "GOAL!";
                w.kicker = "LIVE · GOAL ALERT";
                break;
            case "kickoff":
                w.live = true;
                w.pill = "KICK-OFF";
                w.ticker = comp.isEmpty() ? "LIVE" : comp;
                w.headline = "KICK-OFF";
                w.kicker = "LIVE · KICK-OFF";
                break;
            case "second":
                w.live = true;
                w.pill = "2ND HALF";
                w.ticker = comp.isEmpty() ? "LIVE" : comp;
                w.headline = "2ND HALF";
                w.kicker = "LIVE · SECOND HALF";
                break;
            case "half":
                w.pill = "HALF-TIME";
                w.ticker = comp.isEmpty() ? "HALF-TIME" : comp;
                w.headline = "HALF-TIME";
                w.kicker = "HALF-TIME";
                break;
            case "full":
                w.pill = "FULL TIME";
                w.ticker = comp.isEmpty() ? "FULL TIME" : comp;
                w.headline = "FULL TIME";
                w.kicker = "FULL TIME";
                break;
            default:
                w.live = true;
                w.pill = ck.isEmpty() ? "LIVE" : "LIVE · " + ck;
                w.ticker = comp.isEmpty() ? "LIVE" : comp;
                w.headline = "LIVE";
                w.kicker = "LIVE";
                break;
        }
        return w;
    }

    /**
     * Pure: the banner's centre words: football's from its moment (words: the goals, "GOAL" in its chip and the scorer's
     * line on a goal, else the competition), another sport's as its builder set them (fromBoard, teams, race).
     */
    public static Words centreWords(Banner d) {
        Words w = words(d.kind, d.clock, d.scorer, d.mark, d.minute, d.compName);
        if (d.sport == FOOTBALL && d.scoreA == null) {
            w.a = String.valueOf(d.homeGoals);
            w.b = String.valueOf(d.awayGoals);
            w.chip = w.goal ? "GOAL" : "";
            w.line = w.goal ? scorerLine(d.scorer, d.mark, d.minute) : w.ticker;
            return w;
        }
        w.goal = false;
        w.live = d.live;
        w.a = d.scoreA == null ? String.valueOf(d.homeGoals) : d.scoreA;
        w.b = d.scoreB == null ? String.valueOf(d.awayGoals) : d.scoreB;
        w.between = d.between == null ? "–" : d.between;
        w.pill = d.pill == null ? "" : d.pill;
        w.chip = d.chip == null ? "" : d.chip;
        w.line = d.line == null ? "" : d.line;
        w.ticker = w.chip.isEmpty() ? w.line : w.line.isEmpty() ? w.chip : w.chip + " · " + w.line;
        return w;
    }

    /** Pure: a goal's scorer and minute as the plates write them ("B. Fernandes 63'", "Saka (pen) 45'+2"); "" for none. */
    public static String scorerLine(String scorer, String mark, String minute) {
        String s = scorer == null ? "" : scorer.trim(), m = mark == null ? "" : mark.trim().toLowerCase(Locale.ROOT);
        if (s.isEmpty()) return "";
        if ("pen".equals(m) || "og".equals(m)) s += " (" + m + ")";
        String mi = minute == null ? "" : minute.trim();
        return mi.isEmpty() ? s : s + " " + mi;
    }

    // ---- the scorer's photo or the side's lead (pure) -------------------------------------------------------------------

    /** How long a goal's plate waits for the scorer's photo before it shows the side's lead instead. */
    public static final long SCORER_WAIT_MS = 1_500L;

    /** Pure: the scoring side's photo: the scorer's when it came within SCORER_WAIT_MS (tookMs), else the side's lead. */
    public static <T> T sidePhoto(T scorer, long tookMs, T lead) {
        return scorer != null && tookMs >= 0 && tookMs <= SCORER_WAIT_MS ? scorer : lead;
    }

    /** The scorer's photo if it comes within SCORER_WAIT_MS of asked (asked: uptime then), else null. Off the main thread. */
    public static Bitmap scorerIn(Future<Bitmap> photo, long askedAt, long now) {
        if (photo == null) return null;
        long left = SCORER_WAIT_MS - Math.max(0, now - askedAt);
        try {
            return left <= 0 ? (photo.isDone() ? photo.get() : null) : photo.get(left, TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            return null;
        }
    }

    // ---- the six clubs (pure) -------------------------------------------------------------------------------------------

    /** One player of the trophy's cluster: his club, its name, him, his photo (or its address, still to read). */
    public static final class Pick {
        public String club = "", clubName = "", player = "", playerId = "", photoUrl = "";
        public Bitmap photo;
        /** One of the match's two clubs. */
        public boolean match;

        public Pick() {}

        public Pick(String club, String player, String photoUrl) {
            this.club = club == null ? "" : club;
            this.player = player == null ? "" : player;
            this.photoUrl = photoUrl == null ? "" : photoUrl;
        }

        @Override public String toString() {
            return player + " (" + club + ")";
        }
    }

    /** The cluster's size. */
    public static final int SIX = PosterTheme.CLUSTER;

    /**
     * Pure: the six of the trophy alert, most wanted first: one player a club, six different clubs; the side that scored's
     * club (scoring 1 home, 2 away; else the home side's), the other of the match's, then the table's (order) top clubs,
     * then any other club there is a player for. byClub: each club's player (one each by its key); a club with no player
     * or no photo to show is passed over, never filled. Fewer than six when there are not six clubs to show.
     */
    public static List<Pick> six(List<String> order, String homeId, String awayId, int scoring, Map<String, Pick> byClub) {
        List<Pick> out = new ArrayList<>();
        Set<String> used = new HashSet<>();
        String first = scoring == 2 ? awayId : homeId, second = scoring == 2 ? homeId : awayId;
        List<String> want = new ArrayList<>(Arrays.asList(first, second));
        if (order != null) want.addAll(order);
        if (byClub != null) want.addAll(byClub.keySet());
        for (String id : want) {
            if (out.size() >= SIX) break;
            if (id == null || id.isEmpty() || used.contains(id) || byClub == null) continue;
            Pick p = byClub.get(id);
            if (p == null || p.player.isEmpty() || p.photo == null && p.photoUrl.isEmpty()) continue;
            if (!p.club.isEmpty() && !p.club.equals(id)) continue;
            p.club = id;
            p.match = id.equals(homeId) || id.equals(awayId);
            used.add(id);
            out.add(p);
        }
        return out;
    }

    /**
     * Which of the cluster's slots (PosterTheme's, left to right) each of six() takes, most wanted first: the side that
     * scored the front's, the other side of the match the front row's left, the table's clubs round them, the sixth the
     * peak (drawn first, the most hidden).
     */
    static final int[] SLOT_OF = {5, 0, 4, 1, 3, 2};

    /** Pure: the slots in the order they are drawn, the furthest back (the highest) first, the front last. */
    public static int[] drawOrder() {
        PosterTheme t = PosterTheme.SCOREBOARD_TROPHY_GOAL_POPUP;
        Integer[] o = new Integer[SIX];
        for (int i = 0; i < SIX; i++) o[i] = i;
        Arrays.sort(o, (a, b) -> Float.compare(t.slot(0, a)[1], t.slot(0, b)[1]));
        int[] out = new int[SIX];
        for (int i = 0; i < SIX; i++) out[i] = o[i];
        return out;
    }

    // ---- what is drawn ----------------------------------------------------------------------------------------------------

    /** One side: its id, code ("MUN") and name, the kit it wears (Worn.pick) and its trim, its crest, its player's photo. */
    public static final class Side {
        public String id = "", code = "", name = "", player = "";
        public int colour = 0xFF3A3F4A, trim = 0xFFFFFFFF;
        public Bitmap crest, photo;
    }

    /**
     * The banner's: both sides (football's home side is A, on the left; an American game's away team, as its boards have
     * it; a fight's red corner), the score, the moment, the clock, the goal, the competition, the channel.
     */
    public static final class Banner {
        public final Side a = new Side(), b = new Side();
        /** FOOTBALL (the default), BASKETBALL, GRIDIRON, TENNIS, FIGHT or F1. */
        public int sport = FOOTBALL;
        public int homeGoals, awayGoals;
        /** The moment ("restart" a goal's, "kickoff", "second", "half", "full", "live"), the clock as the board says it. */
        public String kind = "live", clock = "", scorer = "", mark = "", minute = "";
        /** The side that scored (1 home, 2 away; 0 none); another sport's: the side its moment is for (1 A, 2 B). */
        public int scoring;
        public String compSlug = "", compName = "", fixtureId = "", channelName = "";
        public Bitmap channelLogo;
        /**
         * Another sport's own words, as its builder sets them (null: football's): the numbers each side shows ("102",
         * a tennis player's sets, "P1"; "" none), what stands between ("–", "VS", a gap), the pill (its clock: "Q3 4:12",
         * "ROUND 2 · 3:41", "LAP 34/57", "FINAL"), the line under the score's chip ("SET", "WIN") and its words.
         */
        public String scoreA, scoreB, between, pill, chip, line;
        /** Another sport's: on now (the pill's red dot). */
        public boolean live;
    }

    // ---- other sports' banners (pure but for the pictures the sides carry) -------------------------------------------------

    /**
     * A tennis match or a fight (SportBoard: the TV's and the phone's sport board) as the banner shows it, at its moment
     * (SportBoard.moment's; null: as it stands). Tennis: the players in the feed's order, in their countries' colours (the
     * second's darkened when the two clash), their flags in the wings, the sets won big, each set's games under them. A
     * fight: the red corner on the left, the blue on the right, VS between, the round and its clock; the winner and how.
     * The photos are the board's own (ESPN's headshots); none drawn where it has none.
     */
    public static Banner fromBoard(SportBoard s, SportBoard.Moment m) {
        Banner d = new Banner();
        if (s == null) return d;
        boolean fight = s.fight();
        d.sport = fight ? FIGHT : TENNIS;
        d.fixtureId = s.id;
        d.compName = s.event;
        d.live = s.live();
        side(d.a, s.a);
        side(d.b, s.b);
        if (fight) {
            d.a.colour = SportBoard.RED_CORNER;
            d.b.colour = SportBoard.BLUE_CORNER;
        } else {
            int[] worn = Worn.pick(null, d.a.colour == 0 ? 0xFF1F6F5C : d.a.colour, 0, d.b.colour == 0 ? 0xFF2A3F8F : d.b.colour, 0);
            d.a.colour = worn[0];
            d.b.colour = worn[2];
        }
        d.scoring = s.a.winner ? 1 : s.b.winner ? 2 : 0;
        if (!fight) {
            int[] sets = s.sets();
            d.scoreA = String.valueOf(sets[0]);
            d.scoreB = String.valueOf(sets[1]);
            d.between = "–";
            d.pill = s.over() ? "FINAL" : s.live() ? (s.set > 0 ? "LIVE · SET " + s.set : "LIVE") : "UP NEXT";
            StringBuilder games = new StringBuilder();
            for (int i = 0; i < s.setColumns(); i++) {
                String x = SportBoard.gamesIn(s.a, i), y = SportBoard.gamesIn(s.b, i);
                if (x.isEmpty() && y.isEmpty()) continue;
                if (games.length() > 0) games.append("  ");
                games.append(x.isEmpty() ? "0" : x).append('-').append(y.isEmpty() ? "0" : y);
            }
            if (m != null) {
                d.chip = s.over() ? "MATCH" : "SET";
                String who = m.words.replaceFirst("^(GAME, SET AND MATCH · |SET )", "");
                d.line = games.length() == 0 ? who : who + " · " + games;
                if (d.scoring == 0) d.scoring = m.colour == d.b.colour ? 2 : 1;
            } else {
                d.chip = "";
                d.line = games.length() > 0 ? games.toString() : join(s.event, s.stage);
            }
            return d;
        }
        d.scoreA = "";
        d.scoreB = "";
        d.between = "VS";
        String clock = s.clockLeft();
        d.pill = s.over() ? "FINAL" : s.live() ? (s.resting ? "BETWEEN ROUNDS" : join(s.roundWords(true), clock)) : "UP NEXT";
        if (s.over() && d.scoring != 0) {
            SportBoard.Side w = d.scoring == 1 ? s.a : s.b;
            d.chip = "WIN";
            d.line = join(upper(shortOf(w)), join(SportBoard.methodShort(s.method), s.finish));
        } else if (m != null && m.words.startsWith("ROUND")) {
            d.chip = m.words;
            d.line = join(s.event, s.stage);
        } else {
            d.chip = "";
            d.line = join(s.event, s.stage);
        }
        return d;
    }

    /** Pure: a sport board side's short name (its surname when the feed gives none). */
    static String shortOf(SportBoard.Side s) {
        String sn = s.shortName == null ? "" : s.shortName.trim();
        return sn.isEmpty() ? surname(s.name) : sn;
    }

    private static void side(Side to, SportBoard.Side from) {
        to.name = from.name;
        to.code = upper(shortOf(from));
        to.colour = from.colour;
        to.crest = from.flag;
        to.photo = from.photo;
        to.player = from.name;
    }

    /**
     * A team game of another sport (the NBA's, the NFL's) as the banner shows it: the away team on the left, as American
     * boards have it, each in its own colours (the home side's kept, the away side's second colour when the two clash:
     * Worn's rule), the points big, the clock or FINAL in the pill, the league under the score. The sides' codes,
     * colours, logos and players are the game's own (the apps fill them from ESPN).
     */
    public static Banner teams(int sport, Side away, Side home, int awayAlt, int homeAlt, String awayScore, String homeScore, String detail,
            boolean live, boolean over, String league) {
        Banner d = new Banner();
        d.sport = sport == GRIDIRON ? GRIDIRON : BASKETBALL;
        copy(away, d.a);
        copy(home, d.b);
        int[] worn = Worn.pick(null, home.colour, homeAlt, away.colour, awayAlt);
        d.b.colour = worn[0] == 0 ? 0xFF2A3F8F : worn[0];
        d.a.colour = worn[2] == 0 ? 0xFF8F2A2A : worn[2];
        d.scoreA = awayScore == null || awayScore.isEmpty() ? "0" : awayScore;
        d.scoreB = homeScore == null || homeScore.isEmpty() ? "0" : homeScore;
        d.between = "–";
        d.live = live && !over;
        String det = detail == null ? "" : detail.trim().toUpperCase(Locale.ROOT);
        d.pill = over ? "FINAL" : live ? (det.isEmpty() ? "LIVE" : "LIVE · " + det) : det;
        d.chip = "";
        d.line = league == null ? "" : league;
        d.compName = d.line;
        return d;
    }

    /**
     * A Grand Prix's fight for a place as the banner shows it: the two drivers (first the one ahead), each in his team's
     * colour with its logo in the wing and his own photo, their places big ("P1", "P2"), the gap between them, the lap in
     * the pill (FINAL when it is over) and the Grand Prix under it. Drivers of one team: the second in its colour darkened.
     */
    public static Banner race(Side ahead, Side behind, int aheadPos, int behindPos, String gap, String lap, boolean over, String event) {
        Banner d = new Banner();
        d.sport = F1;
        copy(ahead, d.a);
        copy(behind, d.b);
        if (d.a.colour != 0 && d.b.colour != 0 && Worn.deltaE(d.a.colour, d.b.colour) < Worn.KIT_CLASH_DE) {
            d.b.colour = BoardColours.mix(d.b.colour, 0xFF000000, 0.45f);
        }
        d.scoreA = aheadPos > 0 ? "P" + aheadPos : "";
        d.scoreB = behindPos > 0 ? "P" + behindPos : "";
        d.between = gap == null || gap.trim().isEmpty() ? "–" : gap.trim();
        d.live = !over;
        d.pill = over ? "FINAL" : lap == null ? "LIVE" : lap.trim().toUpperCase(Locale.ROOT);
        d.chip = over ? "WIN" : "";
        d.line = over ? join(upper(d.a.name), event) : event == null ? "" : event;
        d.compName = event == null ? "" : event;
        d.scoring = over ? 1 : 0;
        return d;
    }

    private static void copy(Side from, Side to) {
        if (from == null) return;
        to.id = from.id;
        to.code = from.code;
        to.name = from.name;
        to.player = from.player;
        to.colour = from.colour;
        to.trim = from.trim;
        to.crest = from.crest;
        to.photo = from.photo;
    }

    /** Pure: two parts joined with " · ", either left out when empty. */
    static String join(String x, String y) {
        String p = x == null ? "" : x.trim(), q = y == null ? "" : y.trim();
        return p.isEmpty() ? q : q.isEmpty() ? p : p + " · " + q;
    }

    private static String upper(String s) {
        return s == null ? "" : s.trim().toUpperCase(Locale.ROOT);
    }

    /** Pure: a name's last word ("Aryna Sabalenka": "Sabalenka"); the name when it has one word. */
    static String surname(String name) {
        String n = name == null ? "" : name.trim();
        int i = n.lastIndexOf(' ');
        return i < 0 ? n : n.substring(i + 1);
    }

    /** The trophy alert's: the sides, the score, the moment, the competition and its icon, the channel, the six. */
    public static final class Trophy {
        public final Side a = new Side(), b = new Side();
        public int homeGoals, awayGoals, scoring;
        public String kind = "restart", clock = "", scorer = "", mark = "", minute = "", compSlug = "", compName = "", fixtureId = "",
                channelName = "";
        public Bitmap compIcon, channelLogo;
        public final List<Pick> six = new ArrayList<>();
    }

    // ---- the banner -------------------------------------------------------------------------------------------------------

    /** The ends' slant (the wings lean in at the top) and the wings' width, of the banner's width. */
    static final float SLANT = 0.03f, WING = 0.085f;
    /** The centre's edges, of the width: its top and its foot (it widens a little downward). */
    static final float MID_TOP = 0.355f, MID_FOOT = 0.34f;

    /** The diagonal banner w across (its height its shape's), drawn once. Off the main thread. */
    public static Bitmap banner(Context c, Banner d, int w) {
        PosterTheme t = PosterTheme.SCOREBOARD_DIAGONAL_BANNER;
        int h = t.heightFor(w);
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        Fonts f = new Fonts(c);
        float u = h / 100f;
        Path shape = bannerShape(w, h);
        cv.save();
        cv.clipPath(shape);
        Bitmap art = artwork(t, d.fixtureId, d.compSlug, w, h);
        if (art != null) {
            cv.drawBitmap(art, null, new RectF(0, 0, w, h), new Paint(Paint.FILTER_BITMAP_FLAG));
        } else {
            bannerPlate(cv, w, h, d.a.colour, d.b.colour);
        }
        // the crests, oversized, clipped in the wings
        wingCrest(cv, wing(w, h, true), d.a.crest, w * (SLANT + WING) / 2f, h, w * WING);
        wingCrest(cv, wing(w, h, false), d.b.crest, w - w * (SLANT + WING) / 2f, h, w * WING);
        wingEdges(cv, w, h, u);
        // the players in their slots, facing in, a rim of their club's colour
        float[] sa = t.slot(0, 0), sb = t.slot(1, 0);
        RectF slotA = new RectF(sa[0] * w, sa[1] * h + 3 * u, sa[2] * w, sa[3] * h), slotB = new RectF(sb[0] * w, sb[1] * h + 3 * u, sb[2] * w, sb[3] * h);
        // each kept to its own side: never into the wing's crest, never over the centre's words (its slanted edge)
        RectF clipA = new RectF(0.10f * w, 0, MID_TOP * w, h), clipB = new RectF((1f - MID_TOP) * w, 0, 0.90f * w, h);
        cv.save();
        cv.clipPath(sidePath(w, h, true));
        if (d.a.photo != null) player(cv, d.a.photo, slotA, clipA, BoardColours.mix(d.a.colour, 0xFFFFFFFF, 0.45f), u, false);
        else emblem(cv, d.a.crest, slotA, u);
        cv.restore();
        cv.save();
        cv.clipPath(sidePath(w, h, false));
        if (d.b.photo != null) player(cv, d.b.photo, slotB, clipB, BoardColours.mix(d.b.colour, 0xFFFFFFFF, 0.45f), u, false);
        else emblem(cv, d.b.crest, slotB, u);
        cv.restore();
        bannerCentre(cv, d, f, w, h, u);
        cv.restore();
        return out;
    }

    /** The banner's outline: its ends slanted, the foot wider than the top. */
    static Path bannerShape(float w, float h) {
        Path p = new Path();
        p.moveTo(w * SLANT, 0);
        p.lineTo(w - w * SLANT, 0);
        p.lineTo(w, h);
        p.lineTo(0, h);
        p.close();
        return p;
    }

    /** A wing at one end (left or right): a slanted band along the end's own slant. */
    static Path wing(float w, float h, boolean left) {
        Path p = new Path();
        float s = w * SLANT, ww = w * WING;
        if (left) {
            p.moveTo(s, 0);
            p.lineTo(s + ww, 0);
            p.lineTo(ww, h);
            p.lineTo(0, h);
        } else {
            p.moveTo(w - s, 0);
            p.lineTo(w - s - ww, 0);
            p.lineTo(w - ww, h);
            p.lineTo(w, h);
        }
        p.close();
        return p;
    }

    /** A side's own ground between its wing and the centre (the centre's slanted edge kept), where its player stands. */
    static Path sidePath(float w, float h, boolean left) {
        Path p = new Path();
        if (left) {
            p.moveTo(0.10f * w, 0);
            p.lineTo(MID_TOP * w, 0);
            p.lineTo(MID_FOOT * w, h);
            p.lineTo(0.10f * w, h);
        } else {
            p.moveTo(0.90f * w, 0);
            p.lineTo((1f - MID_TOP) * w, 0);
            p.lineTo((1f - MID_FOOT) * w, h);
            p.lineTo(0.90f * w, h);
        }
        p.close();
        return p;
    }

    /** The procedural plate: the two kit colours, a sheen across them, the wings deeper, the centre's split gradient. */
    static void bannerPlate(Canvas cv, int w, int h, int a, int b) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, h, BoardColours.mix(a, 0xFFFFFFFF, 0.10f), BoardColours.mix(a, 0xFF000000, 0.32f), Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, w / 2f, h, p);
        p.setShader(new LinearGradient(0, 0, 0, h, BoardColours.mix(b, 0xFFFFFFFF, 0.10f), BoardColours.mix(b, 0xFF000000, 0.32f), Shader.TileMode.CLAMP));
        cv.drawRect(w / 2f, 0, w, h, p);
        p.setShader(null);
        // a sheen: soft white bands leaning as the wings do
        p.setColor(0xFFFFFFFF);
        float[][] bands = {{0.16f, 0.05f, 10}, {0.27f, 0.025f, 14}, {0.70f, 0.03f, 12}, {0.79f, 0.05f, 9}};
        for (float[] bd : bands) {
            Path s = new Path();
            float x0 = w * bd[0], bw = w * bd[1], lean = h * 0.35f;
            s.moveTo(x0 + lean, 0);
            s.lineTo(x0 + lean + bw, 0);
            s.lineTo(x0 + bw, h);
            s.lineTo(x0, h);
            s.close();
            p.setAlpha(Math.round(bd[2]));
            cv.drawPath(s, p);
        }
        p.setAlpha(255);
        // the wings: each side's colour deepened
        p.setColor(BoardColours.mix(a, 0xFF000000, 0.42f));
        cv.drawPath(wing(w, h, true), p);
        p.setColor(BoardColours.mix(b, 0xFF000000, 0.42f));
        cv.drawPath(wing(w, h, false), p);
        // the centre: a clean split gradient, A's deep shade into B's, darker toward its foot for the words
        Path mid = new Path();
        mid.moveTo(w * MID_TOP, 0);
        mid.lineTo(w - w * MID_TOP, 0);
        mid.lineTo(w - w * MID_FOOT, h);
        mid.lineTo(w * MID_FOOT, h);
        mid.close();
        int da = BoardColours.mix(a, 0xFF05070C, 0.62f), db = BoardColours.mix(b, 0xFF05070C, 0.62f);
        p.setShader(new LinearGradient(w * MID_FOOT, 0, w - w * MID_FOOT, 0, new int[]{da, da, db, db}, new float[]{0f, 0.40f, 0.60f, 1f},
                Shader.TileMode.CLAMP));
        cv.drawPath(mid, p);
        p.setShader(new LinearGradient(0, 0, 0, h, 0x14000000, 0x73000000, Shader.TileMode.CLAMP));
        cv.drawPath(mid, p);
        p.setShader(null);
        // its edges: fine light lines
        Paint e = new Paint(Paint.ANTI_ALIAS_FLAG);
        e.setStyle(Paint.Style.STROKE);
        e.setStrokeWidth(Math.max(1f, h / 160f));
        e.setColor(0x59FFFFFF);
        cv.drawLine(w * MID_TOP, 0, w * MID_FOOT, h, e);
        cv.drawLine(w - w * MID_TOP, 0, w - w * MID_FOOT, h, e);
    }

    /**
     * A crest drawn oversized (a little more than the banner's height) about x, clipped inside its wing. A wide emblem (a
     * flag: a driver's, a fighter's, a player's country) is drawn whole instead, fitted to the wing's width at its middle,
     * since a slice of a flag (the white band of Italy's) says nothing.
     */
    static void wingCrest(Canvas cv, Path wing, Bitmap crest, float x, float h, float wingW) {
        if (crest == null || crest.isRecycled() || crest.getWidth() <= 0 || crest.getHeight() <= 0) return;
        // judged by its seen pixels (a flag often comes on a square of see-through ground): wide and solid, a flag
        int[] bb = bounds(crest);
        float bw = Math.max(1, bb[2] - bb[0]), bh = Math.max(1, bb[3] - bb[1]);
        if (bw >= bh * 1.25f && solid(crest, bb)) {
            float fw = wingW * 0.78f, fh = fw * bh / bw;
            RectF r = new RectF(x - fw / 2f, h / 2f - fh / 2f, x + fw / 2f, h / 2f + fh / 2f);
            Paint sh = new Paint(Paint.ANTI_ALIAS_FLAG);
            sh.setColor(0x59000000);
            cv.drawRect(r.left + fw * 0.03f, r.top + fh * 0.05f, r.right + fw * 0.03f, r.bottom + fh * 0.05f, sh);
            cv.drawBitmap(crest, new android.graphics.Rect(bb[0], bb[1], bb[2], bb[3]), r, new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
            return;
        }
        cv.save();
        cv.clipPath(wing);
        float ch = h * 1.18f, cw = crest.getWidth() * ch / crest.getHeight();
        RectF r = new RectF(x - cw / 2f, h / 2f - ch / 2f, x + cw / 2f, h / 2f + ch / 2f);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        p.setAlpha(235);
        cv.drawBitmap(crest, null, r, p);
        // a shade over it, so it reads as part of the wing (deeper at the foot)
        Paint s = new Paint();
        s.setShader(new LinearGradient(0, 0, 0, h, 0x14000000, 0x59000000, Shader.TileMode.CLAMP));
        cv.drawRect(r, s);
        cv.restore();
    }

    /**
     * A side with no player's photo to show (none ready, none to be had: a team the app has no players for): its crest
     * (or its flag) in the player's slot instead, upright and whole, with a soft light behind it. Never a made-up person.
     */
    static void emblem(Canvas cv, Bitmap crest, RectF slot, float u) {
        if (crest == null || crest.isRecycled() || crest.getWidth() <= 0 || crest.getHeight() <= 0) return;
        float box = Math.min(slot.width() * 0.8f, slot.height() * 0.62f);
        float s = Math.min(box / crest.getWidth(), box / crest.getHeight());
        float cw = crest.getWidth() * s, ch = crest.getHeight() * s, cx = slot.centerX(), cy = slot.top + slot.height() * 0.5f;
        Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        glow.setShader(new RadialGradient(cx, cy, box * 0.75f, 0x40FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        cv.drawCircle(cx, cy, box * 0.75f, glow);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        p.setShadowLayer(2f * u, 0, u, 0x66000000);
        cv.drawBitmap(crest, null, new RectF(cx - cw / 2f, cy - ch / 2f, cx + cw / 2f, cy + ch / 2f), p);
    }

    /** The wings' inner edges: a bright line each, as the broadcast banners have it. */
    static void wingEdges(Canvas cv, float w, float h, float u) {
        Paint e = new Paint(Paint.ANTI_ALIAS_FLAG);
        e.setStyle(Paint.Style.STROKE);
        e.setStrokeWidth(Math.max(1.5f, 0.9f * u));
        e.setColor(0xD9FFFFFF);
        float s = w * SLANT, ww = w * WING;
        cv.drawLine(s + ww, 0, ww, h, e);
        cv.drawLine(w - s - ww, 0, w - ww, h, e);
    }

    /** The centre's words: the channel's badge and the pill, the score with the codes, the line under it. */
    static void bannerCentre(Canvas cv, Banner d, Fonts f, float w, float h, float u) {
        Words wd = centreWords(d);
        float cx = w / 2f, room = w * (1f - 2f * MID_TOP) - 4 * u;
        // the pill (the clock or HT / FT), the channel's badge before it, both within the centre where it is narrowest
        TextPaint pill = text(f.semi, 6.6f * u, 0xFFFFFFFF);
        pill.setLetterSpacing(0.08f);
        float pillH = 11.5f * u, badge = 17f * u, gap = 2.4f * u, py = 15f * u;
        float dot = wd.live ? 2.2f * u : 0f, pad = 4f * u;
        float topRoom = w * (1f - 2f * (MID_TOP + (MID_FOOT - MID_TOP) * (py - pillH / 2f) / h)) - 4f * u;
        float pillRoom = topRoom - badge - gap - 2 * pad - (dot > 0 ? dot * 2 + 2 * u : 0);
        // its words in their shorter forms until they fit at three quarters of their size or more ("LIVE · Q3 4:12": "Q3 4:12")
        String want = wd.pill == null ? "" : wd.pill;
        while (pill.measureText(want) * 0.78f > pillRoom) {
            String next = shorter(want, dot > 0);
            if (next == null) break;
            want = next;
        }
        String pt = shrink(pill, want, pillRoom, 0.78f);
        float pw = pt.isEmpty() && dot == 0 ? 0f : pill.measureText(pt) + 2 * pad + (dot > 0 ? dot * 2 + 2 * u : 0);
        float gx = cx - (badge + (pw > 0 ? gap + pw : 0)) / 2f;
        channelBadge(cv, d.channelLogo, d.channelName, gx + badge / 2f, py, badge, 0xFFFFFFFF, f);
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        if (pw > 0) {
            RectF r = new RectF(gx + badge + gap, py - pillH / 2f, gx + badge + gap + pw, py + pillH / 2f);
            fill.setColor(0x66000000);
            cv.drawRoundRect(r, pillH / 2f, pillH / 2f, fill);
            float tx = r.left + pad;
            if (dot > 0) {
                fill.setColor(0xFFFF3B30);
                cv.drawCircle(tx + dot, py, dot, fill);
                tx += dot * 2 + 2 * u;
            }
            cv.drawText(pt, tx, centred(pill, py), pill);
        }
        // the score: the codes beside the numerals, the numerals big, what stands between them, all fitted to the centre
        boolean names = d.sport == TENNIS || d.sport == FIGHT;
        String ca = code(d.a, names), cb = code(d.b, names);
        String na = wd.a == null ? "" : wd.a, nb = wd.b == null ? "" : wd.b, mid = wd.between == null ? "" : wd.between;
        boolean dash = "–".equals(mid) || "-".equals(mid), vs = "VS".equalsIgnoreCase(mid);
        float big = 27f * u, small = (names ? 8.6f : 10.5f) * u, midShare = dash ? 0.8f : vs ? 0.62f : 0.4f;
        TextPaint num = text(f.bold, big, 0xFFFFFFFF), cd = text(f.bold, small, 0xFFFFFFFF);
        TextPaint dp = text(vs ? f.bold : f.semi, big * midShare, dash ? 0xCCFFFFFF : 0xFFFFFFFF);
        if (vs) dp.setLetterSpacing(0.04f);
        cd.setLetterSpacing(0.04f);
        float gapN = 2f * u, gapC = 3.2f * u;
        for (int i = 0; i < 16; i++) {
            float total = cd.measureText(ca) + cd.measureText(cb) + num.measureText(na) + num.measureText(nb) + dp.measureText(mid) + 2 * gapC
                    + (na.isEmpty() ? 0 : gapN) + (nb.isEmpty() ? 0 : gapN);
            if (total <= room) break;
            num.setTextSize(num.getTextSize() * 0.93f);
            cd.setTextSize(cd.getTextSize() * 0.93f);
            dp.setTextSize(dp.getTextSize() * 0.93f);
        }
        float wa = num.measureText(na), wb = num.measureText(nb), wm = dp.measureText(mid);
        float sy = 50f * u, base = centred(num, sy);
        float m0 = cx - wm / 2f, m1 = cx + wm / 2f;
        float aRight = m0 - (na.isEmpty() ? 0 : gapN), bLeft = m1 + (nb.isEmpty() ? 0 : gapN);
        if (!na.isEmpty()) cv.drawText(na, aRight - wa, base, scoringPaint(num, d.scoring == 1, d.a.colour));
        if (!nb.isEmpty()) cv.drawText(nb, bLeft, base, scoringPaint(num, d.scoring == 2, d.b.colour));
        dp.setShadowLayer(1.6f * u, 0, 0.6f * u, 0x80000000);
        cv.drawText(mid, m0, centred(dp, sy), dp);
        float cy = centred(cd, sy);
        cd.setShadowLayer(1.2f * u, 0, 0.4f * u, 0x80000000);
        cv.drawText(ca, aRight - wa - gapC - cd.measureText(ca), cy, cd);
        cv.drawText(cb, bLeft + wb + gapC, cy, cd);
        // the line under it: its chip ("GOAL", "SET", "WIN") in the side's colour, then its words (the scorer and minute;
        // the competition; each set's games)
        float ty = 81f * u, th = 13f * u;
        TextPaint tk = text(f.semi, 6.4f * u, 0xFFFFFFFF);
        TextPaint chip = text(f.bold, 6.0f * u, 0xFFFFFFFF);
        chip.setLetterSpacing(0.1f);
        String ct = wd.chip == null ? "" : wd.chip, rest = wd.line == null ? "" : wd.line;
        // the centre's width where the line is (its edges lean), a margin each side
        float edge = MID_TOP + (MID_FOOT - MID_TOP) * (ty + th / 2f) / h;
        float lineRoom = w * (1f - 2f * edge) - 4 * u;
        // a long line made smaller (down to three quarters) before it is cut
        for (int i = 0; i < 5; i++) {
            float need = (ct.isEmpty() ? 0f : chip.measureText(ct) + 5f * u) + (rest.isEmpty() ? 0f : tk.measureText(rest) + 5f * u) + 3f * u;
            if (need <= lineRoom) break;
            tk.setTextSize(tk.getTextSize() * 0.94f);
            chip.setTextSize(chip.getTextSize() * 0.94f);
        }
        ct = fit(chip, ct, lineRoom * 0.5f);
        float chipW = ct.isEmpty() ? 0f : chip.measureText(ct) + 5f * u;
        String rt = fit(tk, rest, lineRoom - chipW - 6f * u);
        if (ct.isEmpty() && rt.isEmpty()) return;
        float tw = Math.min(lineRoom, chipW + (rt.isEmpty() ? 0 : tk.measureText(rt) + 5f * u) + (ct.isEmpty() ? 1f * u : 0));
        RectF strip = new RectF(cx - tw / 2f, ty - th / 2f, cx + tw / 2f, ty + th / 2f);
        fill.setColor(0x8C000000);
        cv.drawRoundRect(strip, 2f * u, 2f * u, fill);
        float x = strip.left;
        if (!ct.isEmpty()) {
            int sc = d.scoring == 2 ? d.b.colour : d.a.colour;
            fill.setColor(BoardColours.contrast(0xFFFFFFFF, sc) >= 3.0 ? sc : BoardColours.mix(sc, 0xFF000000, 0.45f));
            RectF cr = new RectF(x, strip.top, x + chipW, strip.bottom);
            cv.drawRoundRect(cr, 2f * u, 2f * u, fill);
            cv.drawText(ct, x + 2.5f * u, centred(chip, ty), chip);
            x += chipW + 2.5f * u;
        } else {
            x += 2.5f * u;
        }
        if (!rt.isEmpty()) cv.drawText(rt, x, centred(tk, ty), tk);
    }

    /**
     * Pure: the pill's words in a shorter form, for a narrow banner: "LIVE · " dropped where the red dot says it ("LIVE ·
     * Q3 4:12": "Q3 4:12"), a fight's round as its letter ("ROUND 2 · 3:41": "R2 · 3:41"), "BETWEEN ROUNDS": "BREAK";
     * null when there is none shorter.
     */
    static String shorter(String pill, boolean dot) {
        String s = pill == null ? "" : pill.trim();
        if (dot && s.startsWith("LIVE · ") && s.length() > 7) return s.substring(7);
        if (s.matches(".*\\bROUND \\d+.*")) return s.replaceFirst("\\bROUND (\\d+)", "R$1");
        if ("BETWEEN ROUNDS".equals(s)) return "BREAK";
        return null;
    }

    /** The numerals' paint: the scoring side's lit (a glow of its colour), the other plain. */
    private static TextPaint scoringPaint(TextPaint p, boolean scored, int colour) {
        if (scored) p.setShadowLayer(p.getTextSize() * 0.16f, 0, 0, BoardColours.mix(colour, 0xFFFFFFFF, 0.35f) & 0x00FFFFFF | 0xE6000000);
        else p.setShadowLayer(p.getTextSize() * 0.09f, 0, p.getTextSize() * 0.03f, 0x80000000);
        return p;
    }

    /**
     * Pure: a side's code as the score shows it: a club's or a team's three or four letters ("MUN"; a longer name cut to
     * three); a player's or a fighter's surname whole (names: tennis, a fight), cut at twelve letters.
     */
    static String code(Side s, boolean names) {
        String given = s.code == null ? "" : s.code.trim();
        // the clubs' own three letters where ESPN's differ ("MNC": MCI, "MAN": MUN), as the match intro writes them
        if (!names && !given.isEmpty()) given = MatchIntro.abbrOf(given, s.name);
        String c = !given.isEmpty() ? given : s.name == null ? "" : names ? surname(s.name) : s.name.trim();
        c = c.toUpperCase(Locale.ROOT);
        if (names) return c.length() > 12 ? c.substring(0, 12) : c;
        return c.length() > 4 ? c.substring(0, 3) : c;
    }

    // ---- the trophy goal alert --------------------------------------------------------------------------------------------

    /** The peak's photo (the furthest back): this much of its slot's height, its sides this much in. */
    static final float PEAK = 0.84f, PEAK_IN = 0.08f;

    /** The left panel's share of the width (matte black, the words), as the contract keeps it. */
    static final float LEFT = 0.48f;
    /** The beam's source (above the top right) and the trophy's middle and height, of the size. */
    static final float BEAM_X = 0.84f, TROPHY_X = 0.75f, TROPHY_TOP = 0.05f, TROPHY_H = 0.36f;
    /** The gold of the words, the rims and the embers. */
    static final int GOLD = 0xFFF2C14E, GOLD_SOFT = 0xFFFFD98A, GOLD_DEEP = 0xFFB8862B;

    /** The trophy goal alert w across (16:9), drawn once. Off the main thread. */
    public static Bitmap trophy(Context c, Trophy d, int w) {
        PosterTheme t = PosterTheme.SCOREBOARD_TROPHY_GOAL_POPUP;
        int h = t.heightFor(w);
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        Fonts f = new Fonts(c);
        float u = h / 100f;
        Bitmap art = artwork(t, d.fixtureId, d.compSlug, w, h);
        if (art != null) cv.drawBitmap(art, null, new RectF(0, 0, w, h), new Paint(Paint.FILTER_BITMAP_FLAG));
        else studio(cv, w, h, d.compSlug);
        // the six, the furthest back first, each with a gold rim of light
        List<Pick> six = d.six;
        Pick[] inSlot = new Pick[SIX];
        for (int i = 0; i < six.size() && i < SIX; i++) inSlot[SLOT_OF[i]] = six.get(i);
        int[] order = drawOrder();
        for (int s : order) {
            Pick p = inSlot[s];
            if (p == null || p.photo == null) continue;
            float[] sl = t.slot(0, s);
            RectF slot = new RectF(sl[0] * w, sl[1] * h, sl[2] * w, sl[3] * h);
            // the peak, furthest back, a little smaller (its head kept at the slot's top), so its face clears the front's
            if (s == order[0]) slot = new RectF(slot.left + slot.width() * PEAK_IN, slot.top, slot.right - slot.width() * PEAK_IN, slot.top + slot.height() * PEAK);
            player(cv, p.photo, slot, new RectF(LEFT * w, 0, w, h), GOLD, u, true);
        }
        // the floor's shade over their feet, the studio's dark
        Paint shade = new Paint();
        shade.setShader(new LinearGradient(0, h * 0.84f, 0, h, 0x00000000, 0x8C000000, Shader.TileMode.CLAMP));
        cv.drawRect(LEFT * w, h * 0.84f, w, h, shade);
        // the left: matte black (its own when the plate is procedural; the artwork keeps it empty), then the words
        if (art == null) leftPanel(cv, w, h);
        trophyWords(cv, d, f, w, h, u);
        return out;
    }

    /** The studio: pitch black, smoke, the golden beam from the top right, the trophy in its glow, embers and soft flares. */
    static void studio(Canvas cv, int w, int h, String slug) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        cv.drawColor(0xFF040405);
        Random rnd = new Random(31L * (slug == null ? 0 : slug.hashCode()) + 7);
        // smoke: wide soft greys drifting over the right
        float[][] smoke = {{0.62f, 0.78f, 0.40f, 0.36f}, {0.90f, 0.60f, 0.34f, 0.30f}, {0.56f, 0.34f, 0.28f, 0.22f}, {0.80f, 0.20f, 0.30f, 0.20f},
                {0.70f, 0.98f, 0.46f, 0.30f}, {0.98f, 0.95f, 0.30f, 0.26f}};
        for (float[] s : smoke) {
            float x = s[0] * w + (rnd.nextFloat() - 0.5f) * 0.04f * w, y = s[1] * h, r = s[2] * h;
            p.setShader(new RadialGradient(x, y, r, (Math.round(s[3] * 255) << 24) | 0x2C2E34, 0x002C2E34, Shader.TileMode.CLAMP));
            cv.drawCircle(x, y, r, p);
        }
        p.setShader(null);
        // the beam: a wide soft cone and a brighter core, from above the top right down toward the cluster
        float sx = BEAM_X * w, sy = -0.12f * h;
        beam(cv, sx, sy, sx - 0.06f * w, sx + 0.07f * w, 0.44f * w, 1.0f * w, h, 0x59FFC15A, h * 0.04f);
        beam(cv, sx, sy, sx - 0.025f * w, sx + 0.03f * w, 0.56f * w, 0.88f * w, h, 0x47FFE3A0, h * 0.02f);
        // the source's glow
        p.setShader(new RadialGradient(sx, 0, 0.22f * h, 0x99FFD27A, 0x00FFD27A, Shader.TileMode.CLAMP));
        cv.drawCircle(sx, 0, 0.22f * h, p);
        p.setShader(null);
        // the trophy, radiant
        float th = TROPHY_H * h, tx = TROPHY_X * w, ty = TROPHY_TOP * h;
        p.setShader(new RadialGradient(tx, ty + th * 0.42f, th * 0.95f, 0x8CFFC65C, 0x00FFC65C, Shader.TileMode.CLAMP));
        cv.drawCircle(tx, ty + th * 0.42f, th * 0.95f, p);
        p.setShader(null);
        rays(cv, tx, ty + th * 0.35f, th * 1.05f, rnd);
        cup(cv, tx, ty, th);
        // embers and soft flares
        embers(cv, w, h, rnd);
    }

    /** A soft cone of light from (sx, sy): its top from x0 to x1, its foot (at h) from f0 to f1, in colour, its edges blurred. */
    static void beam(Canvas cv, float sx, float sy, float x0, float x1, float f0, float f1, float h, int colour, float blur) {
        Path b = new Path();
        b.moveTo(x0, sy);
        b.lineTo(x1, sy);
        b.lineTo(f1, h);
        b.lineTo(f0, h);
        b.close();
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        p.setShader(new LinearGradient(sx, sy, (f0 + f1) / 2f, h, colour, colour & 0x00FFFFFF, Shader.TileMode.CLAMP));
        if (blur > 0) p.setMaskFilter(new BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL));
        cv.drawPath(b, p);
    }

    /** Thin rays round the trophy, faint, as a radiant glow has them. */
    static void rays(Canvas cv, float cx, float cy, float r, Random rnd) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new RadialGradient(cx, cy, r, 0x40FFD98A, 0x00FFD98A, Shader.TileMode.CLAMP));
        for (int i = 0; i < 14; i++) {
            double a = i * Math.PI * 2 / 14 + rnd.nextFloat() * 0.2;
            double wdt = 0.035 + rnd.nextFloat() * 0.03;
            Path ray = new Path();
            ray.moveTo(cx, cy);
            ray.lineTo(cx + (float) (Math.cos(a - wdt) * r), cy + (float) (Math.sin(a - wdt) * r));
            ray.lineTo(cx + (float) (Math.cos(a + wdt) * r), cy + (float) (Math.sin(a + wdt) * r));
            ray.close();
            cv.drawPath(ray, p);
        }
    }

    /**
     * A generic golden trophy (no real trophy's likeness): a two-handled cup on a stem and a stepped base, its top middle at
     * (cx, top), th tall, in polished gold with a bright edge on its left.
     */
    static void cup(Canvas cv, float cx, float top, float th) {
        Paint gold = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        float hw = th * 0.32f;
        gold.setShader(new LinearGradient(cx - hw, 0, cx + hw, 0,
                new int[]{0xFF5E3F0E, 0xFFB98A2C, 0xFFFFEDB0, 0xFFE2B048, 0xFF8A6116, 0xFFC0912F, 0xFF6E4C12},
                new float[]{0f, 0.2f, 0.36f, 0.5f, 0.72f, 0.88f, 1f}, Shader.TileMode.CLAMP));
        // the handles behind the bowl: thick gold loops
        Paint handle = new Paint(gold);
        handle.setStyle(Paint.Style.STROKE);
        handle.setStrokeWidth(th * 0.045f);
        handle.setStrokeCap(Paint.Cap.ROUND);
        for (int side = -1; side <= 1; side += 2) {
            Path hp = new Path();
            hp.moveTo(cx + side * th * 0.27f, top + th * 0.07f);
            hp.cubicTo(cx + side * th * 0.50f, top + th * 0.02f, cx + side * th * 0.50f, top + th * 0.30f, cx + side * th * 0.17f, top + th * 0.40f);
            cv.drawPath(hp, handle);
        }
        // the bowl
        Path bowl = new Path();
        bowl.moveTo(cx - th * 0.31f, top + th * 0.03f);
        bowl.cubicTo(cx - th * 0.30f, top + th * 0.32f, cx - th * 0.17f, top + th * 0.50f, cx - th * 0.055f, top + th * 0.56f);
        bowl.lineTo(cx + th * 0.055f, top + th * 0.56f);
        bowl.cubicTo(cx + th * 0.17f, top + th * 0.50f, cx + th * 0.30f, top + th * 0.32f, cx + th * 0.31f, top + th * 0.03f);
        bowl.close();
        cv.drawPath(bowl, gold);
        // the rim: the bowl's mouth, its inside darker
        Paint in = new Paint(Paint.ANTI_ALIAS_FLAG);
        in.setShader(new LinearGradient(cx - hw, 0, cx + hw, 0, 0xFF4A3008, 0xFF9C7022, Shader.TileMode.CLAMP));
        cv.drawOval(cx - th * 0.31f, top - th * 0.015f, cx + th * 0.31f, top + th * 0.075f, in);
        Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Math.max(1f, th * 0.012f));
        edge.setColor(0xFFFFE6A3);
        cv.drawOval(cx - th * 0.31f, top - th * 0.015f, cx + th * 0.31f, top + th * 0.075f, edge);
        // the stem with its knot
        cv.drawRect(cx - th * 0.04f, top + th * 0.55f, cx + th * 0.04f, top + th * 0.76f, gold);
        cv.drawOval(cx - th * 0.085f, top + th * 0.60f, cx + th * 0.085f, top + th * 0.67f, gold);
        // the stepped base and its plinth
        Path base = new Path();
        base.moveTo(cx - th * 0.13f, top + th * 0.76f);
        base.lineTo(cx + th * 0.13f, top + th * 0.76f);
        base.lineTo(cx + th * 0.19f, top + th * 0.88f);
        base.lineTo(cx - th * 0.19f, top + th * 0.88f);
        base.close();
        cv.drawPath(base, gold);
        Paint plinth = new Paint(Paint.ANTI_ALIAS_FLAG);
        plinth.setShader(new LinearGradient(cx - hw, 0, cx + hw, 0, 0xFF3A2606, 0xFF7A5514, Shader.TileMode.CLAMP));
        cv.drawRect(cx - th * 0.23f, top + th * 0.88f, cx + th * 0.23f, top + th * 0.97f, plinth);
        cv.drawLine(cx - th * 0.23f, top + th * 0.88f, cx + th * 0.23f, top + th * 0.88f, edge);
        // the bright edge down the bowl's left, the polish
        Paint shine = new Paint(Paint.ANTI_ALIAS_FLAG);
        shine.setStyle(Paint.Style.STROKE);
        shine.setStrokeCap(Paint.Cap.ROUND);
        shine.setStrokeWidth(Math.max(1f, th * 0.022f));
        shine.setColor(0xB3FFF6D8);
        Path s = new Path();
        s.moveTo(cx - th * 0.21f, top + th * 0.10f);
        s.cubicTo(cx - th * 0.21f, top + th * 0.28f, cx - th * 0.14f, top + th * 0.42f, cx - th * 0.07f, top + th * 0.48f);
        cv.drawPath(s, shine);
    }

    /** The embers: small gold sparks with a soft glow, most of them in and round the beam; a few soft flares; a streak. */
    static void embers(Canvas cv, int w, int h, Random rnd) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < 4; i++) {
            float x = (0.56f + rnd.nextFloat() * 0.42f) * w, y = (0.08f + rnd.nextFloat() * 0.8f) * h, r = (0.03f + rnd.nextFloat() * 0.05f) * h;
            int a = 26 + rnd.nextInt(30);
            p.setShader(new RadialGradient(x, y, r, a << 24 | 0xFFD27A, 0x00FFD27A, Shader.TileMode.CLAMP));
            cv.drawCircle(x, y, r, p);
        }
        for (int i = 0; i < 54; i++) {
            boolean inBeam = i < 34;
            float fy = rnd.nextFloat(), fx = inBeam ? BEAM_X - fy * 0.30f + (rnd.nextFloat() - 0.5f) * 0.22f : 0.50f + rnd.nextFloat() * 0.50f;
            float x = fx * w, y = fy * h, r = (0.0035f + rnd.nextFloat() * 0.0075f) * h;
            int a = 150 + rnd.nextInt(105);
            p.setShader(new RadialGradient(x, y, r * 3.2f, a << 24 | 0xFFC85A, 0x00FFC85A, Shader.TileMode.CLAMP));
            cv.drawCircle(x, y, r * 3.2f, p);
            p.setShader(null);
            p.setColor(Math.min(255, a + 40) << 24 | 0xFFEFB8);
            cv.drawCircle(x, y, r * 0.8f, p);
        }
        // an anamorphic streak through the trophy's glow
        float sy = (TROPHY_TOP + TROPHY_H * 0.38f) * h, sx = TROPHY_X * w;
        p.setShader(new LinearGradient(sx - 0.24f * w, 0, sx + 0.24f * w, 0, new int[]{0x00FFD98A, 0x59FFE9B8, 0x00FFD98A}, null,
                Shader.TileMode.CLAMP));
        cv.drawOval(sx - 0.24f * w, sy - 0.006f * h, sx + 0.24f * w, sy + 0.006f * h, p);
        p.setShader(null);
    }

    /** The left's matte black, its right edge melting into the studio. */
    static void leftPanel(Canvas cv, int w, int h) {
        Paint p = new Paint(Paint.DITHER_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, h, 0xFF0D0D10, 0xFF060607, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, LEFT * w, h, p);
        p.setShader(new LinearGradient(LEFT * w, 0, (LEFT + 0.05f) * w, 0, 0xFF08080A, 0x0008080A, Shader.TileMode.CLAMP));
        cv.drawRect(LEFT * w, 0, (LEFT + 0.05f) * w, h, p);
        // a fine gold line down its edge
        Paint e = new Paint(Paint.ANTI_ALIAS_FLAG);
        e.setShader(new LinearGradient(0, 0, 0, h, 0x00F2C14E, 0x66F2C14E, Shader.TileMode.MIRROR));
        cv.drawRect(LEFT * w - Math.max(1f, h / 400f), h * 0.08f, LEFT * w, h * 0.92f, e);
    }

    /** The left's words: the icon and the kicker, GOAL!, the competition in gold, the score with its crests, the scorer, the channel. */
    static void trophyWords(Canvas cv, Trophy d, Fonts f, float w, float h, float u) {
        Words wd = words(d.kind, d.clock, d.scorer, d.mark, d.minute, d.compName);
        float x0 = 0.055f * w, room = (LEFT - 0.09f) * w;
        // the competition's icon and the kicker beside it
        float icon = 10f * u, iy = 11f * u;
        float kx = x0;
        if (d.compIcon != null && !d.compIcon.isRecycled() && d.compIcon.getHeight() > 0) {
            float s = Math.min(icon / d.compIcon.getHeight(), icon * 1.6f / d.compIcon.getWidth());
            float iw = d.compIcon.getWidth() * s, ih = d.compIcon.getHeight() * s;
            cv.drawBitmap(d.compIcon, null, new RectF(x0, iy - ih / 2f, x0 + iw, iy + ih / 2f), new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
            kx += iw + 3f * u;
        }
        TextPaint kick = text(f.semi, 3.9f * u, GOLD_SOFT);
        kick.setLetterSpacing(0.16f);
        Paint dotP = new Paint(Paint.ANTI_ALIAS_FLAG);
        if (wd.live) {
            dotP.setColor(0xFFFF3B30);
            cv.drawCircle(kx + 1.2f * u, iy, 1.2f * u, dotP);
            kx += 3.6f * u;
        }
        cv.drawText(fit(kick, wd.kicker, x0 + room - kx), kx, centred(kick, iy), kick);
        // the headline: huge, bold, leaning, white going to gold
        TextPaint head = text(f.bold, 22f * u, 0xFFFFFFFF);
        head.setTextSkewX(-0.22f);
        head.setLetterSpacing(-0.01f);
        String hl = wd.headline;
        float hw = head.measureText(hl);
        if (hw > room) {
            head.setTextSize(head.getTextSize() * room / hw);
            hw = head.measureText(hl);
        }
        float hb = 43f * u;
        Paint.FontMetrics fm = head.getFontMetrics();
        head.setShader(new LinearGradient(0, hb + fm.ascent * 0.8f, 0, hb, 0xFFFFFFFF, 0xFFFFE2A0, Shader.TileMode.CLAMP));
        head.setShadowLayer(3.2f * u, 0, 0, 0x8CF2B33A);
        cv.drawText(hl, x0, hb, head);
        // the competition in gold
        TextPaint comp = text(f.semi, 5.6f * u, GOLD);
        comp.setLetterSpacing(0.02f);
        cv.drawText(fit(comp, d.compName == null ? "" : d.compName, room), x0, 53.5f * u, comp);
        // the score with both crests
        float sy = 64.5f * u, cr = 9f * u;
        TextPaint num = text(f.bold, 8.2f * u, 0xFFFFFFFF), cd = text(f.bold, 5.4f * u, 0xFFFFFFFF);
        cd.setLetterSpacing(0.04f);
        String ca = code(d.a, false), cb = code(d.b, false), sc = d.homeGoals + " – " + d.awayGoals;
        float x = x0;
        x += crest(cv, d.a.crest, x, sy, cr) + 2.2f * u;
        cv.drawText(ca, x, centred(cd, sy), cd);
        x += cd.measureText(ca) + 2.6f * u;
        cv.drawText(sc, x, centred(num, sy), num);
        x += num.measureText(sc) + 2.6f * u;
        cv.drawText(cb, x, centred(cd, sy), cd);
        x += cd.measureText(cb) + 2.2f * u;
        crest(cv, d.b.crest, x, sy, cr);
        // the scorer and his minute (a goal's); else the moment's own line
        String who = wd.goal ? scorerLine(d.scorer, d.mark, d.minute) : "";
        if (!who.isEmpty()) {
            TextPaint sp = text(f.semi, 5.2f * u, 0xFFFFFFFF);
            Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
            int side = d.scoring == 2 ? d.b.colour : d.a.colour;
            bar.setColor(BoardColours.mix(side, 0xFFFFFFFF, 0.2f));
            cv.drawRoundRect(new RectF(x0, 72.6f * u, x0 + 0.9f * u, 79.4f * u), 0.45f * u, 0.45f * u, bar);
            cv.drawText(fit(sp, who, room - 3f * u), x0 + 2.6f * u, centred(sp, 76f * u), sp);
        }
        // the channel: its badge, its name beside it
        float bd = 10.5f * u, by = 89f * u;
        channelBadge(cv, d.channelLogo, d.channelName, x0 + bd / 2f, by, bd, GOLD, f);
        if (d.channelName != null && !d.channelName.isEmpty()) {
            TextPaint cn = text(f.semi, 3.4f * u, 0xFFB9B9C2);
            cn.setLetterSpacing(0.12f);
            String on = shrink(cn, "LIVE ON " + d.channelName.toUpperCase(Locale.ROOT), room - bd - 3f * u, 0.75f);
            cv.drawText(on, x0 + bd + 2.6f * u, centred(cn, by), cn);
        }
    }

    // ---- the parts both draw --------------------------------------------------------------------------------------------

    /** The faces the plates are lettered in: Lexend (Outfit where an app has none). */
    static final class Fonts {
        final Typeface bold, semi, regular;

        Fonts(Context c) {
            bold = Lexend.at(c, Lexend.BOLD);
            semi = Lexend.at(c, Lexend.SEMIBOLD);
            regular = Lexend.at(c, Lexend.REGULAR);
        }
    }

    private static TextPaint text(Typeface t, float size, int colour) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        p.setTypeface(t);
        p.setTextSize(size);
        p.setColor(colour);
        return p;
    }

    /** A line cut (an ellipsis at its end) to the room it has, by its own measure; "" for no room. */
    private static String fit(TextPaint p, String s, float room) {
        String t = s == null ? "" : s;
        if (room <= 0) return "";
        if (p.measureText(t) <= room) return t;
        for (int n = t.length() - 1; n > 0; n--) {
            String cut = t.substring(0, n).trim() + "…";
            if (p.measureText(cut) <= room) return cut;
        }
        return "";
    }

    /** A line made smaller (down to least of its size) until it fits its room, then cut if it still does not. */
    private static String shrink(TextPaint p, String s, float room, float least) {
        String t = s == null ? "" : s;
        float size = p.getTextSize(), floor = size * least;
        while (p.measureText(t) > room && p.getTextSize() * 0.95f >= floor) p.setTextSize(p.getTextSize() * 0.95f);
        return fit(p, t, room);
    }

    private static float centred(Paint p, float cy) {
        Paint.FontMetrics m = p.getFontMetrics();
        return cy - (m.ascent + m.descent) / 2f;
    }

    /** A crest fitted in a box size tall with its left at x, its middle at cy; returns its width (0: none). */
    private static float crest(Canvas cv, Bitmap b, float x, float cy, float size) {
        if (b == null || b.isRecycled() || b.getWidth() <= 0 || b.getHeight() <= 0) return 0f;
        float s = Math.min(size / b.getWidth(), size / b.getHeight());
        float cw = b.getWidth() * s, ch = b.getHeight() * s;
        cv.drawBitmap(b, null, new RectF(x, cy - ch / 2f, x + cw, cy + ch / 2f), new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
        return cw;
    }

    /** The channel's round badge: its logo on a white disc ringed in ring; its name's letters where it has no logo. */
    static void channelBadge(Canvas cv, Bitmap logo, String name, float cx, float cy, float d, int ring, Fonts f) {
        boolean has = logo != null && !logo.isRecycled() && logo.getWidth() > 0 && logo.getHeight() > 0;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0x66000000);
        cv.drawCircle(cx, cy + d * 0.04f, d / 2f, p);
        // white, or a deep ink when the logo is drawn for dark grounds (white words: TNT Sports', Premier Sports')
        p.setColor(has && lightShare(logo) >= LIGHT_LOGO ? BADGE_INK : 0xFFFFFFFF);
        cv.drawCircle(cx, cy, d / 2f, p);
        if (has) {
            // the logo's box inside the circle: as wide as its shape lets it be (a wide logo nearly the circle's width)
            double r = (double) logo.getWidth() / logo.getHeight();
            float lw = (float) (d * 0.80f * Math.cos(Math.atan2(1.0, r))), lh = (float) (lw / r);
            cv.drawBitmap(logo, null, new RectF(cx - lw / 2f, cy - lh / 2f, cx + lw / 2f, cy + lh / 2f), new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
        } else {
            String letters = initials(name);
            TextPaint t = text(f.bold, d * 0.34f, 0xFF15171C);
            t.setTextAlign(Paint.Align.CENTER);
            cv.drawText(letters, cx, centred(t, cy), t);
        }
        Paint r = new Paint(Paint.ANTI_ALIAS_FLAG);
        r.setStyle(Paint.Style.STROKE);
        r.setStrokeWidth(Math.max(1f, d * 0.06f));
        r.setColor(ring);
        cv.drawCircle(cx, cy, d / 2f - r.getStrokeWidth() / 2f, r);
    }

    /** A logo this much light (of its seen pixels) is drawn for dark grounds, and has the badge's deep ink behind it. */
    static final float LIGHT_LOGO = 0.3f;
    /** The badge's deep ink. */
    static final int BADGE_INK = 0xFF15171C;

    /** Pure but for the pixels: how much of a logo's seen pixels are light (0 to 1), sampled on a grid of about 64 across. */
    static float lightShare(Bitmap b) {
        if (b == null || b.isRecycled() || b.getWidth() <= 0 || b.getHeight() <= 0) return 0f;
        Bitmap src = b.getConfig() == Bitmap.Config.HARDWARE ? b.copy(Bitmap.Config.ARGB_8888, false) : b;
        if (src == null) return 0f;
        int step = Math.max(1, Math.max(src.getWidth(), src.getHeight()) / 64);
        double light = 0, seen = 0;
        for (int y = 0; y < src.getHeight(); y += step) {
            for (int x = 0; x < src.getWidth(); x += step) {
                int c = src.getPixel(x, y), a = c >>> 24;
                if (a < 40) continue;
                double lum = (0.2126 * ((c >> 16) & 0xFF) + 0.7152 * ((c >> 8) & 0xFF) + 0.0722 * (c & 0xFF)) / 255.0;
                if (lum > 0.78) light += a;
                seen += a;
            }
        }
        return seen <= 0 ? 0f : (float) (light / seen);
    }

    /** Pure: a channel's letters for its badge when it has no logo ("Sky Sports Main Event": "SSM"); "TV" for none. */
    static String initials(String name) {
        StringBuilder b = new StringBuilder();
        for (String part : (name == null ? "" : name).replaceAll("^[A-Za-z]{2}[:|]\\s*", "").split("[\\s\\-]+")) {
            if (!part.isEmpty() && Character.isLetterOrDigit(part.charAt(0))) b.append(Character.toUpperCase(part.charAt(0)));
            if (b.length() >= 3) break;
        }
        return b.length() == 0 ? "TV" : b.toString();
    }

    /**
     * Pure but for the pixels: whether a picture fills its box (bb: its seen pixels' box) all but solidly, as a flag does
     * and a logo (a club's, a team's: see-through between its shapes) does not. Sampled on a grid of 24 by 24.
     */
    static boolean solid(Bitmap b, int[] bb) {
        if (b == null || b.isRecycled() || bb == null || bb[2] <= bb[0] || bb[3] <= bb[1]) return false;
        Bitmap src = b.getConfig() == Bitmap.Config.HARDWARE ? b.copy(Bitmap.Config.ARGB_8888, false) : b;
        if (src == null) return false;
        int seen = 0, all = 0;
        for (int j = 0; j < 24; j++) {
            for (int i = 0; i < 24; i++) {
                int x = bb[0] + (int) ((i + 0.5f) * (bb[2] - bb[0]) / 24f), y = bb[1] + (int) ((j + 0.5f) * (bb[3] - bb[1]) / 24f);
                if (x >= src.getWidth() || y >= src.getHeight()) continue;
                all++;
                if ((src.getPixel(x, y) >>> 24) > 200) seen++;
            }
        }
        return all > 0 && seen >= all * 0.92f;
    }

    /** The see-through box of each photo (its player's own shape), worked out once a photo. */
    private static final WeakHashMap<Bitmap, int[]> BOUNDS = new WeakHashMap<>();

    /** Pure but for the pixels: the box of a photo's pixels that are not see-through {l, t, r, b}; the whole when it has no see-through ground. */
    static int[] bounds(Bitmap b) {
        synchronized (BOUNDS) {
            int[] got = BOUNDS.get(b);
            if (got != null) return got;
        }
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        Bitmap src = b.getConfig() == Bitmap.Config.HARDWARE ? b.copy(Bitmap.Config.ARGB_8888, false) : b;
        src.getPixels(px, 0, w, 0, 0, w, h);
        int l = w, t = h, r = -1, bt = -1;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if ((px[y * w + x] >>> 24) > 24) {
                    if (x < l) l = x;
                    if (x > r) r = x;
                    if (y < t) t = y;
                    if (y > bt) bt = y;
                }
            }
        }
        int[] out = r < 0 ? new int[]{0, 0, w, h} : new int[]{l, t, r + 1, bt + 1};
        synchronized (BOUNDS) {
            BOUNDS.put(b, out);
        }
        return out;
    }

    /** Pure but for the pixels: whether a photo is a cut-out (its corners see-through), not a rectangle of a picture. */
    static boolean cutOut(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        if (w < 2 || h < 2 || !b.hasAlpha()) return false;
        int clear = 0;
        int[][] at = {{0, 0}, {w - 1, 0}, {0, h / 3}, {w - 1, h / 3}};
        for (int[] p : at) if ((b.getPixel(p[0], p[1]) >>> 24) < 32) clear++;
        return clear >= 3;
    }

    /**
     * A real player's photo in its slot: a cut-out stands on the slot's foot by its own shape, about the slot's height (no
     * wider than a little more than the slot), a soft rim of light in rim behind it, clipped to clip; a photo with its
     * own ground is cropped to the slot, its edge lit in rim. Nothing is drawn for no photo.
     */
    static void player(Canvas cv, Bitmap photo, RectF slot, RectF clip, int rim, float u, boolean gold) {
        if (photo == null || photo.isRecycled() || photo.getWidth() <= 0 || photo.getHeight() <= 0) return;
        cv.save();
        cv.clipRect(clip);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        if (cutOut(photo)) {
            int[] bb = bounds(photo);
            float bw = Math.max(1, bb[2] - bb[0]), bh = Math.max(1, bb[3] - bb[1]);
            // the slot's height filled (its top the head's place), as wide as that makes it within reason: a cluster's
            // photos may spread wider (those in front cover their neighbours' sides) than a banner's, kept to its side
            float s = slot.height() * 0.97f / bh, most = slot.width() * (gold ? 1.9f : 1.32f);
            if (bw * s > most) s = most / bw;
            float left = slot.centerX() - (bb[0] + bw / 2f) * s, top = slot.bottom - bb[3] * s;
            RectF dst = new RectF(left, top, left + photo.getWidth() * s, top + photo.getHeight() * s);
            // the rim: the photo's own shape blurred, in its light, a touch larger, behind it
            try {
                Paint blur = new Paint();
                float radius = Math.max(1f, (gold ? 2.2f : 1.8f) * u / s);
                blur.setMaskFilter(new BlurMaskFilter(radius, BlurMaskFilter.Blur.OUTER));
                int[] off = new int[2];
                Bitmap glow = photo.extractAlpha(blur, off);
                Paint tint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
                tint.setColor(rim);
                tint.setAlpha(gold ? 235 : 200);
                RectF g = new RectF(dst.left + off[0] * s, dst.top + off[1] * s, dst.left + (off[0] + glow.getWidth()) * s,
                        dst.top + (off[1] + glow.getHeight()) * s);
                cv.drawBitmap(glow, null, g, tint);
                glow.recycle();
            } catch (RuntimeException | OutOfMemoryError ignored) {
                // no rim then
            }
            cv.drawBitmap(photo, null, dst, p);
        } else {
            // a rectangle of a picture: cropped to the slot (its top kept: the face), a rim of light round it
            float sa = slot.width() / slot.height(), pa = photo.getWidth() / (float) photo.getHeight();
            android.graphics.Rect src;
            if (pa > sa) {
                int cw = Math.round(photo.getHeight() * sa), x = (photo.getWidth() - cw) / 2;
                src = new android.graphics.Rect(x, 0, x + cw, photo.getHeight());
            } else {
                int ch = Math.round(photo.getWidth() / sa), y = Math.round((photo.getHeight() - ch) * 0.15f);
                src = new android.graphics.Rect(0, y, photo.getWidth(), y + ch);
            }
            RectF in = new RectF(slot.left + u, slot.top + u, slot.right - u, slot.bottom);
            cv.drawBitmap(photo, src, in, p);
            Paint e = new Paint(Paint.ANTI_ALIAS_FLAG);
            e.setStyle(Paint.Style.STROKE);
            e.setStrokeWidth(Math.max(1f, 0.8f * u));
            e.setColor(rim);
            cv.drawRect(in, e);
        }
        cv.restore();
    }
}
