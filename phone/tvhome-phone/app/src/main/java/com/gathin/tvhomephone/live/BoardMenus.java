package com.gathin.tvhomephone.live;

import android.app.Activity;
import android.content.Context;
import android.net.Uri;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.gathin.broadcast.SportBoard;
import com.gathin.tvhomephone.App;
import com.gathin.tvhomephone.R;
import com.gathin.tvhomephone.sports.Game;

import java.util.ArrayList;
import java.util.List;

/**
 * What the scoreboard's and the channel logo's pop-up menus hold (OverlayMenu draws them): everything about each, so
 * nothing about the board or the logo needs a trip to another screen (the family: "have all the options for it in the
 * pop up menu when I click on the scoreboard and channel logo"). Before, they were spread over a tap's match centre,
 * the player's options, Move and resize's panel, the tennis board's own little menu and Settings' "Scoreboard while you
 * watch". Each change is made at once, on the board or the logo over the picture.
 *
 * <p>Grouped as Homefield TV's hold-OK menu (BoardMenu): quick controls first, then the same groups. The scoreboard's:
 * the match centre first (the tap's job before), the tennis or boxing board's Bell now, Next match and Hide; then Quick
 * controls (the board on, the board itself, the logo cover, its looks drawn, its size, Move board), Notifications,
 * Sound, Before kick-off, During the match, After the match, Timing, Logo details (the logo's own menu) and More, its
 * rows folded away until tapped (over matches and up by hand, My scoreboards with the editor and Ask AI's key, the
 * channel's own scoreboard, ad breaks, place and size, this channel, tennis, boxing and UFC, over other apps). The
 * logo's: Quick controls (on, lined up, its look drawn), Logo details (the Whitebrook Road styles, the wordmark,
 * see-through, the picture tag, LIVE, the competition, Up next, prayer time, the clock, the marks, out in the ad
 * breaks) and More (the channel's own logo, place and size, this channel).
 */
final class BoardMenus {
    private BoardMenus() {}

    static final String EVERY = "Every channel";

    /** Where a row's setting holds: just on the channel playing (by name), or every channel when it isn't known. */
    static String here(ScoreOverlay o) {
        String n = o.channelName();
        return o.channelKnown() ? "Just on " + (n == null || n.isEmpty() ? "this channel" : n) : EVERY;
    }

    private static String every(String more) {
        return EVERY + " · " + more;
    }

    /** The score ticker, Up next and My team (MatchExtras), as on Homefield TV's menu. */
    private static void extrasRows(Context c, ScoreOverlay o, OverlayMenu m, LinearLayout p) {
        m.toggle(p, "Score ticker", "Other games today along the foot of the picture", MatchExtras.tickerOn(c), on -> MatchExtras.setTickerOn(c, on));
        m.toggle(p, "Up next", "Near the end: the next game here, or a club you follow on another channel", MatchExtras.upNextOn(c),
                on -> MatchExtras.setUpNextOn(c, on));
        List<String[]> teams = o.teamChoices();
        String[] keys = new String[teams.size()], words = new String[teams.size()];
        String now = "";
        String[] mine = com.gathin.broadcast.MyTeam.parse(MatchExtras.myTeamValue(c));
        for (int i = 0; i < keys.length; i++) {
            keys[i] = teams.get(i)[0];
            words[i] = teams.get(i)[1];
            String[] t = com.gathin.broadcast.MyTeam.parse(keys[i]);
            if (mine != null && t != null && (!mine[0].isEmpty() && mine[0].equals(t[0]) || mine[1].equalsIgnoreCase(t[1]))) now = keys[i];
        }
        m.choice(p, "My team", "The board in its colours when it plays, and a cheer when it scores", keys, words, now,
                v -> MatchExtras.setMyTeam(c, v));
    }

    // ---- the scoreboard's ---------------------------------------------------------------------------------------------

