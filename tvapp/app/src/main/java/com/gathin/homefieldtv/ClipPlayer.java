package com.gathin.homefieldtv;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import com.gathin.homefieldtv.breaks.ClipFeeds;

import java.util.Locale;

/**
 * A break's highlights (BreakProgramme) in YouTube's own embedded player, as YouTube lets an app show its videos: the
 * IFrame Player API in a WebView, its page loaded with the app's identity as its https address (loadDataWithBaseURL),
 * so YouTube is told who embeds it (the Referer, and the player's origin), as its rules for apps' WebViews ask. The
 * player is drawn exactly as YouTube draws it: nothing is ever put over it while it shows (BreakProgramme shows its stings
 * only while this view is hidden), its sound is never touched, its ads play as they come (never skipped, muted or seeked
 * past), and nothing of the video is read, kept or passed on. The clips are trimmed only with the player's own start and
 * end (start: a few seconds past a channel's opening; end: the clip's time, and well before YouTube's end screen when
 * the cued video's length says it is short): the player stops each itself, never the app by reading its time.
 *
 * <p>Made only as a break's programme begins (the first clip cued, the view hidden, while the intro plays) and destroyed
 * as it ends: no WebView at the app's start. What the player says (ready, its state, an error, a cued video's length)
 * comes back on the main thread to the Listener, for this clip only.
 */
final class ClipPlayer {
    /** What the player says of the clip asked for. */
    interface Listener {
        /** Cued, not played yet (nothing of YouTube's own has begun): length the video's as the player says it (s, 0 not known). */
        void cued(float length);

        /** It plays (its first frame, or again after buffering): length as the player says it (s, 0 not known). */
        void playing(float length);

        /** It ended (the end asked for, or the video's own). */
        void ended();

        /** It can't play here: YouTube's error code (2, 5, 100, 101, 150, 152, 153), or NO_PAGE. */
        void failed(int code);

        /** Buffering after it began to play. */
        void buffering();

        /**
         * Asked to play, on its way before its first frame (loading, buffering, or something of YouTube's own first, such as
         * an ad): alive, to be given its time.
         */
        void loading();
    }

    /** YouTube's player states. */
    static final int ENDED = 0, PLAYING = 1, PAUSED = 2, BUFFERING = 3, CUED = 5;
    /**
     * Not YouTube's: the page itself couldn't be made (a bad id), the player never answered, a video too short to show clear
     * of YouTube's end screen (BreakProgramme).
     */
    static final int NO_PAGE = -1, NO_ANSWER = -2, TOO_SHORT = -3;

    /** Pure: an error in words, for the log. */
    static String error(int code) {
        switch (code) {
            case NO_PAGE: return "not a video's id";
            case NO_ANSWER: return "no answer from the player";
            case TOO_SHORT: return "too short to play clear of YouTube's end screen";
            case 2: return "a request the player refused (2)";
            case 5: return "the player couldn't play it (5)";
            case 100: return "gone or private (100)";
            case 101: case 150: return "its owner doesn't let it play outside YouTube (" + code + ")";
            case 152: case 153: return "the player refused this app's embed (" + code + ")";
            default: return "error " + code;
        }
    }

    private final WebView w;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final String origin;
    private Listener l;
    private boolean ready, gone;
    /** The clip asked for: its video, start and end (s), and its number (what the page says of an earlier one is let go). */
    private String id, pageId;
    private int start, end, n, pageStart, pageEnd;
    private boolean cued, wantPlay, played;

