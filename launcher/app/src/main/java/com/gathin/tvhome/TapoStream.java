package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.TextureView;

import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.rtsp.RtspMediaSource;

/**
 * A Tapo camera's SD stream (stream2), small and silent, in a TextureView: Home's live tile and the motion card over
 * apps. The cheapest player there is for it: the audio track switched off (no audio decoder at all), a buffer of half a
 * second, the camera's 640 x 360 picture cropped into the view. RTSP over UDP first, then once over TCP when that fails
 * for any reason but the password or a refused connection; no picture within the time given: failed. Main thread only.
 * Logs say the host and stream, never the address with its account.
 */
final class TapoStream {
    private static final String TAG = "TvHome.Tapo";

    interface Listener {
        /** The first picture is on. */
        void playing();

        /** It could not be played (TapoCameras.kind); the player is already released. */
        void failed(int kind);
    }

    private final Context c;
    private final TapoCameras.Cam cam;
    private final TextureView view;
    private final Listener listener;
    private final long noPictureMs;
    private final String who;
    private final Handler main = new Handler(Looper.getMainLooper());
    private ExoPlayer player;
    private boolean tcp, pictured;
    private int videoW, videoH;
    private float[] seen;
    /** The window the view is shown in, to look at what is really on screen (Home's tile); null over apps. */
    private android.view.Window window;
    private boolean copying;
    /** The share of the frame the picture really fills (a decoder that leaves green padding right and below). */
    private float padX = 1f, padY = 1f;
    private final Runnable noPicture = this::noPicture;
    private final TapoVideo.Watch watch = new TapoVideo.Watch(this::stoodStill);
    /** For the previews (tests): no player is ever made, so nothing tries to reach a camera. */
    static volatile boolean never;

    TapoStream(Context c, TapoCameras.Cam cam, TextureView view, long noPictureMs, String who, Listener listener) {
        this.c = c;
        this.cam = cam;
        this.view = view;
        this.noPictureMs = noPictureMs;
        this.who = who;
        this.listener = listener;
    }

    /** What is on screen is looked at in this window: the only measure some decoders don't lie about. */
    void window(android.view.Window w) {
        window = w;
    }

    /** The part of the decoder's own copy that is the picture, {width, height} as fractions; {1, 1} when whole. */
    float[] decoderBox() {
        return seen == null ? new float[]{1f, 1f} : seen.clone();
    }

    boolean running() {
        return player != null;
    }

    boolean pictured() {
        return pictured;
    }

    /** Media3's RTSP source and load control are marked unstable API; the launcher pins Media3's version. */
    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    void start() {
        release();
        if (never) return;
        pictured = false;
        padX = padY = 1f;
        seen = null;
        Log.i(TAG, who + " " + TapoCameras.logName(cam, false) + (tcp ? " tcp" : ""));
        DefaultLoadControl load = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(500, 1_500, 250, 500)
                .build();
        ExoPlayer.Builder make = new ExoPlayer.Builder(c, TapoVideo.renderers(c, false)).setLoadControl(load);
        android.os.Looper own = TapoLooper.get();
        if (own != null) make.setPlaybackLooper(own);
        ExoPlayer p = make.build();
        player = p;
        p.setTrackSelectionParameters(p.getTrackSelectionParameters().buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build());
        p.setVolume(0f);
        p.setVideoTextureView(view);
        watch.follow(p);
        p.addListener(new Player.Listener() {
            @Override public void onVideoSizeChanged(VideoSize v) {
                if (player != p || v.width <= 0 || v.height <= 0) return;
                videoW = Math.round(v.width * (v.pixelWidthHeightRatio > 0 ? v.pixelWidthHeightRatio : 1f));
                videoH = v.height;
                padX = padY = 1f;
                crop();
            }

            @Override public void onRenderedFirstFrame() {
                if (player != p) return;
                pictured = true;
                main.removeCallbacks(noPicture);
                watch.begin();
                listener.playing();
            }

            @Override public void onPlayerError(PlaybackException e) {
                if (player != p) return;
                failed(e);
            }
        });
        RtspMediaSource source = new RtspMediaSource.Factory()
                .setForceUseRtpTcp(tcp)
                .setTimeoutMs(6_000)
                .createMediaSource(MediaItem.fromUri(TapoCameras.streamUrl(cam, false)));
        p.setMediaSource(source);
        p.setPlayWhenReady(true);
        p.prepare();
        main.removeCallbacks(noPicture);
        main.postDelayed(noPicture, noPictureMs);
    }

    /** The picture filling the view at its own shape, the rest cut off (a 4:3 camera in a 16:9 tile). */
    private void crop() {
        int w = view.getWidth(), h = view.getHeight();
        if (w <= 0 || h <= 0 || videoW <= 0 || videoH <= 0) return;
        float sx = 1f, sy = 1f;
        float video = videoW / (float) videoH, box = w / (float) h;
        if (video > box) sx = video / box; else sy = box / video;
        Matrix m = new Matrix();
        m.setScale(1f / padX, 1f / padY, 0f, 0f);
        m.postScale(sx, sy, w / 2f, h / 2f);
        view.setTransform(m);
    }

