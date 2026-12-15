package com.gathin.homefieldtv;

import com.gathin.broadcast.OkKey;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.TextPaint;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Toast;

import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.Names;
import com.gathin.homefieldtv.engine.Spoken;
import com.gathin.homefieldtv.prefs.ChannelEdits;
import com.gathin.homefieldtv.prefs.OtherPrefs;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Voice search (the approved still 13), over whatever screen it was asked from (the remote's microphone or search key,
 * or the microphone on Search): the microphone in the accent at the top with its glow, a waveform that moves with the
 * voice (Android's level of it, onRmsChanged), the words as they are heard ("harbourside…") and a line of help; then what
 * they find in three columns: Channels (each with its badge and what is on it now), Live now (programmes on now whose
 * title has the words, with how far in they are) and Films and series (posters). Matching is loose (Spoken): case,
 * accents, the playlists' "UK:", "HD" and "FHD", "and" and "&amp;", spoken numbers ("sports one" is "Sports 1"). The
 * search is the app's own (Library.search, Catalog.search, the guide), so a hidden category, a hidden playlist and the
 * parental lock's hidden channels stay out of it as they do on Search; a locked channel still asks for the PIN.
 *
 * <p>A channel's name said alone, with one channel that is that name (Spoken.tuneTo), is tuned to after TUNE_MS with a
 * note at the foot; Back stays here instead, with the results. Android's own recogniser (SpeechRecognizer) is used when
 * the TV has one, after the microphone is allowed (asked once, its reason given first); without one, or when the
 * microphone isn't allowed, Android's voice input screen (RecognizerIntent) is asked; with neither, a friendly line and
 * the keyboard's Search. Nothing heard is kept but the words of a search opened from it (Search's history, when on).
 */
final class VoiceScreen extends Screen implements RecognitionListener {
    /** Android's voice input's answer, and the microphone's permission asked. */
    static final int VOICE = 0x5EA3, MIC = 0x5EA4;
    /** The single-match tune waits this long for Back. */
    static final long TUNE_MS = 1_500L;
    /** Partial words are searched for once they rest this long. */
    static final long PARTIAL_MS = 300L;
    private static final int ASK = 0, LISTENING = 1, RESULTS = 2, NOTHING = 3, TROUBLE = 4;
    private static final int COL_CHANNELS = 0, COL_LIVE = 1, COL_TITLES = 2;
    /** The waveform's bars, and how many either side of the middle are in the accent. */
    static final int BARS = 55, LIT = 13;

    /** One result as drawn: its kind's column, what OK opens, its words, badge, colour, picture, progress. */
    static final class Card {
        final int column;
        final Object item;
        final String name, line, badge, logo, poster;
        final int colour;
        final float progress;

        Card(int column, Object item, String name, String line, String badge, String logo, String poster, int colour, float progress) {
            this.column = column;
            this.item = item;
            this.name = name == null ? "" : name;
            this.line = line == null ? "" : line;
            this.badge = badge == null ? "" : badge;
            this.logo = logo == null ? "" : logo;
            this.poster = poster == null ? "" : poster;
            this.colour = colour;
            this.progress = progress;
        }
    }

    private int state = LISTENING;
    private String heard = "";
    private boolean partial;
    private final List<List<Card>> columns = new ArrayList<>();
    private int col = -1, row;
    private final int[] first = new int[3];
    /** The voice's level, newest first (0 to 1): the waveform's bars from the middle out. */
    private final float[] levels = new float[BARS / 2 + 1];
    private SpeechRecognizer rec;
    private Page page;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable find = this::find;
    private int asked;
    /** The channel about to be tuned to (the single match), and when. */
    private Channel tuning;
    private long tuneAt;
    private final Runnable tune = this::tuneNow;
    private final Runnable tuneTick = new Runnable() {
        @Override public void run() {
            if (tuning == null) return;
            page.invalidate();
            h.postDelayed(this, 50);
        }
    };

    VoiceScreen(TvActivity tv) {
        super(tv);
        for (int i = 0; i < 3; i++) columns.add(new ArrayList<>());
    }

    @Override boolean overlay() {
        return true;
    }

    /** Over the live picture too, when it was asked for while a channel played full screen. */
    @Override boolean overVideo() {
        return true;
    }

    @Override View build() {
        page = new Page(tv);
        return page;
    }

    @Override void opening() {
        page.setAlpha(0f);
        page.animate().alpha(1f).setDuration(Motion.lite() ? 0 : Look07.FADE_MS).start();
        // The films and series read back if they were let go while only live TV showed.
        Catalog.get(tv).wake();
        listen();
    }

    @Override boolean closing(Runnable done) {
        stopListening();
        page.animate().alpha(0f).setDuration(Motion.lite() ? 0 : Look07.FADE_MS).withEndAction(done).start();
        return true;
    }

    @Override void hidden() {
        h.removeCallbacks(find);
        cancelTune();
        // Out of sight (Android's voice input in front, the app left): the recogniser let go; it is made again to listen.
        if (rec != null && state == LISTENING) stopListening();
    }

    // ---- listening --------------------------------------------------------------------------------------------------

