package com.gathin.broadcast;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Every football competition the scores know (ESPN's list of them, read December 2026): its id as a game's uid names
 * it ("s:600~l:700~e:401879203": 700), its logo's file, its address name ("eng.1"), its title, a short title and, for
 * the ones watched most, a tag short enough for a scoreboard. The scoreboard read games from twenty competitions only,
 * so a game in any other (League One, the National League, the Women's Super League, the Eredivisie, a cup abroad, a
 * friendly) could be found neither from the channel nor by hand ("Broaden the search so it always comes up through
 * both ways"): ESPN's list of every game of a day names each game's competition by this id alone. Also the
 * competition a live programme names when it names no clubs ("Live: EFL League One"), and whether a channel or a
 * programme reads as football at all, so the day's whole list is only read where it can help. Pure.
 */
public final class WorldLeagues {
    private WorldLeagues() {}

    /** One competition. */
    public static final class League {
        public final String id, logoId, slug, name, shortName, tag;

        League(String[] f) {
            id = f[0];
            logoId = f[1];
            slug = f[2];
            name = f[3];
            shortName = f[4];
            tag = f.length > 5 ? f[5] : "";
        }
    }

    /** id|logo id|address name|title|short title|scoreboard tag ("" where the short title, in capitals, is used). */
    private static final String[] TABLE = {
            "606|4|fifa.world|FIFA World Cup|FIFA World Cup|",
            "620|1949|bol.1|Bolivian Liga Profesional|Bolivian Liga Profesional|",
            "630|85|bra.1|Brazilian Serie A|Brazil Serie A|BRASILEIRAO",
            "640|86|chi.1|Chilean Primera Divisi\u00f3n|Chilean Primera|",
            "650|1543|col.1|Colombian Primera A|Colombian Primera A|",
            "660|1944|ecu.1|LigaPro Ecuador|LigaPro Ecuador|",
            "670|1813|per.1|Peruvian Liga 1|Peru Liga 1|",
            "680|1592|uru.1|Liga AUF Uruguaya|Liga AUF Uruguaya|",
            "700|23|eng.1|English Premier League|Premier League|",
            "710|9|fra.1|French Ligue 1|Ligue 1|",
            "715|14|por.1|Portuguese Primeira Liga|Portuguese Liga|LIGA PORTUGAL",
            "720|10|ger.1|German Bundesliga|Bundesliga|",
            "725|11|ned.1|Dutch Eredivisie|Eredivisie|EREDIVISIE",
            "730|12|ita.1|Italian Serie A|Serie A|",
            "735|45|sco.1|Scottish Premiership|SPFL Premiership|",
            "740|15|esp.1|Spanish LALIGA|LALIGA|",
            "745|1|arg.1|Argentine Liga Profesional de F\u00fatbol|Argentine LPF|ARGENTINA",
            "750|2199|jpn.1|Japanese J.League|Japanese J1 League|",
            "760|22|mex.1|Mexican Liga BBVA MX|Liga MX|LIGA MX",
            "770|19|usa.1|MLS|MLS|MLS",
            "775|2|uefa.champions|UEFA Champions League|UEFA Champions League|",
            "776|2310|uefa.europa|UEFA Europa League|UEFA Europa League|",
            "780|83|conmebol.america|Copa Am\u00e9rica|Copa Am\u00e9rica|COPA AMERICA",
            "781|74|uefa.euro|UEFA European Championship|EURO|",
            "782|2422|fifa.intercontinental.cup|Intercontinental Cup (India)|Intercontinental Cup (India)|",
            "783|58|conmebol.libertadores|CONMEBOL Libertadores|CONMEBOL Libertadores|LIBERTADORES",
            "786|67|fifa.worldq.uefa|FIFA World Cup Qualifying - UEFA|WCQ - UEFA|",
            "787|65|fifa.worldq.conmebol|FIFA World Cup Qualifying - CONMEBOL|WCQ - CONMEBOL|",
            "788|64|fifa.worldq.concacaf|FIFA World Cup Qualifying - Concacaf|WCQ - Concacaf|",
            "789|62|fifa.worldq.afc|FIFA World Cup Qualifying - AFC|WCQ - AFC|",
            "790|63|fifa.worldq.caf|FIFA World Cup Qualifying - CAF|WCQ - CAF|",
            "792|66|fifa.worldq.ofc|FIFA World Cup Qualifying - OFC|WCQ - OFC|",
            "795|60|fifa.wwc|FIFA Women's World Cup|FIFA Women's World Cup|",
            "2265|2265|bra.camp.carioca|Brazilian Campeonato Carioca|Brazil Carioca|",
            "2272|2272|bra.camp.gaucho|Brazilian Campeonato Gaucho|Brazil Gaucho|",
            "2391|2391|caf.champions|CAF Champions League|CAF Champions League|",
            "2395|2395|uefa.nations|UEFA Nations League|UEFA Nations League|",
            "2466|2466|afc.cup|AFC Champions League Two|AFC Champions League Two|",
            "3901|6|bel.1|Belgian Pro League|Belgian Pro League|PRO LEAGUE",
            "3902|2200|afc.champions|AFC Champions League Elite|AFC Champions League Elite|",
            "3903|2294|arg.2|Argentine Nacional B|Argentine Nacional B|",
            "3904|2308|arg.3|Argentine Primera B|Argentine Primera B|",
            "3906|1308|aus.1|Australian A-League Men|A-League Men|A-LEAGUE",
            "3907|5|aut.1|Austrian Bundesliga|Austrian Bundesliga|",
            "3908|76|caf.nations|Africa Cup of Nations|Africa Cup of Nations|AFCON",
            "3911|2289|concacaf.u23|CONCACAF U23 Tournament|Conc U23|",
            "3913|7|den.1|Danish Superliga|Danish Superliga|",
            "3914|24|eng.2|English League Championship|EFL Championship|",
            "3915|25|eng.3|English League One|EFL League One|LEAGUE ONE",
            "3916|26|eng.4|English League Two|EFL League Two|LEAGUE TWO",
            "3917|27|eng.5|English National League|National League|NAT LEAGUE",
            "3918|40|eng.fa|English FA Cup|English FA Cup|",
            "3920|41|eng.league_cup|English Carabao Cup|Carabao Cup|",
            "3921|107|esp.2|Spanish LALIGA 2|LALIGA 2|LALIGA 2",
            "3922|53|fifa.friendly|International Friendly|Men's International Friendly|",
            "3923|70|fifa.friendly.w|Women's International Friendly|Women's International Friendly|",
            "3924|71|fifa.olympics|Men's Olympic Soccer Tournament|Men's Olympic Soccer Tournament|",
            "3925|84|fifa.w.olympics|Women's Olympic Soccer Tournament|Women's Olympic Soccer Tournament|",
            "3926|96|fra.2|French Ligue 2|Ligue 2|LIGUE 2",
            "3927|97|ger.2|German 2. Bundesliga|2. Bundesliga|2. BUNDESLIGA",
            "3928|2248|gua.1|Guatemalan Liga Nacional|Guatemalan Liga Nacional|",
            "3929|2247|hon.1|Honduran Liga Nacional|Honduran Liga Nacional|",
            "3931|99|ita.2|Italian Serie B|Italian Serie B|SERIE B",
            "3932|2306|mex.2|Mexican Liga de Expansi\u00f3n MX|Liga de Expansi\u00f3n MX|",
            "3933|105|ned.2|Dutch Keuken Kampioen Divisie|Keuken Kampioen Divisie|",
            "3934|1892|par.1|Paraguayan Primera Divisi\u00f3n|Paraguayan Primera|",
            "3937|2197|rsa.1|South African Premiership|South African Premiership|",
            "3939|106|rus.1|Russian Premier League|Russian Premier League|",
            "3940|46|sco.2|Scottish Championship|SPFL Championship|SPFL CHAMP",
            "3943|2244|slv.1|Salvadoran Primera Division|Salvadoran Primera|",
            "3945|16|swe.1|Swedish Allsvenskan|Swedish Allsvenskan|",
            "3946|18|tur.1|Turkish Super Lig|Turkish Super Lig|SUPER LIG",
            "3947|56|uefa.euroq|UEFA European Championship Qualifying|EURO Qualifying|",
            "3948|2300|uru.2|Segunda Divisi\u00f3n de Uruguay|Seg|",
            "3949|1947|ven.1|Venezuelan Primera Divisi\u00f3n|Liga FUTVE|",
            "3951|80|esp.copa_del_rey|Spanish Copa del Rey|Copa del Rey|",
            "3952|182|fra.coupe_de_france|Coupe de France|Coupe de France|COUPE DE FRANCE",
            "3954|2061|ger.dfb_pokal|German Cup|German Cup|DFB POKAL",
            "3955|98|gre.1|Greek Super League|Greek Super League|GREECE",
            "3956|2192|ita.coppa_italia|Coppa Italia|Coppa Italia|COPPA ITALIA",
            "3957|2196|ned.cup|Dutch KNVB Beker|KNVB Beker|KNVB BEKER",
            "3959|49|sco.tennents|Scottish Cup|Scottish Cup|SCOTTISH CUP",
            "3960|13|nor.1|Norwegian Eliteserien|Norwegian Eliteserien|",
            "4002|2292|usa.usl.1|USL Championship|USL Championship|",
            "4004|59|concacaf.gold|Concacaf Gold Cup|Gold Cup|",
            "4005|2245|crc.1|Costa Rican Primera Division|Liga FPD|",
            "4007|2299|bra.2|Brazilian Serie B|Brazil Serie B|",
            "5329|43|eng.charity|English FA Community Shield|Community Shield|COMMUNITY SHIELD",
            "5330|50|sco.cis|Scottish League Cup|SLC|SCOTTISH LEAGUE CUP",
            "5331|51|sco.challenge|Scottish League Challenge Cup|SPFL Challenge Cup|",
            "5337|69|usa.open|U.S. Open Cup|U.S. Open Cup|",
            "5342|78|fifa.w.concacaf.olympicsq|Concacaf Women's Olympic Qualifying|Concacaf Women's Olympic Qualifying|",
            "5454|1208|conmebol.sudamericana|CONMEBOL Sudamericana|CONMEBOL Sudamericana|",
            "5462|1272|uefa.super_cup|UEFA Super Cup|UEFA Super Cup|SUPER CUP",
            "5487|1914|usa.ncaa.m.1|NCAA Men's Soccer|CMSOC|",
            "5499|1929|usa.ncaa.w.1|NCAA Women's Soccer|CWSOC|",
            "5501|1932|fifa.cwc|FIFA Club World Cup|Club World Cup|CLUB WORLD CUP",
            "5662|2246|afc.cupq|AFC Asian Cup Qualifiers|AFC Cup Qualifying|",
            "5672|2261|aff.championship|ASEAN Championship|ASEAN Champ|",
            "5692|2283|concacaf.champions_cup|CONCACAF Champions Cup|Conc CC|",
            "5693|2284|uefa.euro_u21|UEFA European Under-21 Championship|EURO Under-21|",
            "5694|2285|fifa.world.u20|FIFA Under-20 World Cup|FIFA U-20 World Cup|",
            "5697|2288|fifa.world.u17|FIFA Under-17 World Cup|FIFA U-17 World Cup|",
            "5698|2297|uefa.euro.u19|UEFA European Under-19 Championship|EURO Under-19|",
            "5699|2298|concacaf.champions|Concacaf Champions Cup|Concacaf Champions Cup|",
            "8097|2314|eng.w.1|English Women's Super League|Women's Super League|WSL",
            "8101|2315|ger.super_cup|German Supercup|German SuperCup|",
            "8102|431|esp.super_cup|Spanish Supercopa|Spanish Supercopa|",
            "8103|2316|ita.super_cup|Italian Supercoppa|Italian Supercoppa|",
            "8107|2320|arg.copa|Copa Argentina|Copa Argentina|",
            "8207|2322|bra.camp.paulista|Brazilian Campeonato Paulista|Brazil Paulista|",
            "8301|2323|usa.nwsl|NWSL|NWSL|",
            "8304|2324|ger.playoff.relegation|German Bundesliga Promotion/Relegation Playoff|Bundesliga Pro/Rel|",
            "8305|2325|ned.playoff.relegation|Dutch Eredivisie Promotion/Relegation Playoffs|Eredivisie Pro/Rel|",
            "8306|528|bra.copa_do_brazil|Copa do Brasil|Copa do Brazil|",
            "8312|2331|chi.copa_chi|Copa Chile|Copa Chile|",
            "8313|2332|col.copa|Copa Colombia|Copa Colombia|",
            "8315|2333|caf.nations_qual|Africa Cup of Nations Qualifying|AFCON Qualifying|",
            "8316|2334|ind.1|Indian Super League|Indian Super League|",
            "8333|2335|conmebol.recopa|CONMEBOL Recopa|CONMEBOL Recopa|",
            "8346|2343|arg.supercopa|Argentine Supercopa|Argentine Supercopa|",
            "8357|2345|fra.super_cup|French Trophee des Champions|Trophee des Champions|",
            "8360|2346|concacaf.confederations_playoff|Concacaf Cup|Conf Pl|",
            "8364|2347|chi.super_cup|Chilean Supercopa|Chilean Supercopa|",
            "8365|2348|caf.championship|African Nations Championship|CHAN|",
            "8376|2350|chn.1|Chinese Super League|Chinese Super League|",
            "10749|2358|ned.supercup|Dutch Johan Cruyff Shield|Johan Cruyff Shield|",
            "10872|2360|bra.camp.mineiro|Brazilian Campeonato Mineiro|Brazil Mineiro|",
            "11108|2362|friendly.emirates_cup|Emirates Cup|Emirates Cup|",
            "17893|2380|mex.campeon|Mexican Campeon de Campeones|Campeon de Campeones|",
            "17915|2381|uefa.weuro|UEFA Women's European Championship|Women's EURO|",
            "17929|2386|esp.joan_gamper|Trofeo Joan Gamper|Trofeo Joan Gamper|",
            "17931|2388|jpn.world_challenge|Japanese J.League World Challenge|J.League World Challenge|",
            "18000|2392|caf.confed|CAF Confederation Cup|CAF Confederation Cup|CAF CONFED CUP",
            "18481|42|eng.trophy|English EFL Trophy|EFL Trophy|EFL TROPHY",
            "18505|2379|ind.2|Indian Football League|Indian Football League|",
            "18771|2397|campeones.cup|Campeones Cup|Campeones Cup|",
            "18914|2399|afc.saff.championship|SAFF Championship|SAFF Championship|",
            "18969|2401|concacaf.womens.championship|Concacaf W Championship|Concacaf W Championship|",
            "18992|2402|aus.w.1|Australian A-League Women|A-League Women|",
            "19112|2405|col.superliga|Colombian Superliga|Colombian Superliga|",
            "19264|2407|arg.copa_de_la_superliga|Argentine Copa de la Superliga|ASUPERPLIGA|",
            "19267|2406|concacaf.nations.league|Concacaf Nations League|Concacaf Nations League|",
            "19425|2410|concacaf.leagues.cup|Leagues Cup|Leagues Cup|",
            "19483|2408|uefa.wchampions|UEFA Women's Champions League|UEFA Women's Champions League|UWCL",
            "19705|2411|arg.trofeo_de_la_campeones|Argentine Trofeo de Campeones|Argentine Trofeo de Campeones|",
            "19721|2412|bra.supercopa_do_brazil|Brazilian Supercopa Rei|Supercopa Rei|",
            "19725|2414|nonfifa|Non-FIFA Friendly|Non-FIFA Friendly|",
            "19727|2416|fifa.conmebol.olympicsq|CONMEBOL Pre-Olympic Tournament|CONMEBOL Pre-Olympic Tournament|",
            "19728|2417|fifa.shebelieves|HerLENS Cup|HerLENS Cup|",
            "19778|2418|concacaf.gold_qual|Concacaf Gold Cup Qualifying|Gold Cup Qualifying|",
            "19831|72|fifa.concacaf.olympicsq|Men's Olympic Qualifying Playoff|Men's Olympic Qualifying Playoff|",
            "19834|68|club.friendly|Club Friendly|Club Friendly|FRIENDLY",
            "19868|2445|usa.nwsl.cup|NWSL Challenge Cup|NWSL Challenge Cup|",
            "19871|2433|ger.2.promotion.relegation|German Bundesliga 2. Promotion/Relegation Playoffs|2. Bundesliga Pro/Rel|",
            "19874|2426|uefa.champions_qual|UEFA Champions League Qualifying|UEFA Champions League Qualifying|",
            "19887|2424|uefa.europa_qual|UEFA Europa League Qualifying|UEFA Europa League Qualfiying|",
            "19915|2452|usa.usl.l1|USL League One|USL League One|",
            "19945|2453|ned.w.1|Dutch Vrouwen Eredivisie|Dutch Vrouwen Eredivisie|",
            "19948|2454|chn.1.promotion.relegation|Chinese Super League Promotion/Relegation Playoffs|Chinese Pro/Rel|",
            "19968|2444|swe.1.promotion.relegation|Swedish Allsvenskan Promotion/Relegation Playoffs|Swedish Allsvenskan Pro/Rel|",
            "19989|2439|nor.1.promotion.relegation|Norwegian Eliteserien Promotion/Relegation Playoffs|Norwegian Eliteserien Pro/Rel|",
            "20114|2456|uefa.euro_u21_qual|UEFA European Under-21 Championship Qualifying|EURO U-21 Qualifying|",
            "20115|2458|ned.w.knvb_cup|Dutch KNVB Beker Vrouwen|Dutch Vrouwen KNVB Beker|",
            "20116|2459|bel.promotion.relegation|Belgian Pro League Promotion/Relegation Playoffs|Belgian Pro League Pro/Rel|",
            "20132|2461|fifa.friendly_u21|Under-21 International Friendly|Men's U-21 Friendly|",
            "20133|2446|sco.1.promotion.relegation|Scottish Premiership Promotion/Relegation Playoffs|SPFL Premiership Pro/Rel|",
            "20134|2447|sco.2.promotion.relegation|Scottish Championship Promotion/Relegation Playoffs|SPFL Championship Pro/Rel|",
            "20159|2431|fra.1.promotion.relegation|French Ligue 1 Promotion/Relegation Playoffs|Ligue 1 Pro/Rel|",
            "20186|2463|por.1.promotion.relegation|Portuguese Primeira Liga Promotion/Relegation Playoffs|Portuguese Liga Pro/Rel|",
            "20219|2243|afc.asian.cup|AFC Asian Cup|AFC Asian Cup|",
            "20220|2469|caf.cosafa|COSAFA Cup|COSAFA Cup|",
            "20221|2468|uefa.europa.conf_qual|UEFA Conference League Qualifying|UEFA Conference League Qualifying|",
            "20226|2464|eng.w.fa|English Women's FA Cup|Women's FA Cup|",
            "20296|2467|uefa.europa.conf|UEFA Conference League|UEFA Conference League|",
            "20381|2465|esp.copa_de_la_reina|Spanish Copa de la Reina|Copa de la Reina|",
            "20524|2473|chi.1.promotion.relegation|Chilean Primera Divisi\u00f3n Promotion/Relegation Playoffs|Chilean Pro/Rel|",
            "20525|2413|bol.ply.rel|Bolivian Liga Profesional Promotion/Relegation Playoffs|Bolivian Liga Pro/Rel|",
            "20526|2474|par.1.supercopa|Paraguayan Supercopa|Paraguayan Supercopa|",
            "20566|2475|global.arnold.clark_cup|Arnold Clark Cup|Arnold Clark Cup|",
            "20571|2476|global.pinatar_cup|Pinatar Cup|Pinatar Cup|",
            "20649|2477|fifa.wworldq.uefa|FIFA Women's World Cup Qualifying - UEFA|WWCQ - UEFA|",
            "20703|2478|conmebol.america.femenina|Copa Am\u00e9rica Femenina|Copa Am\u00e9rica Femenina|",
            "20704|2480|global.finalissima|CONMEBOL-UEFA Cup of Champions|Men's Finalissima|",
            "20731|2442|rus.1.promotion.relegation|Russian Premier League Relegation/Promotion Playoffs|Russian Premier League Pro/Rel|",
            "20798|2481|ned.3.promotion.relegation|Dutch Tweede Divisie Promotion/Relegation Playoffs|Dutch Playoffs 3/4|",
            "20865|2479|fifa.wworld.u17|FIFA Under-17 Women's World Cup|FIFA U-17 Women's World Cup|",
            "20922|2484|por.taca.portugal|Taca de Portugal|Taca de Portugal|",
            "20955|2483|fra.w.1|French Premi\u00e8re Ligue|Premi\u00e8re Ligue|",
            "20956|2485|esp.w.1|Spanish Liga F|Liga F|",
            "21191|2486|global.w.finalissima|CONMEBOL-UEFA Women's Cup of Champions|Women's Finalissima|",
            "21211|2487|fifa.wwcq.ply|FIFA Women's World Cup Qualifying - Playoff Tournament|WWCQ - Playoff Tournament|",
            "21231|2488|ksa.1|Saudi Pro League|Saudi Pro League|SAUDI PRO",
            "21597|2489|global.club_challenge|CONMEBOL-UEFA Club Challenge|CONMEBOL-UEFA Club Challenge|",
            "22057|2490|ksa.kings.cup|Saudi King's Cup|Saudi King's Cup|",
            "22059|2492|usa.usl.l1.cup|USL Cup|USL Cup|",
            "22060|2491|concacaf.w.gold|Concacaf W Gold Cup|W Gold Cup|",
            "22781|2520|global.u20.intercontinental_cup|CONMEBOL-UEFA U20 Intercontinental Cup|U20 Intercontinental Cup|",
            "22902|2526|fifa.intercontinental_cup|FIFA Intercontinental Cup|FIFA Intercontinental Cup|",
            "22946|2522|concacaf.w.champions_cup|Concacaf W Champions Cup|W Champions Cup|",
            "22947|2527|concacaf.central.american.cup|Concacaf Central American Cup|Concacaf Central American Cup|",
            "23088|2529|uefa.w.nations|UEFA Women's Nations League|Women's Nations League|",
            "23107|2532|global.gulf_cup|Arabian Gulf Cup|Arabian Gulf Cup|",
            "23284|2544|bol.copa|Copa Bolivia|Copa Bolivia|",
            "23286|2545|can.w.nsl|Northern Super League|Northern Super League|",
            "23348|2542|arg.supercopa.internacional|Argentine Supercopa Internacional|Supercopa Internacional|",
            "23390|2571|eng.w.league_cup|English WSL Players Cup|WSL Players Cup|",
            "23449|2566|fifa.wcq.ply|FIFA World Cup Qualifying - Playoff Tournament|WCQ - Playoff Tournament|",
            "23480|24215|eng.fa_qual|English FA Cup Qualifying|English FA Cup Qualifying|",
            "23523|2557|caf.w.nations|Women's Africa Cup of Nations|Women's Africa Cup of Nations|",
            "23537|2569|afc.w.asian.cup|AFC Women's Asian Cup|AFC Women's Asian Cup|",
            "23541|24220|mex.w.1|Mexican Liga BBVA MX Femenil|Liga MX Femenil|",
            "23633|2563|usa.w.usl.1|USL Super League|USL Super League|",
            "24079|2567|uefa.w.europa|UEFA Women's Europa Cup|Women's Europa Cup|",
            "24081|2570|fifa.w.champions_cup|FIFA Women's Champions Cup|Women's Champions Cup|",
            "24405|24211|eng.w.promotion.relegation|English Women's Super League Promotion/Relegation Playoff|Women's Super League Pro/Rel|",
            "24452|24212|afc.champions_qual|AFC Champions League Elite Qualifying|AFC Champions League Elite Qualifying|",
            "24455|24213|afc.cup_qual|AFC Champions League Two Qualifying|AFC Champions League Two Qualifying|",
            "24457|24216|sco.tennents_qual|Scottish Cup Qualifying|Scottish Cup Qualifying|",
            "24458|24217|uefa.wchampions_qual|UEFA Women's Champions League Qualifying|UEFA Women's Champions League Qualifying|"};

    private static final Map<String, League> BY_ID = new HashMap<>(), BY_SLUG = new HashMap<>();
    static {
        for (String row : TABLE) {
            League l = new League(row.split("\\|", -1));
            BY_ID.put(l.id, l);
            BY_SLUG.put(l.slug, l);
        }
    }

    /** How many competitions are known (tests). */
    public static int size() {
        return BY_ID.size();
    }

    /** The competition's id in a game's uid ("s:600~l:700~e:401879203~c:401879203" gives "700"), or "". */
    public static String leagueId(String uid) {
        if (uid == null) return "";
        int at = uid.indexOf("~l:");
        if (at < 0) return "";
        int end = uid.indexOf('~', at + 3);
        return end < 0 ? uid.substring(at + 3) : uid.substring(at + 3, end);
    }

    public static League byId(String id) {
        return id == null ? null : BY_ID.get(id);
    }

    public static League bySlug(String slug) {
        return slug == null ? null : BY_SLUG.get(slug);
    }

    /** Most letters of a scoreboard's competition tag. */
    static final int TAG_MOST = 16;

    /** The competition's tag for a scoreboard: its own, else its short title in capitals, cut at a word to TAG_MOST. */
    public static String tag(League l) {
        if (l == null) return "";
        if (!l.tag.isEmpty()) return l.tag;
        String t = l.shortName.toUpperCase(Locale.ROOT);
        if (t.length() <= TAG_MOST) return t;
        // Cut at a word, never through one ("CAF CONFEDERATION CUP" is not "CAF CONFEDERATIO"); one long word, at the room.
        int cut = t.lastIndexOf(' ', TAG_MOST);
        return t.substring(0, cut >= 3 ? cut : TAG_MOST).trim();
    }

    /** The competition's title as a list of games heads it: its short title where the scores' own is a country's long one. */
    public static String title(League l) {
        return l == null ? "" : l.name;
    }

    private static final String LOGOS = "https://a.espncdn.com/i/leaguelogos/soccer/";

    /** The competition's logo, for a dark ground or a light one; null where the scores name no file for it. */
    public static String logo(String slug, boolean dark) {
        League l = bySlug(slug);
        return l == null || l.logoId.isEmpty() ? null : LOGOS + (dark ? "500-dark/" : "500/") + l.logoId + ".png";
    }

    // ---- a competition named, no clubs ------------------------------------------------------------------------------

    /**
     * What a programme calls a competition, {words, address name}, the longer first where one's words are inside
     * another's ("scottish league cup" before "league cup"): the first found is the one named.
     */
    static final String[][] PHRASES = {
            {"womens champions league", "uefa.wchampions"}, {"caf champions league", "caf.champions"},
            {"europa conference league", "uefa.europa.conf"}, {"conference league", "uefa.europa.conf"},
            {"champions league", "uefa.champions"}, {"europa league", "uefa.europa"},
            {"womens super league", "eng.w.1"}, {"scottish league cup", "sco.cis"}, {"scottish cup", "sco.tennents"},
            {"scottish premiership", "sco.1"}, {"scottish championship", "sco.2"},
            {"sky bet championship", "eng.2"}, {"efl championship", "eng.2"}, {"english championship", "eng.2"},
            {"efl league one", "eng.3"}, {"sky bet league one", "eng.3"}, {"league one", "eng.3"},
            {"efl league two", "eng.4"}, {"sky bet league two", "eng.4"}, {"league two", "eng.4"},
            {"national league", "eng.5"}, {"efl trophy", "eng.trophy"}, {"community shield", "eng.charity"},
            {"carabao cup", "eng.league_cup"}, {"efl cup", "eng.league_cup"}, {"league cup", "eng.league_cup"},
            {"fa cup", "eng.fa"}, {"premier league", "eng.1"},
            {"laliga 2", "esp.2"}, {"la liga 2", "esp.2"}, {"laliga", "esp.1"}, {"la liga", "esp.1"},
            {"copa del rey", "esp.copa_del_rey"}, {"supercopa", "esp.super_cup"},
            {"serie b", "ita.2"}, {"serie a", "ita.1"}, {"coppa italia", "ita.coppa_italia"},
            {"2 bundesliga", "ger.2"}, {"bundesliga 2", "ger.2"}, {"bundesliga", "ger.1"}, {"dfb pokal", "ger.dfb_pokal"},
            {"ligue 2", "fra.2"}, {"ligue 1", "fra.1"}, {"coupe de france", "fra.coupe_de_france"},
            {"eredivisie", "ned.1"}, {"primeira liga", "por.1"}, {"liga portugal", "por.1"}, {"super lig", "tur.1"},
            {"major league soccer", "usa.1"}, {"saudi pro league", "ksa.1"}, {"nations league", "uefa.nations"},
            {"africa cup of nations", "caf.nations"}, {"afcon", "caf.nations"}, {"copa libertadores", "conmebol.libertadores"},
            {"club world cup", "fifa.cwc"}, {"a league", "aus.1"}};

    /** Words that say a programme with a competition's name is not a game of it on now, or is another sport's. */
    private static final String[] NOT_A_GAME = {" highlights ", " review ", " preview ", " classic ", " classics ", " rewind ",
            " replay ", " repeat ", " goals ", " show ", " news ", " darts ", " snooker ", " cricket ", " rugby ", " tennis ",
            " golf ", " basketball ", " netball ", " hockey ", " boxing ", " years ", " best of ", " magazine ", " weekly ",
            " world ", " greatest ", " story ", " documentary ", " special ", " saturday ", " countdown ", " fantasy ",
            " womens premier league ", " scottish premier ", " premier league 2 ", " premier league cup ",
            " premier league darts ", " brasileirao ", " brazil "};

    /** Words that say a programme is on as it happens. */
    private static final String[] LIVE = {" live ", " en vivo ", " en directo ", " en direct ", " diretta ", " ao vivo "};

    /**
     * The address name of the one competition a live programme names ("Live: EFL League One", "Live Bundesliga"), or
     * null: not live as its words say, a review or another sport, or no competition named. The words as the matcher
     * cleans them: lower case, no accents or punctuation, single spaces.
     */
    public static String liveCompetition(String cleaned) {
        if (cleaned == null) return null;
        String t = " " + cleaned.trim() + " ";
        boolean live = false;
        for (String w : LIVE) live |= t.contains(w);
        if (!live) return null;
        for (String w : NOT_A_GAME) if (t.contains(w)) return null;
        for (String[] p : PHRASES) if (t.contains(" " + p[0] + " ")) return p[1];
        return null;
    }

    /** Words in a channel's name, its group or its programme that say football or a sports channel may be on it. */
    private static final String[] SPORT = {"sport", "football", "soccer", "futbol", "fussball", "calcio", "futebol", " liga", "league",
            "ligue", " cup", "copa", "coupe", "pokal", "bein", "dazn", "espn", " tnt", "premier", "eleven", "viaplay", "arena",
            "match", "event", " ppv", " epl", " efl", " ucl", " mls", "eurosport", "setanta", "peacock", "paramount", "optus",
            "canal+", "movistar", "ziggo", " fc ", " afc "};

    /**
     * Whether the day's whole list of games is worth reading for a channel: its name, its group or its programme reads
     * as a fixture ("Barnsley v Huddersfield") or as sport. The list is a megabyte: not read for a film channel.
     */
    public static boolean worthALook(String channel, String group, String title, String desc) {
        String t = (" " + (channel == null ? "" : channel) + " | " + (group == null ? "" : group) + " | " + (title == null ? "" : title)
                + " | " + (desc == null ? "" : desc) + " ").toLowerCase(Locale.ROOT);
        if (FIXTURE.matcher(t).find()) return true;
        for (String w : SPORT) if (t.contains(w)) return true;
        return false;
    }

    private static final java.util.regex.Pattern FIXTURE = java.util.regex.Pattern.compile("\\S\\s+(v|vs\\.?|versus)\\s+\\S");

    /** The phrases' competitions (tests: each one is a competition known). */
    static List<String> phraseSlugs() {
        List<String> out = new ArrayList<>();
        for (String[] p : PHRASES) out.add(p[1]);
        return out;
    }
}
