package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * The live plates (LivePopUpPlates) as the TV and the phone make and show them, the same on both: what the app asks for
 * at a moment (Ask: the game's own clubs, the kits they wear as Worn picked them, the competition, the channel being
 * watched, the score, the goal), everything else read off the main thread here (the clubs' crests large, each side's
 * lead player and the trophy alert's six clubs from what ClubLeads keeps, the scorer's own photo when it comes within
 * LivePopUpPlates.SCORER_WAIT_MS, the channel's logo), the plate drawn into one bitmap; then shown (show) at the place the
 * family chose for pop-ups, its size the plate's, never over the board.
 *
 * <p>Nothing is made up and nothing is fixed: the teams, the players, the kits, the competition and the channel are the
 * game's and the app's own; a side with no player's photo shows its crest.
 */
public final class LivePopUps {
    private LivePopUps() {}

    /** What a moment's plate is made of, as the app has it on the main thread. */
    public static final class Ask {
        /** The style (LivePopUpPlates.BANNER, TROPHY) and the moment ("restart" a goal's, "kickoff", "second", "full"). */
        public String style = LivePopUpPlates.BANNER, kind = "restart";
        /** The game's id (ESPN's), its competition (ESPN's slug, "eng.1"), the competition's name and logo. */
        public String gameId = "", slug = "", compName = "", compLogoUrl = "";
        /** The competition's logo as the board has it (null: read from compLogoUrl). */
        public Bitmap compLogo;
        /** The clubs: ESPN's ids, their codes ("MUN"), names, crests' addresses; the board's own crests (small). */
        public String homeId = "", awayId = "", homeCode = "", awayCode = "", homeName = "", awayName = "", homeCrestUrl = "", awayCrestUrl = "";
        public Bitmap homeCrest, awayCrest;
        /** The kits each side wears (Worn.pick: {colour, trim}); 0 not known. */
        public int homeColour, awayColour, homeTrim, awayTrim;
        /** The score now, and the side a goal is for (1 home, 2 away; 0 none). */
        public int homeGoals, awayGoals, scoring;
        /** The clock as the board shows it ("63'"), a goal's scorer, his mark ("pen", "og"), minute ("63'") and ESPN id. */
        public String clock = "", scorer = "", mark = "", minute = "", athleteId = "";
        /** The channel being watched (its 4K version's name and logo when it has one), its logo as the app has it. */
        public String channelName = "", channelLogoUrl = "";
        public Bitmap channelLogo;
        /** When the goal was seen (uptime, ms; 0 now): the scorer's photo is waited for from then. */
        public long seenAt;
        /** The plate's width, pixels. */
        public int width = 864;
    }

    /** The scorer's photo read beside the plate's making, so the wait for it is the plate's own (SCORER_WAIT_MS). */
    private static final ExecutorService SCORER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "plate-scorer");
        t.setDaemon(true);
        return t;
    });

    /** The large crests drawn in the wings and on the trophy alert, pixels across. */
    static final int CREST_PX = 384;
    /** The channel's logo, pixels across. */
    static final int LOGO_PX = 192;

    /** The plate for a moment, drawn; null when it cannot be (no style, no room). Off the main thread. */
    public static Bitmap make(Context c, Ask a) {
        if (c == null || a == null || !LivePopUpPlates.isPlate(a.style) || a.width <= 0) return null;
        long asked = a.seenAt > 0 ? a.seenAt : SystemClock.uptimeMillis();
        boolean goal = "restart".equals(a.kind) && (a.scoring == 1 || a.scoring == 2);
        // the scorer's own photo, begun first: waited for up to SCORER_WAIT_MS from when the goal was seen
        Future<Bitmap> scorer = goal && !a.scorer.isEmpty() ? SCORER.submit(() -> scorerPhoto(c, a)) : null;
        Bitmap homeCrest = bigger(c, a.homeCrestUrl, a.homeCrest), awayCrest = bigger(c, a.awayCrestUrl, a.awayCrest);
        Bitmap channel = a.channelLogo != null ? a.channelLogo : PlayerFaces.picture(c, a.channelLogoUrl, LOGO_PX);
        Bitmap comp = a.compLogo != null ? a.compLogo : PlayerFaces.picture(c, a.compLogoUrl, CREST_PX);
        // what is kept for the competition (ClubLeads, read while the game was on: warm): nothing read now, so the plate
        // comes at once; a side whose player is not kept shows its crest
        ClubLeads.Kept kept = ClubLeads.kept(c, a.slug);
        Map<String, ClubLeads.Lead> leads = kept == null ? new LinkedHashMap<>() : kept.leads;
        if (LivePopUpPlates.TROPHY.equals(a.style)) {
            LivePopUpPlates.Trophy d = new LivePopUpPlates.Trophy();
            sides(a, d.a, d.b, homeCrest, awayCrest);
            d.homeGoals = a.homeGoals;
            d.awayGoals = a.awayGoals;
            d.scoring = a.scoring;
            d.kind = a.kind;
            d.clock = a.clock;
            d.scorer = a.scorer;
            d.mark = a.mark;
            d.minute = a.minute;
            d.compSlug = a.slug;
            d.compName = a.compName;
            d.fixtureId = a.gameId;
            d.channelName = a.channelName;
            d.channelLogo = channel;
            d.compIcon = comp == null ? null : SkyTable.white(comp, a.slug, a.compName);
            d.six.addAll(six(c, kept, a));
            if (scorer != null) {
                // the scoring club's player in front is the scorer himself when his photo came in time (not an own goal's)
                Bitmap own = "og".equalsIgnoreCase(a.mark) ? null : LivePopUpPlates.scorerIn(scorer, asked, SystemClock.uptimeMillis());
                String club = a.scoring == 2 ? a.awayId : a.homeId;
                boolean placed = false;
                for (LivePopUpPlates.Pick p : d.six) {
                    if (own == null || !club.equals(p.club)) continue;
                    p.photo = own;
                    p.player = a.scorer;
                    p.playerId = a.athleteId;
                    placed = true;
                }
                if (own != null && !placed && !club.isEmpty()) {
                    // his club had no player kept: he leads the six (its own one; the last of the rest gives way)
                    LivePopUpPlates.Pick p = new LivePopUpPlates.Pick(club, a.scorer, "");
                    p.photo = own;
                    p.playerId = a.athleteId;
                    p.match = true;
                    d.six.add(0, p);
                    while (d.six.size() > LivePopUpPlates.SIX) d.six.remove(d.six.size() - 1);
                }
                scorer.cancel(true);
            }
            return LivePopUpPlates.trophy(c, d, a.width);
        }
        LivePopUpPlates.Banner d = new LivePopUpPlates.Banner();
        sides(a, d.a, d.b, homeCrest, awayCrest);
        d.homeGoals = a.homeGoals;
        d.awayGoals = a.awayGoals;
        d.scoring = a.scoring;
        d.kind = a.kind;
        d.clock = a.clock;
        d.scorer = a.scorer;
        d.mark = a.mark;
        d.minute = a.minute;
        d.compSlug = a.slug;
        d.compName = a.compName;
        d.fixtureId = a.gameId;
        d.channelName = a.channelName;
        d.channelLogo = channel;
        d.a.photo = leadPhoto(c, leads.get(a.homeId));
        d.b.photo = leadPhoto(c, leads.get(a.awayId));
        if (scorer != null) {
            // the scorer's photo when it came in time (and he is not an own goal's: the other side's player), else the lead's
            Bitmap own = "og".equalsIgnoreCase(a.mark) ? null : LivePopUpPlates.scorerIn(scorer, asked, SystemClock.uptimeMillis());
            if (a.scoring == 1) d.a.photo = LivePopUpPlates.sidePhoto(own, 0, d.a.photo);
            else d.b.photo = LivePopUpPlates.sidePhoto(own, 0, d.b.photo);
        }
        return LivePopUpPlates.banner(c, d, a.width);
    }

    private static void sides(Ask a, LivePopUpPlates.Side home, LivePopUpPlates.Side away, Bitmap homeCrest, Bitmap awayCrest) {
        home.id = a.homeId;
        home.code = a.homeCode;
        home.name = a.homeName;
        home.colour = a.homeColour != 0 ? a.homeColour : 0xFF8F2A2A;
        home.trim = a.homeTrim != 0 ? a.homeTrim : 0xFFFFFFFF;
        home.crest = homeCrest;
        away.id = a.awayId;
        away.code = a.awayCode;
        away.name = a.awayName;
        away.colour = a.awayColour != 0 ? a.awayColour : 0xFF2A3F8F;
        away.trim = a.awayTrim != 0 ? a.awayTrim : 0xFFFFFFFF;
        away.crest = awayCrest;
    }

    /** A moment's two crests, read large ({home, away}; null where one cannot be had): the card poster's bar draws them. Off the main thread. */
    public static Bitmap[] crests(Context c, Ask a) {
        return a == null ? new Bitmap[2] : new Bitmap[]{bigger(c, a.homeCrestUrl, a.homeCrest), bigger(c, a.awayCrestUrl, a.awayCrest)};
    }

    /** A crest read large (for the wings), else the board's own. */
    static Bitmap bigger(Context c, String url, Bitmap small) {
        Bitmap b = url == null || url.isEmpty() ? null : PlayerFaces.picture(c, url, CREST_PX);
        return b != null ? b : small;
    }

    /** A club's lead's photo, read from the picture cache (warm read it); null when there is none. */
    private static Bitmap leadPhoto(Context c, ClubLeads.Lead l) {
        return l == null || l.headshot.isEmpty() ? null : PlayerFaces.picture(c, l.headshot, ClubLeads.PHOTO_PX);
    }

    /** The scorer's own photo, through the app's own pipeline (PlayerFaces: his ESPN headshot, else his cut-out). */
    private static Bitmap scorerPhoto(Context c, Ask a) {
        String club = a.scoring == 2 ? a.awayName : a.homeName;
        String espn = a.athleteId == null ? "" : a.athleteId.trim();
        String url = PlayerFaces.resolve(PlayerFaces.NET, PlayerFaces.store(c), System.currentTimeMillis(), a.scorer, club, espn.isEmpty() ? null : espn, null);
        if ((url == null || url.isEmpty()) && !espn.isEmpty()) url = FixturePosters.headshot(espn);
        return url == null || url.isEmpty() ? null : PlayerFaces.picture(c, url, ClubLeads.PHOTO_PX);
    }

    /**
     * The trophy alert's six: one real player of each of six different clubs of the competition (LivePopUpPlates.six: the
     * scoring side's club, the other of the match's, then the table's top clubs), each with his photo read now from the
     * picture cache; a club whose photo does not come is passed over for the next.
     */
    static List<LivePopUpPlates.Pick> six(Context c, ClubLeads.Kept kept, Ask a) {
        Map<String, LivePopUpPlates.Pick> byClub = new LinkedHashMap<>();
        if (kept != null) {
            for (ClubLeads.Lead l : kept.leads.values()) {
                LivePopUpPlates.Pick p = new LivePopUpPlates.Pick(l.club, l.name, l.headshot);
                p.clubName = l.clubName;
                p.playerId = l.id;
                byClub.put(l.club, p);
            }
        }
        List<String> order = kept == null ? new ArrayList<>() : kept.order;
        List<LivePopUpPlates.Pick> out = new ArrayList<>();
        // asked again with the clubs whose photos did not come left out, until six are drawn or none are left
        for (int round = 0; round < 3; round++) {
            out = LivePopUpPlates.six(order, a.homeId, a.awayId, a.scoring, byClub);
            boolean all = true;
            for (LivePopUpPlates.Pick p : out) {
                if (p.photo == null) p.photo = PlayerFaces.picture(c, p.photoUrl, ClubLeads.PHOTO_PX);
                if (p.photo == null) {
                    byClub.remove(p.club);
                    all = false;
                }
            }
            if (all) break;
        }
        List<LivePopUpPlates.Pick> shown = new ArrayList<>();
        for (LivePopUpPlates.Pick p : out) if (p.photo != null) shown.add(p);
        return shown;
    }

    /**
     * What the plates will want for a game read now and kept (ClubLeads.warm: the competition's clubs in order, the match's
     * two clubs' players and the top clubs', their photos), once per game while a plate style is chosen, so its moments'
     * plates come at once. Off the main thread.
     */
    public static void warm(Context c, String slug, String homeId, String awayId) {
        try {
            ClubLeads.warm(c, slug, homeId, awayId);
        } catch (RuntimeException | OutOfMemoryError ignored) {
            // tried again for the next game
        }
    }

    /**
     * Pure: a goal's row in the game's goals ({key, player, minute, "home"/"away", kind, ESPN id}) by its scorer: the last
     * one by him (his name as the pop-up has it, its mark left off; a surname alone matches the whole name's end); null for
     * none.
     */
    public static String[] goalRow(java.util.List<String[]> goals, String scorer) {
        String s = scorer == null ? "" : scorer.replaceAll("(?i)\\s*\\((og|pen)\\)\\s*$", "").trim().toLowerCase(java.util.Locale.ROOT);
        if (goals == null || s.isEmpty()) return null;
        String[] got = null;
        for (String[] g : goals) {
            if (g == null || g.length < 4 || g[1] == null) continue;
            String p = g[1].trim().toLowerCase(java.util.Locale.ROOT);
            if (p.equals(s) || p.endsWith(" " + s) || s.endsWith(" " + p)) got = g;
        }
        return got;
    }

    // ---- shown ------------------------------------------------------------------------------------------------------------

    /**
     * A plate up in parent (over the picture, at index: under the menus) at x, y (pixels on the parent), its size the
     * plate's: springing from its corner nearest the screen's (sw by sh), sound in and out, away after hold ms (or sooner:
     * dismiss), gone() once it has gone. Returns the view.
     */
    public static LivePopUpView show(FrameLayout parent, int index, Bitmap plate, String kind, int x, int y, int sw, int sh, long hold,
            boolean still, LivePopUpView.Sound sound, Runnable gone) {
        return show(parent, index, plate, kind, x, y, sw, sh, hold, still, sound, gone, LivePopUpView.SPRING, 0);
    }

    /** As show; a card poster's with its look's way in (motion: PosterPops.motion) and its bar's height in pixels (band). */
    public static LivePopUpView show(FrameLayout parent, int index, Bitmap plate, String kind, int x, int y, int sw, int sh, long hold,
            boolean still, LivePopUpView.Sound sound, Runnable gone, int motion, int band) {
        LivePopUpView v = new LivePopUpView(parent.getContext());
        v.motion(motion, band);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(plate.getWidth(), plate.getHeight(), Gravity.TOP | Gravity.START);
        lp.leftMargin = x;
        lp.topMargin = y;
        v.setLayoutParams(lp);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (index >= 0 && index <= parent.getChildCount()) parent.addView(v, index);
        else parent.addView(v);
        float[] pv = LivePopUpPlates.pivot(x, y, plate.getWidth(), plate.getHeight(), sw, sh);
        v.show(kind, plate, hold, still, pv[0], pv[1], sound, gone);
        return v;
    }
}
