package com.gathin.homefieldtv;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.FrameLayout;

import com.gathin.homefieldtv.engine.Reminders;

/**
 * A reminder's card brought up full screen by its notification, where Android doesn't let Homefield TV show it over
 * other apps: the same card at the top right over what was on, OK to watch the channel, Back to put it away, gone by
 * itself after about 20 seconds.
 */
public final class ReminderActivity extends Activity implements ReminderCard.Face.Answer {
    /** The reminder, as Reminders keeps it (a programme's or a game's). */
    private static final String REMINDER = "reminder";
    private final Handler h = new Handler(Looper.getMainLooper());
    private Reminders.Reminder r;

    static Intent intent(Context c, Reminders.Reminder r) {
        return new Intent(c, ReminderActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_HISTORY)
                .putExtra(REMINDER, Reminders.join(java.util.Collections.singletonList(r)));
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Intent i = getIntent();
        java.util.List<Reminders.Reminder> got = Reminders.parse(i == null ? null : i.getStringExtra(REMINDER));
        if (got.isEmpty()) {
            finish();
            return;
        }
        r = got.get(0);
        ReminderCard.Looks.ready(this);
        FrameLayout root = new FrameLayout(this);
        ReminderCard.Face face = new ReminderCard.Face(this, r, this);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.px(ReminderCard.Face.W), face.heightPx(),
                Gravity.TOP | Gravity.END);
        lp.topMargin = Ui.px(56);
        lp.rightMargin = Ui.px(64);
        root.addView(face, lp);
        setContentView(root);
        face.requestFocus();
        h.postDelayed(this::close, ReminderCard.SHOW_MS);
        long left = r.start - System.currentTimeMillis();
        if (left > 0) h.postDelayed(face::invalidate, left + 500);
    }

    @Override public void ok() {
        ReminderCard.watch(this, r);
        close();
    }

    @Override public void close() {
        h.removeCallbacksAndMessages(null);
        finish();
    }

    @Override public void again() {
        ReminderCard.again(this, r);
        close();
    }

    @Override protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
