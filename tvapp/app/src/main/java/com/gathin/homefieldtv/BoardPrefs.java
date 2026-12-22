package com.gathin.homefieldtv;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;

/**
 * The scoreboard's settings in Homefield TV's player, as the launcher keeps them for its board over TiviMate: the board
 * and the logo's cover on or off, its look (By competition unless picked), its size and its corner, the swishes; and the
 * board's own lettering. Kept on this TV. All of them are set in the scoreboard and logo menu over the player (hold OK
 * while a channel plays full screen: BoardMenu); Settings has no page for them.
 */
final class BoardPrefs {
    private BoardPrefs() {}

    private static final String PREFS = "scoreboard";

    /**
     * Where the scoreboard and the cover over the channel's logo sit, and how big, as the launcher's BoardPlace keeps them:
     * fractions of the screen, the board by its left, top and height (its width follows its words), the cover by its
     * left, top, width and height. Kept a channel at a time (one channel's broadcaster puts its own board and logo where
     * it does), a channel with none of its own taking the last set on any, else the standard places, where most
     * broadcasters put theirs: the scoreboard top left, over their own, and the cover top right, over their logo.
     */
    static final class Place {
        float bx, by, bh, lx, ly, lw, lh;
        /** The board's width as a multiple of its natural one (1: as its words need), kept 8 to 18 tenths. */
        float ww = 1f;

        static final float MIN_H = 0.03f, MAX_H = 0.12f, MIN_W = 0.03f, MAX_W = 0.3f, MIN_LH = 0.02f, MAX_LH = 0.2f, MIN_WW = 0.8f, MAX_WW = 1.8f;

        static Place standard() {
            Place p = new Place();
            p.bx = 0.045f;
            p.by = 0.045f;
            p.bh = 0.045f;
            p.lx = 0.855f;
            p.ly = 0.045f;
            p.lw = 0.1f;
            p.lh = 0.065f;
            return p;
        }

        /** Pure: as kept, "bx,by,bh,lx,ly,lw,lh" and, when stretched, ",ww"; null for words that aren't one. */
        static Place parse(String s) {
            if (s == null) return null;
            String[] f = s.split(",");
            if (f.length != 7 && f.length != 8) return null;
            try {
                Place p = new Place();
                p.bx = Float.parseFloat(f[0]);
                p.by = Float.parseFloat(f[1]);
                p.bh = Float.parseFloat(f[2]);
                p.lx = Float.parseFloat(f[3]);
                p.ly = Float.parseFloat(f[4]);
                p.lw = Float.parseFloat(f[5]);
                p.lh = Float.parseFloat(f[6]);
                if (f.length == 8) p.ww = clamp(Float.parseFloat(f[7]), MIN_WW, MAX_WW);
                return p;
            } catch (NumberFormatException e) {
                return null;
            }
        }

        String words() {
            return bx + "," + by + "," + bh + "," + lx + "," + ly + "," + lw + "," + lh + (ww == 1f ? "" : "," + ww);
        }

        /** Pure: the board's height times k alone (its width as it was: the stretch takes the change), kept on the screen. */
        void heightBoard(float k, float aspect) {
            float was = bh;
            bh = clamp(bh * k, MIN_H, MAX_H);
            ww = clamp(ww * was / bh, MIN_WW, MAX_WW);
            moveBoard(0, 0, aspect);
        }

        /** Pure: the board's width times k alone, kept on the screen. */
        void widthBoard(float k, float aspect) {
            ww = clamp(ww * k, MIN_WW, MAX_WW);
            moveBoard(0, 0, aspect);
        }

        /** Pure: the cover's height times k alone. */
        void heightLogo(float k) {
            lh = clamp(lh * k, MIN_LH, MAX_LH);
            moveLogo(0, 0);
        }

        /** Pure: the cover's width times k alone. */
        void widthLogo(float k) {
            lw = clamp(lw * k, MIN_W, MAX_W);
            moveLogo(0, 0);
        }

        /** Pure: every size back to the standard ones, the positions kept. */
        void resetSizes() {
            Place s = standard();
            bh = s.bh;
            ww = 1f;
            lw = s.lw;
            lh = s.lh;
            moveBoard(0, 0, 3f);
            moveLogo(0, 0);
        }

        /** Pure: the board moved by (dx, dy), kept on the screen (aspect: its width over its height as shares of the screen's). */
        void moveBoard(float dx, float dy, float aspect) {
            bx = clamp(bx + dx, 0, Math.max(0, 1 - bh * aspect));
            by = clamp(by + dy, 0, Math.max(0, 1 - bh));
        }

        /** Pure: the board's height (and so its width) times k, its top left kept, kept on the screen. */
        void sizeBoard(float k, float aspect) {
            bh = clamp(bh * k, MIN_H, MAX_H);
            moveBoard(0, 0, aspect);
        }

        /** Pure: the cover moved by (dx, dy), kept on the screen. */
        void moveLogo(float dx, float dy) {
            lx = clamp(lx + dx, 0, Math.max(0, 1 - lw));
            ly = clamp(ly + dy, 0, Math.max(0, 1 - lh));
        }

        /** Pure: the cover's size times k (both ways), its top left kept, kept on the screen. */
        void sizeLogo(float k) {
            lw = clamp(lw * k, MIN_W, MAX_W);
            lh = clamp(lh * k, MIN_LH, MAX_LH);
            moveLogo(0, 0);
        }

        static float clamp(float v, float lo, float hi) {
            return Math.max(lo, Math.min(hi, v));
        }
    }

    /** A channel's places: its own, else the last set on any channel, else the standard ones. */
    static Place place(Context c, String channelKey) {
        SharedPreferences p = prefs(c);
        Place own = Place.parse(p.getString("place." + (channelKey == null ? "" : channelKey), null));
        if (own != null) return own;
        Place last = Place.parse(p.getString("place.last", null));
        return last != null ? last : Place.standard();
    }

