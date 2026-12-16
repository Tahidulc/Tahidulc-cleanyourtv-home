package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A club's side looked up for the poster look (ComingUpPhotos.look) against a made-up world: only this season's match
 * photos of its players ever stand for it (never an official headshot: none found, none kept), a club's official photo
 * kept from before looked for again, and the photos fetched kept within TRIES a player and FETCHES a side. Made-up
 * clubs, players and photos; nothing is fetched.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34)
public class ComingUpLookTest {
    private static final String TEAM = "9001", CLUB = "Harbour Town";

    @Before public void before() {
        ComingUpPhotos.forgetHalves();
        ComingUpPhotos.forgetFeeds();
        ComingUpPhotos.setGate(() -> false);
        ComingUpPhotos.setOn(true);
        // past the app's opening seconds (nothing is looked for then)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ComingUpPhotos.OPENING_MS + 5_000L));
        store().edit().clear().commit();
    }

    @After public void after() {
        ComingUpPhotos.setOn(false);
        ComingUpPhotos.forgetHalves();
        ComingUpPhotos.forgetFeeds();
    }

    @Test public void aClubWithoutAMatchPhotoHasNoneNeverAnOfficialOne() throws Exception {
        World w = new World(players("Alan Northby", "Brian Eastgate"));
        // the news names neither of them first as one of the club's
        w.news.add(new String[]{"r1000001", "Somebody Else of " + CLUB + " celebrates"});
        assertTrue(ComingUpPhotos.look(app(), job(), w));
        JSONObject rec = new JSONObject(store().getString("club|" + TEAM, "{}"));
        assertTrue(rec.has("checked"));
        assertFalse("nothing stands for the club: its games stay off the posters", rec.has("found"));
        assertEquals(0, w.downloads.size());
        assertTrue("the club's news and its competition's read", w.read.contains(ComingUpShots.leagueNewsUrl("eng.1")));
    }

    @Test public void aMatchPhotoOfOneOfItsPlayersStandsForTheClub() throws Exception {
        World w = new World(players("Alan Northby", "Brian Eastgate"));
        w.news.add(new String[]{"r1000002", "Brian Eastgate of " + CLUB + " celebrates scoring"});
        assertTrue(ComingUpPhotos.look(app(), job(), w));
        JSONObject found = new JSONObject(store().getString("club|" + TEAM, "{}")).getJSONObject("found");
        assertEquals("Brian Eastgate", found.getString("player"));
        assertEquals(ComingUpPhotos.MATCH, found.getString("source"));
        assertTrue(found.getBoolean("opaque"));
    }

