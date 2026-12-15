package com.gathin.homefieldtv;

import com.gathin.broadcast.OkKey;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.KeyEvent;

import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.Exec;

import java.util.ArrayList;
import java.util.List;

/**
 * The tabs under the Glass player's bar and the frosted card each one raises along the foot of the picture (the
 * family's second picture: "if I want to see info it should look like the second picture, with other sections next to
 * it that show more episodes etc and more like this"), the film playing on behind it:
 *
 * <pre>
 *   Info             the title's picture at the left; its name (an episode's line under it), three lines of its story
 *                    with MORE when there is more (OK: the whole of it, with the cast, the director and what really
 *                    plays), the line of its kind, length, age and rating, then the marks of what really plays
 *                    (FormatMarks, the live card's badge row) and where it plays from; at the right ▶ From Beginning
 *                    and View Details (the title's own page)
 *   Episodes         a series only: its seasons as pills, then the season's episodes as pictures in a row, the one
 *                    playing marked, how far each was watched along its foot; OK plays one
 *   More Like This   the posters the title's page has under it (TitleScreen.likeThis); OK opens one's page
 *   Chapters         only where the file has chapters, or where its recap, intro or credits are really known (never
 *                    for a guess): their pictures in a row with their times; OK goes there
 * </pre>
 *
 * Down from the bar goes to the tabs and raises the card of the first; Left and Right go along the tabs (the card
 * follows), Down goes into the card, Up comes back out, and Back goes back a step: out of the card, then down off the
 * tabs (the card lowered), then the overlay. Every card is the same height. What it shows is made when it is raised or
 * what it shows changes, never while drawing; the rows glide (Glide).
 */
final class VodTabs {
    static final int INFO = 0, EPISODES = 1, MORE = 2, CHAPTERS = 3;
    static final String[] NAMES = {"Info", "Episodes", "More Like This", "Chapters"};
    /** The card (design px): its sides, top and height, corner; the tabs' baseline over it and under the bar. */
    static final float X0 = 96f, X1 = 1824f, CARD_TOP = 664f, CARD_H = 360f, CARD_R = 30f, PAD = 28f, TABS_UP = 626f,
            TABS_DOWN = 1010f, TAB_H = 50f, TAB_PAD = 22f, TAB_GAP = 14f;
    /** Info's picture, its buttons. */
    static final float ART_W = 480f, ART_H = 270f, BTN_W = 384f, BTN_H = 72f, BTN_GAP = 16f;
    /** Episodes' and chapters' pictures and their step; More Like This's posters. */
    static final float EP_W = 352f, EP_H = 198f, EP_STEP = 376f, POSTER_W = 172f, POSTER_H = 258f, POSTER_STEP = 196f;
    /** Info's items: MORE, From Beginning, View Details. */
    static final int I_MORE = 0, I_BEGIN = 1, I_DETAILS = 2;
    static final long RISE_MS = 260;

    private final VodActivity a;
    private final Runnable redraw;
    private final List<Integer> tabs = new ArrayList<>();
    private int tab;
    private boolean raised, onTabs = true;
    private long risenAt;
    // Info.
    private int info = I_BEGIN;
    private boolean about, moreShown;
    private String nameW = "", lineW = "", metaW = "", sideW = "";
    private StaticLayout story, full, side;
    private String artUrl = "";
    // Episodes.
    private final List<Catalog.Season> seasons = new ArrayList<>();
    private int season, episodeAt;
    private boolean onSeasons;
    private String[] epName = new String[0], epSub = new String[0];
    // More Like This.
    private final List<Catalog.Title> like = new ArrayList<>();
    private String[] likeName = new String[0], likeYear = new String[0];
    private int likeAt;
    // Chapters.
    private final List<VodActivity.Chapter> chapters = new ArrayList<>();
    private String[] chName = new String[0], chTime = new String[0];
    private int chapterAt;
    private final Glide row = new Glide(VodActivity.ROW_GLIDE_MS);