    static void setPlace(Context c, String channelKey, Place pl) {
        SharedPreferences.Editor e = prefs(c).edit().putString("place.last", pl.words());
        if (channelKey != null && !channelKey.isEmpty()) e.putString("place." + channelKey, pl.words());
        e.apply();
    }

    /** Every size back to the standard (the scoreboard's size, height and width, the logo's), the places kept: this channel's, or every channel's. */
    static void resetSizes(Context c, String channelKey, boolean every) {
        SharedPreferences p = prefs(c);
        SharedPreferences.Editor e = p.edit();
        for (String k : p.getAll().keySet()) {
            if (!k.startsWith("place.")) continue;
            if (!every && !k.equals("place.last") && !k.equals("place." + channelKey)) continue;
            Place pl = Place.parse(p.getString(k, null));
            if (pl == null) continue;
            pl.resetSizes();
            e.putString(k, pl.words());
        }
        e.apply();
    }

    /** Back to the standard places on every channel (the menu's Back to the standard places, Every channel). */
    static void resetAllPlaces(Context c) {
        SharedPreferences p = prefs(c);
        SharedPreferences.Editor e = p.edit();
        for (String k : p.getAll().keySet()) if (k.startsWith("place.")) e.remove(k);
        e.apply();
    }

    /** Back to the standard places for this channel (and the default for the rest). */
    static void resetPlace(Context c, String channelKey) {
        SharedPreferences.Editor e = prefs(c).edit().remove("place.last");
        if (channelKey != null) e.remove("place." + channelKey);
        e.apply();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /**
     * The menu's "Scoreboard" switch, as the launcher's over TiviMate (BoardCover.boardShown): on, the board over a match;
     * off, the board, what slides out beside it and its pop-ups (the strap, the kick-off's, the line-ups before kick-off)
     * away until it is switched on again, the logo's cover staying as its own switch says, and the game followed
     * underneath (its clock and score go on, so it comes back right). The phone's Scoreboard switch sets it too.
     */
    static boolean on(Context c) {
        return switched(c).getBoolean("on", true);
    }

    static void setOn(Context c, boolean on) {
        switched(c).edit().putBoolean("on", on).apply();
    }

    /** Set once the three switches kept before (Scoreboard, Logo cover, Logo cover only) became the menu's two (Nov 2026). */
    private static final String TWO_SWITCHES = "two_switches";

    /** The settings, with the three switches kept before made the two the menu has (once). */
    private static SharedPreferences switched(Context c) {
        SharedPreferences p = prefs(c);
        if (!p.getBoolean(TWO_SWITCHES, false)) {
            boolean[] two = twoSwitches(p.getBoolean("on", true), p.getBoolean("logo", true), p.getBoolean("logo_only", false));
            p.edit().putBoolean("on", two[0]).putBoolean("logo", two[1]).remove("logo_only").putBoolean(TWO_SWITCHES, true).apply();
        }
        return p;
    }

    /**
     * Pure: the menu's two switches {Scoreboard, Logo's cover} for the three kept before, showing what they showed: Logo
     * cover only, the cover alone; the scoreboard off, nothing; else the board, with the cover if it was on.
     */
    static boolean[] twoSwitches(boolean on, boolean logo, boolean logoOnly) {
        if (logoOnly) return new boolean[]{false, true};
        if (!on) return new boolean[]{false, false};
        return new boolean[]{true, logo};
    }

    /**
     * What the board shows before kick-off (PreKick): the countdown and the facts' strip (the default), the countdown
     * only, or the kick-off's time as before. The phone's "Before kick-off" sets it too (board.prekick).
     */
    static String preKick(Context c) {
        return com.gathin.broadcast.PreKick.of(prefs(c).getString(com.gathin.broadcast.PreKick.KEY, null));
    }

    static void setPreKick(Context c, String mode) {
        prefs(c).edit().putString(com.gathin.broadcast.PreKick.KEY, com.gathin.broadcast.PreKick.of(mode)).apply();
    }

    /**
     * The card reveal before a moment's stats (FixturePosters): the fixture poster (the default) or the classic card.
     * The phone's "Card reveal" sets it too (board.card_reveal).
     */
    static String cardReveal(Context c) {
        android.content.SharedPreferences p = prefs(c);
        // once: the fixture poster back as the choice for every moment (the owner asked for it as the default everywhere)
        if (!p.getBoolean("card_reveal_poster_once", false)) {
            p.edit().putString(com.gathin.broadcast.FixturePosters.KEY, com.gathin.broadcast.FixturePosters.POSTER)
                    .putBoolean("card_reveal_poster_once", true).apply();
        }
        return com.gathin.broadcast.FixturePosters.of(p.getString(com.gathin.broadcast.FixturePosters.KEY, null));
    }

    static void setCardReveal(Context c, String mode) {
        prefs(c).edit().putString(com.gathin.broadcast.FixturePosters.KEY, com.gathin.broadcast.FixturePosters.of(mode)).apply();
    }

    /** The look (BoardBug.Style), By competition unless picked. */
    static BoardBug.Style style(Context c) {
        String s = prefs(c).getString("style", BoardBug.Style.COMPETITION.name());
        BoardBug.Style st = BoardBug.Style.of(s);
        // The 3D kits need the shirts' pictures the launcher makes; the TV app draws the board's own looks.
        return st == BoardBug.Style.KITS ? BoardBug.Style.COMPETITION : st;
    }

    /** A look chosen: one of My scoreboards in use is let go (the look as chosen shows), as the launcher's. */
    static void setStyle(Context c, BoardBug.Style s) {
        prefs(c).edit().putString("style", s.name()).remove(CUSTOM).apply();
    }

    private static final String CUSTOM = "custom";

    /** The family's own board in use (My scoreboards: its id), or null for the look as chosen. Kept on this TV. */
    static String customId(Context c) {
        String id = prefs(c).getString(CUSTOM, null);
        return id == null || id.isEmpty() ? null : id;
    }

    /** One of My scoreboards in use (its id), or null to go back to the look as chosen. */
    static void setCustom(Context c, String id) {
        if (id == null || id.isEmpty()) prefs(c).edit().remove(CUSTOM).apply();
        else prefs(c).edit().putString(CUSTOM, id).apply();
    }

    // ---- by hand (the launcher's "Scoreboard and logo, by hand") -------------------------------------------------------

    /** By hand: twelve hours at most; NO_GAME: the logo's cover alone; "": the channel's own game; else a game's id. */
    static final long HAND_MS = 12 * 3_600_000L;
    static final String NO_GAME = "-";

    /** Whether the scoreboard and the logo's cover are up by hand now (kept until switched off, twelve hours at most). */
    static boolean handOn(Context c) {
        SharedPreferences p = prefs(c);
        return p.getBoolean("hand", false) && System.currentTimeMillis() < p.getLong("hand_until", 0);
    }

    /** The game chosen by hand ("": the channel's own, NO_GAME: the logo alone, else a game's id). */
    static String handGame(Context c) {
        return prefs(c).getString("hand_game", "");
    }

    /** Up by hand for a game (null: switched off); the label is what the menu says. */
    static void setHand(Context c, boolean on, String game, String label) {
        SharedPreferences.Editor e = prefs(c).edit();
        if (!on) e.putBoolean("hand", false).remove("hand_game").remove("hand_label").remove("hand_until");
        else e.putBoolean("hand", true).putString("hand_game", game == null ? "" : game).putString("hand_label", label == null ? "" : label)
                .putLong("hand_until", System.currentTimeMillis() + HAND_MS);
        e.apply();
    }

    static String handLabel(Context c) {
        return prefs(c).getString("hand_label", "");
    }

    /**
     * Pure: the by-hand line's next choice, step on (1) or back (-1) from now (null: off; "": the game on the channel;
     * NO_GAME: the logo only; else a game's id): off, the game on the channel, each of the games, the logo only, round.
     */
    static String nextHand(String now, java.util.List<String> ids, int step) {
        java.util.List<String> all = new java.util.ArrayList<>();
        all.add(null);
        all.add("");
        for (String id : ids) if (id != null && !id.isEmpty() && !NO_GAME.equals(id)) all.add(id);
        all.add(NO_GAME);
        int at = all.indexOf(now);
        if (at < 0) at = 1;
        return all.get(((at + step) % all.size() + all.size()) % all.size());
    }

    /** Pure: the by-hand line in words. */
    static String handWords(boolean on, String game, String label) {
        if (!on) return "Off";
        if (NO_GAME.equals(game)) return "The logo only";
        if (game == null || game.isEmpty()) return "The channel's game";
        return label == null || label.isEmpty() ? "A game" : label;
    }

    /** The looks offered, in the launcher's order (all but the 3D kits). */
    static BoardBug.Style[] looks() {
        java.util.List<BoardBug.Style> out = new java.util.ArrayList<>();
        out.add(BoardBug.Style.COMPETITION);
        for (BoardBug.Style s : BoardBug.Style.values()) if (s != BoardBug.Style.KITS && s != BoardBug.Style.COMPETITION) out.add(s);
        return out.toArray(new BoardBug.Style[0]);
    }

    /** The line-ups' tab swish as anything slides out beside the board: on unless switched off. */
    static boolean swishOn(Context c) {
        return prefs(c).getBoolean("swish", true);
    }

    static void setSwishOn(Context c, boolean on) {
        prefs(c).edit().putBoolean("swish", on).apply();
    }

    /** The pop-up sound chosen (Sfx.POP_SOUNDS: Mixed unless another is chosen), synced as board.pop.sound. */
    static String popSound(Context c) {
        return com.gathin.broadcast.Sfx.popSetting(prefs(c).getString(com.gathin.broadcast.Sfx.KEY_POP, null));
    }

    static void setPopSound(Context c, String sound) {
        prefs(c).edit().putString(com.gathin.broadcast.Sfx.KEY_POP, com.gathin.broadcast.Sfx.popSetting(sound)).apply();
    }

    /**
     * The sound a pop-out plays as it comes in (in) or goes out, as the pop-up sound chosen has it: detailed, one that
     * stays up to be read (stats, line-ups, Coming up), else a quick one (a goal, a card, an alert).
     */
    static String popSfx(Context c, boolean detailed, boolean in) {
        return com.gathin.broadcast.Sfx.popSound(popSound(c), detailed, in);
    }

    /** The family's swish as a goal's new score comes out on the board: on unless switched off. */
    static boolean scoreSwishOn(Context c) {
        return prefs(c).getBoolean("score_swish", true);
    }

    static void setScoreSwishOn(Context c, boolean on) {
        prefs(c).edit().putBoolean("score_swish", on).apply();
    }

    /**
     * Pure: whether a Lab sound is heard: only while what it is for is up on the screen (and not faded away), and only
     * with the swish switched on (the launcher's BoardLab.heard).
     */
    static boolean heard(boolean up, float alpha, boolean swishOn) {
        return up && alpha >= 0.05f && swishOn;
    }

    private static final java.util.Map<Integer, Typeface> outfits = new java.util.HashMap<>();

    /**
     * Outfit at a weight for the board's words, as the launcher's ScoreCard.outfit: each weight its own resource with the
     * weight set in it (asking the variable font file for a weight draws its thin default instance).
     */
    static Typeface outfit(Context c, int weight) {
        int w = weight >= 800 ? 800 : weight >= 700 ? 700 : weight >= 600 ? 600 : 500;
        Typeface t = outfits.get(w);
        if (t != null) return t;
        int res = w == 800 ? R.font.outfit_extrabold : w == 700 ? R.font.outfit_bold : w == 600 ? R.font.outfit_semibold : R.font.outfit_medium;
        try {
            t = c.getResources().getFont(res);
        } catch (RuntimeException e) {
            t = Typeface.create(Dark.outfit, w >= 700 ? Typeface.BOLD : Typeface.NORMAL);
        }
        outfits.put(w, t);
        return t;
    }

    /** A milestone's gold and a booking's yellow (the launcher's Milestones), for the alerts beside the board. */
    static final int GOLD = 0xFFFFC21A, YELLOW = 0xFFFFD21F;

    /**
     * Pure: a turn from one page to the next at t (0 to 1), as the launcher's BoardStats.turnParts: {the last one's way
     * gone (0 to 1), its strength, this one's way still to come (1 to 0), its strength}: the last gone before this one
     * shows, so the two never overlap.
     */
    static float[] turnParts(float t) {
        if (t >= 1f) return new float[]{1f, 0f, 0f, 1f};
        if (t < 0.5f) {
            float p = t / 0.5f;
            return new float[]{p, 1f - p, 1f, 0f};
        }
        float p = (t - 0.5f) / 0.5f;
        return new float[]{1f, 0f, 1f - p, p};
    }

    // ---- the launcher's other switches for the board ----------------------------------------------------------------

    /** The alerts sliding out beside the board (goals, cards, subs, VAR, added time, half and full time): on unless off. */
    /** The stats beside the scoreboard (BoardStats) a few times a game: on unless switched off. */
    static boolean statsOn(Context c) {
        return prefs(c).getBoolean("stats_side", true);
    }

    static void setStatsOn(Context c, boolean on) {
        prefs(c).edit().putBoolean("stats_side", on).apply();
    }

    /** One group of the stats (SideStats.GROUPS, by its key) shown: on unless switched off ("": no switch, always). */
    static boolean statOn(Context c, String key) {
        return key == null || key.isEmpty() || prefs(c).getBoolean("stat_" + key, true);
    }

    static void setStatOn(Context c, String key, boolean on) {
        prefs(c).edit().putBoolean("stat_" + key, on).apply();
    }

    /** The stats' quick line after a card or a substitution (its group, SideStats.AFTER: "After cards and subs"): on unless off. */
    static boolean afterOn(Context c) {
        return statOn(c, com.gathin.broadcast.SideStats.AFTER);
    }

    static boolean dropsOn(Context c) {
        return prefs(c).getBoolean("drops", true);
    }

    static void setDropsOn(Context c, boolean on) {
        prefs(c).edit().putBoolean("drops", on).apply();
    }

    /**
     * Notifications (PopUps): out of the board as always (OUT, the default) or up on the screen as a card of their own
     * (SCREEN); every kind the same way. Synced with the phones as board.notify.
     */
    static String notifyMode(Context c) {
        return com.gathin.broadcast.PopUps.mode(prefs(c).getString(com.gathin.broadcast.PopUps.KEY_MODE, null));
    }

    static void setNotifyMode(Context c, String mode) {
        prefs(c).edit().putString(com.gathin.broadcast.PopUps.KEY_MODE, com.gathin.broadcast.PopUps.mode(mode)).apply();
    }

    /** Where a pop-up on screen goes with the board at the top (true) or at the bottom: each kept apart (board.notify.top, .bottom). */
    static String notifyPlace(Context c, boolean boardTop) {
        String key = boardTop ? com.gathin.broadcast.PopUps.KEY_TOP : com.gathin.broadcast.PopUps.KEY_BOTTOM;
        return com.gathin.broadcast.PopUps.place(prefs(c).getString(key, null), boardTop);
    }

    static void setNotifyPlace(Context c, boolean boardTop, String place) {
        String key = boardTop ? com.gathin.broadcast.PopUps.KEY_TOP : com.gathin.broadcast.PopUps.KEY_BOTTOM;
        prefs(c).edit().putString(key, com.gathin.broadcast.PopUps.place(place, boardTop)).apply();
    }

    /** How big a pop-up on screen is against the board's own strip (PopUps.SIZES; 1.5x unless chosen), synced as board.notify.size. */
    static String notifySize(Context c) {
        return com.gathin.broadcast.PopUps.size(prefs(c).getString(com.gathin.broadcast.PopUps.KEY_SIZE, null));
    }

    static void setNotifySize(Context c, String size) {
        prefs(c).edit().putString(com.gathin.broadcast.PopUps.KEY_SIZE, com.gathin.broadcast.PopUps.size(size)).apply();
    }

    /** The look of a pop-up on screen (PopUps.LOOKS: the broadcast pop-ups unless the board's own style is chosen), synced as board.notify.look. */
    static String notifyLook(Context c) {
        return com.gathin.broadcast.PopUps.look(prefs(c).getString(com.gathin.broadcast.PopUps.KEY_LOOK, null));
    }

    static void setNotifyLook(Context c, String look) {
        prefs(c).edit().putString(com.gathin.broadcast.PopUps.KEY_LOOK, com.gathin.broadcast.PopUps.look(look)).apply();
    }

    /** The match card before kick-off, at half time and at full time, then the stats (MatchCard): on unless off. */
    static boolean matchCardOn(Context c) {
        return prefs(c).getBoolean(com.gathin.broadcast.MatchCard.KEY, true);
    }

    static void setMatchCardOn(Context c, boolean on) {
        prefs(c).edit().putBoolean(com.gathin.broadcast.MatchCard.KEY, on).apply();
    }

    /** VAR explained: a check out of the board as it starts, then the decision and its why. On unless off. */
    static boolean varExplainedOn(Context c) {
        return prefs(c).getBoolean("var", true);
    }

    static void setVarExplainedOn(Context c, boolean on) {
        prefs(c).edit().putBoolean("var", on).apply();
    }

    /** Player in focus (Spotlight), cards and bans (Bans), the aggregate bar (TwoLegs): each on unless switched off. */
    static boolean spotlightOn(Context c) {
        return prefs(c).getBoolean(com.gathin.broadcast.Spotlight.KEY, true);
    }

    static void setSpotlightOn(Context c, boolean on) {
        prefs(c).edit().putBoolean(com.gathin.broadcast.Spotlight.KEY, on).apply();
    }

    static boolean bansOn(Context c) {
        return prefs(c).getBoolean(com.gathin.broadcast.Bans.KEY, true);
    }

    static void setBansOn(Context c, boolean on) {
        prefs(c).edit().putBoolean(com.gathin.broadcast.Bans.KEY, on).apply();
    }

    static boolean aggregateOn(Context c) {
        return prefs(c).getBoolean(com.gathin.broadcast.TwoLegs.KEY, true);
    }

    static void setAggregateOn(Context c, boolean on) {
        prefs(c).edit().putBoolean(com.gathin.broadcast.TwoLegs.KEY, on).apply();
    }

    /**
     * The kick-off pop-up's style (and the restart's after a goal, and the second half's): "strap" (in my scoreboard's look,
     * whichever look the board is in, folding into it where it is: a new install's), "classic" (crests, trophy and teams),
     * one of the pop-up looks ("look_" and its name: PopLooks) or "off", as on the phone. Once, a pop-up that was on (the
     * classic, the only one here before) was switched to the strap, as the family asked (followBoard); off stays off. A
     * style picked here or on another device (PopLooks.KEY_PICK, synced) is the one, once there is one.
     */
    static String popupStyle(Context c) {
        SharedPreferences p = prefs(c);
        String pick = com.gathin.broadcast.PopLooks.known(p.getString(com.gathin.broadcast.PopLooks.KEY_PICK, null));
        if (pick != null) return pick;
        if (!p.getBoolean(FOLLOWS_BOARD, false)) {
            p.edit().putString("popup_style", followBoard(p.getString("popup_style", null), p.getBoolean("popup", true)))
                    .putBoolean(FOLLOWS_BOARD, true).apply();
        }
        String s = com.gathin.broadcast.PopLooks.known(p.getString("popup_style", null));
        return s != null ? s : "strap";
    }

    /** A style picked: kept, and kept as the pick the family's devices share. */
    static void setPopupStyle(Context c, String style) {
        prefs(c).edit().putString("popup_style", style).putString(com.gathin.broadcast.PopLooks.KEY_PICK, style).apply();
    }

    /** The kick-off pop-up (and the second half's, and after a goal), in either style: on unless off. */
    static boolean popupOn(Context c) {
        return !"off".equals(popupStyle(c));
    }

    /** Set once the pop-up was switched to follow the board (Nov 2026). */
    private static final String FOLLOWS_BOARD = "popup_follows_board";

    /**
     * Pure: the pop-up's style after the one switch to the board's look: the strap for one that was on (the old switch,
     * or the classic); off stays off; the strap stays.
     */
    static String followBoard(String style, boolean wasOn) {
        if ("off".equals(style)) return "off";
        if (style == null) return wasOn ? "strap" : "off";
        // a look was picked after the switch (there were none before it): kept
        if (com.gathin.broadcast.PopLooks.isLook(style) || com.gathin.broadcast.PopLooks.isPlate(style)) return style;
        return "strap";
    }

    /** The pop-up's styles, in the order OK and the arrows step through them: the strap, classic, the looks, off. */
    static final String[] POPUPS = com.gathin.broadcast.PopLooks.styles();

    /** Pure: the style step away from style (1 the next, -1 the one before), round them all. */
    static String nextPopup(String style, int step) {
        return com.gathin.broadcast.PopLooks.step(style, step);
    }

    /** Pure: a style in words, as the phone's settings say it. */
    static String popupWords(String style) {
        String look = com.gathin.broadcast.PopLooks.words(style);
        if (look != null) return look;
        return "strap".equals(style) ? "In my scoreboard's look" : "classic".equals(style) ? "Classic" : "Off";
    }

    /** The full-time table and stats (lower thirds from the bottom of the picture, FullTime): on unless off. */
    static boolean fullTimeOn(Context c) {
        return prefs(c).getBoolean("fulltime", true);
    }

    static void setFullTimeOn(Context c, boolean on) {
        prefs(c).edit().putBoolean("fulltime", on).apply();
    }

    /** A story card's switch (Stories.KEY_REPLAY, KEY_TABLE, KEY_FT; synced as board.story.*): on unless off. */
    static boolean storyOn(Context c, String key) {
        android.content.SharedPreferences p = prefs(c);
        // The full-time summary in the middle (score, scorers, man of the match) off: the fixture poster says full time
        // instead (asked for). Switched off once; on again only if chosen in the menu.
        if (!p.getBoolean("story_ft_off_once", false)) {
            p.edit().putBoolean(com.gathin.broadcast.Stories.KEY_FT, false).putBoolean("story_ft_off_once", true).apply();
        }
        return p.getBoolean(key, !com.gathin.broadcast.Stories.KEY_FT.equals(key));
    }

    static void setStoryOn(Context c, String key, boolean on) {
        prefs(c).edit().putBoolean(key, on).apply();
    }

    /** Coming up: the games on the family's channels in a match's build-up and after it (ComingUp.KEY; synced as board.comingup): on unless off. */
    static boolean comingUpOn(Context c) {
        return prefs(c).getBoolean(com.gathin.broadcast.ComingUp.KEY, true);
    }

    static void setComingUpOn(Context c, boolean on) {
        prefs(c).edit().putBoolean(com.gathin.broadcast.ComingUp.KEY, on).apply();
    }

    /**
     * Coming up's look (ComingUp.LOOK_KEY; synced as board.comingup_style): ComingUp.DEFAULT, the Studio sofa, or another of
     * the matchday posters' looks or Auto (PosterLooks), ComingUp.COLLAGE, the collage posters, ComingUp.POSTER, the
     * posters with the players' photos, or ComingUp.COMPACT, the panels with the crests. Once, a TV still on the collage
     * (the old default) comes to the sofa (ComingUp.SOFA_MOVED_KEY, noted in MOVES: the board's own settings are left
     * as they are when there is nothing to move).
     */
    static String comingUpLook(Context c) {
        SharedPreferences p = prefs(c);
        String saved = p.getString(com.gathin.broadcast.ComingUp.LOOK_KEY, null);
        SharedPreferences once = c.getApplicationContext().getSharedPreferences(MOVES, Context.MODE_PRIVATE);
        if (!once.getBoolean(com.gathin.broadcast.ComingUp.SOFA_MOVED_KEY, false)) {
            // once: a TV still on the collage (the old default) comes to the Studio sofa; a look chosen after stays
            once.edit().putBoolean(com.gathin.broadcast.ComingUp.SOFA_MOVED_KEY, true).apply();
            if (com.gathin.broadcast.ComingUp.COLLAGE.equals(saved)) {
                p.edit().putString(com.gathin.broadcast.ComingUp.LOOK_KEY, com.gathin.broadcast.ComingUp.DEFAULT).apply();
            }
            return com.gathin.broadcast.ComingUp.moved(saved, false);
        }
        return com.gathin.broadcast.ComingUp.look(saved);
    }

    /** The TV's own one-time moves (Coming up's to the Studio sofa): never synced, never among the board's settings. */
    static final String MOVES = "coming_up_moves";

    static void setComingUpLook(Context c, String look) {
        prefs(c).edit().putString(com.gathin.broadcast.ComingUp.LOOK_KEY, com.gathin.broadcast.ComingUp.look(look)).apply();
    }

    /** The classic line-ups before kick-off: on unless off. */
    static boolean lineupsOn(Context c) {
        return prefs(c).getBoolean("lineups", true);
    }

    static void setLineupsOn(Context c, boolean on) {
        prefs(c).edit().putBoolean("lineups", on).apply();
    }

    /** Broadcast mode's key in the scoreboard's preferences, and its name in the family's sync (SYNC.md, TvSettingsList). */
    static final String BROADCAST = "broadcast", BROADCAST_SYNC = "board.broadcast";

    /**
     * Broadcast mode: the ad breaks around a match filled as a broadcast would (BreakIntros, BreakProgramme): the
     * competition's intro, a few highlights, the stats, and the look-ahead that times them. On unless off; off, the channel
     * plays live as normal, nothing in its breaks and nothing read ahead. Its finer switches (Break intros, Look ahead for
     * breaks, Highlights in breaks, Stats in breaks) count only with it on. Shared with the phones (board.broadcast); the
     * finer switches are this TV's own.
     */
    static boolean broadcastOn(Context c) {
        return prefs(c).getBoolean(BROADCAST, true);
    }

    static void setBroadcastOn(Context c, boolean on) {
        prefs(c).edit().putBoolean(BROADCAST, on).apply();
    }

    /** Highlights in breaks (BreakProgramme: official clips in YouTube's own player): on unless off, with Broadcast mode. */
    static boolean breakClipsOn(Context c) {
        return prefs(c).getBoolean("break_clips", true);
    }

    static void setBreakClipsOn(Context c, boolean on) {
        prefs(c).edit().putBoolean("break_clips", on).apply();
    }

    /** Stats in breaks (BreakProgramme: the match's facts drawn as pages): on unless off, with Broadcast mode. */
    static boolean breakStatsOn(Context c) {
        return prefs(c).getBoolean("break_stats", true);
    }

    static void setBreakStatsOn(Context c, boolean on) {
        prefs(c).edit().putBoolean("break_stats", on).apply();
    }

    /** The match graphics (MatchGfx) of a group (MatchGfx.GROUP_*): on unless off. */
    static boolean gfxOn(Context c, String group) {
        return group != null && prefs(c).getBoolean(group, true);
    }

    static void setGfxOn(Context c, String group, boolean on) {
        prefs(c).edit().putBoolean(group, on).apply();
    }

    /** Whether a break gets anything: Broadcast mode on and one of intros, highlights or stats with it. */
    static boolean breaksWanted(Context c) {
        return broadcastOn(c) && (breakIntrosOn(c) || breakClipsOn(c) || breakStatsOn(c));
    }

    /** Whether a break gets its programme after the intro (Broadcast mode on, highlights or stats with it). */
    static boolean programmeWanted(Context c) {
        return broadcastOn(c) && (breakClipsOn(c) || breakStatsOn(c));
    }

    /**
     * Break intros (BreakIntros): the competition's title sequence as the channel goes to an ad break in the build-up, at
     * half time and at full time; on unless off, and only with Broadcast mode on (introsWanted). This TV's own (its videos
     * are), not shared with the phones.
     */
    static boolean breakIntrosOn(Context c) {
        return prefs(c).getBoolean("break_intros", true);
    }

    /** Break intros on with Broadcast mode. */
    static boolean introsWanted(Context c) {
        return broadcastOn(c) && breakIntrosOn(c);
    }

    static void setBreakIntrosOn(Context c, boolean on) {
        prefs(c).edit().putBoolean("break_intros", on).apply();
    }

    /**
     * Look ahead for breaks (BreakIntros' look-ahead, AheadWatch): on a channel showing a match around now the picture
     * plays a little further behind live and is read before it is shown, so an intro ends as the break starts and the
     * break's programme hands back as the match returns. On unless off, and only with Broadcast mode on; off, the breaks
     * are seen as they show.
     */
    static boolean lookAheadOn(Context c) {
        return prefs(c).getBoolean("look_ahead", true);
    }

    static void setLookAheadOn(Context c, boolean on) {
        prefs(c).edit().putBoolean("look_ahead", on).apply();
    }

    /** The look-ahead's memory of the match a channel showed today (its kick-off, ms; 0: none), so its next start knows. */
    static long aheadGame(Context c, String channelKey) {
        return channelKey == null || channelKey.isEmpty() ? 0 : prefs(c).getLong(AHEAD_GAME + channelKey, 0);
    }

    /** A channel's match kept for its next start; those over two days ago let go as it is written. */
    static void setAheadGame(Context c, String channelKey, long kickoff) {
        if (channelKey == null || channelKey.isEmpty()) return;
        SharedPreferences p = prefs(c);
        SharedPreferences.Editor e = p.edit().putLong(AHEAD_GAME + channelKey, kickoff);
        long old = System.currentTimeMillis() - 2 * 86_400_000L;
        for (java.util.Map.Entry<String, ?> x : p.getAll().entrySet()) {
            if (x.getKey().startsWith(AHEAD_GAME) && x.getValue() instanceof Long && (Long) x.getValue() < old) e.remove(x.getKey());
        }
        e.apply();
    }

    private static final String AHEAD_GAME = "ahead_game.";

    /**
     * The menu's "Logo's cover" switch (the launcher's logoOn): the cover over the channel's own logo while a match is on,
     * with the scoreboard or without it (the scoreboard off and the cover on is what "Logo cover only" was). On unless off.
     */
    static boolean logoOn(Context c) {
        return switched(c).getBoolean("logo", true);
    }

    static void setLogoOn(Context c, boolean on) {
        switched(c).edit().putBoolean("logo", on).apply();
    }

    // ---- the logo's look (the launcher's logo looks over TiviMate, CoverLooks) ----------------------------------------

    /**
     * The cover's look as it came: the channel's own logo on a plate in the scoreboard's look (CoverArt), what the cover
     * has always been here, so what the family had stays as it was until they pick another.
     */
    static final String CHANNEL_LOGO = "CHANNEL";

    /**
     * The looks the menu offers, in its order: the channel's own logo first (as it came), then the launcher's over TiviMate
     * that both apps draw the same (CoverLooks: Glass, Mark only, Plain, both Broadcasts, the competition's logo, the
     * Scoreboard Lab's five), as the launcher's Scoreboard card orders them.
     */
    static String[] logoLooks() {
        com.gathin.broadcast.CoverLooks.Look[] all = com.gathin.broadcast.CoverLooks.Look.values();
        String[] out = new String[all.length + 1];
        out[0] = CHANNEL_LOGO;
        for (int i = 0; i < all.length; i++) out[i + 1] = all[i].name();
        return out;
    }

    /** The look chosen for the cover over the channel's logo: CHANNEL_LOGO, or a CoverLooks.Look's name. Kept on this TV. */
    static String logoLook(Context c) {
        return logoLookOf(prefs(c).getString("logo_look", CHANNEL_LOGO));
    }

    static void setLogoLook(Context c, String look) {
        prefs(c).edit().putString("logo_look", logoLookOf(look)).apply();
    }

    /** Pure: a kept look as one the menu offers (anything else, or none: the channel's own logo). */
    static String logoLookOf(String kept) {
        return com.gathin.broadcast.CoverLooks.Look.find(kept) != null ? kept : CHANNEL_LOGO;
    }

    /** Pure: the look step away from now (1 the next, -1 the one before), round the menu's list. */
    static String nextLogoLook(String now, int step) {
        String[] all = logoLooks();
        int at = 0;
        for (int i = 0; i < all.length; i++) if (all[i].equals(logoLookOf(now))) at = i;
        return all[Math.floorMod(at + step, all.length)];
    }

    /** Pure: a look in words, as the launcher's Scoreboard card names it. */
    static String logoLookWords(String look) {
        com.gathin.broadcast.CoverLooks.Look l = com.gathin.broadcast.CoverLooks.Look.find(look);
        return l == null ? "The channel's own logo" : l.label;
    }

    /**
     * The picture tag on the cover (Broadcast's box, the Lab's logos), as the launcher's: null for Auto, from the channel's
     * name (HD, UHD, 4K, with HDR or not), "" for none, or one set (CoverLooks.TAGS). Kept on this TV.
     */
    static String logoTag(Context c) {
        String t = prefs(c).getString("logo_tag", "AUTO");
        return tagOf(t);
    }

    static void setLogoTag(Context c, String tag) {
        prefs(c).edit().putString("logo_tag", tag == null ? "AUTO" : tag).apply();
    }

    /** Pure: a kept tag as a choice (AUTO, or anything not one of CoverLooks.TAGS: null for Auto). */
    static String tagOf(String kept) {
        if (kept == null || "AUTO".equals(kept)) return null;
        for (String t : com.gathin.broadcast.CoverLooks.TAGS) if (t != null && t.equals(kept)) return t;
        return null;
    }

    /** Whitebrook Road styles: which of the 54 (BrandStyles, 0 to COUNT - 1), as the launcher's Back a style and Next style. */
    static int logoStyle(Context c) {
        return com.gathin.broadcast.BrandStyles.clamp(prefs(c).getInt("logo_style", 0));
    }

    static void setLogoStyle(Context c, int n) {
        prefs(c).edit().putInt("logo_style", com.gathin.broadcast.BrandStyles.clamp(n)).apply();
    }

    /** Pure: the style step away from n, round the 54. */
    static int nextStyle(int n, int step) {
        return Math.floorMod(com.gathin.broadcast.BrandStyles.clamp(n) + step, com.gathin.broadcast.BrandStyles.COUNT);
    }

    /** What the Sports wordmark says is on ("" for Auto, from the game: premier league, football, f1; else SportsMark.WHATS). */
    static String logoWhat(Context c) {
        String w = prefs(c).getString("logo_what", "");
        for (String k : com.gathin.broadcast.SportsMark.WHATS) if (k.equals(w)) return w;
        return "";
    }

    static void setLogoWhat(Context c, String what) {
        prefs(c).edit().putString("logo_what", what == null ? "" : what).apply();
    }

    /** Pure: the next of the wordmark's choices (Auto first), step on or back, round. */
    static String nextWhat(String now, int step) {
        String[] all = com.gathin.broadcast.SportsMark.WHATS;
        int at = 0;
        for (int i = 0; i < all.length; i++) if (all[i].equals(now == null ? "" : now)) at = i;
        return all[Math.floorMod(at + step, all.length)];
    }

    /** A general channel (the family's name alone, no SPORTS), else a sports one (Whitebrook Road Sports). */
    static boolean logoNameOnly(Context c) {
        return prefs(c).getBoolean("logo_name_only", false);
    }

    static void setLogoNameOnly(Context c, boolean on) {
        prefs(c).edit().putBoolean("logo_name_only", on).apply();
    }

    /** The looks drawn whole's background (CoverLooks.GROUNDS: plate, frosted, tempered, smoked glass, transparent). */
    static int logoGround(Context c) {
        int g = prefs(c).getInt("logo_ground", com.gathin.broadcast.CoverLooks.PLATE);
        for (int k : com.gathin.broadcast.CoverLooks.GROUNDS) if (k == g) return g;
        return com.gathin.broadcast.CoverLooks.PLATE;
    }

    static void setLogoGround(Context c, int g) {
        prefs(c).edit().putInt("logo_ground", g).apply();
    }

    /** Pure: the next background, step on or back, round the five in the launcher's order. */
    static int nextGround(int g, int step) {
        int[] all = com.gathin.broadcast.CoverLooks.GROUNDS;
        int at = 0;
        for (int i = 0; i < all.length; i++) if (all[i] == g) at = i;
        return all[Math.floorMod(at + step, all.length)];
    }

    /** The competition's logo beside every look (the Premier League's, the Champions League's): on unless off. */
    static boolean logoComp(Context c) {
        return prefs(c).getBoolean("logo_comp", true);
    }

    static void setLogoComp(Context c, boolean on) {
        prefs(c).edit().putBoolean("logo_comp", on).apply();
    }

    /** LIVE along the cover's foot while the game is live: on unless off. */
    static boolean logoLive(Context c) {
        return prefs(c).getBoolean("logo_live", true);
    }

    static void setLogoLive(Context c, boolean on) {
        prefs(c).edit().putBoolean("logo_live", on).apply();
    }

    /** A channel's own logo choice, as the launcher's This channel's logo: null as the rest, LEAVE, CHANNEL_LOGO or a look. */
    static final String LEAVE = "LEAVE";

    static String channelLogo(Context c, String channelKey) {
        String k = channelKey == null ? "" : channelKey;
        if (k.isEmpty()) return null;
        String v = prefs(c).getString("logo_here." + k, null);
        return v == null || !(LEAVE.equals(v) || CHANNEL_LOGO.equals(v) || com.gathin.broadcast.CoverLooks.Look.find(v) != null) ? null : v;
    }

    static void setChannelLogo(Context c, String channelKey, String look) {
        if (channelKey == null || channelKey.isEmpty()) return;
        if (look == null) prefs(c).edit().remove("logo_here." + channelKey).apply();
        else prefs(c).edit().putString("logo_here." + channelKey, look).apply();
    }

    /** Pure: the channel's own choice step on or back: as the rest (null), leave the channel's own, then each look, round. */
    static String nextChannelLogo(String now, int step) {
        String[] looks = logoLooks();
        String[] all = new String[looks.length + 2];
        all[0] = null;
        all[1] = LEAVE;
        System.arraycopy(looks, 0, all, 2, looks.length);
        int at = 0;
        for (int i = 0; i < all.length; i++) if (java.util.Objects.equals(all[i], now)) at = i;
        return all[Math.floorMod(at + step, all.length)];
    }

    /** Pure: a channel's own choice in words (general: the look the rest have). */
    static String channelLogoWords(String own, String general) {
        if (own == null) return "As the rest (" + logoLookWords(general) + ")";
        if (LEAVE.equals(own)) return "Leave the channel's own";
        return logoLookWords(own);
    }

    /** The look the cover is drawn in on this channel: its own, else the general one (LEAVE: no cover on it). */
    static String logoLookHere(Context c, String channelKey) {
        String own = channelLogo(c, channelKey);
        return own != null ? own : logoLook(c);
    }

    /** The board's clock as set at a kick-off on the screen (BoardClock.anchorWords), the last game's; null for none. */
    static String anchor(Context c) {
        return prefs(c).getString("anchor", null);
    }

    static void setAnchor(Context c, String words) {
        prefs(c).edit().putString("anchor", words).apply();
    }

    /** The goal sound over the board's goal animation (Sfx.GOALS), the family's swoosh unless another is picked. */
    static String goalSound(Context c) {
        return prefs(c).getString("goal_sound", com.gathin.broadcast.Sfx.GOAL_DEFAULT);
    }

    static void setGoalSound(Context c, String key) {
        prefs(c).edit().putString("goal_sound", key).apply();
    }

    /**
     * The board's goal animation (GoalLooks: as today unless the family chooses another: the GOAL band, the flip, the
     * burst, each club's own, the generic; Homefield TV has no 3D shirt), from the hold-OK menu.
     */
    static String goalLook(Context c) {
        String k = com.gathin.broadcast.GoalLooks.of(prefs(c).getString("goal_look", com.gathin.broadcast.GoalLooks.DEFAULT));
        return com.gathin.broadcast.GoalLooks.SHIRT.equals(k) ? com.gathin.broadcast.GoalLooks.DEFAULT : k;
    }

    static void setGoalLook(Context c, String key) {
        prefs(c).edit().putString("goal_look", com.gathin.broadcast.GoalLooks.of(key)).apply();
    }
}