    @Test public void aClubsOfficialPhotoKeptFromBeforeIsLookedForAgain() throws Exception {
        Context c = app();
        File old = new File(ComingUpPhotos.dir(c), "old-official.png");
        try (FileOutputStream o = new FileOutputStream(old)) {
            Bitmap b = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888);
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
            b.recycle();
        }
        ComingUpPhotos.Found official = new ComingUpPhotos.Found(old.getPath(), "https://example.invalid/head.png", "Alan Northby",
                ComingUpPhotos.OFFICIAL, 100f, 80f, 40f, 200, 200, false, 0L);
        JSONObject rec = new JSONObject().put("checked", System.currentTimeMillis()).put("found", new JSONObject(official.pack()));
        store().edit().putString("club|" + TEAM, rec.toString()).commit();
        assertFalse(ComingUpPhotos.usable("club|" + TEAM, official));
        assertTrue("a driver's own cut-out is his", ComingUpPhotos.usable("who|made up driver", official));
        // Read for the panels: not the club's photo any more (looked for again, though checked today).
        ComingUp.Panel p = panel();
        ComingUpPhotos.setOn(false);
        ComingUpPhotos.apply(c, Collections.singletonList(p));
        assertNull(p.homePhoto);
        assertNull(ComingUpPhotos.found(p, false));
        ComingUpPhotos.setOn(true);
        // Looked up again: a match photo in its place, the headshot's file let go.
        World w = new World(players("Alan Northby"));
        w.news.add(new String[]{"r1000003", CLUB + "'s Alan Northby celebrates"});
        assertTrue(ComingUpPhotos.look(c, job(), w));
        JSONObject found = new JSONObject(store().getString("club|" + TEAM, "{}")).getJSONObject("found");
        assertEquals(ComingUpPhotos.MATCH, found.getString("source"));
        assertFalse(old.exists());
    }

    @Test public void eachPlayerIsTriedAFewTimesAndASideAtMostFetchesTimes() throws Exception {
        String[] who = {"Alan Northby", "Brian Eastgate", "Carl Westmoor"};
        World w = new World(players(who));
        w.faces = false;
        for (int p = 0; p < who.length; p++) {
            for (int i = 0; i < 9; i++) w.news.add(new String[]{"r3" + p + "0" + i, who[p] + " of " + CLUB + " in action"});
        }
        assertTrue(ComingUpPhotos.look(app(), job(), w));
        assertEquals(6, ComingUpPhotos.TRIES);
        assertEquals("no face in any: the side's cap", ComingUpPhotos.FETCHES, w.downloads.size());
        // the best known first, TRIES of his photos, then the next one's
        for (int i = 0; i < w.downloads.size(); i++) {
            assertTrue(w.downloads.get(i), w.downloads.get(i).contains("/r3" + (i < ComingUpPhotos.TRIES ? 0 : 1) + "0"));
        }
        assertFalse(new JSONObject(store().getString("club|" + TEAM, "{}")).has("found"));
    }

    // ---- the made-up world -------------------------------------------------------------------------------------------

    private static Context app() {
        return RuntimeEnvironment.getApplication();
    }

    private static SharedPreferences store() {
        return app().getSharedPreferences("coming_up_photos", Context.MODE_PRIVATE);
    }

    private static ComingUpPhotos.Job job() {
        ComingUpPhotos.Job j = new ComingUpPhotos.Job();
        j.key = "club|" + TEAM;
        j.league = "eng.1";
        j.team = TEAM;
        j.club = CLUB;
        return j;
    }

    private static ComingUp.Panel panel() {
        ComingUp.Panel p = new ComingUp.Panel();
        p.key = "football:1";
        p.sport = ComingUp.FOOTBALL;
        p.compSlug = "eng.1";
        p.homeTeam = TEAM;
        p.awayTeam = "9002";
        p.home = CLUB;
        p.away = "Riverside";
        return p;
    }

    /** A roster of forwards, the first the best known (the most goals). */
    private static String players(String... names) throws Exception {
        JSONArray a = new JSONArray();
        for (int i = 0; i < names.length; i++) {
            JSONObject stat = new JSONObject().put("name", "totalGoals").put("value", 20 - i);
            JSONObject st = new JSONObject().put("splits", new JSONObject().put("categories",
                    new JSONArray().put(new JSONObject().put("stats", new JSONArray().put(stat)))));
            a.put(new JSONObject().put("displayName", names[i]).put("id", String.valueOf(100 + i))
                    .put("position", new JSONObject().put("abbreviation", "F")).put("jersey", "9").put("statistics", st));
        }
        a.put(new JSONObject().put("displayName", "Made Up Keeper").put("id", "199").put("position", new JSONObject().put("abbreviation", "G")));
        return new JSONObject().put("team", new JSONObject().put("displayName", CLUB)).put("athletes", a).toString();
    }

    private static final class World implements ComingUpPhotos.World {
        final String roster;
        /** The club's news: {photo's number, its caption}, each taken a few days ago. */
        final List<String[]> news = new ArrayList<>();
        final List<String> downloads = new ArrayList<>(), read = new ArrayList<>();
        boolean faces = true;

        World(String roster) {
            this.roster = roster;
        }

        @Override public String json(String url) {
            read.add(url);
            if (url.contains("/roster")) return roster;
            try {
                // only the club's own news has its photos; the competitions' have none of its players
                if (!url.contains("team=")) return new JSONObject().put("articles", new JSONArray()).toString();
                String day = DateTimeFormatter.ofPattern("yyyy/MMdd").withZone(ZoneOffset.UTC)
                        .format(Instant.ofEpochMilli(System.currentTimeMillis() - 3 * 86_400_000L));
                JSONArray ims = new JSONArray();
                for (String[] n : news) {
                    ims.put(new JSONObject().put("url", "https://a.espncdn.com/photo/" + day + "/" + n[0] + "_1296x729_16-9.jpg")
                            .put("caption", n[1]));
                }
                return new JSONObject().put("articles", new JSONArray().put(new JSONObject().put("images", ims))).toString();
            } catch (org.json.JSONException e) {
                return null;
            }
        }

        @Override public boolean download(String url, File to, int max) {
            downloads.add(url);
            Bitmap b = Bitmap.createBitmap(1200, 1800, Bitmap.Config.ARGB_8888);
            b.eraseColor(0xFF00C000);
            try (FileOutputStream o = new FileOutputStream(to)) {
                return b.compress(Bitmap.CompressFormat.JPEG, 90, o);
            } catch (java.io.IOException e) {
                return false;
            } finally {
                b.recycle();
            }
        }

        @Override public float[] face(Bitmap copy, boolean opaque) {
            if (!faces) return null;
            // his eyes 120 px apart in the middle of the 1200 x 1800 photo, in the copy's px
            float s = copy.getWidth() / 1200f;
            return new float[]{600f * s, 500f * s, 120f * s, 1f, 1f, 0f};
        }
    }
}