    @SuppressLint("SetJavaScriptEnabled")
    ClipPlayer(Context c) {
        origin = origin(c.getPackageName());
        w = new WebView(c);
        w.setBackgroundColor(0xFF000000);
        // Never the remote's: the keys stay with the live screen (Back returns to the channel), never the player's own.
        w.setFocusable(false);
        w.setFocusableInTouchMode(false);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        // The player starts when the programme shows it, without a press.
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setUserAgentString(Trailer.agent(s.getUserAgentString()));
        w.addJavascriptInterface(new Bridge(), "Homefield");
        w.setWebChromeClient(new WebChromeClient());
        w.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                // Nowhere else: the page stays the player's.
                return true;
            }
        });
        w.setVisibility(View.INVISIBLE);
    }

    View view() {
        return w;
    }

    void listen(Listener listener) {
        l = listener;
    }

    /**
     * Pure: the page the player is made in: YouTube's embed of the first clip in an iframe (the address YouTube documents:
     * enablejsapi, controls, rel, iv_load_policy, playsinline, start, end, origin), taken over by the IFrame Player API
     * (onReady, onStateChange, onError told to the app), filling the page; cue(id, start, end, n) and play() for the clips
     * after it, stop() to stop.
     */
    static String page(String origin, String id, int start, int end) {
        String o = origin.replace("'", "").replace("\"", "");
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<meta name=\"referrer\" content=\"strict-origin-when-cross-origin\">"
                + "<style>html,body{margin:0;padding:0;width:100%;height:100%;background:#000;overflow:hidden}"
                + "iframe{position:absolute;left:0;top:0;width:100%;height:100%;border:0}</style></head><body>"
                + "<iframe id=\"yt\" src=\"" + embed(id, start, end, o) + "\" allow=\"autoplay; encrypted-media\"></iframe><script>"
                + "var p=null,n=0;"
                + "function len(){try{return p.getDuration()||0;}catch(x){return 0;}}"
                + "function onYouTubeIframeAPIReady(){p=new YT.Player('yt',{events:{"
                + "onReady:function(){Homefield.ready();},"
                + "onStateChange:function(e){Homefield.state(e.data,n,e.data==1||e.data==5?len():0);},"
                + "onError:function(e){Homefield.error(e.data,n);}}});}"
                + "function told(m){n=m;if(p)Homefield.state(5,n,len());}"
                + "function cue(k,s,e,m){n=m;if(p)p.cueVideoById({videoId:k,startSeconds:s,endSeconds:e});}"
                + "function play(m){n=m;if(p)p.playVideo();}"
                + "function stop(){if(p)p.stopVideo();}"
                + "</script><script src=\"https://www.youtube.com/iframe_api\"></script></body></html>";
    }

    /** Pure: YouTube's embed address for a clip (start, end in seconds; end 0 for none). */
    static String embed(String id, int start, int end, String origin) {
        StringBuilder b = new StringBuilder("https://www.youtube.com/embed/").append(id)
                .append("?enablejsapi=1&controls=0&rel=0&iv_load_policy=3&playsinline=1");
        if (start > 0) b.append("&start=").append(start);
        if (end > start) b.append("&end=").append(end);
        b.append("&origin=").append(origin.replace(":", "%3A").replace("/", "%2F"));
        return b.toString();
    }

    /** Pure: the page's https address, named for the app (its package), as YouTube asks an app's embed to say who it is. */
    static String origin(String packageName) {
        return Trailer.origin(packageName);
    }

    /** A clip made ready, not played (the view hidden): its video, where it starts and ends (s). */
    void cue(String video, int startS, int endS) {
        if (gone) return;
        if (!ClipFeeds.validId(video)) {
            int m = ++n;
            main.post(() -> {
                if (m == n && l != null) l.failed(NO_PAGE);
            });
            return;
        }
        id = video;
        start = Math.max(0, startS);
        end = endS;
        n++;
        cued = true;
        wantPlay = false;
        played = false;
        if (pageId == null) {
            pageId = id;
            pageStart = start;
            pageEnd = end;
            w.loadDataWithBaseURL(origin + "/", page(origin, id, start, end), "text/html", "utf-8", null);
        } else if (ready) {
            w.evaluateJavascript(String.format(Locale.ROOT, "cue('%s',%d,%d,%d)", id, start, end, n), null);
        }
    }

    /** The clip cued, played now (the view shown first: YouTube's player plays only where it is seen). */
    void play() {
        if (gone || !cued) return;
        w.setVisibility(View.VISIBLE);
        w.onResume();
        wantPlay = true;
        if (ready) w.evaluateJavascript("play(" + n + ")", null);
    }

    /** Stopped and hidden (the clip's time is up, or the programme moves on). */
    void stop() {
        wantPlay = false;
        cued = false;
        n++;
        if (gone) return;
        if (ready) w.evaluateJavascript("stop()", null);
        w.setVisibility(View.INVISIBLE);
    }

    boolean showing() {
        return !gone && w.getVisibility() == View.VISIBLE;
    }

    /** Let go: the page and the WebView destroyed (the programme over). */
    void release() {
        if (gone) return;
        gone = true;
        l = null;
        main.removeCallbacksAndMessages(null);
        try {
            w.setVisibility(View.INVISIBLE);
            w.stopLoading();
            w.removeJavascriptInterface("Homefield");
            w.loadUrl("about:blank");
            if (w.getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup) w.getParent()).removeView(w);
            w.destroy();
        } catch (RuntimeException ignored) {
            // gone either way
        }
    }

    /** What the page says, from its own thread, handed to the main one; about an earlier clip: let go. */
    final class Bridge {
        @JavascriptInterface public void ready() {
            main.post(() -> {
                if (gone) return;
                ready = true;
                // the page was made with the first clip in it: its number now, and its length told (another cued
                // meanwhile: that one), and played if it was asked for meanwhile
                if (cued && id.equals(pageId) && start == pageStart && end == pageEnd) {
                    w.evaluateJavascript(String.format(Locale.ROOT, wantPlay ? "n=%d" : "told(%d)", n), null);
                } else if (cued) {
                    w.evaluateJavascript(String.format(Locale.ROOT, "cue('%s',%d,%d,%d)", id, start, end, n), null);
                }
                if (wantPlay) w.evaluateJavascript("play(" + n + ")", null);
            });
        }

        @JavascriptInterface public void state(int s, int of, double length) {
            main.post(() -> {
                if (gone || l == null || of != n && of != 0) return;
                if (!wantPlay) {
                    // made ready ahead: its length, before anything of YouTube's own has played
                    if (s == CUED && cued) l.cued((float) length);
                    return;
                }
                if (s == PLAYING) {
                    played = true;
                    l.playing((float) length);
                } else if (s == ENDED && played) {
                    l.ended();
                } else if (s == BUFFERING && played) {
                    l.buffering();
                } else if (!played && s != ENDED) {
                    l.loading();
                }
            });
        }

        @JavascriptInterface public void error(int code, int of) {
            main.post(() -> {
                if (gone || l == null || of != n && of != 0) return;
                l.failed(code);
            });
        }
    }
}
