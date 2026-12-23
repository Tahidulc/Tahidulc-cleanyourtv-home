package com.gathin.broadcast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The poster engine's eleven looks as the two settings name them (Coming up's look, ComingUp.LOOKS, and the card reveal,
 * FixturePosters.MODES), with Auto: how each is saved and synced, its words in the menus, the family's order of them, and
 * which look a game gets. Both apps and both settings read them from here, so a look is called the same everywhere.
 *
 * <p>A look is saved as its PosterTheme's name in lower case ("editorial_chesterfield"; the worker's manifest uses the
 * upper-case name, PosterTheme.of). An older build that does not know a name falls back to its own default, as it does
 * for anything it does not know.
 *
 * <p>The family's order (ORDER, from their reference pictures in turn): the Studio sofa, the split panels, the matchday
 * glow, the grunge profiles, the monochrome face-off, the six slices, then the rest as the contract lists them (pop art,
 * chevron glow, neon beam, bokeh layers, arena spotlights). The menus list them in it; a game whose chosen look cannot be
 * made (not enough good real photos for it) gets the next look after it that can be (round to the top of the list, the
 * sofa passed over: it is only ever the user's own artwork), and Coming up's collage only after every one of them
 * (chain). Auto starts each game at a look of its own that suits
 * its sport (the same on every device), then falls back to the looks needing as many players or fewer, then the rest.
 *
 * <p>Before all that, a game with full-art plates (the user's own poster pictures with the players in them, PosterArt)
 * takes one of their looks: the chosen one when it has such a plate, else the first in ORDER that has (withPeople).
 */
public final class PosterLooks {
    private PosterLooks() {}

    /** Auto's saved name. */
    public static final String AUTO = "auto";

    /** The eleven looks in the family's order (see the class's words). */
    public static final PosterTheme[] ORDER = {
            PosterTheme.EDITORIAL_CHESTERFIELD, PosterTheme.SPLIT_PANEL_CHIAROSCURO, PosterTheme.MATCHDAY_GLOW_SPLIT,
            PosterTheme.SPLIT_GRUNGE_PROFILE, PosterTheme.MONOCHROME_FACEOFF, PosterTheme.DIAGONAL_SIX_SLICE,
            PosterTheme.WPAP_POP_ART, PosterTheme.BROADCAST_CHEVRON, PosterTheme.NEON_ENERGY_BEAM,
            PosterTheme.BOKEH_TIERED_COLLAGE, PosterTheme.ARENA_SPOTLIGHT_DUEL};

    /** The Studio sofa (EDITORIAL_CHESTERFIELD): Coming up's default look on the TV and the phone. */
    public static final String SOFA = name(PosterTheme.EDITORIAL_CHESTERFIELD);

    /**
     * For now the Studio sofa is the one look taken from the poster service's pictures (serviceSofaOnly: each picture the
     * service draws costs money, and it is set to draw the sofa alone). The other ten looks are kept whole: drawn here
     * from the players' photos for nothing, and from the household's own pictures; only the service's pictures of them
     * are passed over (PosterArt.taken). To take every look's again, have serviceSofaOnly() answer false. Null: the rule;
     * the tests keep every look (so each stays proven) unless one sets it.
     */
    public static Boolean onlySofaFromService;

    public static boolean serviceSofaOnly() {
        if (onlySofaFromService != null) return onlySofaFromService;
        String build = android.os.Build.FINGERPRINT;
        return build != null && !"robolectric".equals(build);
    }

    /** Pure: whether a look's picture from the poster service is used: the sofa's always, another poster look's only when not serviceSofaOnly. */
    public static boolean fromService(PosterTheme t) {
        if (t == PosterTheme.EDITORIAL_CHESTERFIELD || !serviceSofaOnly()) return true;
        for (PosterTheme o : ORDER) if (o == t) return false;
        return true;
    }

    /** Pure: a look's saved name ("editorial_chesterfield"). */
    public static String name(PosterTheme t) {
        return t == null ? "" : t.name().toLowerCase(Locale.ROOT);
    }

    /** The eleven looks' saved names, in ORDER. */
    public static final String[] NAMES = names();

    private static String[] names() {
        String[] out = new String[ORDER.length];
        for (int i = 0; i < out.length; i++) out[i] = name(ORDER[i]);
        return out;
    }

    /** Pure: the look a saved name stands for (one of the eleven), or null (Auto, or anything else). */
    public static PosterTheme theme(String v) {
        if (v == null || v.isEmpty()) return null;
        for (PosterTheme t : ORDER) if (name(t).equals(v)) return t;
        return null;
    }

    /** Pure: whether a saved name is one of the eleven looks or Auto. */
    public static boolean known(String v) {
        return AUTO.equals(v) || theme(v) != null;
    }

    /** Pure: a look (or Auto) in the menus' words: the look's own label ("Studio sofa"), "Auto"; null for anything else. */
    public static String words(String v) {
        if (AUTO.equals(v)) return "Auto";
        PosterTheme t = theme(v);
        return t == null ? null : t.label;
    }

    /** Pure: a short line on what a look shows, for the menus' descriptions (the TV's settings). */
    public static String about(String v) {
        if (AUTO.equals(v)) return "A look with your own artwork for the game, else one that suits the sport and has the real photos it needs";
        PosterTheme t = theme(v);
        if (t == null) return "";
        switch (t) {
            case EDITORIAL_CHESTERFIELD: return "Your own sofa picture with a player of each side, the fixture on the wall above; without one, the split panels";
            case SPLIT_PANEL_CHIAROSCURO: return "Two players a side in kit-coloured columns, the crests down a navy spine, the ground at night";
            case MATCHDAY_GLOW_SPLIT: return "Two big portraits in the kits' glow, the names in the kits' colours, the crests stacked between";
            case SPLIT_GRUNGE_PROFILE: return "Two players toned in the kits' colours on cracked walls, the competition between them";
            case MONOCHROME_FACEOFF: return "A sepia face-off: the leads at the edges, two more faint between them, a bar of light";
            case DIAGONAL_SIX_SLICE: return "Three players a side in slanted slices, the crests in the corners";
            case WPAP_POP_ART: return "Four players a side as faceted pop art round a trophy";
            case BROADCAST_CHEVRON: return "Chevrons of light, a white beam, the teams' codes in metal and the channel's badge";
            case NEON_ENERGY_BEAM: return "A neon beam between two players on obsidian, in a brushed-metal frame";
            case BOKEH_TIERED_COLLAGE: return "Three players a side in tiers over the kits' colours in soft light";
            case ARENA_SPOTLIGHT_DUEL: return "Two players in white-gold spotlights over a glossy floor";
            default: return "";
        }
    }

    // ---- which look a game gets -----------------------------------------------------------------------------------------

    /** Pure: whether a sport's sides are one person each (a race's two drivers, a fight's two corners, a tennis match). */
    public static boolean solo(String sport) {
        return ComingUp.F1.equals(sport) || ComingUp.FIGHT.equals(sport) || ComingUp.TENNIS.equals(sport);
    }

    /** Pure: whether a look suits a sport: every look a team sport, the one-a-side looks a sport of people (solo). */
    public static boolean suits(PosterTheme t, String sport) {
        return t != null && (!solo(sport) || t.perSide == 1);
    }

    /** Pure: the looks that suit a sport, in ORDER. */
    public static List<PosterTheme> suited(String sport) {
        List<PosterTheme> out = new ArrayList<>();
        for (PosterTheme t : ORDER) if (suits(t, sport)) out.add(t);
        return out;
    }

    /**
     * Pure: the looks to try for a game, in order: as chain, but Auto starts at a look of the game's own (the suited looks
     * turned round by its fixture id: the same on every device, a different one from game to game), then the looks from
     * there needing as many players a side or fewer, then those needing more (each lot in the order from there, round to
     * the start).
     */
    public static List<PosterTheme> chain(String choice, String sport, String fixtureId) {
        List<PosterTheme> out = chain(choice, sport);
        if (!AUTO.equals(choice) || out.isEmpty() || fixtureId == null || fixtureId.isEmpty()) return out;
        int start = (int) Long.remainderUnsigned(stable(fixtureId), out.size());
        List<PosterTheme> turned = new ArrayList<>(out.subList(start, out.size()));
        turned.addAll(out.subList(0, start));
        int most = turned.get(0).perSide;
        List<PosterTheme> fewer = new ArrayList<>(), more = new ArrayList<>();
        for (PosterTheme t : turned) (t.perSide <= most ? fewer : more).add(t);
        fewer.addAll(more);
        return fewer;
    }

    /**
     * Pure: the looks tried in turn for a game with this choice saved: the chosen look, then the looks after it in ORDER,
     * then round to those before it (each once: the chosen one is not tried again), only those that suit the sport (Auto:
     * the suited looks in ORDER), never the Studio sofa (drawn: it is only ever its artwork, withPeople); empty for a choice
     * that is not one of them (the collage, the poster, compact). The caller tries each until one can be made, then its own
     * last choice (Coming up's collage, the card reveal's fixture poster). So the sofa chosen goes to the split panels, then
     * the matchday glow and on down the list; the pop art to the chevrons, the neon beam, the bokeh, the arena, then round
     * to the split panels.
     */
    public static List<PosterTheme> chain(String choice, String sport) {
        List<PosterTheme> out = new ArrayList<>();
        PosterTheme first = theme(choice);
        if (first == null && !AUTO.equals(choice)) return out;
        int from = 0;
        if (first != null) {
            // a look that does not suit the sport (three a side for a race), or is never made from photos (the sofa), is
            // passed over: the next one after it
            if (suits(first, sport) && drawn(first)) out.add(first);
            for (int i = 0; i < ORDER.length; i++) if (ORDER[i] == first) from = i + 1;
        }
        for (int i = 0; i < ORDER.length; i++) {
            PosterTheme t = ORDER[(from + i) % ORDER.length];
            if (t != first && suits(t, sport) && drawn(t)) out.add(t);
        }
        return out;
    }

    /**
     * Pure: whether a look is made from the players' photos for a game with no full-art plate for it: every look but the
     * Studio sofa (the user's sofa pictures have the players sitting on it, which photos cannot give, so the sofa is only
     * ever its artwork; chosen without one, a game goes down the list from the split panels). Its drawing stays
     * (MatchdayPoster's sofa), out of the chain.
     */
    public static boolean drawn(PosterTheme t) {
        return t != null && t != PosterTheme.EDITORIAL_CHESTERFIELD;
    }

    /**
     * Pure: the look a game's poster takes from the full-art plates (the user's own poster pictures with the players in
     * them: PosterArt's people plates; people, the looks that have one for this game, in any order): the chosen look when
     * it has one; else the first look in ORDER that has one (Auto: one of those, turned round by the fixture id as chain
     * does, the same on every device). Null when none has (the chain then, as before) or the choice is not a poster
     * look's (the collage, compact, the fixture poster: those stay as chosen). Never filtered by the sport: the picture
     * has its players already.
     */
    public static PosterTheme withPeople(String choice, java.util.Collection<PosterTheme> people, String fixtureId) {
        if (people == null || people.isEmpty() || !known(choice)) return null;
        PosterTheme chosen = theme(choice);
        if (chosen != null && people.contains(chosen)) return chosen;
        List<PosterTheme> have = new ArrayList<>();
        for (PosterTheme t : ORDER) if (people.contains(t)) have.add(t);
        if (have.isEmpty()) return null;
        if (AUTO.equals(choice) && fixtureId != null && !fixtureId.isEmpty()) {
            return have.get((int) Long.remainderUnsigned(stable(fixtureId), have.size()));
        }
        return have.get(0);
    }

    /**
     * Pure: the full-art looks to try in turn for a game (withPeople's first, then the others that have a people plate, in
     * ORDER from it, round to the start): a picture that does not load gives way to the next; empty for none.
     */
    public static List<PosterTheme> peopleChain(String choice, java.util.Collection<PosterTheme> people, String fixtureId) {
        List<PosterTheme> out = new ArrayList<>();
        PosterTheme first = withPeople(choice, people, fixtureId);
        if (first == null) return out;
        out.add(first);
        int from = 0;
        for (int i = 0; i < ORDER.length; i++) if (ORDER[i] == first) from = i + 1;
        for (int i = 0; i < ORDER.length; i++) {
            PosterTheme t = ORDER[(from + i) % ORDER.length];
            if (t != first && people.contains(t)) out.add(t);
        }
        return out;
    }

    /** Pure: the most players a side any look of a chain needs (so its photos are gathered once for all of them). */
    public static int most(List<PosterTheme> chain) {
        int n = 0;
        if (chain != null) for (PosterTheme t : chain) n = Math.max(n, t.perSide);
        return n;
    }

    /** Pure: a steady number for some words (FNV-1a, 64 bits): a game's own randomness, the same on every device and run. */
    public static long stable(String s) {
        long h = 0xcbf29ce484222325L;
        if (s != null) {
            for (int i = 0; i < s.length(); i++) {
                h ^= s.charAt(i);
                h *= 0x100000001b3L;
            }
        }
        return h;
    }

    /** A test of a look for a game (whether it has the photos it needs: MatchdayPoster.enough). */
    public interface Can {
        boolean make(PosterTheme t);
    }

    /** Pure: the first look of a chain that can be made, or null (then the caller's last choice). */
    public static PosterTheme first(List<PosterTheme> chain, Can can) {
        if (chain != null) for (PosterTheme t : chain) if (can.make(t)) return t;
        return null;
    }

    /**
     * Pure: whether a look's players must be cut-outs (they stand over the artwork: behind the sofa, in a beam, in tiers,
     * as pop art); the others take a match photo too, clipped into their column or slice, or faded into the ground.
     */
    public static boolean cutoutsOnly(PosterTheme t) {
        if (t == null) return true;
        switch (t) {
            case SPLIT_PANEL_CHIAROSCURO:
            case MATCHDAY_GLOW_SPLIT:
            case SPLIT_GRUNGE_PROFILE:
            case MONOCHROME_FACEOFF:
            case DIAGONAL_SIX_SLICE:
                return false;
            default:
                return true;
        }
    }
}
