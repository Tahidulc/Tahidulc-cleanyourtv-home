package com.gathin.homefieldtv.breaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The stats' pages (Promo): every page whose facts are there and whose people all have a photo in hand, in the approved
 * mock-up's order; a page with a photo missing left out (never drawn without it), and why, for the log; the set cut to a
 * break's time, the least wanted first; a later block on from where the last one stopped. Made-up clubs and people.
 */
public class PromoTest {
    private static Promo.Person person(String name) {
        return new Promo.Person(name, "https://photos.example/" + name.toLowerCase().replace(' ', '-') + ".png");
    }

    /** Before kick-off: everything there. */
    static Promo.Facts pre() {
        Promo.Facts f = new Promo.Facts();
        f.when = Promo.PRE;
        f.home.name = "Whitebrook";
        f.away.name = "Riverside";
        f.home.keyMan = person("Ada Stone");
        f.away.keyMan = person("Bo Reed");
        f.home.manager = person("Cal Moor");
        f.away.manager = person("Dee Fenn");
        f.meetings = 40;
        f.last.add(new Promo.Meeting("2026-03-01", "League", "Whitebrook", 2, "Riverside", 1));
        f.last.add(new Promo.Meeting("2025-10-12", "League", "Riverside", 0, "Whitebrook", 0));
        f.duels.add(new Promo.Person[]{person("Eli North"), person("Fay South")});
        f.duels.add(new Promo.Person[]{person("Gus East"), person("Hal West")});
        f.duels.add(new Promo.Person[]{person("Ivy Hill"), person("Jon Dale")});
        f.home.rank = 2;
        f.away.rank = 9;
        f.home.played = 15;
        f.away.played = 15;
        for (int i = 0; i < 5; i++) {
            f.home.form.add(new Promo.Result("W", "Northgate", "2-0", "League", "H"));
            f.away.form.add(new Promo.Result("D", "Harbour", "1-1", "League", "A"));
        }
        f.win = new int[]{48, 27, 25};
        return f;
    }

    private static Set<String> photos(Promo.Facts f) {
        return new HashSet<>(Promo.photos(f));
    }

    @Test public void theWholeSetBeforeKickOffInTheMockUpsOrder() {
        Promo.Facts f = pre();
        List<Integer> pages = Promo.pages(f, photos(f), null);
        assertEquals(Arrays.asList(Promo.COVER, Promo.KEY_HOME, Promo.MANAGERS, Promo.KEY_AWAY, Promo.H2H, Promo.LAST_FIVE,
                Promo.PLAYERS, Promo.SEASON, Promo.FORM, Promo.WIN, Promo.END), pages);
        // the mock-up's 86 s, give or take its wipes
        assertTrue(Promo.length(pages) > 80_000L && Promo.length(pages) < 100_000L);
        // every page holds about 3 s after its numbers have counted
        for (int p : pages) if (p != Promo.COVER && p != Promo.END) assertTrue(Promo.MS[p] >= Promo.COUNT_MS + Promo.HOLD_MS);
    }

    @Test public void aPageWhosePhotoIsMissingIsLeftOut() {
        Promo.Facts f = pre();
        Set<String> photos = photos(f);
        photos.remove(f.home.keyMan.photo);
        photos.remove(f.away.manager.photo);
        List<String> why = new ArrayList<>();
        List<Integer> pages = Promo.pages(f, photos, why);
        assertFalse(pages.contains(Promo.KEY_HOME));
        assertFalse(pages.contains(Promo.MANAGERS));
        assertTrue(pages.contains(Promo.KEY_AWAY));
        assertTrue(why.contains("home key man: no photo of Ada Stone"));
        assertTrue(why.contains("the managers: no photo of Dee Fenn"));
        // a person with no photo at all, or not read
        f.away.keyMan.photo = "";
        assertFalse(Promo.pages(f, photos, null).contains(Promo.KEY_AWAY));
        assertFalse(Promo.pictured(null, photos));
        assertFalse(Promo.pictured(f.home.keyMan, null));
    }

    @Test public void playerVPlayerNeedsTwoPairsWithBothPhotos() {
        Promo.Facts f = pre();
        Set<String> photos = photos(f);
        assertEquals(3, Promo.duels(f, photos).size());
        photos.remove(f.duels.get(0)[1].photo);
        photos.remove(f.duels.get(1)[0].photo);
        // one pair left: the page goes
        assertEquals(1, Promo.duels(f, photos).size());
        List<String> why = new ArrayList<>();
        assertFalse(Promo.pages(f, photos, why).contains(Promo.PLAYERS));
        assertTrue(why.contains("player v player: fewer than two pairs with both photos"));
    }

