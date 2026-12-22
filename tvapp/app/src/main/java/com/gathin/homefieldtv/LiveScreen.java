package com.gathin.homefieldtv;

import com.gathin.broadcast.OkKey;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;


import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.prefs.RemoteKeys;
import com.gathin.homefieldtv.prefs.ChannelEdits;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A channel full screen, as the family's TiviMate plays one, in Homefield's own channels and settings.
 *
 * <p>Plain playback shows the picture alone; a channel just started whose info card isn't up has what really plays at
 * the top right for a few seconds (FormatTag: "1080p · SDR · AAC Stereo", from its tracks), only while nothing covers the
 * picture (the scoreboard's rule). Its keys, as TiviMate's remote has them (Settings → Remote control):
 * <pre>
 *   INFO               the info card at the foot (InfoCard: the channel, its programme, the date and clock, the
 *                      chips for what really plays (TrackFormats: quality, frames a second, HDR, sound), what's next),
 *                      for the panels' 10 seconds
 *   CH+ / CH−          the card for the next / previous channel, without changing channel (OK then changes to it)
 *   Up / Down          the next / previous channel in the list (the card comes up on it; Settings → Remote can make
 *                      them open the live screen's rows of channels instead, as Homefield TV came)
 *   Right              the channel watched last (again: back to this one)
 *   OK                 the overlay, the family's mock-up "C with programme pictures": a scrim rising from the middle,
 *                      the card low (InfoCard.STACK_Y 648, risen from the foot when it was there) and under it the ten
 *                      channels watched last in one row of tiles that scrolls (RecentGrid: Left and Right along it, OK
 *                      watches one), the two together the bottom 40 % of the screen; Down from the row, the settings in
 *                      the channels' place, the card moving up over them (InfoCard.BAR_Y; PlayerBar's pills: TV guide … Exit, the picture and sound's pickers;
 *                      Up from their first row back to the channels). With no channel watched yet, the settings at once
 *   OK held            the scoreboard and logo menu (BoardMenu, the launcher's over TiviMate: Scoreboard and Logo's
 *                      cover on and off, then the rest of the board's settings), on every channel, only in plain
 *                      playback with nothing over the picture; with a panel up, the settings as MENU gives them, as
 *                      before (Settings → Remote → Long OK can choose another)
 *   MENU               that overlay with the remote straight on the settings (Settings → Remote's player and channel
 *                      menus too); no Scoreboard among them (the family's: hold OK on the plain picture for its menu)
 *   Left               the channel list over the picture (ChannelList.OVERLAY); held, the opaque one with the picture
 *                      in a window (ChannelListScreen)
 *   Up / Down held     the channels stepped as the key repeats (REPEAT_MS a step at most), taken together, the last one
 *                      played; History and Search are the settings' pills (OK then Down, or MENU)
 *   Right held         the programme's description
 *   Back               the TV guide with this channel in its picture; held, the picture stops (Home, no mini TV)
 *   0–9                a channel by its number; the colour keys and Last as Settings → Remote say; rewind: from the
 *                      start, where the provider keeps the programme
 * </pre>
 * Pressed and held are told apart for Left, Right, Up, Down and Back in plain playback only (TvActivity), so every
 * list and row moves at once. The scoreboard over a match (BoardLayer) has the remote first while its card or menu is
 * up, and its OK at kick-off. Catch-up plays over this screen (CatchupScreen).
 */
final class LiveScreen extends Screen implements LiveTv.Listener, DialogCard.Host {
    /**
     * Opened by a link on a page (TvActivity.watch: a card on Home, a result in Search, a game in Sports…): that page is
     * kept under the picture, and Back from the plain picture goes back to it rather than to the TV guide.
     */
    boolean linked;
    /** TiviMate's "Panels timeout, sec": 10; the list, the description and the rows a little longer. */
    static final long PANELS_MS = 10_000L, LIST_MS = 15_000L, DESC_MS = 30_000L, BROWSE_MS = 12_000L;
    static final int NONE = 0, BANNER = 1, OVERLAY = 2, BAR = 3, LIST = 4, DESC = 5, BROWSE = 6;
    private static final float LIFT = 1.07f;

    private Channel start;
    /** From the guide: a programme to show from the archive as this screen opens (-1: none), and its end. */
    private long catchupFrom = -1, catchupEnd;
    private int mode = NONE;
    /** The card's channel on CH+ and CH− (not the one playing); null: the one playing. */
    private Channel peek;
    /** The bar's picker by itself (the Subtitles key's): no card and no pills with it. */
    private boolean pickerAlone;
    /** Shown before (a screen over this one closed): no card coming up for it. */
    private boolean seen;
    private String digits = "";
    private Panels panels;
    private RecentGrid recents;
    private PlayerBar bar;
    private ChannelList list;
    private DialogCard dialog;
    private FrameLayout browse;
    private Backdrop browseBack;
    private BrowseInfo info;
    private BrowseRows rows;
    /** The scoreboard over a match (BoardLayer): it takes the remote first while its menu or its card is up. */
    private BoardLayer board;
    /** The family's logo cover over the channel's own logo, where they lined it up (CoverHere). */
    private com.gathin.broadcast.BadgeCoverView cover;
    /** The competition's title sequence as the channel goes to an ad break (BreakIntros), over everything here. */
    private BreakIntros intros;
    /**
     * What really plays, at the top right for a few seconds as a channel starts (FormatTag), only on the plain full-screen
     * picture (the board's rule, BoardGate and InChannel); not when the info card is up with the same chips. tagFor: the
     * channel start (LiveTv.formatsStarted) it was shown or passed over for.
     */
    private FormatTag tag;
    /** The date and the clock at the top right while the information panel is up (the OK panel, or the card's pop-up). */
    private CornerClock clock;
    private int tagFor = -1;
    /**
     * Presses come this close together (a remote's quick taps): the later ones are taken together, the channel landed
     * on played COALESCE_MS after the last (one connection, not one per tap). A single press plays at once.
     */
    static final long COALESCE_MS = 120;
    /** Up or Down held: a channel a step this often at most (ms). */
    static final long REPEAT_MS = 180, HELD_MS = REPEAT_MS + COALESCE_MS;
    private long lastStepAt = Long.MIN_VALUE / 4;
    private Channel pendingTune;
    private long lastTune = Long.MIN_VALUE / 4;
    private final Runnable tunePending = () -> {
        Channel c = pendingTune;
        pendingTune = null;
        if (c != null) playNow(c);
    };
    /** The live screen's rows (the playlist's groups) and where the remote is in them. */
    private final List<Row> groups = new ArrayList<>();
    private final Map<String, Integer> rowOf = new HashMap<>();
    private int row, col;
    private final Handler h = new Handler(Looper.getMainLooper());
    /** The panels' wait over: the information panel drops away first (its pop), anything else goes at once. */
    private final Runnable hide = () -> {
        if (mode == BANNER && !Exec.inline) drop();
        else setMode(NONE);
    };

    /**
     * The information panel's pop (the family: "an animation ... where the panel pops up", and down again after the
     * seconds chosen): 1 up, 0 below the screen's foot; it rises with 07's springy ease as it comes, and drops away before
     * it goes. Moved and scaled as it is drawn (nothing else: the Lite tier's too).
     */
    private final Glide pop = new Glide(POP_MS, 100f).springy(Look07.BOUNCE, Look07.BOUNCE_KICK);
    private boolean dropping;
    static final long POP_MS = 300;
    /** How far below its place it starts (design px: past the screen's foot), and how small. */
    static final float POP_RISE = 1080f - InfoCard.FOOT_Y + 28f, POP_SCALE = 0.92f;

    /**
     * The card's top in the OK overlay (design px): there at once, or rising from the foot to InfoCard.STACK_Y when OK
     * comes while the information panel is up (moved as it is drawn: the Lite tier's too).
     */
    private final Glide rise = new Glide(RISE_MS);
    static final long RISE_MS = 260;

    /** The information panel dropping away; the panels go once it is down. */
    private void drop() {
        h.removeCallbacks(hide);
        dropping = true;
        pop.to(0f);
        panels.invalidate();
    }

    /** How long the information panel stays (ms; -1: until Back): Settings › Live TV. */
    private long infoMs() {
        int s = com.gathin.homefieldtv.prefs.PlayerPrefs.infoSeconds(tv);
        return s <= 0 ? -1L : s * 1000L;
    }
    private final Runnable digitsDone = this::tuneDigits;
    private final Runnable askPicture = this::askPicture;
    /** Automatic subtitles want the speech model: the family asked here first (LiveSubs). */
    private final LiveSubs.Asker asker = this::askModel;

    /** A category's row on the live screen. */
    static final class Row {
        final String name;
        final List<Channel> channels;

        Row(String name, List<Channel> channels) {
            this.name = name;
            this.channels = channels;
        }
    }

    LiveScreen(TvActivity tv, Channel c) {
        super(tv);
        this.start = c;
    }

    /** A channel's programme from its archive, from start (CatchupScreen over this screen); live when that closes. */
    LiveScreen(TvActivity tv, Channel c, long from, long end) {
        this(tv, c);
        this.catchupFrom = from;
        this.catchupEnd = end;
    }

    /** The channel this screen was opened for (null: the one playing); a Kids profile opens only an allowed one. */
    Channel asked() {
        return start;
    }

    /** The channel before (-1) or after (1) the one playing, played live when this screen is next shown. */
    void next(int dir) {
        start = step(tv.live.channel(), dir);
        seen = false;
    }

    /** Whether this screen plays live (not about to open a programme from the archive). */
    boolean live() {
        return catchupFrom < 0;
    }

    /**
     * The TV launcher's channel (PlayChannel) while this screen is on top: that channel in place, no screen made again,
     * its card up, after its PIN where it is locked. Out of sight (the launcher in front), it plays as the app comes back.
     */
    void switchTo(Channel c) {
        if (c == null) return;
        PinScreen.forChannel(tv, c, () -> {
            if (tv.showing(this)) {
                tv.live.play(c);
                switched(true);
            } else {
                start = c;
                seen = false;
            }
        });
    }

    /** The quick start's channel now the channels are in (TvActivity.quickChecked): its library copy, if still to be played. */
    void adopted(Channel c) {
        if (c != null && start != null && start.key.equals(c.key)) start = c;
    }

    /** A channel from a list over this screen (History): played when this screen is next shown, its card up. */
    void tuneFromList(Channel c) {
        if (c == null) return;
        PinScreen.forChannel(tv, c, () -> {
            start = c;
            seen = false;
            if (tv.isTop(this)) shown();
        });
    }

    /** Live TV's own: a channel from here goes over Home, Back from its picture the TV guide. */
    @Override boolean keptUnderLive() {
        return false;
    }

    @Override boolean overVideo() {
        return true;
    }

    @Override View build() {
        FrameLayout root = new FrameLayout(tv);
        board = new BoardLayer(tv);
        board.showOnlyWhen(this::plain);
        // OK on the board's ON NOW card: to that channel, its PIN asked as any other (BoardTicker)
        board.ticker.tuner = this::tune;
        browse = new FrameLayout(tv);
        View shade = new View(tv);
        shade.setBackgroundColor(Palette.alpha(Palette.GROUND, 0xE0));
        browseBack = new Backdrop(tv, 0f, 0f, 1920f, 1080f, Pics.DARK_FULL, 0.5f);
        info = new BrowseInfo(tv);
        rows = new BrowseRows(tv);
        View left = new View(tv), foot = new View(tv);
        left.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{Palette.alpha(Palette.GROUND, 0xD9),
                Palette.alpha(Palette.GROUND, 0x80), Palette.alpha(Palette.GROUND, 0)}));
        foot.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Palette.alpha(Palette.GROUND, 0),
                Palette.alpha(Palette.GROUND, 0x33), Palette.alpha(Palette.GROUND, 0xE6)}));
        browse.addView(shade, new FrameLayout.LayoutParams(-1, -1));
        browse.addView(browseBack, new FrameLayout.LayoutParams(-1, -1));
        browse.addView(left, new FrameLayout.LayoutParams(-1, -1));
        browse.addView(foot, new FrameLayout.LayoutParams(-1, -1));
        browse.addView(info, new FrameLayout.LayoutParams(-1, -1));
        browse.addView(rows, new FrameLayout.LayoutParams(-1, -1));
        browse.setVisibility(View.GONE);
        panels = new Panels(tv);
        panels.setVisibility(View.GONE);
        recents = new RecentGrid(tv, recentsHost);
        recents.setVisibility(View.GONE);
        list = new ChannelList(tv, ChannelList.OVERLAY, listHost);
        list.setVisibility(View.GONE);
        bar = new PlayerBar(tv, barHost);
        dialog = new DialogCard(tv);
        dialog.setHost(this);
        root.addView(board, new FrameLayout.LayoutParams(-1, -1));
        // Just over the board (which stays the first view): the channel's own cover, lined up, over the board's.
        cover = CoverHere.view(tv, this, () -> mode == BROWSE || intros != null && intros.covering(), board::menuOpen,
                board::matchOnPicture);
        root.addView(cover, new FrameLayout.LayoutParams(-1, -1));
        // Lined up and taken off from the scoreboard menu (OK held: "Line up logo cover", "Remove logo cover").
        board.badgeCover = new BoardLayer.BadgeCover() {
            @Override public boolean has() {
                return CoverHere.has(tv, tv.live == null ? null : tv.live.channel());
            }

            @Override public void lineUp() {
                setMode(NONE);
                cover.align();
            }

            @Override public void remove() {
                cover.remove();
            }
        };
        tag = new FormatTag(tv);
        root.addView(tag, FormatTag.params());
        root.addView(browse, new FrameLayout.LayoutParams(-1, -1));
        // The panels (the card and the overlay's scrim) under the recent channels and the settings' pills.
        root.addView(panels, new FrameLayout.LayoutParams(-1, -1));
        clock = new CornerClock(tv);
        root.addView(clock, new FrameLayout.LayoutParams(-1, -1));
        root.addView(recents, new FrameLayout.LayoutParams(-1, -1));
        root.addView(list, new FrameLayout.LayoutParams(-1, -1));
        root.addView(bar, new FrameLayout.LayoutParams(-1, -1));
        root.addView(dialog, new FrameLayout.LayoutParams(-1, -1));
        // Over all of it as one plays (its own layer, added then); never while the logo cover is being lined up.
        intros = new BreakIntros(tv, board, root, () -> plain() && !cover.aligning(), () -> {
            covered();
            cover.refresh();
        });
        board.intros = intros;
        return root;
    }

    @Override void shown() {
        if (catchupFrom >= 0) {
            // From the guide: the programme from the archive over this screen, which plays live once that closes.
            long from = catchupFrom;
            catchupFrom = -1;
            Channel c = start;
            start = null;
            tv.push(new CatchupScreen(tv, c, from, catchupEnd));
            return;
        }
        tv.live.addListener(this);
        tv.live.subs.asker = asker;
        tv.live.place(tv.fullScreen());
        boolean fresh = start != null || !seen;
        Channel before = tv.live.channel();
        if (start != null) {
            tv.live.play(start);
            start = null;
        } else if (tv.live.channel() != null) {
            tv.live.play(tv.live.channel());
        }
        seen = true;
        // The card comes up on a channel changed to (TiviMate's "Show info panel at the bottom when switching
        // channels"), not when a screen over this one closes.
        Channel now = tv.live.channel();
        if (fresh) switched(before != null && now != null && !before.key.equals(now.key));
        else setMode(NONE);
        board.start();
        cover.start();
        intros.start();
        // A while into watching: what the screens under it hold that playback doesn't need is let go (Guard.watching).
        Guard.watching(true);
    }

    @Override void hidden() {
        Guard.watching(false);
        bar.close();
        intros.stop();
        board.stop();
        cover.stop();
        tag.hide(false);
        if (tv.live.subs.asker == asker) tv.live.subs.asker = null;
        tv.live.removeListener(this);
        h.removeCallbacks(hide);
        h.removeCallbacks(digitsDone);
        h.removeCallbacks(askPicture);
        h.removeCallbacks(tunePending);
        pendingTune = null;
        mode = NONE;
        peek = null;
        Fade.show(panels, false, 0);
        clock.show(false);
        recents.setVisibility(View.GONE);
        list.setVisibility(View.GONE);
        browse.setVisibility(View.GONE);
    }

    /**
     * Plain full-screen playback with nothing over the picture: on top and in front, the picture on the whole screen, none
     * of this screen's panels up, no number being typed and no question. The scoreboard and the logo cover show only then
     * (BoardGate).
     */
    private boolean plain() {
        android.graphics.Rect w = tv.live.where(), f = tv.fullScreen();
        boolean full = w != null && !w.isEmpty() && w.width() >= f.width() - 1 && w.height() >= f.height() - 1;
        // Live, not moved back behind it (catch-up and the start-over play in CatchupScreen over this one).
        return BoardGate.plain(tv.showing(this), full, !tv.live.behind(), mode == NONE, !digits.isEmpty(), dialog.showing());
    }

    @Override public void liveChanged() {
        panels.invalidate();
        formatTag();
        cover.refresh();
    }

    /**
     * The tag at the top right: shown once for a channel just started (its tracks known), only on the plain full-screen
     * picture and not while the info card shows the same chips for it (the start counted as seen then: no tag after the
     * card goes); its words kept up to date while it shows; gone as soon as anything covers the picture.
     */
    private void formatTag() {
        if (tag == null) return;
        TrackFormats.Shown now = tv.live.formats();
        int started = tv.live.formatsStarted();
        // Never over a break intro either (it isn't one of this screen's panels, so plain() doesn't know it).
        boolean clear = plain() && (intros == null || !intros.covering());
        if (started != tagFor && now.known()) {
            tagFor = started;
            if (!cardShowsChips() && clear) tag.show(now.words());
        } else if (tag.showing()) {
            tag.update(now.words());
        }
        if (tag.showing() && !clear) tag.hide(true);
    }

    /** Something came over the picture or went from it: the scoreboard told, and the tag gone if it is covered. */
    private void covered() {
        board.coverChanged();
        formatTag();
    }

    /** The info card is up with the channel playing's chips (the foot's, or the OK overlay's). */
    private boolean cardShowsChips() {
        return mode == BANNER && peek == null || mode == OVERLAY || mode == BAR && !pickerAlone;
    }

    /** Tests: the tag at the top right. */
    FormatTag formatTagView() {
        return tag;
    }

    @Override void tick() {
        panels.invalidate();
        recents.invalidate();
        list.refresh();
        info.invalidate();
        rows.invalidate();
    }

    @Override void channelsChanged() {
        if (mode == BROWSE) {
            Channel on = browseChannel();
            buildRows();
            find(on);
            rows.moved(-1, 0);
            info.show(browseChannel());
        }
        if (mode == OVERLAY || mode == BAR) recents.set(Library.get(tv).recent(tv.live.channel()), recents.focus());
        panels.invalidate();
    }

    // ---- what shows -------------------------------------------------------------------------------------------------

    /** What shows: nothing, the card at the foot, the overlay, the bar, the list, the description, or the rows. */
    private void setMode(int m) {
        int was = mode;
        mode = m;
        h.removeCallbacks(hide);
        if (cover != null) cover.refresh();
        if (m == BANNER) {
            // Up from the foot as it comes (or back up while it was dropping); already up, it stays.
            if (was != BANNER) pop.jump(0f);
            dropping = false;
            pop.to(1f);
            if (Exec.inline) pop.jump(1f);
        } else {
            dropping = false;
            pop.jump(1f);
        }
        if (m != BANNER) peek = null;
        if (m != BROWSE) h.removeCallbacks(askPicture);
        if (was == BAR && m != BAR) bar.close();
        if (m != BAR) pickerAlone = false;
        boolean stack = m == OVERLAY || m == BAR && !pickerAlone;
        // Over the recent channels the card is low (STACK_Y); over the settings' pills, which stand higher, above them.
        float cardAt = m == BAR ? InfoCard.BAR_Y : InfoCard.STACK_Y;
        if (stack && was != OVERLAY && was != BAR) {
            // The card low in the overlay: risen from the foot when the information panel was up, else there at once.
            if (was == BANNER && !Exec.inline) {
                rise.jump(InfoCard.FOOT_Y);
                rise.to(cardAt);
            } else {
                rise.jump(cardAt);
            }
        } else if (stack) {
            // Between the recent channels and the settings: the card moves to its place over them.
            if (Exec.inline) rise.jump(cardAt);
            else rise.to(cardAt);
        }
        boolean card = m == BANNER || m == DESC || stack;
        Fade.show(panels, card || !digits.isEmpty(), card ? 130 : 110);
        // With the OK panel (the card and Recently Watched) and the settings bar (Down from it, or MENU): never on the
        // card a channel change brings, nor while zapping.
        clock.show(m == OVERLAY || m == BAR);
        Fade.show(recents, m == OVERLAY, m == OVERLAY ? 130 : 110);
        Fade.show(list, m == LIST, m == LIST ? 0 : 110);
        Fade.show(browse, m == BROWSE, 220);
        switch (m) {
            case BANNER: {
                long ms = infoMs();
                if (ms > 0) h.postDelayed(hide, ms);
                break;
            }
            case OVERLAY:
            case BAR:
                h.postDelayed(hide, PANELS_MS);
                break;
            case LIST:
                h.postDelayed(hide, LIST_MS);
                break;
            case DESC:
                h.postDelayed(hide, DESC_MS);
                break;
            case BROWSE:
                h.postDelayed(hide, BROWSE_MS);
                break;
            default:
                break;
        }
        // Subtitles: above the card (at the foot, or the overlay's) while it is up, gone under the lists and rows.
        float above = m == BANNER ? InfoCard.FOOT_Y - 16f : stack ? cardAt - 16f : -1f;
        tv.live.subs.room(m != LIST && m != BROWSE, above);
        panels.invalidate();
        covered();
    }

    /** The panels' wait starts again (a key in them). */
    private void poke() {
        h.removeCallbacks(hide);
        long ms = mode == LIST ? LIST_MS : mode == DESC ? DESC_MS : mode == BROWSE ? BROWSE_MS : mode == BANNER ? infoMs() : PANELS_MS;
        if (ms > 0) h.postDelayed(hide, ms);
    }

    /**
     * A channel changed to: the information panel pops up from the foot for Settings › Live TV › Information panel stays
     * for (5 seconds as it comes; each further change starting it again), then drops away; or until Back.
     */
    private void switched(boolean changed) {
        // A plain change (the family: "just keep it plain so it's smooth"): nothing over the picture, the last channel's
        // last frame held on the SurfaceView until the new one's first, then straight to it; only the card's own pop.
        setMode(BANNER);
    }

    private Channel step(Channel from, int dir) {
        Library lib = Library.get(tv);
        if (from == null || lib.all().isEmpty()) return from;
        // Settings → Categories and Parental control: past hidden categories and locked channels, at once.
        return lib.step(from, dir);
    }

    /** A channel now (after its PIN where it is locked): its card comes up. */
    private void tune(Channel c) {
        tune(c, false);
    }

    /**
     * A channel now; held (Up or Down repeating): its card at once and its stream only once the steps stop (HELD_MS
     * after the last), so a held key plays the channel it lands on, not each one passed.
     */
    private void tune(Channel c, boolean held) {
        if (c == null) return;
        if (com.gathin.homefieldtv.prefs.Parental.blocks(tv, c)) {
            PinScreen.forChannel(tv, c, () -> tune(c));
            return;
        }
        long now = android.os.SystemClock.uptimeMillis();
        boolean quick = held || now - lastTune < COALESCE_MS;
        lastTune = now;
        h.removeCallbacks(tunePending);
        if (quick) {
            // Taken together with the taps around it: its card shows at once (as CH+'s does), its stream once they stop.
            pendingTune = c;
            peek = c;
            setMode(BANNER);
            h.postDelayed(tunePending, held ? HELD_MS : COALESCE_MS);
            return;
        }
        pendingTune = null;
        playNow(c);
    }

    /** The channel started at once (its stream first, on the one player), then the card's pop over the change. */
    private void playNow(Channel c) {
        peek = null;
        tv.live.play(c);
        switched(true);
    }

    /**
     * The OK overlay: the card low, the channels watched last under it, the remote on the newest; with none watched yet,
     * the settings in their place.
     */
    private void openOverlay() {
        recents.set(Library.get(tv).recent(tv.live.channel()), 0);
        if (recents.count() == 0) {
            openBar(false);
            return;
        }
        setMode(OVERLAY);
    }

    /**
     * The overlay with the remote straight on its settings, the first pill (MENU; Settings → Remote's player or channel
     * menu; OK held as Settings → Remote gives it). The card always comes with them now: withCard is the old bar's ask
     * and changes nothing.
     */
    private void openBar(boolean withCard) {
        recents.set(Library.get(tv).recent(tv.live.channel()), 0);
        pickerAlone = false;
        bar.open();
        setMode(BAR);
    }

    /** Down past the recent channels: the settings in their place, the remote on the pill nearest design x. */
    private void toSettings(float x) {
        pickerAlone = false;
        bar.openNear(x);
        setMode(BAR);
    }

    private void openList() {
        list.open(tv.live.channel());
        setMode(LIST);
    }

    private void openPreviewList() {
        setMode(NONE);
        tv.push(new ChannelListScreen(tv));
    }

    private void openHistory() {
        setMode(NONE);
        tv.push(new HistoryScreen(tv));
    }

    /** CH+ or CH−: the card for the channel after or before the one shown, the one playing playing on. */
    private void peekStep(int dir) {
        Channel from = mode == BANNER && peek != null ? peek : tv.live.channel();
        Channel to = step(from, dir);
        if (to == null) return;
        Channel playing = tv.live.channel();
        peek = playing != null && playing.key.equals(to.key) ? null : to;
        Channel keep = peek;
        setMode(BANNER);
        peek = keep;
        panels.invalidate();
    }

    /**
     * The programme on a channel now as {start, end} when it can be watched from its start (its archive keeps it, or
     * the stream's own window reaches back to it, and it began more than a minute ago); null when it can't.
     */
    private long[] fromTheStart(Channel c) {
        if (c == null) return null;
        long now = System.currentTimeMillis();
        Guide.Schedule s = Library.get(tv).schedule(c.key);
        int i = s == null ? -1 : s.at(now);
        if (i < 0 || now - s.start[i] < LiveTv.LIVE_EDGE_MS || !tv.live.canShow(c, s.start[i])) return null;
        return new long[]{s.start[i], s.stop[i]};
    }

    /** The programme on now on a channel from its start (CatchupScreen over this screen). */
    private void startOver(Channel c) {
        long[] p = fromTheStart(c);
        if (p == null) return;
        PinScreen.forChannel(tv, c, () -> {
            setMode(NONE);
            tv.push(new CatchupScreen(tv, c, p[0], p[1]));
        });
    }

    /** Automatic subtitles where the TV has no speech recognition of its own: the speech model fetched only on a yes. */
    private void askModel() {
        if (dialog.showing() || bar.isOpen()) {
            // Something else has the remote: asked next time.
            tv.live.subs.askLater();
            return;
        }
        List<RowList.Row> answers = new ArrayList<>();
        answers.add(RowList.Row.item("get", "Download it", null));
        answers.add(RowList.Row.item("no", "Not now", null));
        h.removeCallbacks(hide);
        dialog.show("Automatic subtitles", LiveSubs.askLine(), answers, 0);
        covered();
    }

    @Override public void answered(DialogCard d, RowList.Row answer) {
        d.hide(this::covered);
        if ("get".equals(answer.tag)) tv.live.subs.fetch();
        if (mode != NONE) poke();
    }

    private void tuneDigits() {
        h.removeCallbacks(digitsDone);
        String d = digits;
        digits = "";
        panels.invalidate();
        covered();
        if (mode == NONE) Fade.show(panels, false, 110);
        if (d.isEmpty()) return;
        // Settings → Remote → The channel before: 0 on its own, if chosen.
        if (d.equals("0") && RemoteKeys.previous(tv) == RemoteKeys.PREV_ZERO) {
            act(RemoteKeys.PREVIOUS);
            return;
        }
        int n;
        try {
            n = Integer.parseInt(d);
        } catch (NumberFormatException e) {
            return;
        }
        Channel c = Library.get(tv).numbered(n);
        if (c != null) tune(c);
    }

    // ---- the remote ---------------------------------------------------------------------------------------------

    @Override boolean holds(int code) {
        if (cover.aligning()) return false;
        // A break intro on the screen: Back (and the rest) at once, never waited on as held.
        if (intros.active()) return false;
        if (mode != NONE && mode != BANNER || dialog.showing() || board.takesKeys() || !digits.isEmpty()) return false;
        switch (code) {
            // Up and Down change channel as they go down (the family: "almost instant"), so they aren't held keys: their
            // History and Search are the settings' pills (OK, Down; or MENU).
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_BACK:
                return true;
            default:
                return false;
        }
    }

    @Override boolean keyLong(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                openPreviewList();
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                setMode(DESC);
                return true;
            case KeyEvent.KEYCODE_BACK:
                tv.stopPlayback();
                return true;
            default:
                return false;
        }
    }

    @Override boolean key(int code, KeyEvent e) {
        // The logo cover being lined up has the remote (CoverHere).
        if (cover.aligning()) return cover.key(code, e);
        // A break intro on the screen ends at once, and the key does what it does (the volume's leave it be).
        if (intros.active() && !volumeKey(code)) intros.key(KeyEvent.keyCodeToString(code));
        if (dialog.showing()) return dialog.key(code);
        if (mode == BAR) {
            if (code == KeyEvent.KEYCODE_MENU || code == KeyEvent.KEYCODE_SETTINGS) {
                setMode(NONE);
                return true;
            }
            poke();
            return bar.key(code);
        }
        if (mode == LIST) return list.key(code);
        if (code == KeyEvent.KEYCODE_MENU || code == KeyEvent.KEYCODE_SETTINGS) {
            openBar(false);
            return true;
        }
        if (board.key(code)) return true;
        // Settings → Remote: the colour keys and the Last key.
        int keyAct = RemoteKeys.action(tv, code);
        if (keyAct != RemoteKeys.NOTHING && e.getRepeatCount() == 0) return act(keyAct);
        if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9) {
            digits += (char) ('0' + code - KeyEvent.KEYCODE_0);
            h.removeCallbacks(digitsDone);
            // No wait for a number that can't go on to another (no channel's number is longer and starts with it).
            if (digits.length() >= 4 || !Library.get(tv).numberGoesOn(digits, 4) && Library.get(tv).numbered(Integer.parseInt(digits)) != null) tuneDigits();
            else h.postDelayed(digitsDone, RemoteKeys.waitMs(tv));
            Fade.show(panels, true, 110);
            panels.invalidate();
            covered();
            return true;
        }
        boolean reversed = RemoteKeys.reversed(tv);
        switch (code) {
            case KeyEvent.KEYCODE_CHANNEL_UP:
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
                // TiviMate: the card for the next or previous channel, without changing channel.
                if (mode == BROWSE) browseStep(code == KeyEvent.KEYCODE_CHANNEL_UP ? -1 : 1);
                else peekStep(RemoteKeys.zapDir(code == KeyEvent.KEYCODE_CHANNEL_UP ? -1 : 1, reversed));
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN: {
                int dir = code == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1;
                // Held: the channels stepped at REPEAT_MS at most (the remote repeats faster), taken together as they go.
                if (e.getRepeatCount() > 0 && (mode == NONE || mode == BANNER) && e.getEventTime() - lastStepAt < REPEAT_MS) return true;
                lastStepAt = e.getEventTime();
                if (mode == OVERLAY) {
                    poke();
                    return recents.key(code);
                }
                if (mode == BROWSE) browseStep(dir);
                else if (mode == DESC) setMode(NONE);
                // Settings → Remote → Up and Down: change channel (as TiviMate), or the live screen's rows.
                else if (RemoteKeys.upDown(tv) == 1) tune(step(pendingTune != null ? pendingTune : tv.live.channel(), RemoteKeys.zapDir(dir, reversed)),
                        e.getRepeatCount() > 0);
                else openBrowse(dir);
                return true;
            }
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (mode == OVERLAY) {
                    poke();
                    return recents.key(code);
                }
                if (mode == BROWSE) browseAlong(1);
                else if (mode == DESC) setMode(NONE);
                else act(RemoteKeys.PREVIOUS);
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (mode == OVERLAY) {
                    poke();
                    return recents.key(code);
                }
                if (mode == BROWSE) browseAlong(-1);
                else if (mode == DESC) setMode(NONE);
                else openList();
                return true;
            case KeyEvent.KEYCODE_MEDIA_REWIND:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
                // Homefield's: the programme on now from its start, where the provider keeps it.
                if (e.getRepeatCount() == 0) {
                    Channel c = mode == BROWSE ? browseChannel() : tv.live.channel();
                    if (fromTheStart(c) != null) startOver(c);
                    else setMode(BANNER);
                }
                return true;
            case KeyEvent.KEYCODE_INFO:
                if (mode == BANNER && peek == null) setMode(NONE);
                else setMode(BANNER);
                return true;
            default:
                return false;
        }
    }

    @Override void ok() {
        if (cover.aligning()) {
            cover.ok();
            return;
        }
        // OK over a break intro: it ends, and that is all.
        if (intros.active()) {
            intros.key("OK");
            return;
        }
        if (dialog.showing()) {
            dialog.ok();
            return;
        }
        if (mode == BAR) {
            poke();
            bar.ok();
            return;
        }
        if (mode == LIST) {
            list.ok();
            return;
        }
        if (board.ok()) return;
        if (!digits.isEmpty()) {
            tuneDigits();
            return;
        }
        switch (mode) {
            case OVERLAY:
                recents.ok();
                return;
            case BROWSE:
                tune(browseChannel());
                return;
            case DESC:
                setMode(NONE);
                return;
            case BANNER:
                if (peek != null) {
                    // The channel shown on CH+ or CH−: changed to.
                    tune(peek);
                    return;
                }
                // fall through: as in plain playback
            default:
                if (tv.live.state() == LiveTv.FAILED) {
                    tv.live.tryAgain();
                    setMode(BANNER);
                    return;
                }
                // Settings → Remote → OK: the overlay (as TiviMate), the channel list, the guide or the bar.
                act(RemoteKeys.ok(tv));
        }
    }

    @Override void okLong() {
        if (cover.aligning()) {
            cover.done();
            return;
        }
        if (intros.active()) {
            intros.key("OK held");
            return;
        }
        if (dialog.showing() || mode == BAR || mode == LIST) return;
        // The scoreboard's menu, the editor or a move has the remote: held, OK does nothing more.
        if (board.takesKeys()) return;
        int a = RemoteKeys.okLong(tv);
        if (a == RemoteKeys.SCOREBOARD_MENU) {
            // As it comes: the scoreboard and logo menu, as the launcher's over TiviMate, only in plain full-screen
            // playback with nothing over the picture; with a panel up (the info card, the overlay, the rows, a number
            // typed) OK held is the player's settings (openBar, as MENU), as it was before.
            if (plain()) board.okLong();
            else openBar(false);
            return;
        }
        // Settings → Remote → OK held may give another: the player's settings (TiviMate's menu), the guide, a favourite.
        if (a == RemoteKeys.CHANNEL_MENU || a == RemoteKeys.PLAYER_MENU) openBar(false);
        else act(a);
    }

    /** Pure: the volume keys (and mute), which leave a break intro playing. */
    static boolean volumeKey(int code) {
        return code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_MUTE
                || code == KeyEvent.KEYCODE_MUTE;
    }

    /** What Settings → Remote gave a key or OK, on the channel playing; true when it did something. */
    private boolean act(int action) {
        Channel c = tv.live.channel();
        switch (action) {
            case RemoteKeys.GUIDE:
                setMode(NONE);
                tv.toGuide();
                return true;
            case RemoteKeys.LIST:
                openList();
                return true;
            case RemoteKeys.PREVIOUS: {
                // The channel watched last: Right, as TiviMate's ("Turn on most recent channel"): the one tuned to before
                // this one, however briefly (the recent channels' row counts one only after it has played a while).
                Channel was = Library.get(tv).before(c);
                if (was != null) tune(was);
                return true;
            }
            case RemoteKeys.FAVOURITE: {
                if (c == null) return true;
                boolean on = Library.get(tv).toggleFavourite(c);
                android.widget.Toast.makeText(tv, on ? ChannelEdits.name(c) + " added to your favourites" : ChannelEdits.name(c) + " taken off your favourites",
                        android.widget.Toast.LENGTH_SHORT).show();
                return true;
            }
            case RemoteKeys.PLAYER_MENU:
            case RemoteKeys.CHANNEL_MENU:
                openBar(false);
                return true;
            case RemoteKeys.SUBTITLES:
                pickerAlone = true;
                bar.openPicker(PlayerBar.CAPTIONS);
                setMode(BAR);
                return true;
            case RemoteKeys.START_OVER:
                if (fromTheStart(c) != null) startOver(c);
                else setMode(BANNER);
                return true;
            case RemoteKeys.SEARCH:
                setMode(NONE);
                tv.openSearch();
                return true;
            case RemoteKeys.SETTINGS:
                setMode(NONE);
                tv.openSettings();
                return true;
            case RemoteKeys.BANNER:
                openOverlay();
                return true;
            default:
                return false;
        }
    }

    @Override boolean back() {
        // A break intro on the screen: gone at once, the live picture back.
        if (intros.back()) return true;
        if (cover.back()) return true;
        if (dialog.showing()) {
            dialog.hide(this::covered);
            return true;
        }
        if (mode == BAR) {
            bar.back();
            return true;
        }
        if (mode == LIST) return list.back();
        if (board.back()) return true;
        if (!digits.isEmpty()) {
            digits = "";
            h.removeCallbacks(digitsDone);
            setMode(mode);
            return true;
        }
        if (mode == BANNER && !dropping && !Exec.inline) {
            // The information panel drops away.
            drop();
            return true;
        }
        if (mode != NONE) {
            setMode(NONE);
            return true;
        }
        // Opened by a link on a page (Home, Search, Sports, My list…): that page again, as it was left.
        if (tv.backToLink(this)) return true;
        // TiviMate: Back from the picture is the TV guide, this channel in its picture.
        tv.toGuide();
        return true;
    }

    // ---- what the bar, the recent channels and the list ask ---------------------------------------------------

    /** The bar's own: what its buttons do here. */
    private final PlayerBar.Host barHost = new PlayerBar.Host() {
        @Override public Channel channel() {
            return tv.live.channel();
        }

        @Override public void act(int item) {
            switch (item) {
                case PlayerBar.GUIDE:
                    // The tile that started the old row: the TV guide, this channel in its picture.
                    tv.toGuide();
                    break;
                case PlayerBar.SEARCH:
                    tv.openSearch();
                    break;
                case PlayerBar.CHANNELS:
                    openPreviewList();
                    break;
                case PlayerBar.HISTORY:
                    openHistory();
                    break;
                case PlayerBar.MOVIES:
                    Rail.go(tv, Rail.FILMS, -1);
                    break;
                case PlayerBar.SHOWS:
                    Rail.go(tv, Rail.SHOWS, -1);
                    break;
                case PlayerBar.RECORDINGS:
                    Rail.go(tv, Rail.RECORDINGS, -1);
                    break;
                case PlayerBar.MY_LIST:
                    Rail.go(tv, Rail.MY_LIST, -1);
                    break;
                case PlayerBar.SETTINGS:
                    tv.openSettings();
                    break;
                case PlayerBar.EXIT:
                    // TiviMate's Exit: out of the app (the picture stops as it goes).
                    tv.moveTaskToBack(true);
                    break;
                case PlayerBar.START_OVER:
                    startOver(tv.live.channel());
                    break;
                case PlayerBar.BROADCAST:
                    // Broadcast mode switched in Channel options: off, nothing more in this channel's breaks
                    if (!BoardPrefs.broadcastOn(tv)) intros.broadcastOff();
                    break;
                case PlayerBar.BOARD_MENU:
                    // the scoreboard and channel logo menu, as OK held opens it, once the bar has gone
                    h.post(() -> {
                        if (plain() && !intros.covering()) board.okLong();
                    });
                    break;
                default:
                    break;
            }
        }

        @Override public boolean canStartOver() {
            return fromTheStart(tv.live.channel()) != null;
        }

        @Override public boolean barUp(float x) {
            // Up from the first row: back to the recent channels, the remote on the second row's card nearest.
            if (pickerAlone || recents.count() == 0) return false;
            recents.focusNear(x);
            setMode(OVERLAY);
            return true;
        }

        @Override public boolean recentsAbove() {
            return recents.count() > 0;
        }

        @Override public boolean underCard() {
            return true;
        }

        @Override public void closed() {
            if (mode == BAR) setMode(NONE);
        }
    };

    /** The overlay's recent channels: OK watches one; Down past them, the settings. */
    private final RecentGrid.Host recentsHost = new RecentGrid.Host() {
        @Override public void tune(Channel c) {
            LiveScreen.this.tune(c);
        }

        @Override public boolean edge(int dir, float x) {
            // Down: the settings in the channels' place, the card staying; Up: nothing above but the card.
            if (dir == Ui.DOWN) toSettings(x);
            return true;
        }
    };

    /** The channel list over the picture. */
    private final ChannelList.Host listHost = new ChannelList.Host() {
        @Override public void tune(Channel c) {
            // It plays and the list stays (TiviMate's "Stay on list when switching channels").
            PinScreen.forChannel(tv, c, () -> {
                tv.live.play(c);
                list.refresh();
            });
        }

        @Override public void full() {
            setMode(NONE);
        }

        @Override public void closed() {
            setMode(NONE);
        }

        @Override public void poke() {
            LiveScreen.this.poke();
        }
    };

    /** The chips as drawn: asked of the player at most twice a second (a frame of the card moving makes nothing). */
    private List<String> chipsKept;
    private long chipsAt = Long.MIN_VALUE;
    private Channel chipsFor;

    private List<String> keptChips() {
        return keptChips(tv.live.channel());
    }

    /** Channel ch's boxes (the one playing's real ones, or remembered, or its name's: ChannelMarks), as the guide's. */
    private List<String> keptChips(Channel ch) {
        long now = android.os.SystemClock.uptimeMillis();
        if (chipsKept == null || ch != chipsFor || now - chipsAt >= 500 || Exec.inline) {
            chipsKept = ChannelMarks.of(tv, tv.live, ch);
            chipsAt = now;
            chipsFor = ch;
        }
        return chipsKept;
    }

    /**
     * The info card's badge row for the channel playing (mock-up Q1), as the guide's (ChannelMarks): what really plays,
     * from its selected tracks (TrackFormats.badges: UHD · HDR10 · 50 FPS · DD+ · 5.1 · AD · S); before they are known,
     * what it played as last time, or what its name says. Never the player's last sound format (the channel before's).
     */
    static List<String> chips(LiveTv live) {
        return ChannelMarks.of(live.context(), live, live.channel());
    }

    // ---- the cards: at the foot, the overlay's, the description, the number typed ---------------------------------

    private final class Panels extends View {
        private final InfoCard card;
        private final Frost frost = new Frost(Look07.MAT_DARK), box = new Frost(Look07.MAT_DARK);
        private final TextPaint titleP = Type.paint(36f, Type.BOLD, Look07.L1), lineP = Type.clock(20f, Type.MEDIUM, Look07.L2);
        private final TextPaint descP = Type.paint(Type.BODY, Type.REGULAR, Look07.L2), nameP = Type.paint(19f, Type.SEMIBOLD, Look07.L2);
        private final TextPaint typedP = Type.paint(22f, Type.SEMIBOLD, Look07.L2), typedNumP = Type.clock(30f, Type.BOLD, Look07.L1);
        private final RectF r = new RectF();
        private final Paint scrim = new Paint();
        private float scrimFor = -1f;
        private String descKey = "";
        private StaticLayout descTitle, descText;

        Panels(Context c) {
            super(c);
            card = new InfoCard(this);
        }

        @Override protected void onDraw(Canvas c) {
            Channel playing = tv.live.channel();
            long now = System.currentTimeMillis();
            boolean moving = false;
            if (mode == BANNER) {
                // The information panel alone, for the channel shown (CH+ and CH−: another one): no Change channel panel
                // beside it and no box saying which channel is playing (3.6: the family's "get rid of the right next
                // channel panel"; and no channel numbers).
                Channel ch = peek != null ? peek : playing;
                // Its pop: risen from below the foot, a little smaller, as it comes; dropping away as it goes.
                boolean popping = pop.step();
                float k = pop.value();
                if (dropping && !popping && k <= 0.02f) post(() -> {
                    if (dropping && mode == BANNER) setMode(NONE);
                });
                int saved = c.save();
                if (k < 0.999f || k > 1.001f) {
                    float sc = POP_SCALE + (1f - POP_SCALE) * Math.min(1f, k);
                    c.translate(0f, Ui.f(POP_RISE) * (1f - k));
                    c.scale(sc, sc, getWidth() / 2f, Ui.f(1080f));
                }
                moving = card.draw(c, InfoCard.FOOT_Y, ch, now, false, keptChips(ch));
                c.restoreToCount(saved);
                moving |= popping;
                // No key hints over the card (the family: "I don't want the overlay, channel list, options buttons"):
                // OK, Left and MENU still do what they did.
            } else if (mode == OVERLAY || mode == BAR && !pickerAlone) {
                // The OK overlay: the scrim rising from the middle, the card low over the recent channels or the
                // settings (risen from the foot when it was there), its progress bar its own (no seek line).
                int hh = getHeight();
                if (scrimFor != hh) {
                    scrim.setShader(PlayerBar.scrim(hh));
                    scrimFor = hh;
                }
                c.drawRect(0, Ui.f(PlayerBar.SCRIM_TOP), getWidth(), hh, scrim);
                moving = rise.step();
                moving |= card.draw(c, rise.value(), playing, now, false, keptChips());
            } else if (mode == DESC && playing != null) {
                drawDescription(c, playing, now);
            }
            if (!digits.isEmpty()) drawDigits(c);
            if (moving) postInvalidateOnAnimation();
        }

        /** Right held: the programme's card at the top right (frosted, rounded 40), its whole description. */
        private void drawDescription(Canvas c, Channel ch, long now) {
            Guide.Schedule s = Library.get(getContext()).schedule(ch.key);
            int i = s == null ? -1 : s.at(now);
            String title = i >= 0 ? s.title[i] : ChannelEdits.name(ch), desc = i >= 0 ? s.desc[i] : "";
            String k = ch.key + "|" + (i >= 0 ? s.start[i] : 0);
            float x0 = 1152f, y0 = 48f, x1 = 1872f, inner = x1 - x0 - 68f;
            if (!k.equals(descKey)) {
                descKey = k;
                descTitle = InfoCard.lines(title, titleP, Ui.px(inner), 2, 1.08f / 1.21f);
                descText = desc.isEmpty() ? null : InfoCard.lines(desc, descP, Ui.px(inner), 8, 1.42f / 1.21f);
            }
            float th = descTitle.getHeight() / Ui.s, dh = descText == null ? 0f : descText.getHeight() / Ui.s + 16f;
            float hgt = 34f + th + 18f + (i >= 0 ? 40f : 0f) + dh + 34f;
            r.set(Ui.f(x0), Ui.f(y0), Ui.f(x1), Ui.f(y0 + hgt));
            frost.draw(c, r, Ui.f(Look07.R_MENU), 1f);
            float tx = Ui.f(x0 + 34f), y = y0 + 34f;
            Ui.draw(c, descTitle, tx, Ui.f(y));
            y += th + 18f;
            if (i >= 0) {
                String sp = Words.span(s.start[i], s.stop[i]);
                float cy = Ui.f(y + 14f), base = Type.centred(lineP, cy);
                OkKey.text(c, sp, tx, base, lineP);
                float bx = tx + lineP.measureText(sp) + Ui.f(16f);
                if (s.start[i] <= now && now < s.stop[i]) {
                    Pills.progress(c, bx, cy, Ui.f(150f), LiveText.progress(now, s.start[i], s.stop[i]));
                    OkKey.text(c, GuideGrid.leftWords((int) Math.max(1L, (s.stop[i] - now + 59_999L) / 60_000L)), bx + Ui.f(166f), base, lineP);
                }
                y += 40f + 16f;
            }
            if (descText != null) Ui.draw(c, descText, tx, Ui.f(y));
        }

        /** The number being typed in the box at the top right ("Channel 10-"), and the channel it is so far under it. */
        private void drawDigits(Canvas c) {
            String d = digits.length() >= 3 ? digits : (digits + "---").substring(0, 3);
            typedBox(c, "Channel", d);
            int n;
            try {
                n = Integer.parseInt(digits);
            } catch (NumberFormatException e) {
                return;
            }
            Channel ch = Library.get(getContext()).numbered(n);
            if (ch == null) return;
            String name = Ui.fit(ChannelEdits.name(ch), nameP, Ui.f(320f));
            OkKey.text(c, name, Ui.f(1920f - TYPED_RIGHT - 4f) - nameP.measureText(name), Ui.f(148f), nameP);
        }

        /** The frosted box at the top right while a number is typed: "Channel" and the digits so far ("10-"). */
        private void typedBox(Canvas c, String label, String number) {
            float lw = typedP.measureText(label), nw = typedNumP.measureText(number);
            float w = Ui.f(22f) + lw + Ui.f(12f) + nw + Ui.f(22f), right = Ui.f(1920f - TYPED_RIGHT), top = Ui.f(54f), h = Ui.f(64f);
            r.set(right - w, top, right, top + h);
            box.draw(c, r, Ui.f(18f), 1f);
            OkKey.text(c, label, r.left + Ui.f(22f), Type.centred(typedP, r.centerY()), typedP);
            OkKey.text(c, number, r.left + Ui.f(22f) + lw + Ui.f(12f), Type.centred(typedNumP, r.centerY()), typedNumP);
        }
    }

    /** The typed number's box: its right edge's margin (design px). */
    static final float TYPED_RIGHT = 70f;

    // ---- the live screen's rows (Settings → Remote → Up and Down: the rows, as Homefield TV came) ------------------------

    /**
     * The playlist's groups as rows: in the family's order and names, hidden ones left out (Settings → Categories). Each
     * group's channels as the library made them, so this goes through the groups, never through every channel.
     */
    private void buildRows() {
        groups.clear();
        rowOf.clear();
        Library lib = Library.get(tv);
        for (String g : com.gathin.homefieldtv.prefs.Categories.arranged(tv, lib.rowGroups())) {
            rowOf.put(g, groups.size());
            groups.add(new Row(com.gathin.homefieldtv.prefs.Categories.label(tv, g), lib.group(g).channels));
        }
    }

    /** The remote on a channel's place in the rows (its group's row, its place in it), found at once. */
    private void find(Channel c) {
        row = 0;
        col = 0;
        if (c == null) return;
        Integer r = rowOf.get(c.group);
        int k = r == null ? -1 : Library.get(tv).group(c.group).indexOf(c);
        if (k < 0 || r >= groups.size() || k >= groups.get(r).channels.size()) return;
        if (!groups.get(r).channels.get(k).key.equals(c.key)) return;
        row = r;
        col = k;
    }

    private Channel browseChannel() {
        if (row < 0 || row >= groups.size()) return null;
        List<Channel> l = groups.get(row).channels;
        return col >= 0 && col < l.size() ? l.get(col) : null;
    }

    /** Up or Down while watching (Settings → Remote): the live screen, on the channel before or after the one playing. */
    private void openBrowse(int dir) {
        buildRows();
        if (groups.isEmpty()) return;
        find(tv.live.channel());
        rows.moved(-1, 0);
        setMode(BROWSE);
        browseStep(dir);
    }

    /** To the channel before or after, on into the row before or after at either end. */
    private void browseStep(int dir) {
        if (groups.isEmpty()) return;
        int r = row, k = col + dir;
        if (k < 0) {
            r = (r - 1 + groups.size()) % groups.size();
            k = groups.get(r).channels.size() - 1;
        } else if (k >= groups.get(r).channels.size()) {
            r = (r + 1) % groups.size();
            k = 0;
        }
        moveTo(r, k, r == row ? 0 : dir);
    }

    /** Along the row, stopping at its ends. */
    private void browseAlong(int dir) {
        if (groups.isEmpty()) return;
        int k = col + dir;
        if (k < 0 || k >= groups.get(row).channels.size()) {
            poke();
            return;
        }
        moveTo(row, k, 0);
    }

    private void moveTo(int r, int k, int rowDir) {
        int was = row;
        row = r;
        col = k;
        rows.moved(was, rowDir);
        Channel c = browseChannel();
        info.show(c);
        Guide.Schedule s = c == null ? null : Library.get(tv).schedule(c.key);
        browseBack.set(ProgrammePictures.peek(c, s, s == null ? -1 : s.at(System.currentTimeMillis())));
        h.removeCallbacks(askPicture);
        if (Exec.inline) askPicture();
        else h.postDelayed(askPicture, ProgrammePictures.REST_MS);
        poke();
    }

    private void askPicture() {
        if (mode != BROWSE) return;
        Channel c = browseChannel();
        Guide.Schedule s = c == null ? null : Library.get(tv).schedule(c.key);
        String url = ProgrammePictures.get(tv, c, s, s == null ? -1 : s.at(System.currentTimeMillis()), this::pictureCame);
        if (url != null) browseBack.set(url);
    }

    private void pictureCame() {
        if (mode != BROWSE) return;
        Channel c = browseChannel();
        Guide.Schedule s = c == null ? null : Library.get(tv).schedule(c.key);
        String url = ProgrammePictures.peek(c, s, s == null ? -1 : s.at(System.currentTimeMillis()));
        if (url != null) browseBack.set(url);
    }

    /** Along the top what's on after, then the channel's logo, the programme's title, the channel, times and story. */
    private final class BrowseInfo extends View {
        private Channel ch;
        private final Paint bmp = new Paint(Paint.FILTER_BITMAP_FLAG), sep = new Paint();
        private final TextPaint atP = Type.paint(Type.CHIP, Type.MEDIUM, Palette.TEXT2), laterP = Type.paint(Type.CHIP, Type.REGULAR, Palette.TEXT2);
        private final TextPaint titleP = Type.paint(56f, Type.MEDIUM, Palette.TEXT1), chanP = Type.paint(Type.SMALL, Type.REGULAR, Palette.TEXT2);
        private final TextPaint timeP = Type.paint(Type.SMALL, Type.REGULAR, Palette.TEXT2), descP = Type.paint(26f, Type.REGULAR, Palette.TEXT2);
        private final TextPaint logoName = Type.paint(34f, Type.BOLD, Palette.TEXT1);
        private String descKey = "";
        private StaticLayout descL;
        private final Runnable redraw = this::invalidate;
        private final RectF r = new RectF();

        BrowseInfo(Context c) {
            super(c);
        }

        void show(Channel c) {
            boolean other = c == null ? ch != null : ch == null || !c.key.equals(ch.key);
            ch = c;
            if (other && c != null) Fade.in(this);
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            if (ch == null) return;
            Library lib = Library.get(tv);
            long now = System.currentTimeMillis();
            Guide.Schedule s = lib.schedule(ch.key);
            int i = s == null ? -1 : s.at(now);
            float x0 = Ui.f(96), right = getWidth() - Ui.f(96);
            sep.setColor(Palette.DIVIDER);
            int from = s == null ? -1 : i >= 0 ? i + 1 : s.after(now);
            float x = x0, y = Ui.f(64);
            for (int k = from; s != null && k >= 0 && k < s.start.length && k < from + 6; k++) {
                String at = LiveText.hm(s.start[k]);
                float aw = atP.measureText(at);
                if (x + aw + Ui.f(140) > right) break;
                OkKey.text(c, at, x, y, atP);
                x += aw + Ui.f(12);
                String t = Ui.fit(s.title[k], laterP, Math.min(Ui.f(330), right - x));
                OkKey.text(c, t, x, y, laterP);
                x += laterP.measureText(t) + Ui.f(22);
                c.drawRect(x, y - Ui.f(18), x + Math.max(1f, Ui.f(2f)), y + Ui.f(4), sep);
                x += Ui.f(22);
            }
            r.set(x0, Ui.f(100), x0 + Ui.f(124), Ui.f(172));
            if (!Logos.draw(c, ch, r, redraw)) OkKey.text(c, Ui.fit(ChannelEdits.name(ch), logoName, Ui.f(600)), x0 + Ui.f(140), Ui.f(150), logoName);
            String title = i >= 0 ? s.title[i] : ChannelEdits.name(ch);
            OkKey.text(c, Ui.fit(title, titleP, Ui.f(1400)), x0, Ui.f(250), titleP);
            String chan = lib.number(ch) + "  " + ChannelEdits.name(ch) + (ch.group.isEmpty() ? "" : "  ·  " + ch.group);
            OkKey.text(c, Ui.fit(chan, chanP, Ui.f(1400)), x0, Ui.f(294), chanP);
            if (i >= 0) {
                String t = LiveText.span(s.start[i], s.stop[i]) + "  ·  " + InfoCard.minutes(Math.max(0, s.stop[i] - now));
                OkKey.text(c, t, x0, Ui.f(334), timeP);
                float bx = x0 + timeP.measureText(t) + Ui.f(20);
                Bars.thin(c, bx, Ui.f(326), Ui.f(120), Ui.f(6), LiveText.progress(now, s.start[i], s.stop[i]));
                if (!s.desc[i].isEmpty()) {
                    String key = ch.key + "|" + s.start[i];
                    if (!key.equals(descKey) || descL == null) {
                        descL = Ui.layout(s.desc[i], descP, Ui.px(1000), 3);
                        descKey = key;
                    }
                    Ui.draw(c, descL, x0, Ui.f(358));
                }
            } else {
                OkKey.text(c, s == null ? "No programme information" : "Nothing in the guide now", x0, Ui.f(334), timeP);
            }
        }
    }

    /** The category's row of channels, its name over it, and the next category's row below. */
    private final class BrowseRows extends View {
        private static final float X0 = 96f, TILE_W = 320f, TILE_H = 180f, GAP_X = 24f, HEAD_Y = 610f, PITCH = 300f;
        private final Lift lift = new Lift();
        private float scroll, scrollTo, shift, leftScroll;
        private int first, leftRow = -1;
        private boolean settled;
        private long last;
        private final Paint bmp = new Paint(Paint.FILTER_BITMAP_FLAG), tileBack = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint headP = Type.paint(26f, Type.MEDIUM, Palette.TEXT1), headNext = Type.paint(Type.SMALL, Type.MEDIUM, Palette.TEXT2);
        private final TextPaint nameP = Type.paint(20f, Type.REGULAR, Palette.TEXT2), nameOn = Type.paint(20f, Type.MEDIUM, Palette.TEXT1);
        private final TextPaint tTitle = Type.paint(Type.CHIP, Type.MEDIUM, Palette.TEXT1), tDesc = Type.paint(18f, Type.REGULAR, Palette.TEXT2);
        private final TextPaint logoName = Type.paint(26f, Type.BOLD, Palette.TEXT1);
        private final RectF r = new RectF();
        private final Runnable redraw = this::invalidate;
        private final Runnable rest = () -> {
            settled = true;
            invalidate();
        };

        BrowseRows(Context c) {
            super(c);
            ring.setStyle(Paint.Style.STROKE);
        }

        /** The remote moved (from row was; rowDir +1 down into the next row, -1 up, 0 along the same one). */
        void moved(int was, int rowDir) {
            int n = Math.max(1, (int) ((1920f - X0 - 40f + GAP_X) / (TILE_W + GAP_X)));
            int size = row < groups.size() ? groups.get(row).channels.size() : 0;
            if (rowDir != 0 || was < 0) {
                leftRow = was;
                leftScroll = scroll;
                first = 0;
            }
            if (col < first + 1) first = Math.max(0, col - 1);
            if (col > first + n - 2) first = col - n + 2;
            first = Math.max(0, Math.min(first, Math.max(0, size - n)));
            scrollTo = first * (TILE_W + GAP_X);
            if (rowDir != 0 || was < 0 || Exec.inline) scroll = scrollTo;
            shift = rowDir != 0 && !Exec.inline ? rowDir * PITCH : 0f;
            settled = Exec.inline;
            removeCallbacks(rest);
            if (!Exec.inline) postDelayed(rest, ProgrammePictures.REST_MS);
            invalidate();
        }

        @Override protected void onDetachedFromWindow() {
            removeCallbacks(rest);
            super.onDetachedFromWindow();
        }

        @Override protected void onDraw(Canvas c) {
            if (groups.isEmpty()) return;
            long t = SystemClock.uptimeMillis();
            float dt = last == 0 ? 16f : Math.min(48f, t - last);
            last = t;
            float k = Exec.inline ? 1f : 1f - (float) Math.exp(-dt / 70.0);
            boolean moving = false;
            if (Math.abs(scrollTo - scroll) > 0.5f) {
                scroll += (scrollTo - scroll) * k;
                moving = true;
            } else {
                scroll = scrollTo;
            }
            if (Math.abs(shift) > 0.5f) {
                shift -= shift * k;
                moving = true;
            } else {
                shift = 0f;
            }
            moving |= lift.step(browseChannel());
            if (!moving) last = 0;
            Library lib = Library.get(tv);
            long now = System.currentTimeMillis();
            c.save();
            c.clipRect(0, Ui.f(HEAD_Y - 46), getWidth(), getHeight());
            for (int d = -1; d <= 1; d++) {
                int idx = row + d;
                if (idx < 0 || idx >= groups.size()) continue;
                float y = HEAD_Y + d * PITCH + shift;
                if (y > 1080f + 40f || y + PITCH < HEAD_Y - 46f) continue;
                float sc = d == 0 ? scroll : idx == leftRow ? leftScroll : 0f;
                drawRow(c, groups.get(idx), y, sc, d == 0, now, lib);
            }
            c.restore();
            if (moving) postInvalidateOnAnimation();
        }

        private void drawRow(Canvas c, Row g, float y, float sc, boolean mine, long now, Library lib) {
            TextPaint hp = mine ? headP : headNext;
            OkKey.text(c, Ui.fit(g.name, hp, Ui.f(1500)), Ui.f(X0), Ui.f(y), hp);
            float pitch = TILE_W + GAP_X;
            int from = Math.max(0, (int) Math.floor(sc / pitch));
            for (int k = from; k < g.channels.size(); k++) {
                float x = X0 + k * pitch - sc;
                if (x > 1920f) break;
                drawTile(c, g.channels.get(k), Ui.f(x), Ui.f(y + 22f), mine, now, lib);
            }
        }

        /** A channel's tile: its logo over a picture of what's on, the title, a line of what it's about, how far through. */
        private void drawTile(Canvas c, Channel ch, float x, float y, boolean mine, long now, Library lib) {
            float w = Ui.f(TILE_W), hgt = Ui.f(TILE_H), l = lift.of(ch);
            Guide.Schedule s = lib.schedule(ch.key);
            int i = s == null ? -1 : s.at(now);
            String url = i < 0 ? "" : mine && settled ? ProgrammePictures.get(getContext(), ch, s, i, redraw) : ProgrammePictures.peek(ch, s, i);
            // Settings → Appearance → Channel tiles: Channel logos leaves the programme's picture out.
            Bitmap pic = url == null || url.isEmpty() || com.gathin.homefieldtv.prefs.Look.logos ? null
                    : Pics.get(url, Ui.px(TILE_W), Ui.px(TILE_H), Pics.CARD, redraw);
            c.save();
            if (l > 0f) {
                float k = 1f + (LIFT - 1f) * l;
                c.scale(k, k, x + w / 2f, y + hgt / 2f);
            }
            if (pic != null) {
                c.drawBitmap(pic, x, y, bmp);
                r.set(x + Ui.f(16), y + Ui.f(14), x + Ui.f(94), y + Ui.f(60));
                Logos.draw(c, ch, r, redraw);
            } else {
                r.set(x, y, x + w, y + hgt);
                tileBack.setColor(Palette.PANEL);
                c.drawRoundRect(r, Ui.f(12), Ui.f(12), tileBack);
                r.set(x + w / 2f - Ui.f(60), y + Ui.f(23), x + w / 2f + Ui.f(60), y + Ui.f(93));
                if (!Logos.draw(c, ch, r, redraw)) {
                    String nm = Ui.fit(ChannelEdits.name(ch), logoName, w - Ui.f(32));
                    OkKey.text(c, nm, x + (w - logoName.measureText(nm)) / 2f, y + Ui.f(66), logoName);
                }
            }
            r.set(x, y, x + w, y + hgt);
            float room = w - Ui.f(32);
            String title = i >= 0 ? s.title[i] : ChannelEdits.name(ch);
            OkKey.text(c, Ui.fit(title, tTitle, room), x + Ui.f(16), y + hgt - Ui.f(46), tTitle);
            String about = i < 0 ? "No programme information" : s.desc[i].isEmpty() ? LiveText.span(s.start[i], s.stop[i]) : s.desc[i];
            OkKey.text(c, Ui.fit(about, tDesc, room), x + Ui.f(16), y + hgt - Ui.f(22), tDesc);
            if (i >= 0 && com.gathin.homefieldtv.prefs.Look.progress) {
                Bars.thin(c, x + Ui.f(16), y + hgt - Ui.f(9), room, Ui.f(4), LiveText.progress(now, s.start[i], s.stop[i]));
            }
            if (l > 0f) {
                // The remote's tile: its edge in the light accent, as the player's tiles.
                ring.setColor(Palette.alpha(Palette.ACCENT_LIGHT, Math.round(0xFF * l)));
                ring.setStrokeWidth(Math.max(1f, Ui.f(2f)));
                c.drawRoundRect(r, Ui.f(12), Ui.f(12), ring);
            }
            c.restore();
            TextPaint np = l > 0.5f ? nameOn : nameP;
            String nm = Ui.fit((com.gathin.homefieldtv.prefs.Look.numbers ? lib.number(ch) + "  " : "") + ChannelEdits.name(ch), np, w);
            OkKey.text(c, nm, x, y + hgt + Ui.f(32) + (LIFT - 1f) * hgt / 2f * l, np);
        }
    }
}