    /** Listening: the TV's recogniser after the microphone is allowed, else Android's voice input, else the keyboard. */
    void listen() {
        cancelTune();
        heard = "";
        partial = true;
        java.util.Arrays.fill(levels, 0f);
        if (Exec.inline) {
            state = LISTENING;
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(tv)) {
            voiceInput();
            return;
        }
        if (tv.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            boolean told = prefs(tv).getBoolean("mic.asked", false);
            if (!told || tv.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
                // The reason first (OK goes on to Android's own question).
                state = ASK;
                page.invalidate();
            } else {
                voiceInput();
            }
            return;
        }
        recognise();
    }

    private static android.content.SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("voice", Context.MODE_PRIVATE);
    }

    /** Android asked for the microphone, the reason given. */
    private void askMic() {
        prefs(tv).edit().putBoolean("mic.asked", true).apply();
        try {
            tv.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, MIC);
        } catch (RuntimeException e) {
            voiceInput();
        }
    }

    /** The microphone answered (TvActivity.onRequestPermissionsResult): listening, or Android's voice input instead. */
    static boolean permission(TvActivity tv, int request, int[] results) {
        if (request != MIC) return false;
        if (!(tv.top() instanceof VoiceScreen)) return true;
        VoiceScreen v = (VoiceScreen) tv.top();
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) v.recognise();
        else v.voiceInput();
        return true;
    }

    private void recognise() {
        stopListening();
        state = LISTENING;
        try {
            rec = SpeechRecognizer.createSpeechRecognizer(tv);
            rec.setRecognitionListener(this);
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, tv.getPackageName());
            rec.startListening(i);
        } catch (RuntimeException e) {
            stopListening();
            voiceInput();
            return;
        }
        page.invalidate();
    }

    private void stopListening() {
        SpeechRecognizer r = rec;
        rec = null;
        if (r == null) return;
        try {
            r.cancel();
            r.destroy();
        } catch (RuntimeException ignored) {
            // already let go
        }
    }

    /** Android's own voice input screen (no recogniser for apps, or no microphone allowed); none: the keyboard. */
    private void voiceInput() {
        stopListening();
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PROMPT, "Search Homefield");
        try {
            tv.startActivityForResult(i, VOICE);
            state = LISTENING;
            page.invalidate();
        } catch (ActivityNotFoundException | SecurityException e) {
            keyboard();
        }
    }

    /** No voice on this TV: a friendly line, and Search with its keyboard in this one's place. */
    private void keyboard() {
        Toast.makeText(tv, "This TV can't listen for apps, so here's the keyboard instead", Toast.LENGTH_LONG).show();
        if (tv.isTop(this)) tv.pop();
        tv.openSearch();
    }

    /** Android's voice input answered (TvActivity.onActivityResult): its words searched for, or this closed. */
    static boolean heard(TvActivity tv, int request, int result, Intent data) {
        if (request != VOICE) return false;
        if (!(tv.top() instanceof VoiceScreen)) return true;
        VoiceScreen v = (VoiceScreen) tv.top();
        List<String> said = result == android.app.Activity.RESULT_OK && data != null
                ? data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS) : null;
        if (said == null || said.isEmpty()) {
            tv.pop();
            return true;
        }
        v.said(said.get(0), true);
        return true;
    }

    // ---- RecognitionListener (the main thread) ---------------------------------------------------------------------

    @Override public void onReadyForSpeech(Bundle params) {
        state = LISTENING;
        page.invalidate();
    }

    @Override public void onBeginningOfSpeech() {}

    @Override public void onRmsChanged(float rmsdB) {
        level(Math.max(0f, Math.min(1f, (rmsdB + 2f) / 12f)));
    }

    @Override public void onBufferReceived(byte[] buffer) {}

    @Override public void onEndOfSpeech() {
        level(0f);
    }

    @Override public void onError(int error) {
        stopListening();
        if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
            voiceInput();
            return;
        }
        if (!heard.isEmpty() && hasResults()) {
            said(heard, true);
            return;
        }
        state = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ? NOTHING : TROUBLE;
        page.invalidate();
    }

    @Override public void onResults(Bundle results) {
        List<String> got = results == null ? null : results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        stopListening();
        if (got == null || got.isEmpty()) {
            state = NOTHING;
            page.invalidate();
            return;
        }
        said(got.get(0), true);
    }

    @Override public void onPartialResults(Bundle partialResults) {
        List<String> got = partialResults == null ? null : partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (got == null || got.isEmpty() || got.get(0).trim().isEmpty()) return;
        said(got.get(0), false);
    }

    @Override public void onEvent(int eventType, Bundle params) {}

    /** The voice's level now: the waveform moves out from the middle. */
    void level(float l) {
        System.arraycopy(levels, 0, levels, 1, levels.length - 1);
        levels[0] = l * 0.65f + levels[1] * 0.35f;
        if (page != null) page.invalidate();
    }

    /** Words heard: partial ones searched for once they rest, the final ones at once (and maybe tuned to). */
    void said(String words, boolean last) {
        heard = words == null ? "" : words.trim();
        partial = !last;
        if (last) state = RESULTS;
        h.removeCallbacks(find);
        if (last || Exec.inline) find();
        else h.postDelayed(find, PARTIAL_MS);
        page.invalidate();
    }

    // ---- searching (Exec.work) ----------------------------------------------------------------------------------------

    private void find() {
        String words = heard;
        boolean last = !partial;
        int ask = ++asked;
        Context app = tv.getApplicationContext();
        Library lib = Library.get(tv);
        Catalog cat = Catalog.get(tv);
        long now = System.currentTimeMillis();
        // On the quiet thread (background priority: never the picture's time), hurried while the family waits for it.
        Exec.quiet(() -> {
            long t0 = SystemClock.elapsedRealtime();
            Spoken.Groups<Channel, SearchScreen.Airing, Catalog.Title> g = find(app, lib, cat, words, now);
            // HFPerf: how long the results took to build, and what they came to.
            com.gathin.homefieldtv.engine.Perf.ms("voice.results", SystemClock.elapsedRealtime() - t0,
                    (last ? "final" : "partial") + " ch=" + g.channels.size() + " live=" + g.live.size() + " titles=" + g.titles.size());
            Runnable show = () -> {
                if (ask == asked) show(g, last);
            };
            if (Exec.inline) show.run();
            else Exec.main(show);
        });
        Exec.hurryQuiet();
    }

    /**
     * What the words find, in voice search's three columns (any thread off the main one): the channels by their names
     * (the playlist's or the family's own for it), the programmes on now by their titles, the films and series by their
     * names, through the app's own searches and lists.
     */
    static Spoken.Groups<Channel, SearchScreen.Airing, Catalog.Title> find(Context app, Library lib, Catalog cat, String said, long now) {
        Spoken.Query q = Spoken.query(said);
        List<Channel> channels = new ArrayList<>();
        List<SearchScreen.Airing> live = new ArrayList<>();
        List<Catalog.Title> titles = new ArrayList<>();
        if (q.empty()) return Spoken.group(q, channels, c -> c.name, c -> c.key, live, a -> "", a -> "", titles, t -> t.name, t -> t.key);
        String plain = Names.plain(said == null ? "" : said).toLowerCase(Locale.ROOT).trim();
        // The channels Search would find for the words as said and as made plain, then every listed one read loosely.
        channels.addAll(lib.search(q.words, Spoken.CHANNELS_MAX * 4));
        if (!plain.equals(q.words)) channels.addAll(lib.search(plain, Spoken.CHANNELS_MAX * 4));
        String hint = hint(q);
        for (Channel c : lib.all()) {
            if (ChannelEdits.hidden(c.key)) continue;
            Guide.Schedule s = lib.schedule(c.key);
            if (hint == null || c.name.toLowerCase(Locale.ROOT).contains(hint) || ChannelEdits.name(c).toLowerCase(Locale.ROOT).contains(hint)) {
                channels.add(c);
            }
            // What is on it now, called that.
            int at = s == null ? -1 : s.at(now);
            if (at >= 0 && s.title[at] != null && (hint == null || s.title[at].toLowerCase(Locale.ROOT).contains(hint))) {
                live.add(new SearchScreen.Airing(c, s, at));
            }
        }
        for (String w : plain.equals(q.words) ? new String[]{q.words} : new String[]{q.words, plain}) {
            titles.addAll(cat.search(w, false, Spoken.TITLES_MAX * 2));
            titles.addAll(cat.search(w, true, Spoken.TITLES_MAX * 2));
        }
        // Ended programmes never show; the one on now ends soonest first among equals (the guide's order).
        live.sort((a, b) -> Long.compare(a.schedule.stop[a.at], b.schedule.stop[b.at]));
        return Spoken.group(q, channels, c -> best(q, c), c -> c.key,
                live, a -> a.schedule.title[a.at], a -> a.channel.key + "@" + a.at,
                titles, t -> t.name, t -> t.key);
    }

    /** The channel's name that reads closer to the words: the playlist's or the family's own for it. */
    private static String best(Spoken.Query q, Channel c) {
        String own = ChannelEdits.name(c);
        return own.equals(c.name) || Spoken.channelScore(q, c.name) >= Spoken.channelScore(q, own) ? c.name : own;
    }

    /**
     * A word every name worth reading has in it, so most of thousands of channels are passed over at a glance: the
     * longest word said of three letters or more that isn't a figure (null: none, every name read).
     */
    static String hint(Spoken.Query q) {
        String best = null;
        for (String t : q.tokens) {
            if (t.length() < 3 || Character.isDigit(t.charAt(0))) continue;
            // "sports" also finds "sport", "harbourside" also "harbour side" (only the start is looked for).
            String head = t.substring(0, Math.min(t.length(), 4));
            if (best == null || head.length() > best.length()) best = head;
        }
        return best;
    }

    private void show(Spoken.Groups<Channel, SearchScreen.Airing, Catalog.Title> g, boolean last) {
        long now = System.currentTimeMillis();
        Library lib = Library.get(tv);
        List<Card> ch = new ArrayList<>(), on = new ArrayList<>(), ti = new ArrayList<>();
        for (Channel c : g.channels) {
            Guide.Schedule s = lib.schedule(c.key);
            int at = s == null ? -1 : s.at(now);
            String line = at >= 0 ? s.title[at] + " now" : "";
            if (at >= 0 && at + 1 < s.start.length && s.title[at + 1] != null) {
                String later = s.title[at + 1];
                if (Spoken.score(g.query, later) > 0) line = later + " at " + LiveText.hm(s.start[at + 1]);
            }
            ch.add(new Card(COL_CHANNELS, c, ChannelEdits.name(c), line, initials(ChannelEdits.name(c)), logo(c), "", colour(c.name), 0f));
        }
        for (SearchScreen.Airing a : g.live) {
            long start = a.schedule.start[a.at], stop = a.schedule.stop[a.at];
            float p = stop > start ? Math.max(0f, Math.min(1f, (now - start) / (float) (stop - start))) : 0f;
            String name = ChannelEdits.name(a.channel);
            on.add(new Card(COL_LIVE, a, a.schedule.title[a.at], name + " · " + LiveText.mins(stop - now) + " left",
                    initials(name), logo(a.channel), "", colour(a.channel.name), p));
        }
        for (Catalog.Title t : g.titles) {
            String genre = PosterArt.genreOf(t.category);
            String line = t.year + (t.year.isEmpty() || genre.isEmpty() ? "" : " · ") + genre;
            if (line.isEmpty()) line = t.series ? "Series" : "Film";
            ti.add(new Card(COL_TITLES, t, t.name, line, "", "", t.poster, colour(t.name), 0f));
        }
        set(ch, on, ti);
        if (last) {
            state = g.empty() ? NOTHING : RESULTS;
            if (g.tune != null) startTune(g.tune);
            else into();
        }
        page.invalidate();
    }

    private static String logo(Channel c) {
        return com.gathin.homefieldtv.engine.LogoPack.url(c);
    }

    /** The results' cards in their columns (previews and tests set them directly). */
    void set(List<Card> channels, List<Card> live, List<Card> titles) {
        columns.get(COL_CHANNELS).clear();
        columns.get(COL_CHANNELS).addAll(channels);
        columns.get(COL_LIVE).clear();
        columns.get(COL_LIVE).addAll(live);
        columns.get(COL_TITLES).clear();
        columns.get(COL_TITLES).addAll(titles);
        java.util.Arrays.fill(first, 0);
        if (col >= 0 && columns.get(col).isEmpty()) col = -1;
        if (col >= 0) row = Math.min(row, columns.get(col).size() - 1);
    }

    private boolean hasResults() {
        for (List<Card> c : columns) if (!c.isEmpty()) return true;
        return false;
    }

    /** The remote into the results: Live now first, as the still has it, else the first column with something. */
    private void into() {
        if (col >= 0) return;
        int[] order = {COL_LIVE, COL_CHANNELS, COL_TITLES};
        for (int c : order) {
            if (!columns.get(c).isEmpty()) {
                col = c;
                row = 0;
                return;
            }
        }
    }

    /** Previews and tests: the words heard, whether still listening, the remote on a card (column -1: none). */
    void preview(String words, boolean listening, int column, int index, float[] wave) {
        heard = words;
        partial = listening;
        state = listening ? LISTENING : hasResults() ? RESULTS : NOTHING;
        col = column;
        row = index;
        if (wave != null) System.arraycopy(wave, 0, levels, 0, Math.min(wave.length, levels.length));
        page.invalidate();
    }

    /** Previews and tests: the tune's note up for this channel. */
    void previewTune(Channel c) {
        tuning = c;
        tuneAt = SystemClock.uptimeMillis() + TUNE_MS / 2;
        page.invalidate();
    }

    // ---- the single match: tuned to after a moment ------------------------------------------------------------------

    private void startTune(Channel c) {
        cancelTune();
        tuning = c;
        tuneAt = SystemClock.uptimeMillis() + TUNE_MS;
        h.postDelayed(tune, TUNE_MS);
        h.post(tuneTick);
        into();
    }

    private void cancelTune() {
        h.removeCallbacks(tune);
        h.removeCallbacks(tuneTick);
        if (tuning != null) {
            tuning = null;
            if (page != null) page.invalidate();
        }
    }

    private void tuneNow() {
        Channel c = tuning;
        cancelTune();
        if (c == null || !tv.isTop(this)) return;
        remember();
        tv.pop();
        tv.watch(c);
    }

    /** Channel being tuned to (tests). */
    Channel tuning() {
        return tuning;
    }

    // ---- the remote ---------------------------------------------------------------------------------------------------

    @Override boolean key(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_SEARCH || code == KeyEvent.KEYCODE_VOICE_ASSIST) {
            if (e.getRepeatCount() == 0) {
                col = -1;
                listen();
                page.invalidate();
            }
            return true;
        }
        boolean up = code == KeyEvent.KEYCODE_DPAD_UP, down = code == KeyEvent.KEYCODE_DPAD_DOWN;
        boolean left = code == KeyEvent.KEYCODE_DPAD_LEFT, right = code == KeyEvent.KEYCODE_DPAD_RIGHT;
        if (!(up || down || left || right)) return true;
        cancelTune();
        if (!hasResults()) return true;
        if (col < 0) {
            // Into the results: what was heard so far stands.
            if (state == LISTENING && rec != null) rec.stopListening();
            into();
            page.invalidate();
            return true;
        }
        List<Card> cards = columns.get(col);
        if (col == COL_TITLES) {
            if (left && row > 0) row--;
            else if (left) move(-1);
            else if (right && row < cards.size() - 1) row++;
        } else if (up && row > 0) {
            row--;
        } else if (down && row < cards.size() - 1) {
            row++;
        } else if (left) {
            move(-1);
        } else if (right) {
            move(1);
        }
        page.invalidate();
        return true;
    }

    /** To the next column with something in it that way. */
    private void move(int dir) {
        for (int c = col + dir; c >= 0 && c < 3; c += dir) {
            if (columns.get(c).isEmpty()) continue;
            col = c;
            row = Math.min(row, columns.get(c).size() - 1);
            if (c == COL_TITLES && dir > 0) row = 0;
            return;
        }
    }

    @Override void ok() {
        if (tuning != null) {
            tuneNow();
            return;
        }
        switch (state) {
            case ASK:
                askMic();
                return;
            case NOTHING:
            case TROUBLE:
                listen();
                page.invalidate();
                return;
            default:
                break;
        }
        if (col < 0) {
            // Listening: OK means that's all.
            if (rec != null) rec.stopListening();
            return;
        }
        Card c = columns.get(col).get(row);
        remember();
        tv.pop();
        if (c.item instanceof Channel) tv.watch((Channel) c.item);
        else if (c.item instanceof SearchScreen.Airing) tv.watch(((SearchScreen.Airing) c.item).channel);
        else if (c.item instanceof Catalog.Title) tv.openTitle((Catalog.Title) c.item);
    }

    @Override boolean back() {
        if (tuning != null) {
            // Stay here, with the results.
            cancelTune();
            return true;
        }
        return false;
    }

    /** The words kept in Search's history (when it is on), as a search opened from them. */
    private void remember() {
        if (!heard.isEmpty() && OtherPrefs.showHistory(tv)) OtherPrefs.remember(tv, heard);
    }

    // ---- drawing --------------------------------------------------------------------------------------------------------

    /** A badge's letters from a channel's name ("Sports One HD" → "S1", "Field TV" → "F"). */
    static String initials(String name) {
        List<String> words = new ArrayList<>();
        for (String w : Spoken.words(name).split(" ")) if (!w.isEmpty() && !w.equals("tv") && !w.equals("channel")) words.add(w);
        if (words.isEmpty()) return "";
        StringBuilder b = new StringBuilder();
        b.append(Character.toUpperCase(words.get(0).charAt(0)));
        for (int i = 1; i < words.size() && b.length() < 3; i++) {
            String w = words.get(i);
            if (Character.isDigit(w.charAt(0))) b.append(w);
        }
        return b.length() > 3 ? b.substring(0, 3) : b.toString();
    }

    private static final int[] COLOURS = {0xFF2F6FDB, 0xFF3BA55C, 0xFF7A4FD0, 0xFF1F9BA8, 0xFFD0573A, 0xFFB8862E};

    /** A name's own colour from the badges' few (the same name, the same colour). */
    static int colour(String name) {
        return COLOURS[Math.floorMod(Names.key(name).hashCode(), COLOURS.length)];
    }

    private static final String HINT = "try “Sports One”, a programme or the name of a film";

    private final class Page extends View {
        private final Paint scrim = new Paint(), amber = Ui.fill(Look07.AMBER), glow = Ui.fill(Look07.AMBER), bar = Ui.fill(Look07.L3),
                card = Ui.fill(0x1FFFFFFF), ring = Ui.stroke(Look07.L1, Ui.f(4f)), white = Ui.fill(Look07.L1),
                red = Ui.fill(Look07.RED), track = Ui.fill(0x33FFFFFF), shade = new Paint(), pic = new Paint(Paint.FILTER_BITMAP_FLAG),
                art = new Paint(Paint.ANTI_ALIAS_FLAG), dark = Ui.fill(0x8C000000), panel = Ui.fill(0xF21C1C22);
        private final TextPaint quote = Type.paint(Type.H1, Type.BOLD, Look07.L1), dots = Type.paint(Type.H1, Type.BOLD, Look07.AMBER),
                hint = Type.paint(Type.SUB, Type.MEDIUM, Look07.L2), head = Type.paint(Type.H3, Type.BOLD, Look07.L1),
                count = Type.paint(Type.CAP, Type.MEDIUM, Look07.L3), name = Type.paint(Type.ROW07, Type.SEMIBOLD, Look07.L1),
                line = Type.paint(Type.CAPTION_SUB, Type.MEDIUM, Look07.L2), badge = Type.paint(Type.ROW07, Type.EXTRABOLD, Look07.L1),
                small = Type.paint(Type.CHIP07, Type.EXTRABOLD, Look07.L1), big = Type.paint(Type.H3, Type.BOLD, Look07.L1),
                caption = Type.paint(Type.CAPTION, Type.BOLD, Look07.L1), sub = Type.paint(Type.CAPTION_SUB, Type.MEDIUM, Look07.L3);
        private final RectF r = new RectF();
        private final Runnable redraw = this::invalidate;

        Page(Context c) {
            super(c);
            art.setStyle(Paint.Style.FILL);
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            scrim.setShader(new LinearGradient(0, 0, 0, h, new int[]{0xF5060609, 0xEB060609, 0xF7060609},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            shade.setShader(new LinearGradient(0, 0, 0, Ui.f(212f), new int[]{0, 0xB3000000}, null, Shader.TileMode.CLAMP));
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            c.drawRect(0, 0, w, h, scrim);
            float cx = w / 2f;
            mic(c, cx, Ui.f(120f));
            wave(c, cx, Ui.f(262f));
            words(c, cx);
            if (state == RESULTS || state == LISTENING && hasResults()) results(c);
            if (tuning != null) tuneNote(c, w, h);
        }

        /** The microphone in the accent, its glow growing with the voice. */
        private void mic(Canvas c, float cx, float cy) {
            boolean on = state == LISTENING && rec != null || state == LISTENING && Exec.inline && partial;
            float l = on ? levels[0] : 0f;
            glow.setAlpha(on ? 38 : 20);
            c.drawCircle(cx, cy, Ui.f(104f + 10f * l), glow);
            glow.setAlpha(on ? 64 : 30);
            c.drawCircle(cx, cy, Ui.f(84f + 6f * l), glow);
            amber.setAlpha(state == LISTENING ? 255 : 200);
            c.drawCircle(cx, cy, Ui.f(64f), amber);
            Icons07.draw(c, Icons07.MIC, cx, cy, Ui.f(58f), Look07.AMBER_INK);
        }

        /** The waveform: bars from the middle out, the voice's newest level in the middle, the accent's in the middle. */
        private void wave(Canvas c, float cx, float cy) {
            float bw = Ui.f(6f), step = Ui.f(12.2f), most = Ui.f(44f);
            int half = BARS / 2;
            for (int i = -half; i <= half; i++) {
                int d = Math.abs(i);
                float env = (float) Math.cos(d / (float) (half + 1) * Math.PI / 2);
                // A little life in each bar (a fixed ripple), so the line isn't a smooth hill.
                float ripple = 0.55f + 0.45f * (float) Math.abs(Math.sin(i * 1.7 + d * 0.9));
                float v = levels[Math.min(d, levels.length - 1)] * env * ripple;
                float bh = Math.max(bw, most * 2f * v);
                float x = cx + i * step;
                Paint p = d <= LIT && v > 0.02f ? amber : bar;
                if (p == amber) amber.setAlpha(255);
                c.drawRoundRect(x - bw / 2f, cy - bh / 2f, x + bw / 2f, cy + bh / 2f, bw / 2f, bw / 2f, p);
            }
        }

        /** What was heard, and the line under it. */
        private void words(Canvas c, float cx) {
            String said, help;
            switch (state) {
                case ASK:
                    said = "Allow the microphone?";
                    help = "Homefield needs it to hear your search. Android asks once; nothing you say is kept · OK to continue";
                    break;
                case NOTHING:
                    said = heard.isEmpty() ? "Didn't catch that" : "“" + heard + "”";
                    help = heard.isEmpty() ? "OK to try again · Back to close" : "Nothing found for that · OK to try again";
                    break;
                case TROUBLE:
                    said = "Voice search stopped";
                    help = "The TV's speech service didn't answer · OK to try again · Back to close";
                    break;
                default:
                    said = heard.isEmpty() ? "Listening…" : "“" + heard + (partial ? "" : "”");
                    help = partial ? "Listening · " + HINT : "OK to watch · the microphone to search again · Back to close";
                    break;
            }
            float base = Ui.f(380f);
            String fit = Ui.fit(said, quote, Ui.f(1500f));
            if (state == LISTENING && partial && !heard.isEmpty()) {
                // The words so far, the dots after them in the accent, and the closing quote.
                String tail = "…”";
                float tw = quote.measureText(fit) + dots.measureText("…") + quote.measureText("”");
                float x = cx - tw / 2f;
                OkKey.text(c, fit, x, base, quote);
                x += quote.measureText(fit);
                OkKey.text(c, "…", x, base, dots);
                x += dots.measureText("…");
                OkKey.text(c, tail.substring(1), x, base, quote);
            } else {
                OkKey.text(c, fit, cx - quote.measureText(fit) / 2f, base, quote);
            }
            String hl = Ui.fit(help, hint, Ui.f(1700f));
            OkKey.text(c, hl, cx - hint.measureText(hl) / 2f, Ui.f(422f), hint);
        }

        private void results(Canvas c) {
            float top = Ui.f(468f);
            heading(c, "Channels", columns.get(COL_CHANNELS).size(), Ui.f(90f), top);
            heading(c, "Live now", columns.get(COL_LIVE).size(), Ui.f(600f), top);
            heading(c, titlesHeading(), columns.get(COL_TITLES).size(), Ui.f(1250f), top);
            channels(c, Ui.f(90f), Ui.f(505f), Ui.f(460f));
            live(c, Ui.f(600f), Ui.f(497f), Ui.f(600f));
            titles(c, Ui.f(1250f), Ui.f(505f));
        }

        private String titlesHeading() {
            boolean films = false, series = false;
            for (Card k : columns.get(COL_TITLES)) {
                if (k.item instanceof Catalog.Title && ((Catalog.Title) k.item).series) series = true;
                else films = true;
            }
            return films && series ? "Films and series" : series ? "Series" : "Films";
        }

        private void heading(Canvas c, String words, int n, float x, float base) {
            OkKey.text(c, words, x, base, head);
            OkKey.text(c, String.valueOf(n), x + head.measureText(words) + Ui.f(14f), base, count);
        }

        /** The first card shown in a column, so the one with the remote is in view. */
        private int window(int column, int visible) {
            int f = first[column];
            if (col == column) {
                if (row < f) f = row;
                if (row >= f + visible) f = row - visible + 1;
            }
            first[column] = Math.max(0, f);
            return first[column];
        }

        private void channels(Canvas c, float x, float y, float w) {
            List<Card> list = columns.get(COL_CHANNELS);
            float hgt = Ui.f(92f), gap = Ui.f(12f);
            int from = window(COL_CHANNELS, 4);
            for (int i = from; i < list.size() && i < from + 4; i++) {
                Card k = list.get(i);
                float t = y + (i - from) * (hgt + gap);
                r.set(x, t, x + w, t + hgt);
                boolean here = col == COL_CHANNELS && row == i;
                card.setColor(here ? 0x33FFFFFF : 0x1FFFFFFF);
                c.drawRoundRect(r, Ui.f(Look07.R_ROW), Ui.f(Look07.R_ROW), card);
                if (here) c.drawRoundRect(r, Ui.f(Look07.R_ROW), Ui.f(Look07.R_ROW), ring);
                r.set(x + Ui.f(18f), t + Ui.f(14f), x + Ui.f(118f), t + hgt - Ui.f(14f));
                badge(c, k, r, badge);
                float tx = x + Ui.f(134f), room = w - Ui.f(150f);
                OkKey.text(c, Ui.fit(k.name, name, room), tx, t + Ui.f(42f), name);
                if (!k.line.isEmpty()) OkKey.text(c, Ui.fit(k.line, line, room), tx, t + Ui.f(70f), line);
            }
        }

        /** A channel's badge: its logo on a dark tile when it has one (and it has come), else its colour and letters. */
        private void badge(Canvas c, Card k, RectF box, TextPaint letters) {
            float rad = Ui.f(12f);
            Bitmap b = k.logo.isEmpty() ? null : Pics.get(k.logo, Math.round(box.width() * 0.8f), Math.round(box.height() * 0.8f), Pics.FIT, redraw);
            if (b != null) {
                art.setColor(0xFF15161C);
                c.drawRoundRect(box, rad, rad, art);
                c.drawBitmap(b, box.centerX() - b.getWidth() / 2f, box.centerY() - b.getHeight() / 2f, pic);
                return;
            }
            art.setColor(k.colour);
            c.drawRoundRect(box, rad, rad, art);
            String t = k.badge;
            OkKey.text(c, t, box.centerX() - letters.measureText(t) / 2f, Type.centred(letters, box.centerY()), letters);
        }

        private void live(Canvas c, float x, float y, float w) {
            List<Card> list = columns.get(COL_LIVE);
            float hgt = Ui.f(212f), gap = Ui.f(18f), rad = Ui.f(Look07.R_CARD);
            int from = window(COL_LIVE, 2);
            for (int i = from; i < list.size() && i < from + 2; i++) {
                Card k = list.get(i);
                float t = y + (i - from) * (hgt + gap);
                r.set(x, t, x + w, t + hgt);
                boolean here = col == COL_LIVE && row == i;
                int save = c.save();
                c.translate(x, t);
                // The card: the channel's colour fading to the dark, a soft round light in it.
                art.setShader(new LinearGradient(0, 0, w, hgt, new int[]{mix(k.colour, 0xFF0B0F18, 0.55f), 0xFF0B0F18},
                        null, Shader.TileMode.CLAMP));
                r.set(0, 0, w, hgt);
                c.drawRoundRect(r, rad, rad, art);
                art.setShader(null);
                art.setColor(0x14FFFFFF);
                c.drawCircle(w * 0.6f, hgt * 0.36f, hgt * 0.32f, art);
                c.drawRect(0, 0, w, hgt, dark);
                // The badge and LIVE.
                r.set(Ui.f(20f), Ui.f(24f), Ui.f(84f), Ui.f(58f));
                badge(c, k, r, small);
                r.set(Ui.f(94f), Ui.f(27f), Ui.f(94f) + small.measureText("● LIVE") + Ui.f(20f), Ui.f(55f));
                c.drawRoundRect(r, Ui.f(8f), Ui.f(8f), red);
                OkKey.text(c, "● LIVE", r.left + Ui.f(10f), Type.centred(small, r.centerY()), small);
                OkKey.text(c, Ui.fit(k.name, big, w - Ui.f(40f)), Ui.f(20f), Ui.f(100f), big);
                OkKey.text(c, Ui.fit(k.line, line, w - Ui.f(40f)), Ui.f(20f), Ui.f(132f), line);
                // How far in.
                float bt = hgt - Ui.f(12f);
                c.drawRect(Ui.f(8f), bt, w - Ui.f(8f), bt + Ui.f(6f), track);
                amber.setAlpha(255);
                c.drawRect(Ui.f(8f), bt, Ui.f(8f) + (w - Ui.f(16f)) * k.progress, bt + Ui.f(6f), amber);
                c.restoreToCount(save);
                if (here) {
                    r.set(x - Ui.f(6f), t - Ui.f(6f), x + w + Ui.f(6f), t + hgt + Ui.f(6f));
                    c.drawRoundRect(r, rad + Ui.f(6f), rad + Ui.f(6f), ring);
                }
            }
        }

        private void titles(Canvas c, float x, float y) {
            List<Card> list = columns.get(COL_TITLES);
            float pw = Ui.f(186f), ph = Ui.f(268f), gap = Ui.f(20f), rad = Ui.f(Look07.R_POSTER);
            int from = window(COL_TITLES, 3);
            for (int i = from; i < list.size() && i < from + 3; i++) {
                Card k = list.get(i);
                float l = x + (i - from) * (pw + gap);
                r.set(l, y, l + pw, y + ph);
                Bitmap b = k.poster.isEmpty() ? null : Pics.get(k.poster, Math.round(pw), Math.round(ph), Pics.CROP, redraw);
                int save = c.save();
                c.clipRect(r);
                if (b != null) {
                    c.drawBitmap(b, null, r, pic);
                } else {
                    poster(c, k, l, y, pw, ph);
                }
                c.restoreToCount(save);
                boolean here = col == COL_TITLES && row == i;
                if (here) {
                    r.set(l - Ui.f(5f), y - Ui.f(5f), l + pw + Ui.f(5f), y + ph + Ui.f(5f));
                    c.drawRoundRect(r, rad + Ui.f(5f), rad + Ui.f(5f), ring);
                }
                OkKey.text(c, Ui.fit(k.name, caption, pw), l, y + ph + Ui.f(36f), caption);
                OkKey.text(c, Ui.fit(k.line, sub, pw), l, y + ph + Ui.f(60f), sub);
            }
        }

        /** A poster drawn when there is no picture: the title's colour, a moon and a figure, its name at the foot. */
        private void poster(Canvas c, Card k, float l, float t, float pw, float ph) {
            art.setShader(new LinearGradient(l, t, l, t + ph, new int[]{mix(k.colour, 0xFF0D1B2A, 0.5f), 0xFF101828},
                    null, Shader.TileMode.CLAMP));
            c.drawRect(l, t, l + pw, t + ph, art);
            art.setShader(null);
            art.setColor(0x26FFFFFF);
            c.drawCircle(l + pw * 0.62f, t + ph * 0.3f, pw * 0.42f, art);
            art.setColor(0xFFF1D2AE);
            c.drawCircle(l + pw * 0.72f, t + ph * 0.36f, pw * 0.22f, art);
            art.setColor(0xCC0B0F18);
            c.drawCircle(l + pw * 0.3f, t + ph * 0.38f, pw * 0.13f, art);
            c.drawRoundRect(l + pw * 0.08f, t + ph * 0.5f, l + pw * 0.52f, t + ph * 1.1f, pw * 0.2f, pw * 0.2f, art);
            c.save();
            c.translate(l, t + ph - Ui.f(212f));
            c.drawRect(0, 0, pw, Ui.f(212f), shade);
            c.restore();
            OkKey.text(c, Ui.fit(k.name, caption, pw - Ui.f(24f)), l + Ui.f(12f), t + ph - Ui.f(18f), caption);
        }

        /** The single match about to be tuned to: a note at the foot with the moment running out under it. */
        private void tuneNote(Canvas c, float w, float h) {
            String words = "Tuning to " + ChannelEdits.name(tuning) + " · Back to stay here";
            float tw = name.measureText(words), pad = Ui.f(36f), hgt = Ui.f(76f);
            float l = (w - tw) / 2f - pad, t = h - Ui.f(150f);
            r.set(l, t, l + tw + 2 * pad, t + hgt);
            c.drawRoundRect(r, hgt / 2f, hgt / 2f, panel);
            OkKey.text(c, words, l + pad, Type.centred(name, t + hgt / 2f - Ui.f(4f)), name);
            float left = Math.max(0f, Math.min(1f, (tuneAt - SystemClock.uptimeMillis()) / (float) TUNE_MS));
            float bl = l + pad, br = l + tw + pad, bt = t + hgt - Ui.f(16f);
            c.drawRect(bl, bt, br, bt + Ui.f(4f), track);
            amber.setAlpha(255);
            c.drawRect(bl, bt, bl + (br - bl) * (1f - left), bt + Ui.f(4f), amber);
        }
    }

    /** Two colours mixed: a's share t. */
    static int mix(int a, int b, float t) {
        int ar = a >> 16 & 0xFF, ag = a >> 8 & 0xFF, ab = a & 0xFF, br = b >> 16 & 0xFF, bg = b >> 8 & 0xFF, bb = b & 0xFF;
        return 0xFF000000 | Math.round(ar * t + br * (1 - t)) << 16 | Math.round(ag * t + bg * (1 - t)) << 8 | Math.round(ab * t + bb * (1 - t));
    }
}
