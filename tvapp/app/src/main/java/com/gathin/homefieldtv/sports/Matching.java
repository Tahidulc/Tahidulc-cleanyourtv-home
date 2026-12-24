package com.gathin.homefieldtv.sports;

import android.content.Context;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.Names;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A game and the family's own playlist channels, both ways, as the phone's "Also Showing On" does it (AlsoShowing): every
 * channel that shows a game (an event channel named for it, a channel with it in its guide now, the broadcasters it is
 * on as the playlist has them, its 4K one and its HD one), English channels first; and the game a channel being watched
 * shows (its name, or its guide's programme now). Off the main thread.
 */
public final class Matching {
    private Matching() {}

    /** A channel showing the game, as the hub's "Watch on" lists it. */
    public static final class Row {
        public Channel ch;
        public String name = "", logo = "", under = "";
        public boolean now, uhd, best;
        /** How sure it is to show the game: by its own name, by the guide, by a broadcaster, a favourite, the better picture. */
        public int score;
        /** In English: 2 sure, 1 not known, 0 another language (english()). */
        public int english = 1;
        /** Where it is from: 2 Britain, 1 not known, 0 another country (country()). */
        public int country = 1;
        /**
         * Whether it shows the game as far as is known: false only for a British channel found as the competition's
         * broadcaster when Sky's guide, read for that day, has the game on none of it (a game no British channel shows).
         */
        public boolean shows = true;
    }

    /** Every playlist channel that shows the game at when, best first (see rank()); the one playing now marked. */
    public static List<Row> rows(Context c, Game g, Channel playing, long when) {
        Library lib = Library.get(c);
        List<Channel> all = lib.all();
        Map<String, Row> byKey = new LinkedHashMap<>();
        if (g == null || all.isEmpty()) return new ArrayList<>();
        Set<String> fav = new HashSet<>(lib.favourites());
        String[][] clubs = {clubNames(g.homeName, g.homeFull), clubNames(g.awayName, g.awayFull)};
        // The playlists' event channels named for the game ("EPL 03: Arsenal v Chelsea 15:00"): the surest of all.
        for (Channel ch : all) {
            if (!names(channelWords(ch.name), clubs)) continue;
            Row r = row(ch, playing, fav);
            r.under = "Named for this game";
            r.score += 5;
            byKey.put(ch.key, r);
            if (byKey.size() >= 12) break;
        }
        // The channels with the game in their guide.
        List<Game> one = new ArrayList<>();
        one.add(g);
        for (Channel ch : all) {
            Guide.Schedule s = lib.schedule(ch.key);
            int at = s == null ? -1 : s.at(when);
            if (at < 0) continue;
            String title = s.title[at] == null ? "" : s.title[at], desc = s.desc == null || s.desc[at] == null ? "" : s.desc[at];
            // The words made (folded: a few copies of the description) only where a club's name may be in it: every
            // channel's programme on now was folded for every game looked up (the sports screens: each game listed).
            boolean maybe = mayName(title, desc, clubs);
            if (!OnAir.looksLikeFixture(title) && !OnAir.looksLikeFixture(desc) && !(maybe && names(words(title + " " + desc), clubs))) continue;
            if (OnAir.match(title, desc, s.start[at], s.stop[at], one) == null && !(maybe && names(words(title + " " + desc), clubs))) continue;
            Row r = byKey.get(ch.key);
            if (r == null) {
                r = row(ch, playing, fav);
                r.under = title;
                byKey.put(ch.key, r);
            }
            r.score += 4;
            if (byKey.size() >= 24) break;
        }
        // The broadcasters it is on, as the playlist has them: its 4K channel and its HD one. Their channels found by
        // the name's key (the library's index of names), not by reading every channel's name again for each.
        // A competition's British broadcaster that Sky's guide, read for the day, doesn't have the game on doesn't show
        // it: kept on the list, marked (shows), so another country's channel that does show it can be chosen before it.
        List<String> onSky = Channels.ukAll(g), own = Channels.own(g, onSky), names = new ArrayList<>(own);
        for (String n : Channels.rights(g)) if (!names.contains(n)) names.add(n);
        boolean known = Channels.ukKnown(g);
        for (String name : names) {
            boolean shows = shows(name, own, onSky, known);
            List<Channel> same = new ArrayList<>();
            for (Channel ch : lib.named(name)) if (lib.listed(ch)) same.add(ch);
            Channel[] tier = tiers(same, name);
            for (int t = 1; t >= 0; t--) {
                // One row per channel: a broadcaster's 4K and HD versions of one channel are its one row.
                Channel ch = lib.row(tier[t]);
                if (ch == null) continue;
                Row r = byKey.get(ch.key);
                if (r == null) {
                    r = row(ch, playing, fav);
                    r.under = t == 1 ? "In 4K" : "Listed for this game";
                    r.shows = shows;
                    byKey.put(ch.key, r);
                } else {
                    r.shows |= shows;
                }
                r.uhd |= t == 1;
                r.score += 3;
            }
        }
        List<Row> out = new ArrayList<>(byKey.values());
        out.sort((a, b) -> Integer.compare(rank(b), rank(a)));
        for (Row r : out) {
            if (!r.now) {
                r.best = true;
                break;
            }
        }
        return out;
    }

    private static Row row(Channel ch, Channel playing, Set<String> fav) {
        Row r = new Row();
        r.ch = ch;
        // As the family named it, with its logo as chosen (the new logos: LogoPack); found by its playlist's name.
        r.name = tidy(com.gathin.homefieldtv.prefs.ChannelEdits.name(ch));
        r.logo = com.gathin.homefieldtv.engine.LogoPack.url(ch);
        r.uhd = Names.uhd(ch.name);
        r.now = playing != null && playing.key.equals(ch.key);
        r.english = english(ch.name + " " + (ch.group == null ? "" : ch.group));
        r.country = country(ch.name, ch.group);
        if (fav.contains(ch.key)) r.score += 2;
        if (r.uhd) r.score += 1;
        return r;
    }

    /**
     * Pure: whether a broadcaster's name shows the game: one of its own (the British channel Sky's guide has it on, ESPN's
     * for it), any of the British channels Sky's guide has it on, a name Sky's guide doesn't cover, or any when the guide
     * couldn't be read for the day (known false); not a British football channel of Sky's guide that doesn't have it.
     */
    static boolean shows(String name, List<String> own, List<String> onSky, boolean known) {
        if (own != null && own.contains(name) || onSky != null && onSky.contains(name) || !known) return true;
        return Channels.skyChannel(name) == null;
    }

    /** Pure: what plays now first, then English before not known before another language, then how sure. */
    static int rank(Row r) {
        return (r.now ? 1000 : 0) + 100 + r.english * 30 + r.score;
    }

    /** A broadcaster's channels in the playlist ("TNT Sports 1"): {its best HD one, its best 4K one}, either null. */
    static Channel[] tiers(List<Channel> all, String broadcaster) {
        Channel[] out = new Channel[2];
        if (broadcaster == null || broadcaster.isEmpty() || Names.isService(broadcaster)) return out;
        String want = Names.key(broadcaster);
        if (want.isEmpty()) return out;
        int[] bestScore = {-1, -1};
        for (Channel ch : all) {
            if (!want.equals(Names.key(ch.name))) continue;
            int t = Names.uhd(ch.name) ? 1 : 0;
            int s = english(ch.name + " " + (ch.group == null ? "" : ch.group));
            if (s > bestScore[t]) {
                bestScore[t] = s;
                out[t] = ch;
            }
        }
        return out;
    }

    /**
     * The game a channel shows at when, among games: its name named for one ("EPL 03: Arsenal v Chelsea"), else its guide's
     * programme then, else the game Sky's guide lists live on it when it is one of Sky's football channels ("UK: TNT
     * Sports 1 FHD" with a guide that only says "Live: UEFA Champions League"); null for none. Why, either way, goes to
     * the log (MatchLog: adb logcat -s HFMatch). Off the main thread.
     */
    public static Game gameOn(Library lib, Channel ch, long when, List<Game> games) {
        StringBuilder why = new StringBuilder();
        Game g = gameOn(lib, ch, when, games, why);
        if (ch != null) {
            String head = "channel \"" + ch.name + "\" at " + clock(when) + " (" + java.time.ZoneId.systemDefault().getId() + "): "
                    + (g == null ? "no game" : "game " + label(g));
            MatchLog.note(ch.key, head, why.toString(), when);
        }
        return g;
    }

    /**
     * As above, with nothing written to the match log: the break intros' look, once a minute, for the match whose
     * build-up a channel may be showing before the scoreboard picks it up (BreakIntros). Off the main thread.
     */
    public static Game quietly(Library lib, Channel ch, long when, List<Game> games) {
        return gameOn(lib, ch, when, games, new StringBuilder());
    }

    /** As above, why written into why, a line for each step and each game turned down. */
    static Game gameOn(Library lib, Channel ch, long when, List<Game> games, StringBuilder why) {
        if (ch == null) return null;
        if (games == null || games.isEmpty()) {
            why.append("no games live or kicking off soon (ESPN gave none for today, or could not be read)\n");
            return null;
        }
        why.append(games.size()).append(" games live or kicking off soon: ");
        for (int i = 0; i < games.size(); i++) why.append(i > 0 ? ", " : "").append(label(games.get(i)));
        why.append('\n');
        String cw = channelWords(ch.name);
        for (Game g : games) {
            if (names(cw, new String[][]{clubNames(g.homeName, g.homeFull), clubNames(g.awayName, g.awayFull)})) {
                why.append("found by the channel's name\n");
                return g;
            }
        }
        why.append("name: names no game's two clubs\n");
        Guide.Schedule s = lib == null ? null : lib.schedule(ch.key);
        int at = s == null ? -1 : s.at(when);
        if (at < 0 && lib != null) {
            // The same channel in another quality or another playlist, with a programme on now: its guide read for this one.
            Object[] other = siblingGuide(lib, ch, when);
            if (other != null) {
                s = (Guide.Schedule) other[0];
                at = (Integer) other[1];
                why.append("guide: none here; read from \"").append(((Channel) other[2]).name).append("\"\n");
            }
        }
        String title = "", desc = "";
        if (s == null) why.append("guide: none for this channel (not in the guide, or the guide not read yet)\n");
        else if (at < 0) why.append("guide: nothing on now\n");
        else {
            title = s.title[at] == null ? "" : s.title[at];
            desc = s.desc == null || s.desc[at] == null ? "" : s.desc[at];
            why.append("guide: \"").append(title).append("\" ").append(clock(s.start[at])).append('-').append(clock(s.stop[at]));
            if (!desc.isEmpty()) why.append(", \"").append(desc.length() > 120 ? desc.substring(0, 120) + "..." : desc).append('"');
            why.append('\n');
            Game m = OnAir.matchEither(title, desc, s.start[at], s.stop[at], games);
            if (m != null) {
                why.append("found by the guide\n");
                return m;
            }
            String tw = words(title + " " + desc);
            for (Game g : games) {
                if (names(tw, new String[][]{clubNames(g.homeName, g.homeFull), clubNames(g.awayName, g.awayFull)})) {
                    why.append("found by the clubs' names in the guide\n");
                    return g;
                }
            }
            // No clubs named, but a competition is, live ("Live: EFL League One"), and one game of it is on in the
            // programme's time: that game. Two of them on: not guessed.
            String comp = com.gathin.broadcast.WorldLeagues.liveCompetition(OnAir.clean(title));
            if (comp != null) {
                Game one = null;
                int n = 0;
                for (Game g : games) {
                    if (!comp.equals(g.slug) || !OnAir.inTime(g, s.start[at], s.stop[at])) continue;
                    one = g;
                    n++;
                }
                if (n == 1) {
                    why.append("found by the competition the guide names live (").append(comp).append("), its one game on\n");
                    return one;
                }
                why.append("competition named live: ").append(comp).append(", ").append(n).append(" of its games on\n");
            }
            for (Game g : games) {
                String no = OnAir.whyNot(title, desc, s.start[at], s.stop[at], g);
                why.append("  ").append(label(g)).append(": ").append(no == null ? "named, but another game too" : no).append('\n');
            }
        }
        // The programme next, starting within the hour, naming both clubs of a game on now: a guide an hour out (a
        // provider's in CET given as GMT) has the game's programme still to come.
        int next = s == null ? -1 : s.after(when);
        if (next >= 0 && s.start[next] - when <= NEXT_MS) {
            String nt = s.title[next] == null ? "" : s.title[next], nd = s.desc == null || s.desc[next] == null ? "" : s.desc[next];
            Game m = OnAir.match(nt, nd, 0, 0, games);
            if (m != null && m.kickoff <= s.start[next]) {
                why.append("found by the guide's next programme \"").append(nt).append("\" ").append(clock(s.start[next]))
                        .append(" (the guide is out by up to an hour)\n");
                return m;
            }
        }
        // The broadcaster: one of Sky's football channels as the playlist names it, and the game Sky's guide lists live on
        // it now. Not where its own guide is another fixture (another sport's), nor for another country's channel.
        String sky = Channels.skyChannel(ch.name);
        if (sky == null) {
            why.append("broadcaster: not one of Sky's guide's football channels\n");
            return null;
        }
        if (english(ch.name + " " + (ch.group == null ? "" : ch.group)) == 0) {
            why.append("broadcaster: ").append(sky).append(", but another country's channel\n");
            return null;
        }
        if (OnAir.looksLikeFixture(title) || OnAir.looksLikeFixture(desc)) {
            why.append("broadcaster: ").append(sky).append(", but its guide shows another fixture\n");
            return null;
        }
        Game best = null;
        for (Game g : games) {
            List<String> on = Channels.ukAll(g);
            if (!on.contains(sky)) {
                why.append("  ").append(label(g)).append(": Sky's guide has it ").append(on.isEmpty() ? "on none of its channels" : "on " + String.join(", ", on)).append('\n');
                continue;
            }
            if (best == null || better(g, best, when)) best = g;
        }
        if (best != null) why.append("found by Sky's guide: live on ").append(sky).append('\n');
        else why.append("broadcaster: ").append(sky).append(", Sky's guide lists none of these games on it\n");
        return best;
    }

    /** At most this many channels of the same name are asked for their guide. */
    static final int SIBLINGS = 12;

    /**
     * A channel of the same name (another quality, another playlist: Library.named) with a programme on at when:
     * {its guide, the programme's place, the channel}, or null. For a channel with no guide of its own.
     */
    static Object[] siblingGuide(Library lib, Channel ch, long when) {
        try {
            int asked = 0;
            for (Channel o : lib.named(ch.name)) {
                if (o == null || o.key == null || o.key.equals(ch.key)) continue;
                if (asked++ >= SIBLINGS) break;
                Guide.Schedule os = lib.schedule(o.key);
                int oat = os == null ? -1 : os.at(when);
                if (oat >= 0) return new Object[]{os, oat, o};
            }
        } catch (RuntimeException ignored) {
            // the names not read yet: none this time
        }
        return null;
    }

    /** How long after its kick-off a game in the day's whole list may still be on (extra time, a late start). */
    static final long WORLD_ON_MS = 170 * 60_000L;
    /** The day's whole list is read again this long after it was, while a channel's game is looked for in it. */
    static final long WORLD_FRESH_MS = 10 * 60_000L;

    /**
     * Pure: the games of the day's whole list that can be on a channel at when: not over, and live or kicking off from
     * a little before now to WORLD_ON_MS ago (the list is read every ten minutes: a game's own state may be behind).
     */
    public static List<Game> onNow(List<Game> games, long when) {
        List<Game> out = new ArrayList<>();
        if (games == null) return out;
        for (Game g : games) {
            if (g == null || g.id == null || g.state == Game.POST) continue;
            if (g.state == Game.LIVE || (g.kickoff > 0 && g.kickoff - when <= BoardClock.PRE_MS + 5 * 60_000L
                    && when - g.kickoff <= WORLD_ON_MS)) out.add(g);
        }
        return out;
    }

    /**
     * The game a channel shows when none of the competitions read all day has it: looked for in every game of the day
     * (SportsData.world), as gameOn does, where the channel or its programme reads as football at all
     * (WorldLeagues.worthALook); its competition followed from then on (Espn.follow), so the board reads it as any
     * other game. Null for none. Why goes to the log. Off the main thread.
     */
    public static Game worldGameOn(Library lib, Channel ch, long when, List<Game> known) {
        if (ch == null) return null;
        Guide.Schedule s = lib == null ? null : lib.schedule(ch.key);
        int at = s == null ? -1 : s.at(when);
        if (at < 0 && lib != null) {
            Object[] other = siblingGuide(lib, ch, when);
            if (other != null) {
                s = (Guide.Schedule) other[0];
                at = (Integer) other[1];
            }
        }
        String title = at < 0 || s.title[at] == null ? "" : s.title[at], desc = at < 0 || s.desc == null || s.desc[at] == null ? "" : s.desc[at];
        if (!com.gathin.broadcast.WorldLeagues.worthALook(ch.name, ch.group, title, desc)) return null;
        StringBuilder why = new StringBuilder("every game of the day looked through (no competition followed has it)\n");
        Game g = gameOn(lib, ch, when, onNow(SportsData.world(known, WORLD_FRESH_MS), when), why);
        if (g != null) Espn.follow(g.slug);
        MatchLog.note(ch.key + "|world", "channel \"" + ch.name + "\" at " + clock(when) + ", every game: "
                + (g == null ? "no game" : "game " + label(g)), why.toString(), when);
        return g;
    }

    /** How soon the guide's next programme starts for its game to count as on now (a guide an hour out). */
    static final long NEXT_MS = 60 * 60_000L;

    /** Pure: of two games on one channel, the one on now (live first), else the nearer kick-off. */
    static boolean better(Game a, Game b, long when) {
        if ((a.state == Game.LIVE) != (b.state == Game.LIVE)) return a.state == Game.LIVE;
        return Math.abs(a.kickoff - when) < Math.abs(b.kickoff - when);
    }

    private static String label(Game g) {
        return g.homeName + " v " + g.awayName + " " + clock(g.kickoff) + (g.slug == null ? "" : " " + g.slug);
    }

    /** A time as HH:mm in UTC (the guide's and ESPN's times alike, whatever the TV's own zone). */
    private static String clock(long t) {
        if (t <= 0) return "--:--";
        return java.time.Instant.ofEpochMilli(t).atZone(java.time.ZoneOffset.UTC).toLocalTime().withSecond(0).withNano(0) + "Z";
    }

    // ---- English first ----------------------------------------------------------------------------------------------

    private static final Set<String> ENGLISH_TAGS = new HashSet<>(Arrays.asList(
            "uk", "gb", "en", "eng", "english", "england", "ie", "irl", "ireland", "us", "usa", "ca", "can", "au", "aus", "nz",
            "sco", "scotland", "wales", "nir"));
    private static final Set<String> OTHER_TAGS = new HashSet<>(Arrays.asList(
            "de", "ger", "at", "ch", "fr", "fra", "es", "esp", "spa", "nl", "pt", "por", "be", "it", "ita", "pl", "pol", "tr",
            "tur", "ar", "arab", "arabic", "br", "bra", "mx", "lat", "latam", "latino", "gr", "ro", "hu", "cz", "sk", "se",
            "swe", "no", "nor", "dk", "den", "fi", "fin", "ru", "rus", "ua", "il", "ir", "kr", "jp", "cn", "al", "alb", "exyu",
            "yu", "hr", "rs", "srb", "ba", "si", "bg", "mk", "ma", "dz", "tn", "eg", "sa", "ae", "qa", "kw", "af", "pk", "bd",
            "ku", "vf", "vost"));
    /** Words that say a channel speaks another language, wherever they are. */
    private static final String[] OTHER_WORDS = {" arabic ", " french ", " german ", " spanish ", " italian ", " portuguese ",
            " turkish ", " polish ", " dutch ", " greek ", " russian ", " hindi ", " urdu ", " bangla ", " deutsch ",
            " espanol ", " francais ", " deportes ", " latino ", " latam "};
    /** British, Irish, American and Australian networks, in English whatever their tag says. */
    private static final String[] ENGLISH_NETWORKS = {" sky sports ", " tnt sport ", " tnt sports ", " bt sport ", " bbc ",
            " itv ", " itv1 ", " itv4 ", " channel 4 ", " channel 5 ", " premier sports ", " viaplay sports ", " eurosport 1 ",
            " espn ", " fox sports ", " nbc ", " cbs ", " tsn ", " sportsnet ", " optus ", " stan sport ", " peacock ",
            " sky sport news ", " racing tv ", " free sports ", " s4c "};

    /**
     * Pure: how sure a channel (its name and group) is to be in English: 2 for an English tag ("UK:", "|US|", "IE -",
     * "[EN]") or a British, Irish, American or Australian network; 0 for another country's or language's tag or a word
     * that says so ("AR:", "|DE|", "Arabic", "Deportes"); 1 when it doesn't say.
     */
    static int english(String nameAndGroup) {
        String n = words(nameAndGroup);
        if (n.contains(" english ")) return 2;
        String[] toks = n.trim().split(" ");
        if (toks.length > 0 && !toks[0].isEmpty()) {
            if (ENGLISH_TAGS.contains(toks[0])) return 2;
            if (OTHER_TAGS.contains(toks[0])) return 0;
        }
        for (String w : OTHER_WORDS) if (n.contains(w)) return 0;
        if (n.contains(" eng ")) return 2;
        for (String net : ENGLISH_NETWORKS) if (n.contains(net)) return 2;
        if (toks.length > 1) {
            String last = toks[toks.length - 1];
            if (ENGLISH_TAGS.contains(last)) return 2;
            if (OTHER_TAGS.contains(last)) return 0;
        }
        return 1;
    }

    // ---- Britain first, for the coming up panels ---------------------------------------------------------------------

    /** Tags that say a channel is British. */
    private static final Set<String> UK_TAGS = new HashSet<>(Arrays.asList(
            "uk", "gb", "gbr", "england", "sco", "scotland", "wales", "nir", "british"));
    /** Tags of English-speaking countries other than Britain (another country's all the same). */
    private static final Set<String> ABROAD_TAGS = new HashSet<>(Arrays.asList(
            "ie", "irl", "ireland", "us", "usa", "ca", "can", "au", "aus", "nz"));

    /**
     * Pure: where a channel is from, by its name, else its group: 2 Britain (a British tag, "UK:", "|GB|", "Scotland", or
     * one of the British football channels Sky's guide covers by name), 0 another country (its tag or language, "US:",
     * "IE -", "|DE|", "Arabic"), 1 when neither says.
     */
    public static int country(String name, String group) {
        int n = countryOf(name);
        if (n != 1) return n;
        if (name != null && Channels.skyChannel(name) != null) return 2;
        return countryOf(group);
    }

    private static int countryOf(String s) {
        String n = words(s == null ? "" : s);
        if (n.contains(" united kingdom ") || n.contains(" great britain ")) return 2;
        if (n.contains(" united states ")) return 0;
        String[] toks = n.trim().split(" ");
        if (toks.length == 0 || toks[0].isEmpty()) return 1;
        if (UK_TAGS.contains(toks[0])) return 2;
        if (ABROAD_TAGS.contains(toks[0]) || OTHER_TAGS.contains(toks[0])) return 0;
        for (String w : OTHER_WORDS) if (n.contains(w)) return 0;
        if (toks.length > 1) {
            String last = toks[toks.length - 1];
            if (UK_TAGS.contains(last)) return 2;
            if (ABROAD_TAGS.contains(last) || OTHER_TAGS.contains(last)) return 0;
        }
        return 1;
    }

    private static final Pattern LEAD = Pattern.compile("^\\s*[\\[(|]?\\s*([A-Za-z]{2,7})\\s*[\\])|:\\-]+\\s*");
    private static final Pattern TAIL = Pattern.compile(
            "(?i)(\\s+(?:hd|fhd|uhd|4k|sd|hevc|raw|h265|1080p|720p|50fps|60fps|backup|bk|alt|vip))+\\s*$");
    /** Names kept in capitals when a channel's name is all capitals (the rest become words: "BBC One", "TNT Sports"). */
    private static final Set<String> ACRONYMS = new HashSet<>(Arrays.asList(
            "BBC", "ITV", "TNT", "ESPN", "NBC", "CBS", "TSN", "BT", "UK", "US", "USA", "MTV", "CNN", "RTE", "LFC", "MUTV", "NFL",
            "NBA", "NHL", "MLB", "UFC", "WWE", "PGA", "ATP", "WTA", "DAZN", "HD", "UHD", "EPL", "SPL", "SRF", "ORF", "ZDF", "ARD",
            "RAI", "TV", "EFL", "PDC", "NOW"));

    /** Pure: a playlist channel's name made plain: its country tag and picture tags gone, capitals made words ("TNT Sports 1"). */
    static String tidy(String name) {
        String n = name == null ? "" : name.trim();
        Matcher m = LEAD.matcher(n);
        if (m.lookingAt() && m.end() < n.length()) {
            String tag = m.group(1).toLowerCase(Locale.ROOT);
            if (ENGLISH_TAGS.contains(tag) || OTHER_TAGS.contains(tag)) n = n.substring(m.end());
        }
        n = TAIL.matcher(n).replaceAll("").trim();
        n = n.replaceAll("\\s+", " ");
        if (!n.isEmpty() && n.equals(n.toUpperCase(Locale.ROOT))) {
            StringBuilder b = new StringBuilder();
            for (String w : n.split(" ")) {
                if (b.length() > 0) b.append(' ');
                boolean letters = !w.isEmpty() && w.chars().allMatch(Character::isLetter);
                if (!letters || ACRONYMS.contains(w)) b.append(w);
                else b.append(w.charAt(0)).append(w.substring(1).toLowerCase(Locale.ROOT));
            }
            n = b.toString();
        }
        return n.isEmpty() ? (name == null ? "" : name.trim()) : n;
    }

    // ---- clubs named ------------------------------------------------------------------------------------------------

    /** Channels' names as words() makes them, kept: the hub asks for every game of the day in turn. */
    private static final Map<String, String> CHANNEL_WORDS = new ConcurrentHashMap<>();

    private static String channelWords(String name) {
        String n = name == null ? "" : name;
        String w = CHANNEL_WORDS.get(n);
        if (w == null) {
            if (CHANNEL_WORDS.size() > 200_000) CHANNEL_WORDS.clear();
            w = words(n);
            CHANNEL_WORDS.put(n, w);
        }
        return w;
    }

    private static final Pattern NOT_WORDS = Pattern.compile("[^a-z0-9]+");

    /** Pure: words made comparable: lower case, accents and punctuation gone, a space either side. */
    static String words(String s) {
        String n = OnAir.fold(s).replace("&", " and ");
        return " " + NOT_WORDS.matcher(n).replaceAll(" ").trim() + " ";
    }

    /** Pure: whether words (as words() makes them) name both clubs, each by one of its names. */
    static boolean names(String words, String[][] clubs) {
        for (String[] club : clubs) {
            boolean found = false;
            for (String n : club) {
                if (whole(words, n)) {
                    found = true;
                    break;
                }
            }
            if (!found) return false;
        }
        return clubs.length > 0;
    }

    /** Pure: words.contains(" " + n + " "), without that string made (once for every channel and name). */
    static boolean whole(String words, String n) {
        int len = n.length();
        if (len == 0) return words.contains("  ");
        for (int i = words.indexOf(n, 1); i >= 1; i = words.indexOf(n, i + 1)) {
            int end = i + len;
            if (end < words.length() && words.charAt(i - 1) == ' ' && words.charAt(end) == ' ') return true;
        }
        return false;
    }

    /**
     * Pure: false only where names(words(title + " " + desc), clubs) is false, told without making the words: plain
     * ASCII text (its words are its letters and digits in lower case, "&" read "and") with no name of one of the clubs
     * whose first word is in it. Anything else (accents to fold) may.
     */
    static boolean mayName(String title, String desc, String[][] clubs) {
        if (!ascii(title) || !ascii(desc)) return true;
        for (String[] club : clubs) {
            boolean may = false;
            for (int k = 0; k < club.length && !may; k++) {
                String n = club[k];
                int sp = n.indexOf(' ');
                int len = sp < 0 ? n.length() : sp;
                // An empty first word, or "and" (an "&" in the text), can't be looked for as letters.
                may = len == 0 || len == 3 && n.startsWith("and") || in(title, n, len) || in(desc, n, len);
            }
            if (!may) return false;
        }
        return true;
    }

    private static boolean ascii(String s) {
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) >= 0x80) return false;
        return true;
    }

    /** Whether text has n's first len characters in it, ASCII case aside. */
    private static boolean in(String text, String n, int len) {
        for (int i = 0, last = text.length() - len; i <= last; i++) {
            if (text.regionMatches(true, i, n, 0, len)) return true;
        }
        return false;
    }

    /**
     * Pure: the words a club goes by in a channel's name or a guide: ESPN's short name and its full one ("Man Utd",
     * "Manchester United"), United as Utd, without FC, its own word when it has one ("Tottenham", "Wolverhampton"; never
     * a word two clubs share, as City, United or Manchester), and the usual short forms (Channels.shortForms: "Man
     * United", "PSG").
     */
    static String[] clubNames(String shortName, String full) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (String name : new String[]{shortName, full}) {
            String w = words(name).trim();
            if (w.isEmpty()) continue;
            w = (" " + w + " ").replace(" fc ", " ").replace(" afc ", " ").replace(" cf ", " ").trim();
            if (w.isEmpty()) continue;
            out.add(w);
            if ((" " + w + " ").contains(" united ")) out.add((" " + w + " ").replace(" united ", " utd ").trim());
            // Its own word: the first of four letters or more no other club shares ("Tottenham", "LASK" of "LASK Linz").
            for (String part : w.split(" ")) {
                if (part.length() >= 4 && !SHARED.contains(part) && !part.chars().allMatch(Character::isDigit)) {
                    out.add(part);
                    break;
                }
            }
            // The usual short forms a channel's name uses where ESPN's short name is its own abbreviation ("Man United"
            // for "Man Utd", "PSG", "Inter" for Internazionale): ESPN's short names are no channel's. A short form is
            // that one club's (ALIASES), so even a word others share ("Inter") stands for it.
            for (String s : Channels.shortForms(name)) {
                String sw = words(s).trim();
                if (!sw.isEmpty()) out.add(sw);
            }
        }
        return out.toArray(new String[0]);
    }

    /** Words in more than one club's name, never enough on their own. */
    private static final Set<String> SHARED = new HashSet<>(Arrays.asList(
            "united", "city", "town", "county", "rovers", "athletic", "athletico", "atletico", "albion", "wanderers", "hotspur",
            "manchester", "sheffield", "bristol", "nottingham", "birmingham", "borussia", "sporting", "olympique", "olympic",
            "racing", "deportivo", "union", "dynamo", "dinamo", "inter", "internacional", "real", "royal", "young", "saint",
            "queens", "rangers", "celtic", "academy", "women", "ladies", "reserves", "under", "north", "south", "east", "west",
            "club", "football", "sport", "sports", "stade", "stadium", "park", "live", "team", "milan", "madrid", "paris",
            "london"));
}