    static void board(Activity a, ScoreOverlay o, OverlayMenu m) {
        Context c = a;
        Game g = o.game();
        String here = here(o);
        // The match centre first: what a tap on the board did before.
        if (g != null) {
            m.primary(R.drawable.live_ic_stats, c.getString(R.string.live3_match_centre), () -> {
                m.close();
                o.openMatchCentre();
            });
        }
        // The tennis, boxing or UFC board up: its own buttons (its tap's little menu before).
        if (o.sportBell()) m.secondary(R.drawable.live_ic_bell, "Bell now", o::sportBellNow);
        if (o.sportNext()) m.secondary(R.drawable.live_ic_similar, "Next match", o::sportNextMatch);
        if (o.sportUp()) {
            m.secondary(R.drawable.live_ic_hide, "Hide this board", () -> {
                m.close();
                o.sportHide();
            });
        }

        // Quick controls first (as Homefield TV's hold-OK menu): the board and the logo on and off, the board's look, its
        // size, and Move and resize.
        LinearLayout q = m.section("Quick controls", null);
        m.toggle(q, "Scoreboard on the picture", EVERY, o.on(), o::set);
        m.toggle(q, "Show the board itself", every("off, its clock and score carry on unseen and the logo stays"),
                ScoreBoard.boardShown(c), o::setBoardShown);
        m.toggle(q, "Logo cover", here, o.lookNow() != LogoCover.Look.OFF, on -> {
            o.setLogoOn(on);
            m.refresh();
        });
        // The built-in looks, then My scoreboards (in More): picking one of either lets the other go.
        Runnable[] refillMine = new Runnable[1];
        List<View> looks = boardLooks(c, o, m, q, () -> {
            if (refillMine[0] != null) refillMine[0].run();
        });
        m.stepper(q, "Board size", here, o::boardSizeWords, "Scoreboard smaller", "Scoreboard bigger", new int[]{-1, 1}, o::boardSize);
        m.action(q, R.drawable.live_ic_drag, "Move board", "Drag the scoreboard and the logo on the picture", () -> {
            m.close();
            o.adjust();
        });

        // Then the same eight groups as the TV's tiles.
        LinearLayout p = m.section("Notifications", EVERY);
        m.toggle(p, "Goals and football alerts", "Dropping from the board", ScoreBoard.shows(c, ScoreBoard.FOOTBALL),
                on -> ScoreBoard.setShows(c, ScoreBoard.FOOTBALL, on));
        m.toggle(p, "F1 and other sport alerts", null, ScoreBoard.shows(c, ScoreBoard.SPORT), on -> ScoreBoard.setShows(c, ScoreBoard.SPORT, on));
        m.toggle(p, "Breaking news alerts", null, ScoreBoard.shows(c, ScoreBoard.NEWS), on -> ScoreBoard.setShows(c, ScoreBoard.NEWS, on));
        // Notifications out of the board, or up on the screen as cards in the board's look (PopUps), and where they go
        // for a board at the top and at the bottom (each its own choice; the board's place picks which).
        String[] modes = com.gathin.broadcast.PopUps.MODES, modeWords = new String[modes.length];
        for (int i = 0; i < modes.length; i++) modeWords[i] = com.gathin.broadcast.PopUps.modeWords(modes[i]);
        m.choice(p, "Notifications", "Every kind, in the board's look", modes, modeWords, ScoreBoard.notifyMode(c),
                v -> ScoreBoard.setNotifyMode(c, v), tryIt(m, o, TRY_ALERT));
        for (boolean top : new boolean[]{true, false}) {
            String[] places = com.gathin.broadcast.PopUps.places(top), placeWords = new String[places.length];
            for (int i = 0; i < places.length; i++) placeWords[i] = com.gathin.broadcast.PopUps.placeWords(places[i]);
            m.choice(p, top ? "Pop-ups, board at the top" : "Pop-ups, board at the bottom", "Only with Pop up on screen: choosing one turns it on",
                    places, placeWords, ScoreBoard.notifyPlace(c, top), v -> {
                        ScoreBoard.setNotifyPlace(c, top, v);
                        ScoreBoard.setNotifyMode(c, com.gathin.broadcast.PopUps.SCREEN);
                    }, tryIt(m, o, TRY_ALERT));
        }
        // how big they are against the board's own strip (the board's size, 1.5x, 2x)
        String[] sizes = com.gathin.broadcast.PopUps.SIZES, sizeWords = new String[sizes.length];
        for (int i = 0; i < sizes.length; i++) sizeWords[i] = com.gathin.broadcast.PopUps.sizeWords(sizes[i]);
        m.choice(p, "Pop-up size", "Only with Pop up on screen: against the board's own", sizes, sizeWords, ScoreBoard.notifySize(c),
                v -> ScoreBoard.setNotifySize(c, v), tryIt(m, o, TRY_ALERT));
        // and their look on screen: the broadcast pop-ups (the default) or the board's own style, as before
        String[] popLooks = com.gathin.broadcast.PopUps.LOOKS, lookWords = new String[popLooks.length];
        for (int i = 0; i < popLooks.length; i++) lookWords[i] = com.gathin.broadcast.PopUps.lookWords(popLooks[i]);
        m.choice(p, "Pop-up look", "Only with Pop up on screen", popLooks, lookWords, ScoreBoard.notifyLook(c), v -> ScoreBoard.setNotifyLook(c, v),
                tryIt(m, o, TRY_ALERT));
        m.toggle(p, "VAR explained", "A check, then its decision with WHY", ScoreBoard.varExplained(c), on -> ScoreBoard.setVarExplained(c, on));
        // the strap, the classic, the fifteen pop-up looks (PopLooks, the same on Homefield TV) and off
        String[] popStyles = com.gathin.broadcast.PopLooks.styles(), popWords = new String[popStyles.length];
        for (int i = 0; i < popStyles.length; i++) popWords[i] = popupWords(c, popStyles[i]);
        m.choice(p, "Kick-off pop-up", "At each kick-off, after goals and for the second half", popStyles, popWords,
                PlayerIntro.popupStyle(c), st -> PlayerIntro.setPopupStyle(c, st), tryIt(m, o, TRY_POPUP));
        // The goal's animation on the board (GoalLooks): as today unless another is chosen.
        String[] goalLooks = com.gathin.broadcast.GoalLooks.offered(true), goalNames = new String[goalLooks.length];
        for (int i = 0; i < goalLooks.length; i++) goalNames[i] = com.gathin.broadcast.GoalLooks.name(goalLooks[i]);
        m.choice(p, "Goal animation", "Club animations: each club of the five big leagues its own, any other team the generic",
                goalLooks, goalNames, ScoreBoard.goalLook(c), k -> ScoreBoard.setGoalLook(c, k), tryIt(m, o, TRY_GOAL));
        m.toggle(p, "Coming up pop-ups", "Games on your channels, before and after a match", BoardComingUp.on(c),
                on -> BoardComingUp.setOn(c, on));
        // Coming up's look in Sports (and on the TVs): the Studio sofa (the default), another matchday poster look or Auto, the
        // compact panels, the posters, or the collage (each look without its photos for a game: the next, the collage last)
        String[] upLooks = com.gathin.broadcast.ComingUp.LOOKS, upWords = new String[upLooks.length];
        for (int i = 0; i < upLooks.length; i++) upWords[i] = com.gathin.broadcast.ComingUp.lookWords(upLooks[i]);
        m.choice(p, "Coming up look", "Poster looks with the players (the next look, then the collage, when one can't be made), "
                        + "the collage, or compact panels with the crests", upLooks, upWords,
                com.gathin.tvhomephone.sports.ComingUpPhone.look(c), v -> com.gathin.tvhomephone.sports.ComingUpPhone.setLook(c, v));
        posterArt(a, m, p);
        m.toggle(p, "Sponsor strap under alerts", "Stride, the family's own made-up sponsor", ScoreBoard.sponsored(c), on -> ScoreBoard.setSponsored(c, on));

        LinearLayout sd = m.section("Sound", EVERY);
        m.choice(sd, "Goal sound", "Tap one to hear it", com.gathin.broadcast.Sfx.GOALS, com.gathin.broadcast.Sfx.GOAL_NAMES,
                PlayerIntro.goalSound(c), k -> PlayerIntro.setGoalSound(c, k));
        m.toggle(sd, "A swish as things slide out", "The scorer, the stats, an alert: out and back in", PlayerIntro.swishOn(c),
                on -> PlayerIntro.setSwishOn(c, on));
        // which sound they come in and go out with: Mixed (the default: Rush for stats, line-ups and Coming up, the swish for
        // the quick ones), or Rush, Matchday or the whoosh for all
        m.choice(sd, "Pop-up sound", "Mixed: Rush for stats, line-ups and Coming up, the swish for goals, cards and alerts", com.gathin.broadcast.Sfx.POP_SOUNDS,
                com.gathin.broadcast.Sfx.POP_SOUND_NAMES, PlayerIntro.popSound(c), k -> PlayerIntro.setPopSound(c, k));
        m.toggle(sd, "A swish on a new score", "Every look", PlayerIntro.scoreSwishOn(c), on -> PlayerIntro.setScoreSwishOn(c, on));

        LinearLayout before = m.section("Before kick-off", EVERY);
        String[] preWords = new String[com.gathin.broadcast.PreKick.MODES.length];
        for (int i = 0; i < preWords.length; i++) preWords[i] = com.gathin.broadcast.PreKick.words(com.gathin.broadcast.PreKick.MODES[i]);
        m.choice(before, "Before kick-off", "A countdown on the board, and facts about the match under it", com.gathin.broadcast.PreKick.MODES,
                preWords, PreKickBoard.mode(c), v -> PreKickBoard.setMode(c, v));
        m.choice(before, "Line-ups over the picture", "Before kick-off; Back closes them", new String[]{"classic", "stadium", "studio", "off"},
                new String[]{c.getString(R.string.live35_style_beam), c.getString(R.string.live35_style_stadium),
                        c.getString(R.string.live_style_studio), c.getString(R.string.live35_style_off)},
                PlayerIntro.lineupsStyle(c), st -> PlayerIntro.setLineupsStyle(c, st));
        m.toggle(before, "Match card", "Before kick-off, at half time and at full time, then the stats", ScoreBoard.matchCardOn(c),
                on -> ScoreBoard.setMatchCardOn(c, on));
        String[] revealWords = new String[com.gathin.broadcast.FixturePosters.MODES.length];
        for (int i = 0; i < revealWords.length; i++) revealWords[i] = com.gathin.broadcast.FixturePosters.words(com.gathin.broadcast.FixturePosters.MODES[i]);
        m.choice(before, "Card reveal", "At the match card's moments: the fixture poster, a poster look (the fixture poster when it "
                        + "can't be made), or the classic card", com.gathin.broadcast.FixturePosters.MODES,
                revealWords, ScoreBoard.cardReveal(c), v -> ScoreBoard.setCardReveal(c, v));
        // The card's preview (the family: "a setting where I can preview the card posters and they'll come up on screen"):
        // a tap plays it over the picture now at that moment, in the look chosen above; none stays lit.
        String[] moments = com.gathin.broadcast.FixturePosters.MOMENTS, momentWords = new String[moments.length];
        for (int i = 0; i < moments.length; i++) momentWords[i] = com.gathin.broadcast.FixturePosters.momentWords(moments[i]);
        m.choice(before, "Preview card", PREVIEW_CARD_WORDS, moments, momentWords, "", slot -> {
            m.close();
            o.previewCard(slot);
        });
        m.toggle(before, "Line-ups beside the board", "Before kick-off", ScoreBoard.lineupsOn(c), on -> ScoreBoard.setLineupsOn(c, on));
        m.toggle(before, "Family predictions", "Picks before kick-off, the leaderboard at full time", com.gathin.tvhomephone.sports.Predictions.on(c),
                on -> com.gathin.tvhomephone.sports.Predictions.setOn(c, on));
        m.toggle(before, "Referee at kick-off", null, ScoreBoard.referee(c), on -> ScoreBoard.setReferee(c, on));

        LinearLayout during = m.section("During the match", EVERY);
        m.toggle(during, c.getString(R.string.lab_stats_side), c.getString(R.string.lab_stats_side_line), ScoreBoard.statsSideOn(c),
                on -> ScoreBoard.setStatsSideOn(c, on));
        LinearLayout stats = m.more(during, c.getString(R.string.lab_stats_title), "Each stat the board slides out beside it");
        for (int i = 0; i < BoardLab.KEYS.length; i++) {
            String k = BoardLab.KEYS[i];
            m.toggle(stats, c.getString(BoardLab.NAMES[i]), null, ScoreBoard.statOn(c, k), on -> ScoreBoard.setStatOn(c, k, on));
        }
        m.toggle(during, "Player spotlight", "A player in focus, about every 20 minutes", ScoreBoard.spotlightOn(c), on -> ScoreBoard.setSpotlightOn(c, on));
        m.toggle(during, "Cards and bans", "One yellow from a ban, a side's yellows", ScoreBoard.bansOn(c), on -> ScoreBoard.setBansOn(c, on));
        m.toggle(during, "Aggregate bar", "A two-legged tie's score under the board", ScoreBoard.aggregateOn(c), on -> ScoreBoard.setAggregateOn(c, on));
        m.toggle(during, "Goal replay card", "How it happened: the shot on the pitch, its xG and the assist", BoardStories.on(c, com.gathin.broadcast.Stories.KEY_REPLAY),
                on -> BoardStories.setOn(c, com.gathin.broadcast.Stories.KEY_REPLAY, on));
        extrasRows(c, o, m, during);
        m.toggle(during, "Live table", "The table as it stands, once a game, late on or after a big goal", BoardStories.on(c, com.gathin.broadcast.Stories.KEY_TABLE),
                on -> BoardStories.setOn(c, com.gathin.broadcast.Stories.KEY_TABLE, on));
        m.toggle(during, "Penalty card", "Who won it, the likely taker and the keeper", ScoreBoard.penaltyCard(c), on -> ScoreBoard.setPenaltyCard(c, on));
        m.toggle(during, "Substitutions", "Who comes on", ScoreBoard.subsOn(c), on -> ScoreBoard.setSubsOn(c, on));
        m.toggle(during, "Penalty shootout tracker", null, ScoreBoard.pensOn(c), on -> ScoreBoard.setPensOn(c, on));
        m.toggle(during, "Milestones", "A goal's place in the season, a yellow that means a ban", ScoreBoard.milestonesOn(c),
                on -> ScoreBoard.setMilestonesOn(c, on));
        m.toggle(during, "The scorer's shirt in 3D", "Out of the board on a goal", PhoneKits.goalShirtOn(c), on -> PhoneKits.setGoalShirtOn(c, on));
        m.toggle(during, "Minutes added stay out", "Until the half is over", ScoreBoard.addedStays(c), on -> ScoreBoard.setAddedStays(c, on));
        m.toggle(during, "FotMob stats and pictures", "Expected goals, big chances, ratings", ScoreBoard.fotmobOn(c), on -> ScoreBoard.setFotmobOn(c, on));

        LinearLayout after = m.section("After the match", EVERY);
        m.toggle(after, "Full-time table and stats", "Rise from the bottom of the picture when the game ends", PlayerIntro.fullTimeOn(c),
                on -> PlayerIntro.setFullTimeOn(c, on));
        m.toggle(after, "Full-time summary", "The score, scorers, man of the match and the table now", BoardStories.on(c, com.gathin.broadcast.Stories.KEY_FT),
                on -> BoardStories.setOn(c, com.gathin.broadcast.Stories.KEY_FT, on));
        m.toggle(after, "Shot map at half and full time", null, ScoreBoard.shotMap(c), on -> ScoreBoard.setShotMap(c, on));

        // Timing: as the stream shows the game.
        String key = o.channelKey();
        if (key != null) {
            LinearLayout t = m.section("Timing", "Its clock and score, and this game's alerts, as your stream shows them. "
                    + "Tap “It's just happened” as you see a goal, a card or the kick-off.");
            TextView[] said = new TextView[1];
            TextView behind = m.stepper(t, "Behind the live scores", here, () -> LiveAlerts.delay(c, key) + " s", "Sooner by", "Later by",
                    new int[]{-5, -1, 1, 5}, secs -> {
                        o.later(secs);
                        if (said[0] != null) said[0].setText(o.timingWords());
                    });
            m.big(t, c.getString(R.string.live3_just_happened), () -> {
                int d = LiveAlerts.justHappened(c);
                if (d < 0) android.widget.Toast.makeText(c, R.string.live3_just_happened_none, android.widget.Toast.LENGTH_LONG).show();
                o.delayChanged();
                behind.setText(LiveAlerts.delay(c, key) + " s");
                if (said[0] != null) said[0].setText(o.timingWords());
            });
            said[0] = m.note(t, o.timingWords());
            m.toggle(t, "Hold this game's alerts", every("until your stream shows them"), LiveAlerts.holding(c), on -> LiveAlerts.setHolding(c, on));
        }

        // Logo details: the logo's own menu (its looks, the styles, what is on it).
        LinearLayout ld = m.section("Logo details", null);
        m.action(ld, R.drawable.live_ic_edit, "The logo's settings", "Its look, the Whitebrook Road styles, the tag, LIVE, the extras", () -> {
            m.close();
            o.openLogoMenu();
        });

        // More: the rest, each folded away until tapped.
        LinearLayout more = m.section("More", null);
        LinearLayout s = m.more(more, "Over matches and up by hand", "Choose a game, Over matches, what the board is doing");
        m.choice(s, "Over matches", every("Automatic finds the match on the channel itself"),
                new String[]{OverMatches.AUTO, OverMatches.ASK, OverMatches.OFF},
                new String[]{c.getString(R.string.live36_over_auto), c.getString(R.string.live36_over_ask), c.getString(R.string.live36_over_off)},
                OverMatches.mode(c), k -> {
                    OverMatches.setMode(c, k);
                    o.restyle();
                });
        hand(c, o, m, s);
        m.note(s, o.statusWords(c));

        LinearLayout look = m.more(more, c.getString(R.string.live_my_boards), "Every phone and TV, the editor, Try scoreboards, Ask AI");
        LinearLayout tiles = MyBoardsRow.tiles(a, g, () -> live(o), () -> {
            for (View x : looks) x.setSelected(false);
            o.restyle();
        });
        refillMine[0] = (Runnable) tiles.getTag();
        LinearLayout wrap = new LinearLayout(c);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(TvLook.text(c, c.getString(R.string.live_my_boards), 15, TvLook.L1, false));
        TextView ml = TvLook.text(c, "Every phone and TV · tap one to use it, hold it to edit, rename, copy or delete", 12, TvLook.L3, false);
        ml.setPadding(0, Ui.dp(c, 3), Ui.dp(c, 12), Ui.dp(c, 8));
        wrap.addView(ml);
        HorizontalScrollView hs = new HorizontalScrollView(c);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(tiles);
        wrap.addView(hs, new LinearLayout.LayoutParams(-1, -2));
        m.custom(look, wrap);
        m.action(look, R.drawable.live_ic_edit, "Scoreboard editor", "Make one, generate, Ask AI", () -> {
            m.close();
            MyBoardsRow.edit(a, ScoreBoard.customId(c), o.game(), () -> live(o), null);
        });
        m.action(look, R.drawable.live_ic_play, "Try scoreboards", "Every look, size and competition, kept only if you save", () -> {
            m.close();
            TryBoardsActivity.open(a, o.channelKey());
        });
        LinearLayout ai = m.more(look, "Ask AI's key", "Kept on this phone only; send it to your TVs");
        ai.setPadding(Ui.dp(c, 16), 0, Ui.dp(c, 12), Ui.dp(c, 8));
        MyBoardsRow.aiSettings(a, ai);

        LinearLayout own = m.more(more, "The channel's own scoreboard", EVERY);
        m.toggle(own, "Cover it", "Your board over theirs, at its size", ScoreBoard.cover(c), on -> {
            ScoreBoard.setCover(c, on);
            o.restyle();
        });
        m.toggle(own, "Away in its replays", "Back with it for live play", ScoreBoard.awayInReplays(c), on -> ScoreBoard.setAwayInReplays(c, on));
        m.toggle(own, c.getString(R.string.live_bug_pop_outs_short), "A scorer, a card, its added time: covered in your look",
                ScoreBoard.coverPopOuts(c), on -> ScoreBoard.setCoverPopOuts(c, on));
        m.toggle(own, "Read its clock and score", "Your board then keeps its time to the second", ScoreBoard.reads(c), on -> {
            ScoreBoard.setReads(c, on);
            o.restyle();
        });

        LinearLayout ads = m.more(more, "Ad breaks", null);
        m.toggle(ads, c.getString(R.string.live58_ad_break), every("the widgets, the line-ups and the half-time quiz over the adverts"),
                ScoreBoard.adBreak(c), on -> ScoreBoard.setAdBreak(c, on));
        m.action(ads, R.drawable.live_ic_play, "Show it now", null, () -> {
            m.close();
            o.tryAdBreak();
        });
        m.action(ads, R.drawable.live_ic_play, "Show it as at half time", "The quiz, fun facts and prayer times", () -> {
            m.close();
            o.tryAdBreak(true);
        });

        place(c, o, m, more, true, here);
        channel(c, o, m, more, false);

        // Tennis, boxing and UFC: their board in the look chosen, tried here for a few seconds.
        LinearLayout sp = m.more(more, c.getString(R.string.live81_try_title), "Up when the channel's guide says one is on, in the look above");
        FrameLayout stage = new FrameLayout(c);
        stage.setBackground(OverlayMenu.stage(c));
        stage.setVisibility(View.GONE);
        SportView pv = new SportView(c);
        stage.addView(pv, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        LinearLayout tryBox = new LinearLayout(c);
        tryBox.setOrientation(LinearLayout.VERTICAL);
        OverlayMenu.Pills tries = new OverlayMenu.Pills(c, new LinearLayout(c), "Try");
        int[] sports = {SportBoard.TENNIS, SportBoard.BOXING, SportBoard.UFC};
        int[] labels = {R.string.live81_try_tennis, R.string.live81_try_boxing, R.string.live81_try_ufc};
        for (int i = 0; i < sports.length; i++) {
            int one = sports[i];
            tries.add(c.getString(labels[i]), false, () -> SportOverlay.tryIt(c, stage, pv, one, Ui.dp(c, 26)), -1);
        }
        HorizontalScrollView th = new HorizontalScrollView(c);
        th.setHorizontalScrollBarEnabled(false);
        th.addView(tries.line);
        tryBox.addView(th, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, Ui.dp(c, 110));
        sl.topMargin = Ui.dp(c, 6);
        sl.rightMargin = Ui.dp(c, 12);
        tryBox.addView(stage, sl);
        m.custom(sp, tryBox);

        LinearLayout oa = m.more(more, "Over other apps", null);
        m.toggle(oa, c.getString(R.string.live4_float_start), EVERY, FloatService.on(c), on -> {
            if (on != FloatService.on(c)) FloatService.toggle(a);
        });
        m.stepper(oa, "Other apps' picture behind by", EVERY, () -> c.getString(R.string.live4_seconds, ScoreBoard.otherDelay(c)),
                "Sooner by", "Later by", new int[]{-5, 5}, secs -> ScoreBoard.setOtherDelay(c, ScoreBoard.otherDelay(c) + secs));
    }

    /** The scoreboard editor's board on the one over the picture as it is edited, given back when it closes. */
    private static BoardEditor.Live live(ScoreOverlay o) {
        return new BoardEditor.Live() {
            @Override public void show(com.gathin.broadcast.BoardSpec s) {
                o.previewBoard(s);
            }

            @Override public void done() {
                o.restyle();
            }
        };
    }

    /** The board's looks, each drawn as it would be: tap one (then picked: My scoreboards' tick let go). */
    private static List<View> boardLooks(Context c, ScoreOverlay o, OverlayMenu m, LinearLayout card, Runnable picked) {
        boolean custom = ScoreBoard.customId(c) != null;
        List<OverlayMenu.Pic> pics = new ArrayList<>();
        for (OverlayBug.Style st : OverlayBug.Style.values()) {
            OverlayBug b = new OverlayBug(c);
            b.style(st);
            b.set(sample());
            pics.add(new OverlayMenu.Pic(b, 116, Math.round(26 * st.tall), st.label, !custom && ScoreBoard.style(c) == st, () -> {
                ScoreBoard.setStyle(c, st);
                o.restyle();
                picked.run();
            }));
        }
        return m.pictures(card, c.getString(R.string.live4_board_look), EVERY, pics);
    }

    /** Up by hand: off, the channel's own game, one of today's (read off the main thread), or the logo alone. */
    private static void hand(Context c, ScoreOverlay o, OverlayMenu m, LinearLayout card) {
        boolean on = o.handOn();
        String id = on ? ScoreBoard.handGame(c) : null;
        // Choose a game: every game today, live or still to come, whatever the channel shows; the one picked pinned.
        String pinned = on && !"".equals(id) && !ScoreBoard.NO_GAME.equals(id) ? ScoreBoard.handLabel(c) : "";
        m.action(card, R.drawable.live_ic_list, "Choose a game", pinned.isEmpty() ? "Every game today, on any channel"
                : pinned + " · until full time", () -> {
            m.close();
            o.chooseGame();
        });
        OverlayMenu.Pills p = m.choice(card, c.getString(R.string.live49_hand), "Now, whatever the channel shows (12 hours at most)",
                new String[0], new String[0], "", k -> {});
        p.add(c.getString(R.string.live49_hand_off), !on, o::handOff, -1);
        p.add(c.getString(R.string.live49_hand_channel), on && "".equals(id), () -> o.hand(null, false), -1);
        TextView only = p.add(c.getString(R.string.live49_hand_logo), on && ScoreBoard.NO_GAME.equals(id), () -> o.hand(null, true), -1);
        // Today's games not over (live first), put in before "The logo only" once read.
        App.io.execute(() -> {
            List<Game> games = new ArrayList<>();
            try {
                for (Game g : com.gathin.tvhomephone.sports.OnAir.today(60_000L)) {
                    if (g != null && g.id != null && g.state != Game.POST && games.size() < 16) games.add(g);
                }
            } catch (RuntimeException ignored) {
                // the pills as they are
            }
            games.sort((x, y) -> x.state != y.state ? (x.state == Game.LIVE ? -1 : y.state == Game.LIVE ? 1 : 0) : Long.compare(x.kickoff, y.kickoff));
            App.main.post(() -> {
                if (p.line.getParent() == null || !m.open()) return;
                for (Game g : games) {
                    p.add(g.home + " v " + g.away + (g.state == Game.LIVE ? " · live" : ""), on && g.id.equals(id), () -> o.hand(g, false),
                            p.line.indexOfChild(only));
                }
            });
        });
    }

    /** Place and size: Move and resize, the steppers, kept still, the burn-in guard, and back to the standard place. */
    private static void place(Context c, ScoreOverlay o, OverlayMenu m, LinearLayout in, boolean board, String here) {
        LinearLayout pl = m.more(in, "Place and size", "Move and resize, the size, height and width, still, reset");
        m.action(pl, R.drawable.live_ic_drag, "Move and resize", "Drag the scoreboard and the logo on the picture", () -> {
            m.close();
            o.adjust();
        });
        if (board) {
            m.stepper(pl, "Size", here, o::boardSizeWords, "Scoreboard smaller", "Scoreboard bigger", new int[]{-1, 1}, o::boardSize);
            m.stepper(pl, "Height", here + " · placed by hand", null, "Scoreboard shorter", "Scoreboard taller", new int[]{-1, 1}, o::boardHeight);
            m.stepper(pl, "Width", here + " · placed by hand", null, "Scoreboard narrower", "Scoreboard wider", new int[]{-1, 1}, o::boardWidth);
        } else {
            m.stepper(pl, "Size", here + " · placed by hand", null, "Logo smaller", "Logo bigger", new int[]{-1, 1}, o::logoSize);
            m.stepper(pl, "Height", here + " · placed by hand", null, "Logo shorter", "Logo taller", new int[]{-1, 1}, o::logoHeight);
            m.stepper(pl, "Width", here + " · placed by hand", null, "Logo narrower", "Logo wider", new int[]{-1, 1}, o::logoWidth);
        }
        m.toggle(pl, "Keep the scoreboard and logo still", every("once over the channel's own, not moved again"), ScoreBoard.still(c),
                on -> ScoreBoard.setStill(c, on));
        m.toggle(pl, c.getString(R.string.live5_burn), every("a pixel or two each minute, a little dimmer after five"), BurnGuard.on(c),
                on -> BurnGuard.setOn(c, on));
        m.action(pl, R.drawable.live_ic_replay, "Reset to the standard place", here + " · where Homefield puts it", () -> {
            if (board) o.resetBoardPlace();
            else o.resetLogoPlace();
            android.widget.Toast.makeText(c, "Back to where Homefield puts it", android.widget.Toast.LENGTH_SHORT).show();
        });
    }

    /** This channel's own: as the rest, always up, or never (the board and the logo together); the logo alone, now. */
    private static void channel(Context c, ScoreOverlay o, OverlayMenu m, LinearLayout in, boolean logo) {
        String key = o.channelKey();
        if (key == null) return;
        String name = o.channelName();
        LinearLayout ch = m.more(in, "This channel", name == null || name.isEmpty() ? null : name);
        String[][] choices = {{ChannelOverlays.SAME, c.getString(R.string.live49_channel_same)},
                {ChannelOverlays.ALWAYS, c.getString(R.string.live49_channel_always)}, {ChannelOverlays.NEVER, c.getString(R.string.live49_channel_never)}};
        String[] keys = new String[3], words = new String[3];
        for (int i = 0; i < 3; i++) {
            keys[i] = choices[i][0];
            words[i] = choices[i][1];
        }
        m.choice(ch, "The scoreboard and logo here", "Just on this channel: Always up whenever it plays, or Never", keys, words,
                ChannelOverlays.mode(c, key), k -> {
                    ChannelOverlays.setMode(c, key, k);
                    o.channelChanged();
                });
        if (logo) {
            boolean only = o.handOn() && ScoreBoard.NO_GAME.equals(ScoreBoard.handGame(c));
            m.toggle(ch, "The logo alone, now", "Up by hand on any channel, without the board (12 hours at most)", only, on -> {
                if (on) o.hand(null, true);
                else o.handOff();
            });
        }
    }

    /** What a row's Try it plays (ScoreOverlay.tryIt): a notification, the kick-off and goal pop-up, a goal on the board. */
    static final int TRY_ALERT = 1, TRY_POPUP = 2, TRY_GOAL = 3;

    /** Pure: the board's test a tried notification plays on its turn-th tap: a goal's and a card's, a substitution, a scorer. */
    static String tryAlert(int turn) {
        String[] all = {"milestones", "sub", "scorer"};
        return all[Math.floorMod(turn, all.length)];
    }

    /** Pure: the moment a tried kick-off and goal pop-up plays on its turn-th tap: the kick-off, then a goal. */
    static String tryKind(int turn) {
        return Math.floorMod(turn, 2) == 0 ? "kickoff" : "restart";
    }

    /** A row's Try it: the sheet closes and it plays over the picture. */
    private static Runnable tryIt(OverlayMenu m, ScoreOverlay o, int what) {
        return () -> {
            m.close();
            o.tryIt(what);
        };
    }

    /** The Preview card row's line: what a tap does. */
    static final String PREVIEW_CARD_WORDS = "Tap a moment: the card plays over the picture now, in the look chosen above";

    /** A made-up game for the looks' pictures. */
    /**
     * The matchday posters' artwork (PosterArt): the poster worker's manifest's address, typed here and synced to the TVs
     * (board.poster_art_url); none: every poster draws its own background.
     */
    private static void posterArt(Activity a, OverlayMenu m, LinearLayout card) {
        Context c = a;
        LinearLayout box = m.more(card, "Poster artwork", "The poster worker's backgrounds for the poster looks; sent to your TVs");
        box.setPadding(Ui.dp(c, 16), 0, Ui.dp(c, 12), Ui.dp(c, 8));
        TextView now = Ui.text(c, "", 14, Ui.TEXT, false);
        now.setPadding(0, Ui.dp(c, 8), 0, Ui.dp(c, 4));
        box.addView(now);
        Runnable show = () -> {
            String u = ScoreBoard.posterArt(c);
            now.setText(u.isEmpty() ? "None: each poster draws its own background" : "From " + Uri.parse(u).getHost());
        };
        show.run();
        LinearLayout row = new LinearLayout(c);
        TextView set = Ui.chip(c, "Set address", false);
        set.setOnClickListener(v -> {
            EditText e = new EditText(a);
            e.setSingleLine(true);
            e.setHint("https://…/posters_manifest.json");
            e.setText(ScoreBoard.posterArt(c));
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
            new android.app.AlertDialog.Builder(a).setTitle("Poster artwork").setMessage("The address of posters_manifest.json")
                    .setView(e).setPositiveButton("Keep", (d, w) -> {
                        String u = e.getText().toString().trim();
                        ScoreBoard.setPosterArt(c, u);
                        show.run();
                        if (!u.isEmpty() && ScoreBoard.posterArt(c).isEmpty()) {
                            Toast.makeText(c, "Not kept: the address starts with https://", Toast.LENGTH_LONG).show();
                        }
                    }).setNegativeButton("Cancel", null).show();
        });
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-2, -2);
        gap.rightMargin = Ui.dp(c, 8);
        row.addView(set, gap);
        TextView clear = Ui.chip(c, "Clear", false);
        clear.setOnClickListener(v -> {
            ScoreBoard.setPosterArt(c, "");
            show.run();
        });
        row.addView(clear, new LinearLayout.LayoutParams(-2, -2));
        box.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    static OverlayBug.Look sample() {
        OverlayBug.Look l = new OverlayBug.Look();
        l.home = "HOM";
        l.away = "AWY";
        l.score = "2–1";
        l.clock = "67:23";
        l.live = true;
        l.tag = "LIVE";
        l.homeColour = 0xFFE0213A;
        l.awayColour = 0xFF3D8BFF;
        return l;
    }

    // ---- the channel logo's -------------------------------------------------------------------------------------------

    static void logo(Activity a, ScoreOverlay o, OverlayMenu m) {
        Context c = a;
        String here = here(o);
        boolean known = o.channelKey() != null;

        // Quick controls first, as on Homefield TV's menu: the cover on and off, lined up, its look.
        LinearLayout cv = m.section("Quick controls", "Homefield's mark over the channel's own logo");
        m.toggle(cv, "Cover the channel's logo", here, o.lookNow() != LogoCover.Look.OFF, on -> {
            o.setLogoOn(on);
            m.refresh();
        });
        // The family's logo cover (Homefield's badge, PlayerCover): lined up here over the channel's own logo, on any channel.
        if (o.channel() != null) {
            boolean has = o.badgeCoverHere();
            m.action(cv, R.drawable.live_ic_edit, c.getString(R.string.logo_cover_line_up),
                    c.getString(has ? R.string.logo_cover_line_up_again : R.string.logo_cover_line_up_sub), () -> {
                        m.close();
                        o.lineUpBadgeCover();
                    });
            if (has) {
                m.action(cv, R.drawable.live_ic_hide, c.getString(R.string.logo_cover_remove), c.getString(R.string.logo_cover_remove_sub), () -> {
                    m.close();
                    o.removeBadgeCover();
                });
            }
            // Only while a live match is on the channel (synced with Homefield TV and the family's other devices).
            m.toggle(cv, c.getString(R.string.logo_cover_matches), c.getString(R.string.logo_cover_matches_sub),
                    com.gathin.broadcast.CoverSpots.matchesOnly(c), on -> com.gathin.broadcast.CoverSpots.setMatchesOnly(c, on));
        }
        if (o.lookNow() != LogoCover.Look.OFF && !o.coverShowing()) {
            m.note(cv, "Not seen on the picture yet: it comes over the channel's logo once that is found, or put it where you want it in Move and resize.");
        }
        // Its look, each drawn as it would stand over the picture: this channel's (or as every channel).
        List<OverlayMenu.Pic> pics = new ArrayList<>();
        LogoCover.Look own = known ? o.lookOwn() : null, now = o.lookNow();
        if (known) {
            LogoCover.Look general = ScoreBoard.logoCover(c);
            pics.add(new OverlayMenu.Pic(lookPicture(c, general == LogoCover.Look.OFF ? LogoCover.Look.BADGE : general), 96, 40,
                    "Every channel's", own == null, () -> {
                        o.setLookFromOptions(null);
                        m.refresh();
                    }));
        }
        for (LogoCover.Look l : LogoCover.Look.values()) {
            if (l == LogoCover.Look.OFF) continue;   // the switch's
            boolean tall = l.channel() || l.broadcast() || l == LogoCover.Look.COMPETITION || l.own();
            pics.add(new OverlayMenu.Pic(lookPicture(c, l), 96, tall ? 40 : 30, l.label, (known ? own == l : now == l), () -> {
                o.setLookFromOptions(l);
                m.refresh();
            }));
        }
        m.pictures(cv, "Its look", here, pics);
        if (known) {
            m.action(cv, 0, "Use this look on every channel", "“" + now.label + "”, and every channel's own look let go here", () -> {
                o.lookEverywhere();
                m.refresh();
            });
        }
        // Logo details: the styles, the wordmark, what is on the logo.
        LinearLayout det = m.section("Logo details", null);
        // The Whitebrook Road styles, each drawn: tap one (its look becomes the styles' if it wasn't one of its own).
        List<OverlayMenu.Pic> styles = new ArrayList<>();
        int styleNow = o.styleHere();
        for (int i = 0; i < BrandStyles.COUNT; i++) {
            int n = i;
            LogoCover lc = new LogoCover(c);
            lc.look(LogoCover.Look.STYLES);
            lc.style(i);
            lc.nameOnly(o.nameOnlyHere());
            lc.tag("HD");
            styles.add(new OverlayMenu.Pic(lc, 112, 40, (i + 1) + ". " + BrandStyles.name(i), styleNow == i, () -> {
                o.setStyleHere(n);
                LogoCover.Look l = o.lookNow();
                if (!l.own() || l.event()) o.setLookFromOptions(LogoCover.Look.STYLES);
            }));
        }
        m.pictures(det, c.getString(R.string.live28_styles), here + " · the Whitebrook Road styles look", styles);
        String[] whats = SportsMark.WHATS, words = new String[whats.length];
        for (int i = 0; i < whats.length; i++) words[i] = SportsMark.label(whats[i]);
        m.choice(det, "On the Sports wordmark", EVERY, whats, words, ScoreBoard.logoWhat(c), w -> {
            ScoreBoard.setLogoWhat(c, w);
            o.restyle();
        });
        m.toggle(det, "A general channel: no SPORTS", here + " · Whitebrook Road with the channel's own name", o.nameOnlyHere(),
                on -> o.setHere("name_only", on ? "1" : "0"));
        m.toggle(det, "See-through", here + " · the channel's own logo hidden under it", o.seeThroughHere(),
                on -> o.setHere("see_through", on ? "1" : "0"));
        String seeing = o.seeThroughStatus();
        if (seeing != null) m.note(det, seeing);

        LinearLayout on = det;
        ChannelMark.Tag[] tags = ChannelMark.Tag.values();
        String[] tk = new String[tags.length], tw = new String[tags.length];
        for (int i = 0; i < tags.length; i++) {
            tk[i] = tags[i].name();
            tw[i] = tags[i] == ChannelMark.Tag.AUTO ? "Auto" : tags[i].label;
        }
        m.choice(on, c.getString(R.string.live20_logo_tag), here + " · Auto reads it from the channel's name", tk, tw, o.tagHere().name(),
                t -> o.setHere("tag", t));
        m.toggle(on, "LIVE bar", here, o.liveHere(), x -> o.setHere("live", x ? "1" : "0"));
        m.toggle(on, "Competition logo beside it", here, o.compHere(), x -> o.setHere("comp", x ? "1" : "0"));
        m.toggle(on, c.getString(R.string.live83_next), every("slides out 5 minutes before the next programme"), LogoExtras.on(c, "next"),
                x -> LogoExtras.setOn(c, "next", x));
        m.toggle(on, c.getString(R.string.live83_prayer), every("5 minutes before each prayer"), LogoExtras.on(c, "prayer"),
                x -> LogoExtras.setOn(c, "prayer", x));
        m.toggle(on, c.getString(R.string.live83_clock), every("the name turns over to the time every 5 minutes"), LogoExtras.on(c, "clock"),
                x -> LogoExtras.setOn(c, "clock", x));
        m.toggle(on, c.getString(R.string.live83_marks), every("4K, HDR, Dolby Atmos, as the channel carries them"), LogoExtras.on(c, "marks"),
                x -> LogoExtras.setOn(c, "marks", x));
        m.toggle(on, "Out in the ad breaks", every("and back in after"), ScoreBoard.logoAway(c), x -> ScoreBoard.setLogoAway(c, x));

        LinearLayout more = m.section("More", null);
        if (o.channel() != null) {
            LinearLayout pick = m.more(more, "The channel's own logo", null);
            m.action(pick, R.drawable.live_ic_edit, "Pick or make its logo", "From the logo packs, or one of your own", () -> {
                m.close();
                LogoPicker.open(a, o.channel());
            });
        }

        place(c, o, m, more, false, here);
        channel(c, o, m, more, true);
    }

    /**
     * One look as a picture: the cover in it, with the picture tag, the style, the wordmark and the name as chosen, as
     * Settings and Move and resize had them.
     */
    static LogoCover lookPicture(Context c, LogoCover.Look l) {
        LogoCover lc = new LogoCover(c);
        lc.look(l);
        ChannelMark.Tag tg = ScoreBoard.logoTag(c);
        lc.tag(tg == ChannelMark.Tag.AUTO ? "UHD" : tg.shown);
        lc.live(false);
        if (l.own()) {
            lc.style(ScoreBoard.logoStyle(c));
            lc.what("football");
            lc.nameOnly(ScoreBoard.logoNameOnly(c));
            lc.sub("main event");
        }
        if (l == LogoCover.Look.COMPETITION) lc.competition(null, "League");
        return lc;
    }

    /** A pop-up style in the menu's words: a look's own (PopLooks.words), else the strap's, the classic's or off's. */
    static String popupWords(Context c, String style) {
        String look = com.gathin.broadcast.PopLooks.words(style);
        if (look != null) return look;
        return c.getString("strap".equals(style) ? R.string.live35_style_strap : "classic".equals(style) ? R.string.live35_style_classic
                : R.string.live35_style_off);
    }
}