    @Test public void pagesWithoutTheirFactsAreLeftOut() {
        Promo.Facts f = pre();
        f.meetings = -1;
        f.last.clear();
        f.win = null;
        f.away.form.clear();
        f.away.rank = -1;
        List<String> why = new ArrayList<>();
        List<Integer> pages = Promo.pages(f, photos(f), why);
        assertEquals(Arrays.asList(Promo.COVER, Promo.KEY_HOME, Promo.MANAGERS, Promo.KEY_AWAY, Promo.PLAYERS, Promo.END), pages);
        assertEquals(5, why.size());
        assertTrue(Promo.pages(null, Collections.emptySet(), null).isEmpty());
    }

    @Test public void halfAndFullTimeThisMatchSoFar() {
        Promo.Facts f = new Promo.Facts();
        f.when = Promo.HALF;
        f.homeScore = 1;
        f.awayScore = 0;
        f.goals.add(new String[]{"23'", "Ada Stone", "h", ""});
        f.stats.add(new String[]{"Possession", "58%", "42%"});
        f.stats.add(new String[]{"Shots", "7", "3"});
        f.stats.add(new String[]{"Expected goals", "1.12", "0.31"});
        Promo.Person a = person("Ada Stone"), b = person("Bo Reed");
        a.role = "h";
        b.role = "a";
        a.rating = "8.1";
        b.rating = "7.2";
        f.standouts.add(a);
        f.standouts.add(b);
        Set<String> photos = photos(f);
        assertEquals(Arrays.asList(Promo.SCORE, Promo.MATCH_STATS, Promo.STANDOUTS, Promo.END), Promo.pages(f, photos, null));
        // a standout without his photo: no page of the two
        Set<String> less = new HashSet<>(photos);
        less.remove(b.photo);
        assertEquals(Arrays.asList(Promo.SCORE, Promo.MATCH_STATS, Promo.END), Promo.pages(f, less, null));
        // full time: the table as it stands too
        f.when = Promo.FULL;
        for (int i = 1; i <= 4; i++) f.table.add(new String[]{"" + i, "Club " + i, "16", "+3", "30", "", "" + i, ""});
        assertEquals(Arrays.asList(Promo.SCORE, Promo.MATCH_STATS, Promo.STANDOUTS, Promo.TABLE, Promo.END),
                Promo.pages(f, photos, null));
        assertEquals("FULL TIME", Promo.chapters(f)[0]);
    }

    @Test public void cutToABreaksTimeTheLeastWantedFirst() {
        Promo.Facts f = pre();
        List<Integer> all = Promo.pages(f, photos(f), null);
        assertEquals(all, Promo.fit(all, Promo.length(all)));
        List<Integer> forty = Promo.fit(all, 40_000L);
        assertTrue(Promo.length(forty) <= 40_000L);
        // the cover first and the end card last stay
        assertEquals(Promo.COVER, (int) forty.get(0));
        assertEquals(Promo.END, (int) forty.get(forty.size() - 1));
        // in their order
        for (int i = 1; i < forty.size(); i++) assertTrue(all.indexOf(forty.get(i)) > all.indexOf(forty.get(i - 1)));
        // one page at least
        assertEquals(1, Promo.fit(all, 1_000L).size());
    }

    @Test public void aLaterBlockGoesOnFromWhereTheLastStopped() {
        Promo.Facts f = pre();
        List<Integer> all = Promo.pages(f, photos(f), null);
        List<Integer> one = Promo.reprise(all, 0, 32_000L);
        assertFalse(one.contains(Promo.COVER));
        assertFalse(one.contains(Promo.END));
        assertEquals(Promo.KEY_HOME, (int) one.get(0));
        assertTrue(Promo.length(one) <= 32_000L);
        List<Integer> two = Promo.reprise(all, one.size(), 32_000L);
        assertEquals(all.get(one.size() + 1), two.get(0));
        // round again past the end
        assertFalse(Promo.reprise(all, 100, 32_000L).isEmpty());
        // one page even when the time is short
        assertEquals(1, Promo.reprise(all, 0, 1_000L).size());
    }

    @Test public void smallWords() {
        assertEquals("1st", Promo.ordinal(1));
        assertEquals("2nd", Promo.ordinal(2));
        assertEquals("3rd", Promo.ordinal(3));
        assertEquals("11th", Promo.ordinal(11));
        assertEquals("12th", Promo.ordinal(12));
        assertEquals("21st", Promo.ordinal(21));
        assertEquals("", Promo.ordinal(0));
        assertEquals(60, Promo.pct(3, 5));
        assertEquals(0, Promo.pct(3, 0));
        assertEquals("1.67", Promo.perGame(5, 3));
        assertEquals("", Promo.perGame(5, 0));
        assertEquals(54.0, Promo.number("54%"), 0.0);
        assertEquals(1.32, Promo.number("1.32"), 1e-9);
        assertEquals(12.0, Promo.number("12 (4)"), 0.0);
        assertTrue(Double.isNaN(Promo.number("none")));
        assertEquals("cover, the managers", Promo.words(Arrays.asList(Promo.COVER, Promo.MANAGERS)));
    }
}
