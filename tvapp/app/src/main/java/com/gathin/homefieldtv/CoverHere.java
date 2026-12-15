package com.gathin.homefieldtv;

import android.graphics.Rect;
import android.view.View;

import androidx.media3.common.VideoSize;
import androidx.media3.exoplayer.ExoPlayer;

import com.gathin.broadcast.BadgeCoverView;
import com.gathin.broadcast.CoverSpots;
import com.gathin.homefieldtv.engine.Channel;

import java.util.function.BooleanSupplier;

/**
 * The logo cover (BadgeCoverView, shared with the phone) in Homefield TV's player: over the live screen's picture, just
 * over its board and under its panels, shown only while the channel plays live on the whole screen, the live screen in
 * front and its rows of channels not up (they cover the picture). Its place is the channel's (CoverSpots, by the versions'
 * identity: the HD and UHD copies share one), lined up from the scoreboard menu (OK held, BoardMenu: "Line up logo
 * cover", "Remove logo cover"): the arrows move it, OK turns them to sizing, Channel up and down size the whole of it, OK keeps
 * it and Back puts it back. Settings › Appearance › Live TV › Logo covers switches them all off and on.
 */
final class CoverHere implements BadgeCoverView.Host {
    private final TvActivity tv;
    private final Screen screen;
    private final BooleanSupplier covered, menu;
    /** A live match on the channel as the picture has it (BoardLayer.matchOnPicture), for "only during matches". */
    BooleanSupplier match = () -> true;
    private final int[] size = new int[2];

    private CoverHere(TvActivity tv, Screen screen, BooleanSupplier covered, BooleanSupplier menu) {
        this.tv = tv;
        this.screen = screen;
        this.covered = covered;
        this.menu = menu;
    }

    /**
     * The cover for the live screen; covered: its own panels that cover the picture are up; menu: the scoreboard menu is
     * up (the cover stays as it is, the picture not read under it).
     */
    static BadgeCoverView view(TvActivity tv, Screen screen, BooleanSupplier covered, BooleanSupplier menu, BooleanSupplier match) {
        CoverHere h = new CoverHere(tv, screen, covered, menu);
        if (match != null) h.match = match;
        return new BadgeCoverView(tv, h, Type.face(Type.SEMIBOLD), Type.face(Type.MEDIUM), Type.face(Type.REGULAR));
    }

    /** The identity the channel's cover is kept under: the version playing's name, else the channel's. */
    static String id(TvActivity tv, Channel ch) {
        if (ch == null) return "";
        Channel s = tv.live != null && tv.live.channel() == ch ? tv.live.stream() : null;
        return CoverSpots.id(s != null ? s.name : ch.name, ch.key);
    }

    /** Whether the channel has a cover lined up (Remove logo cover is offered). */
    static boolean has(TvActivity tv, Channel ch) {
        return CoverSpots.get(tv, id(tv, ch)) != null;
    }

    @Override public View picture() {
        return tv.live == null ? null : tv.live.picture();
    }

    @Override public int[] videoPixels() {
        ExoPlayer p = tv.live == null ? null : tv.live.player();
        VideoSize v = p == null ? VideoSize.UNKNOWN : p.getVideoSize();
        size[0] = v.width;
        size[1] = v.height;
        return size;
    }

    @Override public boolean shows() {
        LiveTv live = tv.live;
        if (live == null || live.channel() == null || live.state() != LiveTv.PLAYING || live.behind()) return false;
        Rect w = live.where(), f = tv.fullScreen();
        boolean full = w != null && !w.isEmpty() && w.width() >= f.width() - 1 && w.height() >= f.height() - 1;
        return full && tv.showing(screen) && !covered.getAsBoolean();
    }

    @Override public String channelName() {
        if (tv.live == null) return null;
        Channel s = tv.live.stream();
        if (s == null) s = tv.live.channel();
        return s == null ? null : s.name;
    }

    @Override public String channelKey() {
        Channel c = tv.live == null ? null : tv.live.channel();
        return c == null ? null : c.key;
    }

    @Override public boolean matchOn() {
        return match.getAsBoolean();
    }

    @Override public boolean paused() {
        return menu != null && menu.getAsBoolean();
    }

    @Override public boolean light() {
        return Motion.light();
    }
}
