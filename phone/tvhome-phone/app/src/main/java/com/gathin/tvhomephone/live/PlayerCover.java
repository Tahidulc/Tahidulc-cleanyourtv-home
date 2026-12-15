package com.gathin.tvhomephone.live;

import android.content.Context;
import android.graphics.Typeface;
import android.view.View;

import androidx.core.content.res.ResourcesCompat;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;

import com.gathin.broadcast.BadgeCoverView;
import com.gathin.broadcast.CoverSpots;
import com.gathin.tvhomephone.R;

import java.util.function.Supplier;

/**
 * The logo cover (BadgeCoverView, shared with Homefield TV) in the phone's player: over the picture, above its gestures
 * (it takes a touch only while being lined up), under the panel and buttons; shown while the channel plays here (not
 * cast elsewhere). Its place is the channel's (CoverSpots, by the versions' identity: the HD and UHD copies share one),
 * lined up from the channel logo's menu (BoardMenus: "Line up logo cover": drag to move, pinch to size, Done; "Remove
 * logo cover"). Live TV's settings have "Logo covers" to switch them all off and on. The phone keeps its own, apart from the TV's.
 */
final class PlayerCover implements BadgeCoverView.Host {
    private final Supplier<Channel> current;
    private final Playback pb;
    private final Video video;
    private final Context app;
    private final int[] size = new int[2];
    /** A live match on the channel as its picture has it (ScoreBoard.matchOnPicture), for "only during matches". */
    private java.util.function.BooleanSupplier match = () -> true;

    private PlayerCover(Context c, Supplier<Channel> current, Playback pb, Video video) {
        this.app = c.getApplicationContext();
        this.current = current;
        this.pb = pb;
        this.video = video;
    }

    static BadgeCoverView view(Context c, Supplier<Channel> current, Playback pb, Video video, java.util.function.BooleanSupplier match) {
        Typeface semibold = font(c, R.font.inter_semibold), regular = font(c, R.font.inter_regular);
        PlayerCover h = new PlayerCover(c, current, pb, video);
        if (match != null) h.match = match;
        BadgeCoverView v = new BadgeCoverView(c, h, semibold, semibold, regular);
        v.touch(true);
        v.words(null, null, c.getString(R.string.logo_cover_hint), c.getString(R.string.logo_cover_done),
                c.getString(R.string.logo_cover_cancel));
        return v;
    }

    private static Typeface font(Context c, int id) {
        try {
            return ResourcesCompat.getFont(c, id);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The identity the channel's cover is kept under (its versions share it). */
    static String id(Channel ch) {
        return ch == null ? "" : CoverSpots.id(ch.name, ch.key);
    }

    /** Whether the channel has a cover lined up (Remove logo cover is offered). */
    static boolean has(Context c, Channel ch) {
        return CoverSpots.get(c, id(ch)) != null;
    }

    @Override public View picture() {
        return video.surface();
    }

    @Override public int[] videoPixels() {
        int[] v = video.videoPixels();
        size[0] = v[0];
        size[1] = v[1];
        return size;
    }

    @Override public boolean shows() {
        ExoPlayer p = pb.player();
        if (current.get() == null || p == null || com.gathin.tvhomephone.cast.Casting.active()) return false;
        return p.getPlaybackState() == Player.STATE_READY || p.getPlaybackState() == Player.STATE_BUFFERING;
    }

    @Override public String channelName() {
        Channel s = pb.stream();
        if (s == null) s = current.get();
        return s == null ? null : s.name;
    }

    @Override public String channelKey() {
        Channel c = current.get();
        return c == null ? null : c.key;
    }

    @Override public boolean matchOn() {
        return match.getAsBoolean();
    }

    @Override public boolean light() {
        return com.gathin.tvhomephone.glass.Motion.reduced(app);
    }
}
