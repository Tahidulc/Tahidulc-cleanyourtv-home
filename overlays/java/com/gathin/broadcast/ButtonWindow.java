package com.gathin.broadcast;

import android.view.ActionMode;
import android.view.KeyEvent;
import android.view.KeyboardShortcutGroup;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.SearchEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

import java.util.List;

/**
 * A screen's window as ButtonSound hooks it: its keys sounded (ButtonSound.key) and its touches shown to the app's own
 * hook, each before the screen has it; everything else passed straight on to the screen as it was.
 */
final class ButtonWindow implements Window.Callback {
    private final Window window;
    private final Window.Callback in;
    private final ButtonSound.Touches touches;

    ButtonWindow(Window window, Window.Callback in, ButtonSound.Touches touches) {
        this.window = window;
        this.in = in;
        this.touches = touches;
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        ButtonSound.key(e);
        return in.dispatchKeyEvent(e);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (touches != null) {
            try {
                touches.touch(window, e);
            } catch (RuntimeException ignored) {
                // a sound is never worth a screen's touch
            }
        }
        return in.dispatchTouchEvent(e);
    }

    @Override public boolean dispatchKeyShortcutEvent(KeyEvent e) { return in.dispatchKeyShortcutEvent(e); }

    @Override public boolean dispatchTrackballEvent(MotionEvent e) { return in.dispatchTrackballEvent(e); }

    @Override public boolean dispatchGenericMotionEvent(MotionEvent e) { return in.dispatchGenericMotionEvent(e); }

    @Override public boolean dispatchPopulateAccessibilityEvent(AccessibilityEvent e) {
        return in.dispatchPopulateAccessibilityEvent(e);
    }

    @Override public View onCreatePanelView(int featureId) { return in.onCreatePanelView(featureId); }

    @Override public boolean onCreatePanelMenu(int featureId, Menu menu) { return in.onCreatePanelMenu(featureId, menu); }

    @Override public boolean onPreparePanel(int featureId, View view, Menu menu) { return in.onPreparePanel(featureId, view, menu); }

    @Override public boolean onMenuOpened(int featureId, Menu menu) { return in.onMenuOpened(featureId, menu); }

    @Override public boolean onMenuItemSelected(int featureId, MenuItem item) { return in.onMenuItemSelected(featureId, item); }

    @Override public void onWindowAttributesChanged(WindowManager.LayoutParams attrs) { in.onWindowAttributesChanged(attrs); }

    @Override public void onContentChanged() { in.onContentChanged(); }

    @Override public void onWindowFocusChanged(boolean hasFocus) { in.onWindowFocusChanged(hasFocus); }

    @Override public void onAttachedToWindow() { in.onAttachedToWindow(); }

    @Override public void onDetachedFromWindow() { in.onDetachedFromWindow(); }

    @Override public void onPanelClosed(int featureId, Menu menu) { in.onPanelClosed(featureId, menu); }

    @Override public boolean onSearchRequested() { return in.onSearchRequested(); }

    @Override public boolean onSearchRequested(SearchEvent e) { return in.onSearchRequested(e); }

    @Override public ActionMode onWindowStartingActionMode(ActionMode.Callback cb) { return in.onWindowStartingActionMode(cb); }

    @Override public ActionMode onWindowStartingActionMode(ActionMode.Callback cb, int type) {
        return in.onWindowStartingActionMode(cb, type);
    }

    @Override public void onActionModeStarted(ActionMode mode) { in.onActionModeStarted(mode); }

    @Override public void onActionModeFinished(ActionMode mode) { in.onActionModeFinished(mode); }

    @Override public void onProvideKeyboardShortcuts(List<KeyboardShortcutGroup> data, Menu menu, int deviceId) {
        in.onProvideKeyboardShortcuts(data, menu, deviceId);
    }

    @Override public void onPointerCaptureChanged(boolean hasCapture) { in.onPointerCaptureChanged(hasCapture); }
}