    private final TextPaint tabP = Type.paint(27f, Type.SEMIBOLD, VodGlass.INK_DIM), tabOnP = Type.paint(27f, Type.SEMIBOLD, Look07.INK);
    private final TextPaint nameP = Type.paint(36f, Type.BOLD, 0xFFFFFFFF), lineP = Type.paint(22f, Type.SEMIBOLD, 0xE6FFFFFF);
    private final TextPaint storyP = Type.paint(22f, Type.REGULAR, 0xDEFFFFFF), moreP = Type.paint(19f, Type.EXTRABOLD, 0xFFFFFFFF);
    private final TextPaint metaP = Type.paint(21f, Type.MEDIUM, 0xD9FFFFFF), countP = Type.paint(19f, Type.MEDIUM, 0xC7FFFFFF);
    private final TextPaint btnP = Type.paint(25f, Type.SEMIBOLD, 0xFFFFFFFF), pillP = Type.paint(21f, Type.SEMIBOLD, 0xFFFFFFFF);
    private final TextPaint tileP = Type.paint(22f, Type.SEMIBOLD, 0xFFFFFFFF), tileSub = Type.paint(18f, Type.MEDIUM, 0xC7FFFFFF);
    private final TextPaint sideP = Type.paint(19f, Type.REGULAR, 0xDEFFFFFF);
    private final TextPaint badgeP = Type.paint(16f, Type.BOLD, Look07.INK);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG), dim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final FormatMarks.Style marks = new FormatMarks.Style(28f, 0xFFFFFFFF, 0x99FFFFFF);
    private final SourcePicker.Mark mark = new SourcePicker.Mark();
    private final Shaders pics = new Shaders();
    private final RectF r = new RectF(), card = new RectF();

    VodTabs(VodActivity a, Runnable redraw) {
        this.a = a;
        this.redraw = redraw;
        ring.setStyle(Paint.Style.STROKE);
        moreP.setLetterSpacing(0.06f);
        dim.setColor(0x73000000);
        Shadows.prepare(Look07.SH_PANEL, CARD_R);
    }

    // ---- state ------------------------------------------------------------------------------------------------------

    /** The tabs this title has (Info, Episodes for a series, More Like This with titles, Chapters with chapters). */
    List<Integer> tabs() {
        tabs.clear();
        if (a.title() == null) return tabs;
        tabs.add(INFO);
        Catalog.Details d = a.details();
        if (a.isEpisode() && d != null && !d.seasons.isEmpty()) tabs.add(EPISODES);
        if (!a.likeThis().isEmpty()) tabs.add(MORE);
        if (!a.chapters().isEmpty()) tabs.add(CHAPTERS);
        return tabs;
    }

    boolean raised() {
        return raised;
    }

    boolean onTabs() {
        return onTabs;
    }

    /** The tab whose card shows (INFO, EPISODES, MORE, CHAPTERS), or -1. */
    int shown() {
        return tab >= 0 && tab < tabs.size() ? tabs.get(tab) : -1;
    }

    /** Tests: Info's item the remote is on (I_MORE, I_BEGIN, I_DETAILS), and whether its whole story shows. */
    int infoItem() {
        return info;
    }

    boolean about() {
        return about;
    }

    boolean moreShown() {
        return moreShown;
    }

    int season() {
        return season;
    }

    boolean onSeasons() {
        return onSeasons;
    }

    int episodeAt() {
        return episodeAt;
    }

    int likeAt() {
        return likeAt;
    }

    int chapterAt() {
        return chapterAt;
    }

    List<Catalog.Title> like() {
        return like;
    }

    /** The card of this tab raised, the remote on the tabs (or in the card, inside). */
    boolean raise(int kind, boolean inside) {
        tabs();
        int at = tabs.indexOf(kind);
        if (at < 0) return false;
        if (!raised) risenAt = SystemClock.uptimeMillis();
        raised = true;
        tab = at;
        onTabs = !inside;
        a.glass().snap(a.surface(), redraw);
        prepare();
        return true;
    }

    /** Lowered: the tabs back under the bar. */
    void lower() {
        raised = false;
        onTabs = true;
        about = false;
    }

    /** What the card shows made again (its details came, the episode changed, its tracks are known). */
    void refresh() {
        if (!raised) return;
        int kind = shown();
        tabs();
        int at = tabs.indexOf(kind);
        tab = Math.max(0, at);
        // Info made again in place (its whole story kept open); another card only when its tab went.
        if (at >= 0 && kind != INFO) return;
        boolean was = about;
        prepare();
        if (was && shown() == INFO) {
            about = true;
            prepareAbout();
        }
    }

    private float rise() {
        if (!raised) return 0f;
        if (Exec.inline) return 1f;
        float t = Math.min(1f, (SystemClock.uptimeMillis() - risenAt) / (float) RISE_MS);
        return 1f - (1f - t) * (1f - t) * (1f - t);
    }

    /** Still rising (draw again next frame). */
    boolean moving() {
        return raised && rise() < 1f || row.moving();
    }

    // ---- what it shows -----------------------------------------------------------------------------------------------

    private void prepare() {
        about = false;
        int kind = shown();
        if (kind == INFO) prepareInfo();
        else if (kind == EPISODES) prepareEpisodes();
        else if (kind == MORE) prepareLike();
        else if (kind == CHAPTERS) prepareChapters();
        row.jump(target());
    }

    private void prepareInfo() {
        Catalog.Title t = a.title();
        Catalog.Details d = a.details();
        Catalog.Episode e = a.episode();
        if (t == null) return;
        float textW = Ui.f(textRight() - textLeft());
        nameW = Ui.fit(t.name, nameP, textW);
        lineW = e == null ? "" : Ui.fit("S" + e.season + " E" + e.number + (e.title.isEmpty() ? "" : "  ·  " + e.title), lineP, textW);
        String plot = e != null && !e.plot.isEmpty() ? e.plot : d != null && !d.plot.isEmpty() ? d.plot : t.plot;
        int lines = e == null ? 3 : 2;
        story = Ui.layout(plot == null ? "" : plot, storyP, Math.round(textW - moreP.measureText("MORE") - Ui.f(18f)), lines);
        sideW = sideWords(t, d);
        // MORE: when the story runs on, or there is more to read beside it (the cast, the director, what really plays).
        moreShown = story.getLineCount() > 0 && story.getEllipsisCount(story.getLineCount() - 1) > 0 || !sideW.isEmpty();
        metaW = Ui.fit(meta(t, d, e), metaP, textW);
        String still = e != null && !e.still.isEmpty() ? e.still : "";
        artUrl = !still.isEmpty() ? still : d != null && !d.backdrop.isEmpty() ? d.backdrop : !t.backdrop.isEmpty() ? t.backdrop : t.poster;
        if (info == I_MORE && !moreShown) info = I_BEGIN;
    }

    /** Pure: Info's line: "Drama  ·  2h 5m  ·  15  ·  ★ 7.8  ·  2024" (each left out when not known). */
    static String meta(Catalog.Title t, Catalog.Details d, Catalog.Episode e) {
        List<String> f = new ArrayList<>();
        if (d != null && !d.genre.isEmpty()) f.add(d.genre);
        int minutes = e != null ? e.minutes : d != null && !t.series ? d.minutes : 0;
        if (minutes > 0) f.add(Ui.duration(minutes));
        if (d != null && !d.age.isEmpty()) f.add(d.age);
        String rating = d != null && !d.rating.isEmpty() ? d.rating : t.rating;
        if (rating != null && !rating.isEmpty()) f.add("★ " + rating);
        String year = com.gathin.homefieldtv.engine.Years.of(t, d);
        if (year != null && !year.isEmpty()) f.add(year);
        return String.join("  ·  ", f);
    }

    /** MORE: the whole story, with the cast, the director and what really plays at its side. */
    private void prepareAbout() {
        Catalog.Title t = a.title();
        Catalog.Details d = a.details();
        Catalog.Episode e = a.episode();
        if (t == null) return;
        String plot = e != null && !e.plot.isEmpty() ? e.plot + (d != null && !d.plot.isEmpty() ? "\n\n" + d.plot : "")
                : d != null && !d.plot.isEmpty() ? d.plot : t.plot;
        full = Ui.layout(plot == null ? "" : plot, storyP, Math.round(Ui.f(1060f)), 8);
        sideW = sideWords(t, d);
        side = Ui.layout(sideW, sideP, Math.round(Ui.f(X1 - PAD - 1180f)), 12);
    }

    /** The whole story's side: the cast, the director, then what really plays (TrackFormats), each line when known. */
    private String sideWords(Catalog.Title t, Catalog.Details d) {
        StringBuilder b = new StringBuilder();
        String cast = a.castWords();
        if (!cast.isEmpty()) b.append("Cast: ").append(cast).append('\n');
        if (d != null && !d.director.isEmpty()) b.append(t.series ? "Made by: " : "Director: ").append(d.director).append('\n');
        TrackFormats.Shown s = a.playing();
        if (s != null && s.known()) {
            b.append("Playing now\n");
            if (!s.picture.isEmpty()) b.append(s.picture).append('\n');
            if (!s.colour.isEmpty()) b.append(s.colour).append('\n');
            if (!s.sound.isEmpty()) b.append(s.sound).append(s.soundOut.isEmpty() ? "" : "  ·  " + s.soundOut).append('\n');
        }
        return b.toString().trim();
    }

    /** Tests: the whole story's side, as it says it. */
    String sideWords() {
        return sideW;
    }

    private void prepareEpisodes() {
        Catalog.Details d = a.details();
        seasons.clear();
        if (d == null) return;
        seasons.addAll(d.seasons);
        Catalog.Episode now = a.episode();
        season = 0;
        episodeAt = 0;
        for (int s = 0; s < seasons.size(); s++) {
            List<Catalog.Episode> eps = seasons.get(s).episodes;
            for (int i = 0; i < eps.size(); i++) {
                if (now != null && eps.get(i).id.equals(now.id)) {
                    season = s;
                    episodeAt = i;
                }
            }
        }
        onSeasons = false;
        seasonWords();
    }

    private void seasonWords() {
        List<Catalog.Episode> eps = season < seasons.size() ? seasons.get(season).episodes : new ArrayList<>();
        epName = new String[eps.size()];
        epSub = new String[eps.size()];
        Catalog.Episode now = a.episode();
        float room = Ui.f(EP_W);
        for (int i = 0; i < eps.size(); i++) {
            Catalog.Episode e = eps.get(i);
            epName[i] = Ui.fit("E" + e.number + (e.title.isEmpty() ? "" : "  " + e.title), tileP, room);
            float p = a.progress(e);
            String state = now != null && e.id.equals(now.id) ? "Playing" : p >= 0.95f ? "Watched" : "";
            String len = e.minutes > 0 ? Ui.duration(e.minutes) : "";
            epSub[i] = Ui.fit(len.isEmpty() ? state : state.isEmpty() ? len : len + "  ·  " + state, tileSub, room);
        }
    }

    /** Pure: a season pill's words ("Season 2", or its own name). */
    static String seasonName(Catalog.Season s) {
        return s.name != null && !s.name.isEmpty() ? s.name : "Season " + s.number;
    }

    private void prepareLike() {
        like.clear();
        like.addAll(a.likeThis());
        likeName = new String[like.size()];
        likeYear = new String[like.size()];
        for (int i = 0; i < like.size(); i++) {
            likeName[i] = Ui.fit(like.get(i).name, tileSub, Ui.f(POSTER_W));
            likeYear[i] = like.get(i).year == null ? "" : like.get(i).year;
        }
        likeAt = Math.min(likeAt, Math.max(0, like.size() - 1));
    }

    private void prepareChapters() {
        chapters.clear();
        chapters.addAll(a.chapters());
        chName = new String[chapters.size()];
        chTime = new String[chapters.size()];
        long pos = a.position();
        chapterAt = 0;
        for (int i = 0; i < chapters.size(); i++) {
            chName[i] = Ui.fit(chapters.get(i).name, tileP, Ui.f(EP_W));
            chTime[i] = VodOverlay.clock(chapters.get(i).startMs);
            if (chapters.get(i).startMs <= pos) chapterAt = i;
        }
    }

    // ---- the remote ---------------------------------------------------------------------------------------------------

    /** A key while the tabs have the remote; false: Up off the tabs (the card lowered, back to the bar). */
    boolean key(int code) {
        boolean ok = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER;
        int dx = code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
        boolean up = code == KeyEvent.KEYCODE_DPAD_UP, down = code == KeyEvent.KEYCODE_DPAD_DOWN;
        if (onTabs) {
            if (up) {
                lower();
                return false;
            }
            if (dx != 0) {
                int to = Math.max(0, Math.min(tabs.size() - 1, tab + dx));
                if (to != tab) {
                    tab = to;
                    a.glass().snap(a.surface(), redraw);
                    prepare();
                }
                return true;
            }
            if (down || ok) {
                if (hasContent()) onTabs = false;
                return true;
            }
            return true;
        }
        switch (shown()) {
            case INFO: return infoKey(ok, dx, up, down);
            case EPISODES: return episodesKey(ok, dx, up, down);
            case MORE: return rowKey(ok, dx, up, MORE);
            default: return rowKey(ok, dx, up, CHAPTERS);
        }
    }

    private boolean hasContent() {
        int k = shown();
        return k == INFO || k == EPISODES && !seasons.isEmpty() || k == MORE && !like.isEmpty() || k == CHAPTERS && !chapters.isEmpty();
    }

    private boolean infoKey(boolean ok, int dx, boolean up, boolean down) {
        if (about) {
            if (up) {
                about = false;
                onTabs = true;
            }
            return true;
        }
        if (up) {
            if (info == I_DETAILS) info = I_BEGIN;
            else onTabs = true;
        } else if (down) {
            if (info == I_BEGIN) info = I_DETAILS;
        } else if (dx < 0) {
            if (info != I_MORE && moreShown) info = I_MORE;
        } else if (dx > 0) {
            if (info == I_MORE) info = I_BEGIN;
        } else if (ok) {
            if (info == I_MORE) {
                about = true;
                prepareAbout();
            } else if (info == I_BEGIN) {
                a.fromBeginning();
            } else {
                a.viewDetails(a.title());
            }
        }
        return true;
    }

    private boolean episodesKey(boolean ok, int dx, boolean up, boolean down) {
        if (onSeasons) {
            if (up) {
                onSeasons = false;
                onTabs = true;
            } else if (down || ok) {
                onSeasons = false;
            } else if (dx != 0) {
                int to = Math.max(0, Math.min(seasons.size() - 1, season + dx));
                if (to != season) {
                    season = to;
                    episodeAt = 0;
                    seasonWords();
                    row.jump(target());
                }
            }
            return true;
        }
        List<Catalog.Episode> eps = season < seasons.size() ? seasons.get(season).episodes : null;
        if (up) {
            if (seasons.size() > 1) onSeasons = true;
            else onTabs = true;
        } else if (dx != 0 && eps != null) {
            episodeAt = Math.max(0, Math.min(eps.size() - 1, episodeAt + dx));
            row.to(target());
        } else if (ok && eps != null && episodeAt < eps.size()) {
            a.play(eps.get(episodeAt));
        }
        return true;
    }

    private boolean rowKey(boolean ok, int dx, boolean up, int kind) {
        int n = kind == MORE ? like.size() : chapters.size();
        if (up) {
            onTabs = true;
        } else if (dx != 0 && n > 0) {
            if (kind == MORE) likeAt = Math.max(0, Math.min(n - 1, likeAt + dx));
            else chapterAt = Math.max(0, Math.min(n - 1, chapterAt + dx));
            row.to(target());
        } else if (ok && n > 0) {
            if (kind == MORE) a.viewDetails(like.get(likeAt));
            else a.seekChapter(chapters.get(chapterAt).startMs);
        }
        return true;
    }

    /** Back: out of the whole story, then out of the card, then (false) the card lowered off the tabs. */
    boolean back() {
        if (about) {
            about = false;
            return true;
        }
        if (!onTabs) {
            onTabs = true;
            onSeasons = false;
            return true;
        }
        lower();
        return false;
    }

    /** How far the row has slid (design px) to keep the remote's picture in sight. */
    private float target() {
        int k = shown();
        float step, w;
        int at, n;
        if (k == EPISODES) {
            step = EP_STEP;
            w = EP_W;
            at = episodeAt;
            n = season < seasons.size() ? seasons.get(season).episodes.size() : 0;
        } else if (k == MORE) {
            step = POSTER_STEP;
            w = POSTER_W;
            at = likeAt;
            n = like.size();
        } else if (k == CHAPTERS) {
            step = EP_STEP;
            w = EP_W;
            at = chapterAt;
            n = chapters.size();
        } else {
            return 0f;
        }
        float room = X1 - X0 - 2 * PAD, full = (n - 1) * step + w;
        if (full <= room) return 0f;
        return Math.max(0f, Math.min(full - room, at * step - step));
    }

    // ---- drawing -----------------------------------------------------------------------------------------------------

    private float textLeft() {
        return X0 + PAD + ART_W + 36f;
    }

    private float textRight() {
        return X1 - PAD - BTN_W - 44f;
    }

    /**
     * The tabs: under the bar (k 0: lowered) or over the card (k 1), sliding between as the card rises; the one the
     * remote is on a white pill, the one shown a quiet one. alpha: the overlay's own fading.
     */
    void drawTabs(Canvas c, float alpha, VodGlass glass, int sw, int sh) {
        if (tabs.isEmpty()) tabs();
        float k = rise(), base = Ui.f(TABS_DOWN + (TABS_UP - TABS_DOWN) * k), x = Ui.f(X0);
        float h = Ui.f(TAB_H), cy = base - Ui.f(27f * Type.CAP_HEIGHT / 2f);
        if (raised) {
            // Over the card, above where the shade reaches: the tabs on a frosted strip of their own.
            float w = 0f;
            for (int i = 0; i < tabs.size(); i++) w += tabP.measureText(NAMES[tabs.get(i)]) + Ui.f(TAB_PAD) * 2f + (i > 0 ? Ui.f(TAB_GAP) : 0f);
            float pad = Ui.f(6f);
            r.set(x - pad, cy - h / 2f - pad, x + w + pad, cy + h / 2f + pad);
            glass.panel(c, r, h / 2f + pad, sw, sh, k * alpha);
        }
        for (int i = 0; i < tabs.size(); i++) {
            String name = NAMES[tabs.get(i)];
            boolean lit = raised && onTabs && i == tab, shownHere = raised && !onTabs && i == tab;
            float tw = tabP.measureText(name), pw = tw + Ui.f(TAB_PAD) * 2f;
            if (lit || shownHere) {
                r.set(x, cy - h / 2f, x + pw, cy + h / 2f);
                fill.setColor(lit ? Look07.FOCUS_FILL : 0x33FFFFFF);
                fill.setAlpha(Math.round((fill.getColor() >>> 24) * alpha));
                c.drawRoundRect(r, h / 2f, h / 2f, fill);
            }
            TextPaint p = lit ? tabOnP : tabP;
            p.setColor(lit ? Look07.INK : raised ? 0xFFFFFFFF : VodGlass.INK_DIM);
            p.setAlpha(Math.round((p.getColor() >>> 24) * alpha));
            OkKey.text(c, name, x + Ui.f(TAB_PAD), base, p);
            x += pw + Ui.f(TAB_GAP);
        }
    }

    /** The card risen (as far as it has), its tab's content on it; true while it moves. */
    boolean drawCard(Canvas c, VodGlass glass, int sw, int sh) {
        if (!raised) return false;
        float k = rise();
        boolean moving = row.step();
        c.save();
        c.translate(0, Ui.f(40f) * (1f - k));
        card.set(Ui.f(X0), Ui.f(CARD_TOP), Ui.f(X1), Ui.f(CARD_TOP + CARD_H));
        Shadows.draw(c, card, Ui.f(CARD_R), Look07.SH_PANEL, k);
        glass.panel(c, card, Ui.f(CARD_R), sw, sh, k);
        int kind = shown();
        if (kind == INFO) {
            if (about) drawAbout(c);
            else drawInfo(c);
        } else if (kind == EPISODES) {
            drawEpisodes(c);
        } else if (kind == MORE) {
            drawLike(c);
        } else if (kind == CHAPTERS) {
            drawChapters(c);
        }
        c.restore();
        return k < 1f || moving;
    }

    private void picture(Canvas c, String url, float x, float y, float w, float h, float radius, int mode) {
        r.set(x, y, x + w, y + h);
        fill.setColor(0x33FFFFFF);
        c.drawRoundRect(r, radius, radius, fill);
        Bitmap b = url == null || url.isEmpty() ? null : Pics.get(url, Math.round(w), Math.round(h), mode, redraw);
        if (b == null) return;
        Paint p = pics.paint(b, w, h, 0f);
        c.save();
        c.translate(x, y);
        c.drawRoundRect(0, 0, w, h, radius, radius, p);
        c.restore();
    }

    private void focusRing(Canvas c, float x, float y, float w, float h, float radius) {
        float sw = Math.max(2f, Ui.f(4f));
        ring.setStrokeWidth(sw);
        ring.setColor(0xFFFFFFFF);
        r.set(x - sw * 1.2f, y - sw * 1.2f, x + w + sw * 1.2f, y + h + sw * 1.2f);
        c.drawRoundRect(r, radius + sw, radius + sw, ring);
    }

    private void drawInfo(Canvas c) {
        float top = CARD_TOP + (CARD_H - ART_H) / 2f;
        picture(c, artUrl, Ui.f(X0 + PAD), Ui.f(top), Ui.f(ART_W), Ui.f(ART_H), Ui.f(18f), Pics.CROP);
        float tx = Ui.f(textLeft()), right = Ui.f(textRight());
        float y = Ui.f(top) + Ui.f(34f);
        OkKey.text(c, nameW, tx, y, nameP);
        if (!lineW.isEmpty()) {
            y += Ui.f(34f);
            OkKey.text(c, lineW, tx, y, lineP);
        }
        y += Ui.f(16f);
        if (story != null) {
            Ui.draw(c, story, tx, y);
            if (moreShown) {
                float lastBase = y + story.getLineBaseline(story.getLineCount() - 1);
                float mw = moreP.measureText("MORE"), mx = tx + story.getLineMax(story.getLineCount() - 1) + Ui.f(14f);
                if (info == I_MORE && !onTabs) {
                    r.set(mx - Ui.f(10f), lastBase - Ui.f(22f), mx + mw + Ui.f(10f), lastBase + Ui.f(8f));
                    fill.setColor(Look07.FOCUS_FILL);
                    c.drawRoundRect(r, Ui.f(8f), Ui.f(8f), fill);
                    moreP.setColor(Look07.INK);
                } else {
                    moreP.setColor(0xFFFFFFFF);
                }
                OkKey.text(c, "MORE", mx, lastBase, moreP);
            }
            y += story.getHeight();
        }
        // Its kind, length, age and rating; under it what really plays, as the live card's badge row, and where from.
        y += Ui.f(34f);
        if (!metaW.isEmpty()) OkKey.text(c, metaW, tx, y, metaP);
        float cy = y + Ui.f(34f);
        float x = tx + FormatMarks.row(c, a, tx, cy, right, a.chips(), marks);
        Catalog.Play p = a.source();
        if (p != null) {
            if (x > tx) x += Ui.f(14f);
            if (x + Ui.f(120f) < right) x += mark.draw(c, x, cy, Ui.f(30f), p.torbox, p.playlist, Math.max(0f, right - x - Ui.f(150f)));
            String n = a.copiesWords();
            if (!n.isEmpty() && x + countP.measureText(n) + Ui.f(14f) < right) OkKey.text(c, n, x + Ui.f(14f), Type.centred(countP, cy), countP);
        }
        // The buttons at the right.
        float bx = Ui.f(X1 - PAD - BTN_W), bw = Ui.f(BTN_W), bh = Ui.f(BTN_H);
        float b1 = Ui.f(CARD_TOP + CARD_H / 2f - BTN_GAP / 2f) - bh, b2 = b1 + bh + Ui.f(BTN_GAP);
        button(c, bx, b1, bw, bh, "From Beginning", true, !onTabs && info == I_BEGIN);
        button(c, bx, b2, bw, bh, "View Details", false, !onTabs && info == I_DETAILS);
    }

    private void button(Canvas c, float x, float y, float w, float h, String words, boolean play, boolean lit) {
        r.set(x, y, x + w, y + h);
        fill.setColor(lit ? Look07.FOCUS_FILL : 0x29FFFFFF);
        c.drawRoundRect(r, Ui.f(16f), Ui.f(16f), fill);
        int ink = lit ? Look07.INK : 0xFFFFFFFF;
        btnP.setColor(ink);
        float tw = btnP.measureText(words), gw = play ? Ui.f(34f) : 0f, tx = x + (w - tw - gw) / 2f + gw;
        if (play) RoundButton.glyph(c, Dark.PLAY, tx - Ui.f(20f), r.centerY(), Ui.f(24f), ink);
        OkKey.text(c, words, tx, Type.centred(btnP, r.centerY()), btnP);
    }

    private void drawAbout(Canvas c) {
        float tx = Ui.f(X0 + PAD + 8f), y = Ui.f(CARD_TOP + PAD + 34f);
        OkKey.text(c, nameW, tx, y, nameP);
        if (full != null) Ui.draw(c, full, tx, y + Ui.f(18f));
        if (side != null) Ui.draw(c, side, Ui.f(1180f), Ui.f(CARD_TOP + PAD + 6f));
    }

    private void drawEpisodes(Canvas c) {
        float x0 = Ui.f(X0 + PAD), y = Ui.f(CARD_TOP + 22f), ph = Ui.f(44f);
        // The seasons as pills.
        float x = x0;
        for (int s = 0; s < seasons.size(); s++) {
            String n = seasonName(seasons.get(s));
            float pw = pillP.measureText(n) + Ui.f(40f);
            boolean lit = !onTabs && onSeasons && s == season, on = s == season;
            r.set(x, y, x + pw, y + ph);
            fill.setColor(lit ? Look07.FOCUS_FILL : on ? 0x40FFFFFF : 0x1AFFFFFF);
            c.drawRoundRect(r, ph / 2f, ph / 2f, fill);
            pillP.setColor(lit ? Look07.INK : 0xFFFFFFFF);
            OkKey.text(c, n, x + Ui.f(20f), Type.centred(pillP, r.centerY()), pillP);
            x += pw + Ui.f(10f);
        }
        if (season >= seasons.size()) return;
        List<Catalog.Episode> eps = seasons.get(season).episodes;
        Catalog.Details d = a.details();
        String fallback = d != null && !d.backdrop.isEmpty() ? d.backdrop : a.title() == null ? "" : a.title().backdrop;
        float top = Ui.f(CARD_TOP + 82f), w = Ui.f(EP_W), h = Ui.f(EP_H);
        clipRow(c);
        float sx = x0 - Ui.f(row.value());
        for (int i = 0; i < eps.size(); i++) {
            float ex = sx + Ui.f(EP_STEP) * i;
            if (ex + w < card.left || ex > card.right) continue;
            Catalog.Episode e = eps.get(i);
            picture(c, e.still.isEmpty() ? fallback : e.still, ex, top, w, h, Ui.f(16f), Pics.CROP);
            float p = a.progress(e);
            if (p > 0f) {
                r.set(ex + Ui.f(14f), top + h - Ui.f(14f), ex + w - Ui.f(14f), top + h - Ui.f(9f));
                fill.setColor(0x66FFFFFF);
                c.drawRoundRect(r, Ui.f(3f), Ui.f(3f), fill);
                r.right = r.left + (r.width()) * Math.min(1f, p);
                fill.setColor(0xFFFFFFFF);
                c.drawRoundRect(r, Ui.f(3f), Ui.f(3f), fill);
            }
            if (i == episodeAt && !onTabs && !onSeasons) focusRing(c, ex, top, w, h, Ui.f(16f));
            if (i < epName.length) {
                OkKey.text(c, epName[i], ex, top + h + Ui.f(32f), tileP);
                OkKey.text(c, epSub[i], ex, top + h + Ui.f(58f), tileSub);
            }
        }
        c.restore();
    }

    private void clipRow(Canvas c) {
        c.save();
        c.clipRect(card.left + Ui.f(2f), card.top, card.right - Ui.f(2f), card.bottom);
    }

    private void drawLike(Canvas c) {
        float x0 = Ui.f(X0 + PAD), top = Ui.f(CARD_TOP + 24f), w = Ui.f(POSTER_W), h = Ui.f(POSTER_H);
        clipRow(c);
        float sx = x0 - Ui.f(row.value());
        for (int i = 0; i < like.size(); i++) {
            float px = sx + Ui.f(POSTER_STEP) * i;
            if (px + w < card.left || px > card.right) continue;
            Catalog.Title t = like.get(i);
            picture(c, t.poster.isEmpty() ? t.backdrop : t.poster, px, top, w, h, Ui.f(14f), Pics.CROP);
            if (i == likeAt && !onTabs) focusRing(c, px, top, w, h, Ui.f(14f));
            OkKey.text(c, likeName[i], px, top + h + Ui.f(30f), tileSub);
            if (!likeYear[i].isEmpty()) OkKey.text(c, likeYear[i], px, top + h + Ui.f(54f), countP);
        }
        c.restore();
    }

    private void drawChapters(Canvas c) {
        float x0 = Ui.f(X0 + PAD), top = Ui.f(CARD_TOP + 34f), w = Ui.f(EP_W), h = Ui.f(EP_H);
        String still = a.scrubBackdrop();
        clipRow(c);
        float sx = x0 - Ui.f(row.value());
        for (int i = 0; i < chapters.size(); i++) {
            float cx = sx + Ui.f(EP_STEP) * i;
            if (cx + w < card.left || cx > card.right) continue;
            picture(c, still, cx, top, w, h, Ui.f(16f), Pics.CROP);
            r.set(cx, top, cx + w, top + h);
            c.drawRoundRect(r, Ui.f(16f), Ui.f(16f), dim);
            // Its time on a small white badge at the top left.
            float bw = badgeP.measureText(chTime[i]) + Ui.f(20f);
            r.set(cx + Ui.f(12f), top + Ui.f(12f), cx + Ui.f(12f) + bw, top + Ui.f(42f));
            fill.setColor(Look07.FOCUS_FILL);
            c.drawRoundRect(r, Ui.f(8f), Ui.f(8f), fill);
            OkKey.text(c, chTime[i], r.left + Ui.f(10f), Type.centred(badgeP, r.centerY()), badgeP);
            if (i == chapterAt && !onTabs) focusRing(c, cx, top, w, h, Ui.f(16f));
            OkKey.text(c, chName[i], cx, top + h + Ui.f(34f), tileP);
        }
        c.restore();
    }

    /** Where the card's top is now (design px): the subtitles keep above it. */
    static float top() {
        return TABS_UP - 40f;
    }
}