    /**
     * A look at the picture: true when its real part is clean. The copy a TextureView gives is the decoder's whole frame,
     * without the view's zoom; some decoders (the Streamer's MediaTek one) hand frames bigger than the camera's picture,
     * the picture in the top-left corner and the rest green, and only for a while. Each look measures where the picture
     * ends and zooms the view to exactly that, so the zoom follows the frames back to whole as soon as they are.
     */
    boolean look() {
        if (player == null || !view.isAvailable()) return false;
        Bitmap b = null;
        try {
            b = view.getBitmap(64, 36);
            if (b == null) return false;
            int[] px = new int[64 * 36];
            b.getPixels(px, 0, 64, 0, 0, 64, 36);
            // The decoder's own copy can be padded (the Streamer's MediaTek: the picture a third of a 1920 x 1080 buffer)
            // while the screen shows the picture whole, so this copy never sets the zoom: it only says which part is
            // the picture, for the clean test, and a change in it (a new decoder state) starts the zoom from whole again.
            float[] box = TapoRules.pictureBox(px, 64, 36);
            if (seen == null || Math.abs(seen[0] - box[0]) > 0.02f || Math.abs(seen[1] - box[1]) > 0.02f) {
                if (seen != null || box[0] < 1f || box[1] < 1f) Log.i(TAG, who + ": decoder frame, picture " + Math.round(box[0] * 100) + "% x " + Math.round(box[1] * 100) + "%");
                seen = box;
                if (padX != 1f || padY != 1f) {
                    padX = padY = 1f;
                    crop();
                }
            }
            lookOnScreen();
            boolean padded = box[0] < 1f || box[1] < 1f;
            return TapoRules.cleanFrame(padded ? TapoRules.corner(px, 64, 36, box[0], box[1]) : px);
        } catch (RuntimeException e) {
            return false;
        } finally {
            if (b != null) b.recycle();
        }
    }

    /**
     * What the screen really shows in the view, copied from the window: green padding seen there (right and below) is
     * zoomed past, by just that much. Nothing seen there, nothing zoomed. Only while the view is fully shown.
     */
    private void lookOnScreen() {
        android.view.Window w = window;
        if (w == null || copying || view.getAlpha() < 0.99f || !view.isAttachedToWindow() || view.getWidth() <= 0) return;
        int[] at = new int[2];
        view.getLocationInWindow(at);
        android.graphics.Rect rect = new android.graphics.Rect(at[0], at[1], at[0] + view.getWidth(), at[1] + view.getHeight());
        Bitmap shot;
        try {
            shot = Bitmap.createBitmap(64, 36, Bitmap.Config.ARGB_8888);
        } catch (RuntimeException e) {
            return;
        }
        copying = true;
        try {
            android.view.PixelCopy.request(w, rect, shot, result -> {
                copying = false;
                try {
                    if (result != android.view.PixelCopy.SUCCESS || player == null) return;
                    int[] px = new int[64 * 36];
                    shot.getPixels(px, 0, 64, 0, 0, 64, 36);
                    float[] box = TapoRules.pictureBox(px, 64, 36);
                    if (box[0] < 1f || box[1] < 1f) {
                        padX = Math.max(0.16f, padX * box[0]);
                        padY = Math.max(0.16f, padY * box[1]);
                        Log.i(TAG, who + ": green on screen, zoomed to " + Math.round(padX * 100) + "% x " + Math.round(padY * 100) + "%");
                        crop();
                    }
                } finally {
                    shot.recycle();
                }
            }, main);
        } catch (RuntimeException e) {
            copying = false;
            shot.recycle();
        }
    }

    /** The picture stopped moving with no error: started again at once (no picture in time then counts as offline). */
    private void stoodStill() {
        if (player == null) return;
        Log.w(TAG, who + " " + TapoCameras.logName(cam, false) + ": the picture stood still, starting again");
        start();
    }

    private void noPicture() {
        if (player == null || pictured) return;
        Log.w(TAG, who + " " + TapoCameras.logName(cam, false) + ": no picture after " + noPictureMs / 1000 + " s");
        release();
        listener.failed(TapoCameras.UNREACHABLE);
    }

    private void failed(PlaybackException e) {
        StringBuilder said = new StringBuilder(e.getErrorCodeName());
        for (Throwable t = e; t != null; t = t.getCause()) {
            said.append(" | ").append(t.getClass().getSimpleName()).append(": ").append(t.getMessage());
        }
        int kind = TapoCameras.kind(said.toString());
        Log.w(TAG, who + " " + TapoCameras.logName(cam, false) + (tcp ? " tcp" : "") + " failed: kind " + kind + ", " + e.getErrorCodeName());
        release();
        boolean connectFailed = e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED;
        if (!tcp && kind != TapoCameras.AUTH && kind != TapoCameras.REFUSED && !connectFailed) {
            tcp = true;
            start();
            return;
        }
        tcp = false;
        listener.failed(kind);
    }

    /** The player gone: its decoder, its sockets, its threads. Safe to call again. */
    void release() {
        main.removeCallbacks(noPicture);
        watch.stop();
        ExoPlayer p = player;
        player = null;
        if (p != null) {
            p.clearVideoTextureView(view);
            p.release();
        }
    }
}
