package com.gathin.homefieldtv;

import com.gathin.homefieldtv.backups.BackupStore;
import com.gathin.homefieldtv.captions.CaptionPrefs;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.Resume;
import com.gathin.homefieldtv.prefs.General;
import com.gathin.homefieldtv.prefs.HomeStyle;
import com.gathin.homefieldtv.prefs.Look;
import com.gathin.homefieldtv.prefs.OtherPrefs;
import com.gathin.homefieldtv.prefs.Enhance;
import com.gathin.homefieldtv.prefs.PlayerPrefs;
import com.gathin.homefieldtv.prefs.RemoteKeys;
import com.gathin.homefieldtv.sync.TvSync;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Settings' General, Appearance, Playback, Remote control, Other and About pages, in the family's other app's order and
 * with its names where Homefield TV has the same setting; Homefield's own settings after them on the same page, under
 * their own section names where there are several (SettingsScreen lists them all).
 *
 * <pre>
 *   general              Auto start app on boot · Start on · Button sounds · Back up data · Restore data › · Sync › · Remove everything
 *   appearance           TV guide › · Player › · Groups › · Logos › · Font size · Color theme › · Home style (Editorial or
 *                        Classic: HomeStyle) · Posters · Programme times
 *                        · Performance (Automatic, Full or Light: Motion)
 *                        (TV guide, Groups and Logos are EditSettings' pages)
 *   appearance.player    Live TV: Clock · Information panel stays for · Live TV's channel tiles
 *   playback             Buffer size · Decoder · Auto frame rate (AFR) · Surround sound passthrough · Tunneled playback; Picture;
 *                        Sound (Sound languages ›); Movies and episodes (Skip intros, Skip recaps automatically);
 *                        Subtitles ›; Stream problems
 *   remote.player        OK · Long OK · Up / Down · Channel up and down · Number keys wait · The channel before; Color keys
 *   other                Search › · Reminders › · Recording › · VOD › · Try scoreboards · Ask AI ›
 *   about                Version · Updates ›, and a few words about Homefield TV
 * </pre>
 *
 * Rows are tagged by what OK does: "page:" opens a page, "pick:" a setting's choices, "tog:" flips a switch, "do:" acts.
 */
final class MoreSettings implements SettingsScreen.Pages {
    /** The sound delays offered (the player's menu goes 50 ms at a time). */
    static final int[] DELAYS = {-500, -400, -300, -200, -150, -100, -50, 0, 50, 100, 150, 200, 300, 400, 500};
    /** The font sizes as the other app names them (Medium: as Homefield came). */
    static final String[] FONT_NAMES = {"Small", "Medium", "Large", "Extra large"};
    /** Where Homefield starts, as a choice of the screen it opens on (Live TV: the last channel turned on). */
    static final String[] START_NAMES = {"Home", "Last channel", "TV guide", "Movies", "TV shows"};
    /** Panels timeout, sec: how long the channel banner stays (PlayerPrefs.BANNER_SECONDS). */
    static final String[] TIMEOUT_NAMES = {"Off", "3", "6", "10"};
    static final String[] POSTER_NAMES = {"Portrait", "Landscape"};
    static final String[] ON_OFF = {"Off", "On"};

    private final TvActivity tv;
    private final SettingsScreen s;

    MoreSettings(TvActivity tv, SettingsScreen s) {
        this.tv = tv;
        this.s = s;
    }

    // ---- the pages ------------------------------------------------------------------------------------------------

    @Override public boolean owns(String page) {
        return !page.isEmpty();
    }

    @Override public String title(String page) {
        switch (page) {
            case "general": return "General";
            case "general.sync": return "Sync";
            case "appearance": return "Appearance";
            case "appearance.player": return "Live TV";
            case "theme": return "Color theme";
            case "playback": return "Playback";
            case "playback.subtitles": return "Subtitles";
            case "playback.languages": return "Sound languages";
            case "remote": return "Remote control";
            case "remote.player": return "Player";
            case "other": return "Other";
            case "other.search": return "Search";
            case "other.reminders": return "Reminders";
            case "other.recording": return "Recording";
            case "other.vod": return "VOD";
            case "about": return "About";
            case "about.updates": return "Updates";
            default: return "";
        }
    }

    /** IMAX's and Enhance's header in Settings, and the line that says they leave live TV alone. */
    static final String MOVIES_AND_SHOWS = "Movies and TV shows", NOT_LIVE = "Movies and TV shows only: never live TV.";

    /** Why Enhance picture can't apply right now: tunneled playback is on, or what the last picture said (HDR, 4K...). */
    private String enhanceWhy() {
        return PlayerPrefs.tunnelled(tv) ? "not available with tunneled playback" : EnhanceControl.why();
    }

    /** Pure: the picture's shapes' names in the order the player's Display mode lists them (PlayerPrefs.DISPLAY_ORDER). */
    static String[] shapeNames() {
        return shapeNames(PlayerPrefs.DISPLAY_ORDER);
    }

    /** Pure: the names of the shapes in an order (live TV's has no IMAX: PlayerPrefs.LIVE_DISPLAY_ORDER). */
    static String[] shapeNames(int[] order) {
        String[] n = new String[order.length];
        for (int i = 0; i < n.length; i++) n[i] = PlayerPrefs.ASPECT_NAMES[order[i]];
        return n;
    }

    /** Pure: a shape's line in that order (the first for one not in it). */
    static int shapeAt(int mode) {
        return shapeAt(PlayerPrefs.DISPLAY_ORDER, mode);
    }

    static int shapeAt(int[] order, int mode) {
        for (int i = 0; i < order.length; i++) if (order[i] == mode) return i;
        return 0;
    }

    /** Pure: the page a setting's choices are opened from. */
    static String pageOf(String key) {
        switch (key) {
            case "start": return "general";
            case "text": case "posters": case "times": case "motion": case "baroutline": return "appearance";
            case "rows": case "csort": case "editor": case "gstyle": case "ctiles": return "appearance.guide";
            case "clock": case "banner": case "infostay": case "tiles": return "appearance.player";
            case "logos": case "lpriority": return "appearance.logos";
            case "subs.look": case "subs.size": case "subs.timing": return "playback.subtitles";
            case "updown": case "direction": case "ok": case "oklong": case "wait": case "previous": return "remote.player";
            case "rec.before": case "rec.after": return "other.recording";
            case "ai.model": return "other.askai";
            case "x.lists.hours": return "playlists";
            case "x.guide.hours": case "x.shift": return "epg";
            case "x.mode": return "parental";
            case "x.sorting": return "appearance.groups";
            default:
                if (key.startsWith("gsort:")) return "group:" + key.substring(6);
                if (key.startsWith("pr.")) return ProfileSettings.pageOfKey(key);
                return key.startsWith("colour.") ? "remote.player" : "playback";
        }
    }

    @Override public List<RowList.Row> rows(String page) {
        List<RowList.Row> out = new ArrayList<>();
        switch (page) {
            case "general": general(out); break;
            case "general.sync": SyncSettings.rows(tv, out); break;
            case "appearance": appearance(out); break;
            // Appearance › TV guide and › Logos: EditSettings' (with Hidden channels, Manage groups and the new logos).
            case "appearance.player":
                out.add(pick("clock", "Clock", Look.CLOCK_NAMES[Look.clock]));
                out.add(pick("infostay", "Information panel stays for",
                        PlayerPrefs.INFO_NAMES[PlayerPrefs.indexOf(PlayerPrefs.INFO_SECONDS, PlayerPrefs.infoSeconds(tv))]));
                out.add(pick("tiles", "Live TV's channel tiles", Look.TILES_NAMES[Look.logos ? 1 : 0]));
                out.add(tog("logocovers", "Logo covers", "Homefield's badge over a channel's logo, where you lined one up "
                        + "(hold OK: the scoreboard menu)", com.gathin.broadcast.CoverSpots.on(tv)));
                out.add(tog("logocovermatches", "Logo covers only during matches", "Only while a live match is on the channel, "
                        + "the channel's own logo between them", com.gathin.broadcast.CoverSpots.matchesOnly(tv)));
                break;
            case "theme": return ThemeSettings.rows();
            case "playback": playback(out); break;
            case "playback.subtitles": LiveSettings.rows(tv, out); break;
            case "playback.languages": languages(out); break;
            case "remote":
                out.add(page("remote.player", "Player", ""));
                out.add(RowList.Row.note("The keys while a channel is on full screen."));
                break;
            case "remote.player": remote(out); break;
            case "other":
                out.add(page("other.search", "Search", ""));
                out.add(page("other.reminders", "Reminders", ""));
                out.add(page("other.recording", "Recording", ""));
                out.add(page("other.vod", "VOD", ""));
                // The scoreboard's and the logo's settings are all in their menu over the player (hold OK while a
                // channel plays full screen: BoardMenu), as on the launcher over TiviMate; no page of their own here.
                // Try scoreboards: every look, size and competition on a test board, kept only when saved.
                out.add(RowList.Row.item("do:tryboards", "Try scoreboards", "Every look, size and competition, with goals and cards"));
                // Ask AI's key and model (AiSettings, AddedSettings' page): the scoreboard editor's and Change logo's.
                out.add(AiSettings.row(tv));
                out.add(SubtitleSettings.row(tv));
                break;
            case "other.search":
                out.add(tog("history", "Show search history", "", OtherPrefs.showHistory(tv)));
                out.add(tog("favfirst", "Show favorite channels first", "", OtherPrefs.favouritesFirst(tv)));
                break;
            case "other.reminders": ReminderSettings.rows(tv, out); break;
            case "other.recording": RecordingsScreen.settingsRows(tv, out); break;
            case "other.vod":
                out.add(tog("autonext", "Autoplay next episode", "", OtherPrefs.autoplayNext(tv)));
                out.add(pick("skip", "Skip steps", OtherPrefs.SKIP_NAMES[OtherPrefs.skipIndex(tv)]));
                break;
            case "about": about(out); break;
            case "about.updates": updates(out); break;
            default: break;
        }
        return out;
    }

    /** General: as the other app's, then Homefield's own Sync and Remove everything. */
    private void general(List<RowList.Row> out) {
        out.add(tog("boot", "Auto start app on boot", "", General.onBoot(tv)));
        if (General.onBoot(tv) && !General.mayOpenAtBoot(tv)) {
            out.add(RowList.Row.item("do:overlay", "Allow it to open at start-up", "Android wants \"Display over other apps\" allowed first"));
        }
        out.add(pick("start", "Start on", START_NAMES[General.start(tv)]));
        out.add(tog("buttonsounds", "Button sounds", "A click as OK is pressed, a sound as Back is", General.buttonSounds(tv)));
        BackupStore.Kept last = BackupStore.kept(tv, BackupStore.LAST);
        out.add(RowList.Row.item("do:backup", "Back up data", last == null ? "" : "Last: " + when(last.contents.made)
                + (ExtraSettings.savedWhere().isEmpty() ? "" : "  ·  " + ExtraSettings.savedWhere())));
        out.add(page("general.restore", "Restore data", ""));
        out.add(page("general.sync", "Sync", TvSync.status(tv)));
        out.add(RowList.Row.item("do:remove", "Remove everything", "Your playlists, channels and favourites, from this TV only"));
        SyncSettings.removedNote(tv, out);
    }

    /** Appearance: the other app's sub-pages and settings, then Homefield's posters and programme times. */
    private void appearance(List<RowList.Row> out) {
        out.add(page("appearance.guide", "TV guide", ""));
        out.add(page("appearance.player", "Live TV", "The clock, the information panel, the channel tiles"));
        out.add(page("appearance.groups", "Categories", ""));
        out.add(page("appearance.logos", "Logos", ""));
        out.add(PictureSettings.row(tv));
        out.add(pick("text", "Font size", FONT_NAMES[Look.textSize]));
        out.add(page("theme", "Color theme", Theme.name()));
        out.add(pick("baroutline", "Top bar outline", Look.OUTLINE_NAMES[Look.barOutline]));
        out.add(pick("homestyle", "Home style", HomeStyle.NAMES[HomeStyle.get(tv)]));
        out.add(page(HomeSettings.PAGE, "Home", HomeSettings.value(tv)));
        out.add(pick("posters", "Posters", POSTER_NAMES[PosterArt.landscape ? 1 : 0]));
        out.add(pick("times", "Programme times", Look.TIMES_NAMES[Look.times24 ? 0 : 1]));
        out.add(pick("motion", "Performance", motionWords()));
        // Ambient mode: the clock, the weather and drawn landscapes after the remote rests (AmbientSettings' page).
        out.add(AmbientSettings.row(tv));
    }

    /** Performance's value: the choice, and for Automatic the tier it chose ("Automatic (Light)", "Automatic (Lite)"). */
    static String motionWords() {
        String n = Motion.NAMES[Motion.choice()];
        return Motion.choice() == Motion.AUTO ? n + " (" + (Motion.light() ? "Light" : Motion.lite() ? "Lite" : "Full") + ")" : n;
    }

    /** Playback: the other app's lines first, then Homefield's picture, sound, subtitles and stream settings. */
    private void playback(List<RowList.Row> out) {
        out.add(pick("buffer.live", "Buffer size", PlayerPrefs.BUFFER_NAMES[PlayerPrefs.buffer(tv, true)]));
        out.add(pick("buffer.vod", "Buffer size for movies and episodes", PlayerPrefs.BUFFER_NAMES[PlayerPrefs.buffer(tv, false)]));
        out.add(pick("decoder", "Decoder", PlayerPrefs.DECODER_NAMES[PlayerPrefs.decoder(tv)]));
        out.add(pick("afr", "Auto frame rate (AFR)", ON_OFF[PlayerPrefs.matchFrameRate(tv) ? 1 : 0]));
        out.add(pick("surround", "Surround sound passthrough",
                com.gathin.sound.SoundPath.MODE_NAMES[PlayerPrefs.surround(tv)] + (PlayerPrefs.surround(tv) == 0 ? " (only to a sound system)" : "")));
        out.add(tog("tunnel", "Tunneled playback", "Smoother on some TVs; the sound's delay can't be moved then", PlayerPrefs.tunnelled(tv)));
        out.add(RowList.Row.header("Picture"));
        int q = PlayerPrefs.indexOf(PlayerPrefs.QUALITY_CHOICES, PlayerPrefs.quality(tv));
        out.add(pick("quality", "Picture quality", PlayerPrefs.QUALITY_NAMES[q]));
        out.add(pick("aspect", "Picture for channels", PlayerPrefs.ASPECT_NAMES[PlayerPrefs.aspect(tv)]));
        out.add(pick("qlabels", "Quality labels", Look.QUALITY_LABELS[Look.qualityNames ? 1 : 0]));
        // IMAX and Enhance are the film player's only (the family's): under their own header, never for live TV.
        out.add(RowList.Row.header(MOVIES_AND_SHOWS));
        out.add(pick("aspect.vod", "Picture for movies and episodes", PlayerPrefs.ASPECT_NAMES[PlayerPrefs.vodAspect(tv)]));
        out.add(pick("enhance", Enhance.TITLE, Enhance.value(PlayerPrefs.enhance(tv), enhanceWhy())));
        out.add(RowList.Row.note(Enhance.ABOUT + " " + NOT_LIVE));
        out.add(RowList.Row.header("Sound"));
        out.add(tog("cleardialogue", "Clear dialogue", "The commentary brought forward when surround sound is mixed to two speakers",
                PlayerPrefs.clearDialogue(tv)));
        out.add(tog("downmix", "Two speakers (stereo)", "Surround sound mixed down to two, decoded on this TV", PlayerPrefs.downmix(tv)));
        out.add(page("playback.languages", "Sound languages", languageNames()));
        out.add(pick("delay", "Sound delay", PlayerPrefs.delayWords(PlayerPrefs.delayMs(tv))));
        out.add(RowList.Row.header("Movies and episodes"));
        out.add(tog("skipintros", "Skip intros automatically", "Skip Intro shows otherwise", OtherPrefs.skipIntros(tv)));
        out.add(tog("skiprecaps", "Skip recaps automatically", "Skip Recap shows otherwise", OtherPrefs.skipRecaps(tv)));
        out.add(RowList.Row.header("Subtitles"));
        out.add(page("playback.subtitles", "Subtitles on live TV", LiveSubs.MODES[LiveSubs.mode(tv)]));
        out.add(RowList.Row.header("Stream problems"));
        out.add(pick("retries", "When a channel drops", PlayerPrefs.RETRY_NAMES[PlayerPrefs.indexOf(PlayerPrefs.RETRY_COUNTS,
                PlayerPrefs.retries(tv))]));
        out.add(tog("hls", "The provider's adaptive stream", "Off: channels play as MPEG-TS, the steadiest. On: HLS tried first, kept only where it plays",
                PlayerPrefs.hlsFirst(tv)));
        out.add(tog("zapahead", "Next channels ready", "The channels either side looked up ahead, so a change starts sooner",
                PlayerPrefs.zapAhead(tv)));
        out.add(RowList.Row.note("While watching, MENU brings up the player's settings: Display mode, Audio offset and Audio "
                + "tracks there are each channel's own. Changes here start with the next channel or film."));
    }

    /** The sound's languages, each with its switch, the order they were switched on in under them. */
    private void languages(List<RowList.Row> out) {
        List<String> on = PlayerPrefs.languages(tv);
        for (String code : PlayerPrefs.LANGUAGE_CODES) {
            int at = on.indexOf(code);
            out.add(RowList.Row.toggle("lang:" + code, PlayerPrefs.languageName(code), at >= 0 ? ordinal(at + 1) + " choice" : "", at >= 0));
        }
        out.add(RowList.Row.note("The first one a channel or film has plays; at least one stays on."));
    }

    /**
     * Long OK as it comes, the scoreboard and logo menu: only while a channel plays full screen with nothing over it; with
     * the info card, the overlay or another panel up, the player's settings, as MENU gives them (as Long OK was before).
     */
    static final String LONG_OK_NOTE = "The scoreboard and logo menu comes up only while a channel plays full screen with "
            + "nothing over it, on every channel; with the info card or another panel up, Long OK brings up the player's "
            + "settings, as MENU does.";

    /** Remote control › Player: the keys on full-screen live TV. */
    private void remote(List<RowList.Row> out) {
        out.add(pick("ok", "OK", RemoteKeys.ACTION_NAMES[RemoteKeys.ok(tv)]));
        out.add(pick("oklong", "Long OK", RemoteKeys.ACTION_NAMES[RemoteKeys.okLong(tv)]));
        out.add(pick("updown", "Up / Down", RemoteKeys.UPDOWN_NAMES[RemoteKeys.upDown(tv)]));
        out.add(pick("direction", "Channel up and down", RemoteKeys.DIRECTION_NAMES[RemoteKeys.reversed(tv) ? 1 : 0]));
        out.add(pick("wait", "Number keys wait", RemoteKeys.WAIT_NAMES[PlayerPrefs.indexOf(RemoteKeys.WAITS_MS, RemoteKeys.waitMs(tv))]));
        out.add(pick("previous", "The channel before", RemoteKeys.PREVIOUS_NAMES[RemoteKeys.previous(tv)]));
        out.add(RowList.Row.header("Color keys"));
        for (int i = 0; i < RemoteKeys.COLOUR_NAMES.length; i++) {
            out.add(pick("colour." + i, RemoteKeys.COLOUR_NAMES[i], RemoteKeys.ACTION_NAMES[RemoteKeys.colour(tv, i)]));
        }
        out.add(RowList.Row.note(LONG_OK_NOTE));
    }

    /** About: the version, Updates, and the few words Homefield's About had. */
    private void about(List<RowList.Row> out) {
        out.add(RowList.Row.item("about:version", "Version", "Homefield TV " + version()));
        Updates.Offer o = Updates.ready(tv);
        RowList.Row u = page("about.updates", "Updates", o != null ? "Homefield TV " + o.name + " is ready to install"
                : Updates.stage() == Updates.Stage.CHECKING ? "Looking for an update…"
                : Updates.checked(Updates.checkedAt(tv), System.currentTimeMillis(), java.time.ZoneId.systemDefault()));
        u.dot = Updates.waiting(tv);
        out.add(u);
        // If something goes wrong (AddedSettings' page): the last problem noted, and how to send it.
        out.add(AddedSettings.problemsRow());
        // Why the scoreboard last went and came (BoardLog; all 50 with adb logcat -s HFBoard).
        String board = com.gathin.broadcast.BoardLog.recent(tv, 3);
        if (!board.isEmpty()) out.add(RowList.Row.note("The scoreboard's last shows and hides:\n" + board));
        // The logo catalogue's packs and their terms (AddedSettings' page).
        out.add(page(AddedSettings.LICENCES, "Logo packs' licences", "TV Logos and iptv-org, and the logos you make"));
        out.add(RowList.Row.note("Live TV, the guide, movies and TV shows come only from your own playlists, which stay on this TV "
                + "in the app's own storage."));
        out.add(RowList.Row.header("Adding a login from a computer"));
        out.add(RowList.Row.note("adb shell content insert --uri content://com.gathin.homefieldtv.setup/xtream "
                + "--bind server:s:… --bind user:s:… --bind pass:s:…"));
        out.add(RowList.Row.header("The remote"));
        out.add(RowList.Row.note("Add a channel to your favourites from the player's settings (MENU). Type a channel's number "
                + "to go straight to it."));
        out.add(RowList.Row.note("Lettering: Inter, and Outfit on the scoreboard (both SIL Open Font License)."));
    }

    /**
     * Updates: the version on this TV, Check for updates (and when it last looked), and when a newer one is waiting its
     * name, what's new in it and Update now; why not, when something stood in the way.
     */
    private void updates(List<RowList.Row> out) {
        Updates.Stage st = Updates.stage();
        Updates.Offer o = Updates.ready(tv);
        out.add(RowList.Row.item("about:version", "Installed", "Homefield TV " + version()));
        String when = st == Updates.Stage.CHECKING ? "Looking for an update…"
                : Updates.checked(Updates.checkedAt(tv), System.currentTimeMillis(), java.time.ZoneId.systemDefault());
        out.add(RowList.Row.item("do:check", "Check for updates", when));
        // Automatic updates (AddedSettings' page): from an update address, every time it opens.
        out.add(AddedSettings.autoRow(tv));
        if (o != null) {
            out.add(RowList.Row.header("Homefield TV " + o.name + " is ready"));
            String about = st == Updates.Stage.INSTALLING ? "Handing it to Android…"
                    : st == Updates.Stage.ASKING ? "Android is asking: press Update"
                    : Updates.megabytes(o.size) + "  ·  Android asks you to confirm";
            RowList.Row now = RowList.Row.item("do:update", "Update now", about);
            now.dot = true;
            out.add(now);
            if (!o.notes.isEmpty()) {
                out.add(RowList.Row.header("What's new"));
                out.add(RowList.Row.note(String.join("\n", Updates.lines(o.notes, 70))));
            }
            if (!Updates.allowed(tv)) out.add(RowList.Row.note("The first time, Android asks you to let Homefield TV install its updates."));
        } else if (st == Updates.Stage.IDLE && Updates.checkedAt(tv) > 0 && Updates.problem() == null) {
            out.add(RowList.Row.note("Homefield TV is up to date."));
        }
        String why = Updates.problem();
        if (why != null && !why.isEmpty()) out.add(RowList.Row.note(why));
    }

    // ---- rows -----------------------------------------------------------------------------------------------------

    static RowList.Row page(String page, String title, String value) {
        return RowList.Row.item("page:" + page, title, value);
    }

    static RowList.Row pick(String key, String title, String value) {
        return RowList.Row.item("pick:" + key, title, value);
    }

    static RowList.Row tog(String key, String title, String value, boolean on) {
        return RowList.Row.toggle("tog:" + key, title, value, on);
    }

    private int bannerIndex() {
        return Math.max(0, PlayerPrefs.indexOf(PlayerPrefs.BANNER_SECONDS, PlayerPrefs.bannerSeconds(tv)));
    }

    private String languageNames() {
        List<String> names = new ArrayList<>();
        for (String code : PlayerPrefs.languages(tv)) names.add(PlayerPrefs.languageName(code));
        return String.join(", ", names);
    }

    static String ordinal(int n) {
        int t = n % 100;
        if (t >= 11 && t <= 13) return n + "th";
        switch (n % 10) {
            case 1: return n + "st";
            case 2: return n + "nd";
            case 3: return n + "rd";
            default: return n + "th";
        }
    }

    static String when(long t) {
        return t <= 0 ? "some time ago" : new SimpleDateFormat("d MMM yyyy, HH:mm", Locale.UK).format(new Date(t));
    }

    private String version() {
        try {
            return tv.getPackageManager().getPackageInfo(tv.getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException | RuntimeException e) {
            return "";
        }
    }

    // ---- OK on a row ----------------------------------------------------------------------------------------------

    @Override public void chosen(String page, RowList.Row row) {
        String t = row.tag instanceof String ? (String) row.tag : "";
        if (t.startsWith("page:")) {
            s.open(t.substring(5));
        } else if (t.startsWith("pick:")) {
            s.open(SettingsScreen.PICK + t.substring(5));
        } else if (t.startsWith("tog:")) {
            flip(t.substring(4));
            s.refresh();
        } else if (t.startsWith("do:")) {
            act(t.substring(3));
        } else if (page.equals("theme")) {
            // A colour kept: every screen made again in it, Settings opened again here on the same disc.
            if (ThemeSettings.chosen(tv, row)) s.restart("theme");
        } else if (page.equals("playback.languages") && t.startsWith("lang:")) {
            PlayerPrefs.setLanguages(tv, PlayerPrefs.toggleLanguage(PlayerPrefs.languages(tv), t.substring(5)));
            s.refresh();
        } else if (page.equals("playback.subtitles")) {
            if (LiveSettings.chosen(tv, t)) s.refresh();
        } else if (page.equals("other.reminders")) {
            if (ReminderSettings.chosen(tv, t)) s.refresh();
        } else if (page.equals("general.sync")) {
            if (SyncSettings.chosen(tv, t, () -> s.refresh())) s.refresh();
        }
    }

    private void flip(String key) {
        switch (key) {
            case "boot": General.setOnBoot(tv, !General.onBoot(tv)); break;
            case "buttonsounds": General.setButtonSounds(tv, !General.buttonSounds(tv)); break;
            case "logocovers": com.gathin.broadcast.CoverSpots.setOn(tv, !com.gathin.broadcast.CoverSpots.on(tv)); break;
            case "logocovermatches":
                com.gathin.broadcast.CoverSpots.setMatchesOnly(tv, !com.gathin.broadcast.CoverSpots.matchesOnly(tv));
                break;
            case "numbers": Look.setNumbers(tv, !Look.numbers); break;
            case "progress": Look.setProgress(tv, !Look.progress); break;
            case "cleardialogue":
                PlayerPrefs.setClearDialogue(tv, !PlayerPrefs.clearDialogue(tv));
                PlayerPrefs.applySound(tv);
                break;
            case "tunnel": PlayerPrefs.setTunnelled(tv, !PlayerPrefs.tunnelled(tv)); break;
            case "downmix":
                PlayerPrefs.setDownmix(tv, !PlayerPrefs.downmix(tv));
                PlayerPrefs.applySound(tv);
                break;
            case "hls": PlayerPrefs.setHlsFirst(tv, !PlayerPrefs.hlsFirst(tv)); break;
            case "zapahead": PlayerPrefs.setZapAhead(tv, !PlayerPrefs.zapAhead(tv)); break;
            case "history": OtherPrefs.setShowHistory(tv, !OtherPrefs.showHistory(tv)); break;
            case "favfirst": OtherPrefs.setFavouritesFirst(tv, !OtherPrefs.favouritesFirst(tv)); break;
            case "autonext": OtherPrefs.setAutoplayNext(tv, !OtherPrefs.autoplayNext(tv)); break;
            case "skipintros": OtherPrefs.setSkipIntros(tv, !OtherPrefs.skipIntros(tv)); break;
            case "skiprecaps": OtherPrefs.setSkipRecaps(tv, !OtherPrefs.skipRecaps(tv)); break;
            case "subs.colours": CaptionPrefs.setSpeakerColours(tv, !CaptionPrefs.speakerColours(tv)); break;
            default: break;
        }
    }

    private void act(String what) {
        switch (what) {
            case "overlay":
                overlaySettings();
                break;
            case "backup":
                ExtraSettings.backUp(tv, version(), s);
                s.refresh();
                break;
            case "remove":
                s.ask("Remove everything from this TV?", "Your playlists, channels, favourites and where you left films go from "
                        + "this TV. Your phones, tablets and other TVs keep theirs; Playlists sync is switched off here so they "
                        + "don't come straight back (Sync turns it on again).", "Yes, remove everything", "No, keep it all", () ->
                        // This TV only: nothing removed elsewhere, and Playlists sync switched off here (SyncSettings).
                        SyncSettings.removeEverything(tv, () -> {
                            tv.live.forget();
                            Library.get(tv).clear();
                            Resume.clear(tv);
                            com.gathin.homefieldtv.engine.Copies.clear(tv);
                        }));
                break;
            case "check":
                Updates.check(tv, null);
                s.refresh();
                break;
            case "update":
                Updates.update(tv);
                break;
            case "tryboards": {
                // the channel playing's place is the one Save keeps, as the scoreboard menu's over it would
                com.gathin.homefieldtv.engine.Channel ch = tv.live.channel();
                tv.push(new TryBoardsScreen(tv, ch == null ? null : ch.key));
                break;
            }
            default:
                break;
        }
    }

    /** Android's own page for "Display over other apps", for Homefield TV (start at start-up); a word where the TV hasn't it. */
    private void overlaySettings() {
        android.content.Intent i = new android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                android.net.Uri.parse("package:" + tv.getPackageName()));
        try {
            tv.startActivity(i);
        } catch (RuntimeException e) {
            s.toast("This TV doesn't show that setting; it can be allowed from a computer over adb.");
        }
    }

    // ---- a setting's choices --------------------------------------------------------------------------------------

    @Override public SettingsScreen.Picker picker(String key) {
        switch (key) {
            case "start": return new SettingsScreen.Picker("Start on", START_NAMES, General.start(tv),
                    "Last channel (as it comes): the channel watched last plays full screen with its card as Homefield TV opens. "
                            + "Also when you come back to Homefield TV, not only when it starts afresh. Never a locked channel, a "
                            + "programme from catch-up or a film. The others: when it starts afresh.");
            case "text": return new SettingsScreen.Picker("Font size", FONT_NAMES, Look.textSize, "The screens start again in it.");
            case "baroutline": return new SettingsScreen.Picker("Top bar outline", Look.OUTLINE_NAMES, Look.barOutline,
                    "The outline round the top bar's button while the remote is on it, so you can see which one you are on.");
            case "homestyle": return new SettingsScreen.Picker("Home style", HomeStyle.NAMES, HomeStyle.get(tv), HomeStyle.ABOUT);
            case "posters": return new SettingsScreen.Picker("Posters", POSTER_NAMES, PosterArt.landscape ? 1 : 0,
                    "Landscape: each film's and show's wide picture with its title at the foot. On the film and TV show rows, "
                            + "the grids and More like this.");
            case "times": return new SettingsScreen.Picker("Programme times", Look.TIMES_NAMES, Look.times24 ? 0 : 1,
                    Look.TIMES_ABOUT[0] + ", or " + Look.TIMES_ABOUT[1]);
            case "motion": return new SettingsScreen.Picker("Performance", Motion.NAMES, Motion.choice(),
                    "Light draws every screen flat for a slower TV: no pictures behind the guide's programmes, no shadows, "
                            + "glows or big pictures behind the pages, no trailers playing by themselves, and smaller pictures. "
                            + "On this TV Automatic is " + Motion.autoWords() + ".");
            case "rows": return new SettingsScreen.Picker("Rows in the guide", Look.ROWS_NAMES, Look.rows, null);
            case "skip": return new SettingsScreen.Picker("Skip steps", OtherPrefs.SKIP_NAMES, OtherPrefs.skipIndex(tv),
                    "How far a press of Left or Right goes in a film, an episode or catch-up; further the longer it is held. "
                            + "Back leaves it.");
            case "clock": return new SettingsScreen.Picker("Clock", Look.CLOCK_NAMES, Look.clock, "The time in the screens' corners.");
            case "banner": return new SettingsScreen.Picker("Panels timeout, sec", TIMEOUT_NAMES, bannerIndex(),
                    "How long the channel's banner stays when you change channel.");
            case "infostay": return new SettingsScreen.Picker("Information panel stays for", PlayerPrefs.INFO_NAMES,
                    PlayerPrefs.indexOf(PlayerPrefs.INFO_SECONDS, PlayerPrefs.infoSeconds(tv)),
                    "The channel's information panel pops up from the foot as Up and Down (or CH+ and CH−) change channel, "
                            + "stays this long (each press starting it again), then drops away.");
            case "tiles": return new SettingsScreen.Picker("Live TV's channel tiles", Look.TILES_NAMES, Look.logos ? 1 : 0, null);
            case "logos": return new SettingsScreen.Picker("Logo box colour", Logos.NAMES, Logos.behind(), Logos.ABOUT);
            case "buffer.live": return new SettingsScreen.Picker("Buffer size", PlayerPrefs.BUFFER_NAMES, PlayerPrefs.buffer(tv, true),
                    PlayerPrefs.BUFFER_HINT);
            case "buffer.vod": {
                String[] n = PlayerPrefs.BUFFER_NAMES.clone();
                // Minimal is live TV's only.
                n[0] = "";
                return new SettingsScreen.Picker("Buffer size for movies and episodes", n, PlayerPrefs.buffer(tv, false), PlayerPrefs.BUFFER_HINT);
            }
            case "surround": return new SettingsScreen.Picker("Surround sound passthrough", com.gathin.sound.SoundPath.MODE_NAMES,
                    PlayerPrefs.surround(tv), com.gathin.sound.SoundPath.MODE_ABOUT[PlayerPrefs.surround(tv)]);
            case "decoder": return new SettingsScreen.Picker("Decoder", PlayerPrefs.DECODER_NAMES, PlayerPrefs.decoder(tv),
                    PlayerPrefs.DECODER_ABOUT[PlayerPrefs.decoder(tv)]);
            case "afr": return new SettingsScreen.Picker("Auto frame rate (AFR)", ON_OFF, PlayerPrefs.matchFrameRate(tv) ? 1 : 0,
                    "The TV's refresh rate set to the programme's (50 Hz for UK channels) while you watch.");
            case "quality": {
                int q = PlayerPrefs.indexOf(PlayerPrefs.QUALITY_CHOICES, PlayerPrefs.quality(tv));
                return new SettingsScreen.Picker("Picture quality", PlayerPrefs.QUALITY_NAMES, q, PlayerPrefs.QUALITY_ABOUT[Math.max(0, q)]);
            }
            case "aspect": return new SettingsScreen.Picker("Picture for channels", shapeNames(PlayerPrefs.LIVE_DISPLAY_ORDER),
                    shapeAt(PlayerPrefs.LIVE_DISPLAY_ORDER, PlayerPrefs.aspect(tv)),
                    "Each channel can keep its own, from the player's Display mode. IMAX is for movies and TV shows only.");
            case "qlabels": return new SettingsScreen.Picker("Quality labels", Look.QUALITY_LABELS, Look.qualityNames ? 1 : 0,
                    "How the picture's quality reads in its box on the info card, the TV guide, the players and a title's page: "
                            + "its lines (2160p, 1080p, 720p; a stream of another size its own, 900p) or its name (UHD, FHD, HD, SD).");
            case "aspect.vod": return new SettingsScreen.Picker("Picture for movies and episodes", shapeNames(),
                    shapeAt(PlayerPrefs.vodAspect(tv)), "Movies and TV shows: each film or series can keep its own, from the player's "
                            + "Picture. IMAX is here, never for live TV.");
            case "enhance": return new SettingsScreen.Picker(Enhance.TITLE + " (" + MOVIES_AND_SHOWS + ")", Enhance.NAMES, PlayerPrefs.enhance(tv),
                    Enhance.ABOUT + " " + Enhance.ABOUT_EACH[PlayerPrefs.enhance(tv)] + ". " + NOT_LIVE);
            case "delay": {
                String[] n = new String[DELAYS.length];
                int chosen = -1, d = PlayerPrefs.delayMs(tv);
                for (int i = 0; i < DELAYS.length; i++) {
                    n[i] = PlayerPrefs.delayWords(DELAYS[i]);
                    if (DELAYS[i] == d) chosen = i;
                }
                return new SettingsScreen.Picker("Sound delay", n, chosen,
                        "Every channel's; one can keep its own, from the player's Audio offset.");
            }
            case "retries": return new SettingsScreen.Picker("When a channel drops", PlayerPrefs.RETRY_NAMES,
                    PlayerPrefs.indexOf(PlayerPrefs.RETRY_COUNTS, PlayerPrefs.retries(tv)), "Connected again 1, 2, 4, 8, then 10 seconds apart.");
            case "subs.look": return new SettingsScreen.Picker("Look", LiveSubs.LOOKS, LiveSubs.look(tv), null);
            case "subs.size": return new SettingsScreen.Picker("Size", LiveSubs.SIZES, LiveSubs.size(tv), null);
            case "subs.timing": {
                String[] n = new String[CaptionPrefs.TIMINGS.length];
                int chosen = -1, now = CaptionPrefs.timingMs(tv);
                for (int i = 0; i < n.length; i++) {
                    n[i] = CaptionPrefs.timingWords(CaptionPrefs.TIMINGS[i]);
                    if (CaptionPrefs.TIMINGS[i] == now) chosen = i;
                }
                return new SettingsScreen.Picker("Caption timing", n, chosen,
                        "Automatic subtitles a little earlier or later against the picture, up to a second.");
            }
            case "updown": return new SettingsScreen.Picker("Up / Down", RemoteKeys.UPDOWN_NAMES, RemoteKeys.upDown(tv), null);
            case "direction": return new SettingsScreen.Picker("Channel up and down", RemoteKeys.DIRECTION_NAMES,
                    RemoteKeys.reversed(tv) ? 1 : 0, null);
            case "ok": return new SettingsScreen.Picker("OK", actionNames(RemoteKeys.OK_ACTIONS),
                    PlayerPrefs.indexOf(RemoteKeys.OK_ACTIONS, RemoteKeys.ok(tv)), null);
            case "oklong": return new SettingsScreen.Picker("Long OK", actionNames(RemoteKeys.OK_LONG_ACTIONS),
                    PlayerPrefs.indexOf(RemoteKeys.OK_LONG_ACTIONS, RemoteKeys.okLong(tv)), LONG_OK_NOTE);
            case "wait": return new SettingsScreen.Picker("Number keys wait", RemoteKeys.WAIT_NAMES,
                    PlayerPrefs.indexOf(RemoteKeys.WAITS_MS, RemoteKeys.waitMs(tv)), "Before changing channel.");
            case "previous": return new SettingsScreen.Picker("The channel before", RemoteKeys.PREVIOUS_NAMES, RemoteKeys.previous(tv), null);
            case "rec.before": return new SettingsScreen.Picker("Start recording before program start, min", margins(),
                    PlayerPrefs.indexOf(OtherPrefs.MARGINS, OtherPrefs.before(tv)), RecordingsScreen.MARGIN_NOTE);
            case "rec.after": return new SettingsScreen.Picker("Stop recording after program end, min", margins(),
                    PlayerPrefs.indexOf(OtherPrefs.MARGINS, OtherPrefs.after(tv)), RecordingsScreen.MARGIN_NOTE);
            default:
                if (key.startsWith("colour.")) {
                    int i = colourOf(key);
                    return new SettingsScreen.Picker(RemoteKeys.COLOUR_NAMES[i] + " key", actionNames(RemoteKeys.COLOUR_ACTIONS),
                            PlayerPrefs.indexOf(RemoteKeys.COLOUR_ACTIONS, RemoteKeys.colour(tv, i)), null);
                }
                return null;
        }
    }

    @Override public void picked(String key, int i) {
        switch (key) {
            case "start": General.setStart(tv, i); break;
            case "text":
                if (i != Look.textSize) {
                    Look.setTextSize(tv, i);
                    // The words' size is set as the screens are made: made again, Settings open here.
                    s.restart("appearance");
                }
                break;
            case "homestyle":
                if (i != HomeStyle.get(tv)) {
                    HomeStyle.set(tv, i);
                    // Home, Movies and TV Shows are made again in it, Settings open here.
                    s.restart("appearance");
                }
                break;
            case "posters":
                if ((i == 1) != PosterArt.landscape) {
                    PosterArt.setLandscape(tv, i == 1);
                    s.restart("appearance");
                }
                break;
            case "times": Look.setTimes24(tv, i == 0); break;
            case "motion": Motion.set(tv, i); break;
            case "rows": Look.setRows(tv, i); break;
            case "skip": OtherPrefs.setSkip(tv, i); break;
            case "clock": Look.setClock(tv, i); break;
            case "baroutline":
                Look.setBarOutline(tv, i);
                if (tv.tabs() != null) tv.tabs().invalidate();
                break;
            case "banner": PlayerPrefs.setBannerSeconds(tv, PlayerPrefs.BANNER_SECONDS[i]); break;
            case "infostay": PlayerPrefs.setInfoSeconds(tv, PlayerPrefs.INFO_SECONDS[i]); break;
            case "tiles": Look.setLogos(tv, i == 1); break;
            case "logos": Logos.setBehind(tv, i); break;
            case "buffer.live": PlayerPrefs.setBuffer(tv, true, i); break;
            case "buffer.vod": PlayerPrefs.setBuffer(tv, false, i); break;
            case "decoder": PlayerPrefs.setDecoder(tv, i); break;
            case "surround":
                PlayerPrefs.setSurround(tv, i);
                PlayerPrefs.applySound(tv);
                break;
            case "afr": PlayerPrefs.setMatchFrameRate(tv, i == 1); break;
            case "quality": PlayerPrefs.setQuality(tv, PlayerPrefs.QUALITY_CHOICES[i]); break;
            case "qlabels": Look.setQualityNames(tv, i == 1); break;
            case "aspect": PlayerPrefs.setAspect(tv, PlayerPrefs.LIVE_DISPLAY_ORDER[i]); break;
            case "aspect.vod": PlayerPrefs.setVodAspect(tv, PlayerPrefs.DISPLAY_ORDER[i]); break;
            case "enhance": PlayerPrefs.setEnhance(tv, i); break;
            case "delay": PlayerPrefs.setDelayMs(tv, DELAYS[i]); break;
            case "retries": PlayerPrefs.setRetries(tv, PlayerPrefs.RETRY_COUNTS[i]); break;
            case "subs.look": tv.live.subs.setLook(i); break;
            case "subs.size": tv.live.subs.setSize(i); break;
            case "subs.timing": CaptionPrefs.setTimingMs(tv, CaptionPrefs.TIMINGS[i]); break;
            case "updown": RemoteKeys.setUpDown(tv, i); break;
            case "direction": RemoteKeys.setReversed(tv, i == 1); break;
            case "ok": RemoteKeys.setOk(tv, RemoteKeys.OK_ACTIONS[i]); break;
            case "oklong": RemoteKeys.setOkLong(tv, RemoteKeys.OK_LONG_ACTIONS[i]); break;
            case "wait": RemoteKeys.setWaitMs(tv, RemoteKeys.WAITS_MS[i]); break;
            case "previous": RemoteKeys.setPrevious(tv, i); break;
            case "rec.before": OtherPrefs.setBefore(tv, OtherPrefs.MARGINS[i]); break;
            case "rec.after": OtherPrefs.setAfter(tv, OtherPrefs.MARGINS[i]); break;
            default:
                if (key.startsWith("colour.")) RemoteKeys.setColour(tv, colourOf(key), RemoteKeys.COLOUR_ACTIONS[i]);
                break;
        }
    }

    private static String[] margins() {
        String[] n = new String[OtherPrefs.MARGINS.length];
        for (int i = 0; i < n.length; i++) n[i] = String.valueOf(OtherPrefs.MARGINS[i]);
        return n;
    }

    private static String[] actionNames(int[] actions) {
        String[] out = new String[actions.length];
        for (int i = 0; i < actions.length; i++) out[i] = RemoteKeys.ACTION_NAMES[actions[i]];
        return out;
    }

    /** "colour.2" → 2. */
    private static int colourOf(String key) {
        try {
            return Math.max(0, Math.min(RemoteKeys.COLOUR_NAMES.length - 1, Integer.parseInt(key.substring(7))));
        } catch (RuntimeException e) {
            return 0;
        }
    }

    // ---- typed in: none of these pages' (ExtraSettings has every field) ------------------------------------------

    @Override public String value(String field) {
        return "";
    }

    @Override public void typed(String field, String text) {}
}
