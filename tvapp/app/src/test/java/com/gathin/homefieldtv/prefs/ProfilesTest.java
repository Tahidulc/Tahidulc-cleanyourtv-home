package com.gathin.homefieldtv.prefs;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.History;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.MyList;
import com.gathin.homefieldtv.engine.Resume;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

/**
 * Profiles and the Kids profile: the store (at most five, the first one made from what was kept before), each profile's
 * own favourites, recent channels, last channel, History, resume points and My list through Profiles' seam, deleting one,
 * and what a Kids profile lets through (categories by their names, the parents' own allows and take-aways, films and
 * series, channel up and down). Made-up names throughout.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ProfilesTest {
    private Context c;

    @Before public void fresh() {
        Exec.inline = true;
        c = RuntimeEnvironment.getApplication();
        for (String f : new String[]{"profiles", "live_tv", "history", "resume", "my_list", "parental"}) {
            c.getSharedPreferences(f, Context.MODE_PRIVATE).edit().clear().commit();
        }
        Profiles.forget();
        Kids.forget();
        Parental.forget();
        Library.get(c).clear();
    }

    @After public void away() {
        for (String f : new String[]{"profiles", "live_tv", "history", "resume", "my_list", "parental"}) {
            c.getSharedPreferences(f, Context.MODE_PRIVATE).edit().clear().commit();
        }
        Profiles.forget();
        Kids.forget();
        Parental.forget();
        Library.get(c).clear();
        Exec.inline = false;
    }

    private static Channel ch(String key, String name, String group) {
        return new Channel(key, name, group, "", "http://example.invalid/" + key.replace(':', '-'), "", "", "", 0);
    }

    // ---- the store ------------------------------------------------------------------------------------------------------

    @Test public void oneProfileMadeFromWhatWasKeptNothingMovedOrLost() {
        // A TV from before profiles: its favourites, recents, last channel, History, resume points and My list.
        Library lib = Library.get(c);
        lib.useForPreview(Arrays.asList(ch("x:1", "Lantern One", "News"), ch("x:2", "Lantern Two", "News"),
                ch("x:3", "Kestrel", "Kids")), Collections.emptyMap());
        lib.setPicks(Arrays.asList("x:1", "x:2"), Arrays.asList("x:3", "x:1"));
        lib.tuned(lib.byKey("x:3"));
        c.getSharedPreferences("history", Context.MODE_PRIVATE).edit().putString("list", "kept-history").commit();
        c.getSharedPreferences("resume", Context.MODE_PRIVATE).edit().putString("points", "[]").commit();
        c.getSharedPreferences("my_list", Context.MODE_PRIVATE).edit().putString("keys", "mv:1").commit();
        // One profile, the TV's own, in use: no Who's watching?, and its keys are the very keys as before.
        List<Profiles.Profile> all = Profiles.all(c);
        assertEquals(1, all.size());
        assertEquals(Profiles.DEFAULT, all.get(0).id);
        assertEquals(Profiles.DEFAULT, Profiles.activeId(c));
        assertFalse(Profiles.kids(c));
        assertFalse(Profiles.several(c));
        assertFalse(Profiles.asksAtStart(all.size(), Profiles.asks(c), false));
        for (String k : new String[]{"favourites", "recent", "last", "before", "last_at", "list", "points", "keys"}) {
            assertEquals(k, Profiles.key(c, k));
        }
        // Nothing was written anywhere by reading: the stores are as they were.
        assertEquals("kept-history", c.getSharedPreferences("history", Context.MODE_PRIVATE).getString("list", ""));
        assertEquals("mv:1", c.getSharedPreferences("my_list", Context.MODE_PRIVATE).getString("keys", ""));
        // And the library reads them through the seam as before.
        assertEquals(Arrays.asList("x:1", "x:2"), lib.favourites());
        assertEquals("x:3", lib.lastChannel().key);
    }

    @Test public void atMostFiveAndKeptAsTheyWere() {
        Profiles.Profile sam = Profiles.add(c, "  Sam ", 0, Profiles.LETTER, false);
        Profiles.add(c, "Priya", 1, Profiles.STAR, false);
        Profiles.add(c, "Leo", 2, Profiles.ROCKET, false);
        Profiles.Profile kids = Profiles.add(c, "Kids", 3, Profiles.KITE, true);
        assertNull(Profiles.add(c, "Sixth", 4, Profiles.LETTER, false));
        assertEquals(Profiles.MAX, Profiles.all(c).size());
        assertEquals("Sam", sam.name);
        assertEquals("S", sam.letter());
        assertTrue(kids.kids);
        assertTrue(Profiles.hasKids(c));
        // Read afresh (a restart, a restored backup): the same.
        Profiles.forget();
        List<Profiles.Profile> again = Profiles.all(c);
        assertEquals(Profiles.MAX, again.size());
        assertEquals("Family", again.get(0).name);
        assertEquals(Arrays.asList("Family", "Sam", "Priya", "Leo", "Kids"), names(again));
        assertEquals(Profiles.KITE, again.get(4).icon);
        assertTrue(again.get(4).kids);
        // The first profile can never be a Kids one, nor be deleted.
        Profiles.edit(c, Profiles.DEFAULT, "Home", 1, Profiles.LETTER, true);
        assertFalse(Profiles.get(c, Profiles.DEFAULT).kids);
        assertEquals("Home", Profiles.get(c, Profiles.DEFAULT).name);
        assertFalse(Profiles.delete(c, Profiles.DEFAULT));
        // Pure: the stored line read back the same; a broken one still gives the first profile.
        List<Profiles.Profile> parsed = Profiles.parse(Profiles.join(again));
        assertEquals(names(again), names(parsed));
        assertEquals(1, Profiles.parse("not json").size());
        assertEquals(Profiles.DEFAULT, Profiles.parse("").get(0).id);
    }

    @Test public void whosWatchingOnlyWithSeveralAndTheSettingOn() {
        assertFalse(Profiles.asksAtStart(1, true, false));
        assertTrue(Profiles.asksAtStart(2, true, false));
        assertFalse(Profiles.asksAtStart(2, false, false));
        // From a Kids profile it never asks: leaving it needs the PIN.
        assertFalse(Profiles.asksAtStart(3, true, true));
        assertTrue(Profiles.asks(c));
        Profiles.setAsks(c, false);
        Profiles.forget();
        assertFalse(Profiles.asks(c));
    }

    @Test public void eachProfileKeepsItsOwn() {
        Library lib = Library.get(c);
        Channel a = ch("x:1", "Lantern One", "News"), b = ch("x:2", "Lantern Two", "News"), k = ch("x:3", "Kestrel", "Kids");
        lib.useForPreview(Arrays.asList(a, b, k), Collections.emptyMap());
        lib.setPicks(Collections.singletonList("x:1"), Collections.singletonList("x:1"));
        lib.watched(a);
        History.add(c, new History.Entry("x:1", "Morning", 0L, 1L, System.currentTimeMillis(), false));
        MyList.toggle(c, "mv:7");
        Profiles.Profile sam = Profiles.add(c, "Sam", 0, Profiles.LETTER, false);
        Profiles.use(c, sam.id);
        assertEquals("p" + sam.id + ".favourites", Profiles.key(c, "favourites"));
        // Sam starts with nothing of the family's.
        assertTrue(lib.favourites().isEmpty());
        assertTrue(History.list(c, System.currentTimeMillis()).isEmpty());
        assertTrue(MyList.keys(c).isEmpty());
        assertTrue(Resume.all(c).isEmpty());
        lib.toggleFavourite(b);
        lib.watched(b);
        MyList.toggle(c, "tv:9");
        assertEquals(Collections.singletonList("x:2"), lib.favourites());
        assertEquals("x:2", lib.lastChannel().key);
        // Back to the TV's own: as it was.
        Profiles.use(c, Profiles.DEFAULT);
        assertEquals(Collections.singletonList("x:1"), lib.favourites());
        assertEquals("x:1", lib.lastChannel().key);
        assertEquals(1, History.list(c, System.currentTimeMillis()).size());
        assertEquals(Collections.singletonList("mv:7"), MyList.keys(c));
        // Sam's are kept beside them, in the same files (so a backup carries them).
        assertEquals(1, Profiles.keysOf(c, "my_list", sam.id));
        // Deleting Sam takes Sam's away and leaves the family's.
        Profiles.use(c, sam.id);
        assertTrue(Profiles.delete(c, sam.id));
        assertEquals(Profiles.DEFAULT, Profiles.activeId(c));
        assertEquals(0, Profiles.keysOf(c, "my_list", sam.id));
        assertEquals(Collections.singletonList("x:1"), lib.favourites());
        assertEquals(Collections.singletonList("mv:7"), MyList.keys(c));
    }

    @Test public void syncTags() {
        assertEquals("", Profiles.syncTag(new Profiles.Profile(Profiles.DEFAULT, "Family", 0, "", false)));
        assertEquals("@sam", Profiles.syncTag(new Profiles.Profile(3, "Sam", 0, "", false)));
        assertEquals("@maryjane2", Profiles.syncTag(new Profiles.Profile(3, "Mary-Jane 2", 0, "", false)));
        assertEquals("@p4", Profiles.syncTag(new Profiles.Profile(4, "—", 0, "", false)));
    }

    // ---- the Kids profile -------------------------------------------------------------------------------------------------

    @Test public void kidsCategoriesByTheirNames() {
        for (String g : new String[]{"Kids", "KIDS TV", "UK: Children's", "Cartoons", "Junior", "Family Movies", "Toddlers",
                "Pre-school", "Kinder", "Enfants", "Jeunesse", "Infantil", "Niños"}) {
            assertTrue(g, Kids.kidsName(g));
        }
        for (String g : new String[]{"News", "Sport", "Kidderminster Local", "Movies", "Adults Kids xxx", "Familyguy Fans", "", null}) {
            assertFalse(String.valueOf(g), Kids.kidsName(g));
        }
        assertTrue(Kids.kidsGenre("Animation, Family"));
        assertTrue(Kids.kidsGenre("Kids"));
        assertFalse(Kids.kidsGenre("Horror"));
        assertFalse(Kids.kidsGenre(""));
    }

    @Test public void theParentsAllowAndTakeAway() {
        Profiles.Profile kid = Profiles.add(c, "Kids", 3, Profiles.KITE, true);
        Channel cartoon = ch("x:1", "Kite Kids", "Cartoons"), news = ch("x:2", "Fogbell News", "News"),
                wild = ch("x:3", "Wild Planet", "Documentaries"), spooky = ch("x:4", "Late Frights", "Cartoons");
        Kids.Rules r = Kids.rulesOf(c, kid.id);
        assertTrue(r.channel(cartoon));
        assertTrue(r.channel(spooky));
        assertFalse(r.channel(news));
        assertFalse(r.channel(wild));
        // One channel allowed by hand, one taken away from an allowed category.
        Kids.setChannel(c, kid.id, wild, true);
        Kids.setChannel(c, kid.id, spooky, false);
        r = Kids.rulesOf(c, kid.id);
        assertTrue(r.channel(wild));
        assertTrue(r.allowedHere(wild));
        assertFalse(r.channel(spooky));
        assertTrue(r.channel(cartoon));
        assertEquals(new HashSet<>(Collections.singletonList("x:3")), Kids.allowedChannels(c, kid.id));
        // A whole category: News in, Cartoons out (whatever their names say).
        Kids.setGroup(c, kid.id, "News", true);
        Kids.setGroup(c, kid.id, "Cartoons", false);
        r = Kids.rulesOf(c, kid.id);
        assertTrue(r.channel(news));
        assertFalse(r.channel(cartoon));
        assertTrue(r.groupTakenAway("Cartoons"));
        // Only what differs from the name's own answer is kept: Cartoons back on leaves nothing kept for it.
        Kids.setGroup(c, kid.id, "Cartoons", true);
        assertFalse(Kids.rulesOf(c, kid.id).groupTakenAway("Cartoons"));
        // Films and series: an allowed category, or a family or kids genre; never one taken away.
        assertTrue(r.title("Kids Movies", ""));
        assertTrue(r.title("Movies", "Animation, Family"));
        assertFalse(r.title("Movies", "Thriller"));
        assertFalse(r.title("Adults Kids", "Family"));
        // Another profile's rules are its own: an ordinary profile in use has none.
        assertNull(Kids.rules(c));
        assertTrue(Kids.allows(c, news));
    }

    @Test public void aKidsProfileShowsOnlyWhatItAllowsAndChannelUpSkipsTheRest() {
        Library lib = Library.get(c);
        Channel k1 = ch("x:1", "Kite Kids", "Kids"), n = ch("x:2", "Fogbell News", "News"), s = ch("x:3", "North Sports", "Sports"),
                k2 = ch("x:4", "Puddle Junior", "Junior"), m = ch("x:5", "Night Film", "Movies");
        List<Channel> all = Arrays.asList(k1, n, s, k2, m);
        lib.useForPreview(all, Collections.emptyMap());
        // An ordinary profile: every channel, and channel up goes to the next.
        assertSame(n, Shown.step(c, all, k1, 1));
        Profiles.Profile kid = Profiles.add(c, "Kids", 3, Profiles.KITE, true);
        Profiles.use(c, kid.id);
        assertTrue(Profiles.kids(c));
        assertNotNull(Kids.rules(c));
        // Only the children's channels are listed, kept or played.
        assertEquals(Arrays.asList(k1, k2), Shown.of(c, all));
        assertFalse(Shown.kept(c, n));
        assertTrue(Shown.kept(c, k2));
        Shown.Filter f = Shown.filter(c);
        assertNotNull(f.kids);
        assertFalse(f.everything());
        assertFalse(f.kept(m));
        // Channel up and down skip what isn't allowed, round the ends.
        assertSame(k2, Shown.step(c, all, k1, 1));
        assertSame(k1, Shown.step(c, all, k2, 1));
        assertSame(k2, Shown.step(c, all, k1, -1));
        // The library's own lists follow (the guide, search, numbers, favourites).
        List<String> listed = new ArrayList<>();
        for (Channel x : lib.all()) listed.add(x.key);
        assertEquals(Arrays.asList("x:1", "x:4"), listed);
        // A channel allowed by hand joins them.
        Kids.setChannel(c, kid.id, m, true);
        assertTrue(Shown.kept(c, m));
        // Back to the TV's own: everything again.
        Profiles.use(c, Profiles.DEFAULT);
        assertNull(Kids.rules(c));
        assertEquals(all, Shown.of(c, all));
    }

    @Test public void aKidsProfilesRulesGoWithIt() {
        Profiles.Profile kid = Profiles.add(c, "Kids", 3, Profiles.KITE, true);
        Kids.setGroup(c, kid.id, "News", true);
        assertTrue(Kids.rulesOf(c, kid.id).group("News"));
        Profiles.delete(c, kid.id);
        Kids.forget();
        for (String k : c.getSharedPreferences("profiles", Context.MODE_PRIVATE).getAll().keySet()) {
            assertFalse(k, k.startsWith(Kids.prefixOf(kid.id)));
        }
        assertFalse(Profiles.hasKids(c));
    }

    private static List<String> names(List<Profiles.Profile> l) {
        List<String> out = new ArrayList<>();
        for (Profiles.Profile p : l) out.add(p.name);
        return out;
    }
}
