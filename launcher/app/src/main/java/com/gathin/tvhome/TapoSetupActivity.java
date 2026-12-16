package com.gathin.tvhome;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * A Tapo camera set up on the TV: its name, its IP address and its Camera Account (the username and password made in
 * the Tapo app, not the TP-Link ID), kept in the launcher's private preferences (TapoCameras). Reached from the camera's
 * tile in the smart home panel while it isn't set up, and by holding OK on the tile (or Menu in the live view) to change
 * it. The password box is masked and never filled in with the saved one; left empty, the saved one is kept. The window
 * is secure, so neither a screenshot nor a screen recording ever shows the form. Save opens the live view.
 */
public final class TapoSetupActivity extends Activity {
    private TapoLook look;
    private EditText name, host, user, password, cloud;
    private TextView error;
    /** The camera being changed (null: a new one). */
    private TapoCameras.Cam was;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        String n = getIntent().getStringExtra("name");
        was = n == null ? null : TapoCameras.get(this, n);
        look = new TapoLook(this);
        build(n);
    }

    private void build(String asked) {
        FrameLayout root = new FrameLayout(this);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF0B1033, 0xFF141B4D, 0xFF070A22}));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setPadding(look.px(56), look.px(48), look.px(56), look.px(48));
        GradientDrawable bg = look.fill(34, TapoLook.NAVY);
        bg.setStroke(Math.max(1, look.px(1.5f)), 0x2EFFFFFF);
        card.setBackground(bg);
        card.setElevation(look.px(24));

        // Left: the form.
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        TextView kicker = look.text(15, true, 0xA6FFFFFF);
        kicker.setLetterSpacing(0.2f);
        kicker.setText("TAPO CAMERA");
        form.addView(kicker);
        TextView title = look.text(40, true, Color.WHITE);
        title.setText(was != null ? "Change " + was.label() : asked != null ? "Set up " + TapoCameras.label(asked) : "Add a Tapo camera");
        LinearLayout.LayoutParams til = new LinearLayout.LayoutParams(-1, -2);
        til.topMargin = look.px(8);
        form.addView(title, til);

        name = field(form, "Name", "Front Right", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        host = field(form, "Camera's IP address", "192.168.1.50", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        user = field(form, "Camera Account username", "From the Tapo app", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        boolean hasPassword = was != null && !was.password.isEmpty();
        password = field(form, "Camera Account password", hasPassword ? "Leave empty to keep the saved one" : "From the Tapo app",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        // Optional, and only for talking through the camera: never filled in with the saved one, never shown.
        boolean hasCloud = was != null && !was.cloud.isEmpty();
        cloud = field(form, "TP-Link account password, only for talking (optional)",
                hasCloud ? "Saved: leave empty to keep it" : "The Tapo app's sign-in password",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        cloud.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);

        if (was != null) {
            name.setText(was.name);
            host.setText(was.host);
            user.setText(was.user);
        } else if (asked != null) {
            name.setText(asked);
        }

        error = look.text(19, false, 0xFFFF8A8A);
        error.setVisibility(View.GONE);
        LinearLayout.LayoutParams el = new LinearLayout.LayoutParams(-1, -2);
        el.topMargin = look.px(16);
        form.addView(error, el);

        LinearLayout buttons = new LinearLayout(this);
        TextView save = button("Save and watch", true);
        save.setOnClickListener(v -> save());
        buttons.addView(save);
        if (was != null && !was.fromConfig) {
            TextView remove = button("Remove", false);
            remove.setOnClickListener(v -> {
                TapoCameras.delete(this, was.name);
                finish();
            });
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-2, -2);
            rl.leftMargin = look.px(14);
            buttons.addView(remove, rl);
        }
        TextView cancel = button("Cancel", false);
        cancel.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, -2);
        cl.leftMargin = look.px(14);
        buttons.addView(cancel, cl);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, -2);
        bl.topMargin = look.px(26);
        form.addView(buttons, bl);
        card.addView(form, new LinearLayout.LayoutParams(look.px(720), -2));

        // Right: where each answer is found.
        LinearLayout help = new LinearLayout(this);
        help.setOrientation(LinearLayout.VERTICAL);
        help.setPadding(look.px(32), look.px(28), look.px(32), look.px(28));
        help.setBackground(look.fill(24, 0x12FFFFFF));
        TextView hk = look.text(15, true, 0xA6FFFFFF);
        hk.setLetterSpacing(0.2f);
        hk.setText("IN THE TAPO APP");
        help.addView(hk);
        String[][] steps = {
                {"Camera Account", "Open the camera, then Settings, Advanced settings, Camera Account. Make a username and password there: they are only for watching on this network."},
                {"IP address", "The camera's Settings, Device info. Reserve it for the camera in your router so it stays the same."},
                {"Same Wi-Fi", "The TV and the camera have to be on the same home network, and Privacy mode off."},
                {"Talking", "Only to speak through the camera from the TV: the password you sign in to the Tapo app with. It stays on this TV and goes only to the camera."},
        };
        for (String[] s : steps) {
            TextView h = look.text(20, true, Color.WHITE);
            h.setText(s[0]);
            LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-1, -2);
            hl.topMargin = look.px(20);
            help.addView(h, hl);
            TextView t = look.text(18, false, TapoLook.INK);
            t.setText(s[1]);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, -2);
            tl.topMargin = look.px(6);
            help.addView(t, tl);
        }
        if (was != null && was.fromConfig) {
            TextView note = look.text(16, false, 0x99FFFFFF);
            note.setText("This camera is in config.json. Saving here keeps a copy on the TV, used instead.");
            LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-1, -2);
            nl.topMargin = look.px(20);
            help.addView(note, nl);
        }
        LinearLayout.LayoutParams hpl = new LinearLayout.LayoutParams(look.px(470), -2);
        hpl.leftMargin = look.px(44);
        card.addView(help, hpl);

        root.addView(card, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        setContentView(root);
        // The first box still to be filled in has the focus.
        EditText first = name.length() == 0 ? name : host.length() == 0 ? host : user.length() == 0 ? user : password;
        first.requestFocus();
    }

    private EditText field(LinearLayout form, String label, String hint, int type) {
        TextView l = look.text(17, true, 0xCCFFFFFF);
        l.setText(label);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, -2);
        ll.topMargin = look.px(22);
        form.addView(l, ll);
        EditText e = new EditText(this);
        e.setTextSize(TypedValue.COMPLEX_UNIT_PX, look.px(24));
        e.setTypeface(look.regular);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(0x66FFFFFF);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setInputType(type);
        // After the input type: a password's sets the typeface to monospace.
        e.setTypeface(look.regular);
        e.setImeOptions(EditorInfo.IME_ACTION_NEXT | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        e.setPadding(look.px(20), look.px(14), look.px(20), look.px(14));
        e.setBackground(box(14, 0x1AFFFFFF, 0x2EFFFFFF));
        LinearLayout.LayoutParams el = new LinearLayout.LayoutParams(-1, -2);
        el.topMargin = look.px(8);
        form.addView(e, el);
        return e;
    }

    private TextView button(String words, boolean primary) {
        TextView b = look.text(21, true, primary ? 0xFF0E1450 : Color.WHITE);
        b.setText(words);
        b.setGravity(Gravity.CENTER);
        b.setPadding(look.px(30), look.px(16), look.px(30), look.px(16));
        b.setFocusable(true);
        b.setClickable(true);
        b.setBackground(primary ? box(30, 0xFFFFD66B, 0x00000000) : box(30, 0x1AFFFFFF, 0x2EFFFFFF));
        return b;
    }

    /** A box's background: its fill and faint edge, and a white ring round it while it has the focus. */
    private StateListDrawable box(float radius, int colour, int edge) {
        GradientDrawable on = look.fill(radius, colour == 0x1AFFFFFF ? 0x33FFFFFF : colour);
        on.setStroke(Math.max(2, look.px(3)), Color.WHITE);
        GradientDrawable off = look.fill(radius, colour);
        if (edge != 0) off.setStroke(Math.max(1, look.px(1.5f)), edge);
        StateListDrawable d = new StateListDrawable();
        d.addState(new int[]{android.R.attr.state_focused}, on);
        d.addState(new int[]{}, off);
        return d;
    }

    private void save() {
        String pw = password.getText().toString();
        if (pw.isEmpty() && was != null) pw = was.password;
        String problem = TapoCameras.check(name.getText().toString(), host.getText().toString(), user.getText().toString(), pw);
        if (problem != null) {
            error.setText(problem);
            error.setVisibility(View.VISIBLE);
            return;
        }
        String cl = cloud.getText().toString();
        if (cl.isEmpty() && was != null) cl = was.cloud;
        TapoCameras.Cam cam = new TapoCameras.Cam(name.getText().toString(), TapoCameras.host(host.getText().toString()),
                user.getText().toString(), pw, cl, false);
        TapoCameras.save(this, was == null ? null : was.name, cam);
        TapoCameras.open(this, cam.name);
        finish();
    }
}
