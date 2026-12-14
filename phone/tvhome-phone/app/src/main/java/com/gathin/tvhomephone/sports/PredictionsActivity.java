package com.gathin.tvhomephone.sports;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.gathin.broadcast.FamilyPicks;
import com.gathin.tvhomephone.R;
import com.gathin.tvhomephone.SyncStore;
import com.gathin.tvhomephone.home.Type;
import com.gathin.tvhomephone.sync.TvProfile;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Family predictions for one game (FamilyPicks): the game's card with a score stepper for each side, who is picking (the
 * TVs' profiles as chips), Save my pick; the family's picks so far, hidden until kick-off (a tick for each one in, "Not
 * yet" for the rest), shown once it has kicked off and scored once a TV has the result; and the season's table. Picks
 * lock at the real kick-off. Opened from a game's page and from a game's card before kick-off.
 */
public class PredictionsActivity extends AppCompatActivity {
    private static final String GAME = "game", PREFS = "predictions", WHO = "who";
    private static final int AMBER = 0xFFFFB547, INK = 0xFF1E1606, PANEL = 0xFF1C1F2E, GROUND = 0xFF111218;

    private Game game;
    private String who = "";
    private int home, away;
    private boolean touched;
    private LinearLayout body;
    private TextView save;
    private final Runnable onSync = this::paint;

    public static Intent intent(Context c, Game g) {
        return new Intent(c, PredictionsActivity.class).putExtra(GAME, g.json().toString()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            game = Game.from(new JSONObject(getIntent().getStringExtra(GAME)));
        } catch (JSONException | NullPointerException e) {
            finish();
            return;
        }
        who = getSharedPreferences(PREFS, MODE_PRIVATE).getString(WHO, TvProfile.tag(this));
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(GROUND);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        body = Ui.column(this);
        int side = Math.max(Ui.dp(this, 16), (getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 560)) / 2);
        body.setPadding(side, Ui.dp(this, 16), side, Ui.dp(this, 120));
        scroll.addView(body);
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        save = Ui.text(this, "Save my pick", 20, INK, true);
        save.setTypeface(Type.jakarta(this, 800));
        save.setGravity(Gravity.CENTER);
        save.setBackground(Ui.fill(this, AMBER, 30));
        save.setOnClickListener(v -> save());
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(-1, Ui.dp(this, 60), Gravity.BOTTOM);
        sp.setMargins(side, 0, side, Ui.dp(this, 22));
        root.addView(save, sp);
        setContentView(root);
        loadPick();
        paint();
    }

    @Override protected void onResume() {
        super.onResume();
        SyncStore.addListener(onSync);
        if (body != null) paint();
    }

    @Override protected void onPause() {
        SyncStore.removeListener(onSync);
        super.onPause();
    }

    /** The stepper starts at the profile's own pick, else 0–0 (1–0 for nothing to go on would be a guess). */
    private void loadPick() {
        FamilyPicks.Pick p = Predictions.book(this).of(game.id, who);
        home = p == null ? 0 : p.h;
        away = p == null ? 0 : p.a;
        touched = false;
    }

    private boolean open() {
        return game.state == Game.PRE && FamilyPicks.open(game.kickoff, System.currentTimeMillis());
    }

    private void save() {
        String name = nameOf(who);
        if (!Predictions.save(this, game, who, name, home, away, System.currentTimeMillis())) {
            android.widget.Toast.makeText(this, "Picks locked at kick-off", android.widget.Toast.LENGTH_SHORT).show();
            paint();
            return;
        }
        touched = false;
        android.widget.Toast.makeText(this, name + "'s pick saved: hidden until kick-off", android.widget.Toast.LENGTH_SHORT).show();
        paint();
    }

    private String nameOf(String tag) {
        for (TvProfile.Choice ch : Predictions.who(this)) if (ch.tag.equals(tag)) return ch.name;
        return tag.isEmpty() ? "Family" : tag.substring(1);
    }

    // ---- drawn --------------------------------------------------------------------------------------------------

    void paint() {
        if (body == null || isFinishing()) return;
        body.removeAllViews();
        long now = System.currentTimeMillis();
        FamilyPicks.Book book = Predictions.book(this);
        int[] result = book.results.get(game.id);
        boolean open = open();
        body.addView(header());
        body.addView(matchCard(open, result), Ui.margins(this, 0, 22, 0, 0));
        FamilyPicks.Pick mine = book.of(game.id, who);
        String line = open || mine == null ? FamilyPicks.pickWords(game.homeName, game.awayName, home, away)
                : "Your pick: " + FamilyPicks.score(mine.h, mine.a)
                + (result == null ? "" : " · " + FamilyPicks.pointsWords(FamilyPicks.points(mine.h, mine.a, result[0], result[1])));
        if (!open && mine == null) line = nameOf(who) + " didn't pick this one";
        TextView pick = Ui.text(this, line, 18, 0xFFFFFFFF, true);
        pick.setGravity(Gravity.CENTER);
        body.addView(pick, Ui.margins(this, 0, 22, 0, 0));
        String sub = open ? "Locks at kick-off · " + FamilyPicks.untilWords(game.kickoff, now) + (mine != null && !touched ? " · ✓ saved" : "")
                : result != null ? "Full time " + FamilyPicks.score(result[0], result[1]) : "Locked at kick-off";
        TextView lock = Ui.text(this, sub, 14.5f, 0xFF9EA3B5, false);
        lock.setGravity(Gravity.CENTER);
        body.addView(lock, Ui.margins(this, 0, 6, 0, 0));

        body.addView(heading("Who is picking"));
        body.addView(chips(), Ui.matchWrap());

        body.addView(heading("Family picks so far"));
        body.addView(others(book, now, result), Ui.matchWrap());
        TextView rule = Ui.text(this, "Exact score +3  ·  Right result +1", 14.5f, 0xFF9EA3B5, false);
        rule.setGravity(Gravity.CENTER);
        body.addView(rule, Ui.margins(this, 0, 16, 0, 0));

        List<String[]> table = FamilyPicks.table(book, game.kickoff > 0 ? game.kickoff : now, ZoneId.systemDefault());
        if (!table.isEmpty()) {
            body.addView(heading("This season · " + FamilyPicks.seasonName(game.kickoff > 0 ? game.kickoff : now, ZoneId.systemDefault())));
            body.addView(season(table), Ui.matchWrap());
        }
        save.setVisibility(open && Predictions.on(this) ? View.VISIBLE : View.GONE);
        save.setText(touched || mine == null ? "Save my pick" : "Saved ✓  ·  change it any time");
    }

    private View header() {
        LinearLayout r = Ui.row(this);
        FrameLayout tile = new FrameLayout(this);
        tile.setBackground(Ui.fill(this, AMBER, 12));
        tile.setClipToOutline(true);
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.ic_app_mono);
        mark.setColorFilter(INK, PorterDuff.Mode.SRC_IN);
        tile.addView(mark, new FrameLayout.LayoutParams(Ui.dp(this, 70), Ui.dp(this, 70), Gravity.CENTER));
        r.addView(tile, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        TextView t = Ui.text(this, "Predictions", 30, 0xFFFFFFFF, false);
        t.setTypeface(Type.jakarta(this, 800));
        t.setPadding(Ui.dp(this, 14), 0, 0, 0);
        r.addView(t, Ui.weight(1));
        TextView fam = Ui.text(this, "Family", 17, 0xFF9EA3B5, false);
        r.addView(fam);
        return r;
    }

    private View matchCard(boolean open, int[] result) {
        int[] k = Glyphs.kits(null, null, game.homeColor, null, null, game.awayColor);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{mix(0xFF1A1420, k[0], 0.28f), mix(0xFF1A1420, k[1], 0.28f)});
        bg.setCornerRadius(Ui.dp(this, 26));
        LinearLayout card = Ui.column(this);
        card.setBackground(bg);
        card.setPadding(Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 22));
        LinearLayout top = Ui.row(this);
        String comp = game.leagueName != null && !game.leagueName.isEmpty() ? game.leagueName : game.league == null ? "" : game.league;
        TextView c = Ui.text(this, comp, 15, 0xE6FFFFFF, false);
        c.setMaxLines(1);
        c.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(c, Ui.weight(1));
        String ko = result != null ? "FT " + FamilyPicks.score(result[0], result[1]) : open ? "KO " + Instant.ofEpochMilli(game.kickoff)
                .atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm")) : "LOCKED";
        TextView pill = Ui.text(this, ko, 15, 0xFFFFFFFF, true);
        pill.setBackground(Ui.fill(this, 0x26FFFFFF, 16));
        pill.setPadding(Ui.dp(this, 16), Ui.dp(this, 5), Ui.dp(this, 16), Ui.dp(this, 5));
        top.addView(pill);
        card.addView(top);
        LinearLayout clubs = Ui.row(this);
        clubs.setGravity(Gravity.CENTER_VERTICAL);
        clubs.addView(club(true), Ui.weight(1));
        TextView v = Ui.text(this, "v", 22, 0x99FFFFFF, true);
        clubs.addView(v);
        clubs.addView(club(false), Ui.weight(1));
        card.addView(clubs, Ui.margins(this, 0, 18, 0, 0));
        LinearLayout steps = Ui.row(this);
        steps.addView(stepper(true, open), Ui.weight(1));
        View gap = new View(this);
        steps.addView(gap, new LinearLayout.LayoutParams(Ui.dp(this, 20), 1));
        steps.addView(stepper(false, open), Ui.weight(1));
        card.addView(steps, Ui.margins(this, 0, 18, 0, 0));
        return card;
    }

    private View club(boolean isHome) {
        LinearLayout col = Ui.column(this);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout disc = new FrameLayout(this);
        disc.setBackground(Ui.fill(this, 0xFFFFFFFF, 44));
        ImageView crest = Ui.image(this, isHome ? game.homeLogo : game.awayLogo, 60);
        crest.setContentDescription((isHome ? game.homeName : game.awayName) + " crest");
        disc.addView(crest, new FrameLayout.LayoutParams(Ui.dp(this, 60), Ui.dp(this, 60), Gravity.CENTER));
        col.addView(disc, new LinearLayout.LayoutParams(Ui.dp(this, 84), Ui.dp(this, 84)));
        TextView n = Ui.text(this, isHome ? game.homeName : game.awayName, 20, 0xFFFFFFFF, false);
        n.setTypeface(Type.jakarta(this, 800));
        n.setGravity(Gravity.CENTER);
        n.setMaxLines(2);
        col.addView(n, Ui.margins(this, 0, 10, 0, 0));
        return col;
    }

    private View stepper(boolean isHome, boolean open) {
        LinearLayout r = Ui.row(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(Ui.fill(this, 0x66000000, 22));
        r.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6));
        r.addView(round("–", open, () -> step(isHome, -1)));
        TextView n = Ui.text(this, String.valueOf(isHome ? home : away), 34, 0xFFFFFFFF, false);
        n.setTypeface(Type.jakarta(this, 800));
        n.setGravity(Gravity.CENTER);
        n.setContentDescription((isHome ? game.homeName : game.awayName) + " " + (isHome ? home : away));
        r.addView(n, Ui.weight(1));
        r.addView(round("+", open, () -> step(isHome, 1)));
        r.setAlpha(open ? 1f : 0.5f);
        return r;
    }

    private TextView round(String s, boolean enabled, Runnable tap) {
        TextView b = Ui.text(this, s, 24, 0xFFFFFFFF, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(Ui.fill(this, 0x26FFFFFF, 20));
        b.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        b.setContentDescription("+".equals(s) ? "One more goal" : "One goal fewer");
        if (enabled) b.setOnClickListener(v -> tap.run());
        b.setEnabled(enabled);
        return b;
    }

    private void step(boolean isHome, int by) {
        if (!open()) return;
        if (isHome) home = Math.max(0, Math.min(FamilyPicks.MAX_GOALS, home + by));
        else away = Math.max(0, Math.min(FamilyPicks.MAX_GOALS, away + by));
        touched = true;
        paint();
    }

    private TextView heading(String s) {
        TextView t = Ui.text(this, s.toUpperCase(java.util.Locale.ROOT), 13.5f, 0xFF9EA3B5, true);
        t.setLetterSpacing(0.14f);
        t.setPadding(0, Ui.dp(this, 26), 0, Ui.dp(this, 10));
        return t;
    }

    private View chips() {
        HorizontalScrollView h = new HorizontalScrollView(this);
        h.setHorizontalScrollBarEnabled(false);
        LinearLayout r = Ui.row(this);
        for (TvProfile.Choice ch : Predictions.who(this)) {
            boolean on = ch.tag.equals(who);
            int colour = FamilyPicks.colour(ch.name);
            LinearLayout chip = Ui.row(this);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable bg = (GradientDrawable) Ui.fill(this, on ? colour : PANEL, 26);
            if (!on) bg.setStroke(Ui.dp(this, 1), 0x33FFFFFF);
            chip.setBackground(bg);
            chip.setPadding(Ui.dp(this, 7), Ui.dp(this, 7), Ui.dp(this, 18), Ui.dp(this, 7));
            chip.addView(avatar(ch.name, on ? mix(colour, 0xFF000000, 0.25f) : colour, 34));
            TextView n = Ui.text(this, ch.name, 17, 0xFFFFFFFF, false);
            n.setTypeface(Type.jakarta(this, 800));
            n.setPadding(Ui.dp(this, 10), 0, 0, 0);
            chip.addView(n);
            chip.setOnClickListener(v -> {
                who = ch.tag;
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(WHO, who).apply();
                loadPick();
                paint();
            });
            chip.setContentDescription("Picking: " + ch.name + (on ? ", chosen" : ""));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(this, 10);
            r.addView(chip, lp);
        }
        h.addView(r);
        return h;
    }

    private TextView avatar(String name, int colour, int dp) {
        TextView a = Ui.text(this, FamilyPicks.initial(name), dp * 0.48f, 0xFFFFFFFF, true);
        a.setGravity(Gravity.CENTER);
        a.setBackground(Ui.fill(this, colour, dp / 2f));
        a.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, dp), Ui.dp(this, dp)));
        a.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return a;
    }

    /** Everyone else's line: hidden until kick-off (a tick when in, "Not yet"), their pick after, its points at full time. */
    private View others(FamilyPicks.Book book, long now, int[] result) {
        LinearLayout box = Ui.column(this);
        box.setBackground(Ui.fill(this, PANEL, 24));
        box.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 4));
        int n = 0;
        for (TvProfile.Choice ch : Predictions.who(this)) {
            if (ch.tag.equals(who)) continue;
            if (n++ > 0) {
                View line = new View(this);
                line.setBackgroundColor(0x1AFFFFFF);
                box.addView(line, new LinearLayout.LayoutParams(-1, Math.max(1, Ui.dp(this, 1))));
            }
            FamilyPicks.Pick p = book.of(game.id, ch.tag);
            LinearLayout r = Ui.row(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
            r.addView(avatar(ch.name, FamilyPicks.colour(ch.name), 44));
            LinearLayout words = Ui.column(this);
            words.setPadding(Ui.dp(this, 14), 0, 0, 0);
            TextView nm = Ui.text(this, ch.name, 19, 0xFFFFFFFF, false);
            nm.setTypeface(Type.jakarta(this, 800));
            words.addView(nm);
            String what = FamilyPicks.othersWords(p, game.kickoff, now, result);
            if (p != null) words.addView(Ui.text(this, what, 14.5f, 0xFF9EA3B5, false));
            r.addView(words, Ui.weight(1));
            if (p == null) {
                r.addView(Ui.text(this, what, 15, 0xFF9EA3B5, false));
            } else {
                boolean right = result == null || FamilyPicks.points(p.h, p.a, result[0], result[1]) > 0;
                TextView tick = Ui.text(this, right ? "✓" : "✕", 18, 0xFFFFFFFF, true);
                tick.setGravity(Gravity.CENTER);
                tick.setBackground(Ui.fill(this, right ? 0xFF22C55E : 0xFFEF4444, 16));
                r.addView(tick, new LinearLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 32)));
            }
            box.addView(r);
        }
        if (n == 0) {
            TextView none = Ui.text(this, "The TV's profiles show here once a TV has synced", 14.5f, 0xFF9EA3B5, false);
            none.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 14));
            box.addView(none);
        }
        return box;
    }

    private View season(List<String[]> table) {
        LinearLayout box = Ui.column(this);
        box.setBackground(Ui.fill(this, PANEL, 24));
        box.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 6));
        int top = table.isEmpty() ? 0 : Integer.parseInt(table.get(0)[1]);
        for (int i = 0; i < table.size(); i++) {
            String[] t = table.get(i);
            LinearLayout r = Ui.row(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
            TextView rank = Ui.text(this, String.valueOf(i + 1), 15, 0xFF9EA3B5, true);
            rank.setMinWidth(Ui.dp(this, 22));
            r.addView(rank);
            r.addView(avatar(t[0], FamilyPicks.colour(t[0]), 30));
            TextView nm = Ui.text(this, t[0], 17, 0xFFFFFFFF, false);
            nm.setTypeface(Type.jakarta(this, 700));
            nm.setPadding(Ui.dp(this, 12), 0, 0, 0);
            r.addView(nm, Ui.weight(1));
            boolean lead = top > 0 && Integer.parseInt(t[1]) == top;
            TextView pts = Ui.text(this, (lead ? "★ " : "") + t[1], 19, lead ? AMBER : 0xFFFFFFFF, false);
            pts.setTypeface(Type.jakarta(this, 800));
            r.addView(pts);
            box.addView(r);
        }
        return box;
    }

    private static int mix(int a, int b, float t) {
        return Color.rgb(Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }
}
