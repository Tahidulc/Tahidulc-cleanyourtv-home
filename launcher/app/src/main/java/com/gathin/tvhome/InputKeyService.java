package com.gathin.tvhome;

import android.accessibilityservice.AccessibilityService;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import java.util.Collections;
import java.util.Map;

/**
 * Maps the remote's Input button to the system input switcher, from any app. Remotes such as the Chromecast voice
 * remote send KEYCODE_TV for it, others (KTC and Kalley Realtek Google TV remotes) KEYCODE_TV_INPUT; on Google TV
 * the stock launcher handles both, so with the stock launcher disabled the button does nothing. Buttons listed in
 * input_key_keycodes (config.xml or a theme) open the input switcher the same way, and app_keys start an app (a
 * YouTube button that only the stock launcher answered). Every other key passes through untouched.
 * Opt-in: INPUT_KEY_SERVICE=1 build-and-install.sh (or -InputKeyService on Windows) enables it.
 */
public class InputKeyService extends AccessibilityService {

    private static final String ACTION_VIEW_INPUTS = "com.android.tv.action.VIEW_INPUTS";

    /** Bound and filtering keys: the line-up card takes OK through here, on any page. */
    static volatile boolean running;

    private int[] inputKeycodes = new int[0];
    private Map<Integer, String> appKeys = Collections.emptyMap();
    private Map<Integer, String> appScancodes = Collections.emptyMap();
    private Map<Integer, String> holdAppKeys = Collections.emptyMap();
    private Map<Integer, String> holdAppScancodes = Collections.emptyMap();
    /** restore_key_services was on when the config was read: this helper is noted for ServiceRepair. */
    private boolean repairRecord;
    /** consume_volume_keys: Volume Up/Down go to VolumeKeys instead of on to the firmware. */
    private boolean consumeVolumeKeys;
    /** Stops key filtering while a game controller is connected; null unless gamepad_passthrough and key_filter. */
    private GamepadPassthrough gamepads;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        BoardCover.attach(this);
        // From config.xml or a theme's config.json; theme.sh rebinds this service after a push.
        Config config = Config.load(this);
        running = config.keyFilter;
        // restore_key_services: note that this helper runs, so Home can put it back after a force stop.
        repairRecord = config.restoreKeyServices;
        if (repairRecord) ServiceRepair.connected(this, getClass());
        inputKeycodes = config.inputKeycodes;
        consumeVolumeKeys = config.consumeVolumeKeys;
        appKeys = RemoteKeys.parseAppKeys(config.appKeys);
        appScancodes = RemoteKeys.parseAppScancodes(config.appKeys);
        RemoteKeys.applyKeyFilter(this, config.keyFilter);
        holdAppKeys = RemoteKeys.parseHoldAppKeys(config.appKeys);
        holdAppScancodes = RemoteKeys.parseHoldAppScancodes(config.appKeys);
        // gamepad_passthrough, off by default. Only with key_filter on: off, the service never filters keys.
        if (config.gamepadPassthrough && config.keyFilter && gamepads == null) {
            gamepads = new GamepadPassthrough(this);
            gamepads.start();
        }
    }

    private boolean isInputKey(int keyCode) {
        if (keyCode == KeyEvent.KEYCODE_TV || keyCode == KeyEvent.KEYCODE_TV_INPUT) return true;
        for (int code : inputKeycodes) if (keyCode == code) return true;
        return false;
    }

    /** When a remote button was last pressed (any helper that sees it): pictures of the screen wait while menus move. */
    static volatile long lastKeyAt;

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        if (event != null && event.getAction() == KeyEvent.ACTION_DOWN) lastKeyAt = System.currentTimeMillis();
        // Quick reply open: its keyboard has the remote, before a pop-up's OK held for quiet or anything else here.
        if (QuickReply.key(event)) return true;
        // OK held on a pop-up: quiet for an hour (QuietHold); a short OK comes back through keys as it was pressed.
        return QuietHold.key(this, event, this::keys);
    }

    private boolean keys(KeyEvent event) {
        // The overlays button over a match: OK held turns them on (OverlayPrompt).
        if (OverlayPrompt.key(event)) return true;
        // The ad-break screen before kick-off: Down into its cards, the arrows, OK and Back while in (AdBreak).
        if (AdBreak.key(event)) return true;
        // Back on Tuya Smart's camera, opened from the launcher: back to what was on, the camera kept ready.
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK && AppSearchService.cameraBack(this, event)) return true;
        // OK while the line-up card shows: the game's channel.
        if (DoorbellAlert.key(event)) return true;
        if (CameraAlert.key(event)) return true;
        // Back on a Tapo camera's motion card: it closes (TapoAlert).
        if (TapoAlert.key(event)) return true;
        // The credits cover: arrows, OK, and Back to the credits (CreditsCover).
        if (CreditsCover.key(event)) return true;
        // The scoreboard's Move and resize: the arrows move and size, OK the next part, Back keeps it (BoardCover).
        if (BoardCover.key(event)) return true;
        if (LiveCentre.key(event)) return true;
        if (F1Tower.key(event)) return true;
        if (LineupCard.key(event)) return true;
        // OK at the kick-off on screen, while the card asking for it is up (InStepCard); the replay's bar.
        if (InStepCard.key(event) || Replay.key(event)) return true;
        // OK at a boxing bell, while the card asking for it is up (SportCover).
        if (SportCover.key(event)) return true;
        // How was it? (Left, Right, OK and Back) and the pause card (Back).
        if (WatchCards.key(event)) return true;
        if (RichAlerts.key(event)) return true;
        // OK (watch) and Back (close) on a score card; Back while any other alert shows closes it.
        if (ScoreCard.key(event)) return true;
        if (GoalWatchService.back(event)) return true;
        // Pop-up mode: Back twice leaves it, Down or Up twice takes the remote to its boxes or pills.
        if (PopupFrame.key(event)) return true;
        // The on-screen mouse, in apps made for a touch screen (Tuya Smart): arrows move it, OK presses.
        if (Mouse.handle(this, event)) return true;
        if (consumeVolumeKeys && VolumeKeys.handle(this, event)) return true;
        // A scancode entry is more specific than any keycode, so it goes first.
        if (RemoteKeys.handle(this, event, appScancodes.get(event.getScanCode()),
                holdAppScancodes.get(event.getScanCode()))) return true;
        if (RemoteKeys.handle(this, event, appKeys.get(event.getKeyCode()),
                holdAppKeys.get(event.getKeyCode()))) return true;
        if (!isInputKey(event.getKeyCode())) return false;
        if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) {
            try {
                startActivity(new Intent(ACTION_VIEW_INPUTS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (ActivityNotFoundException ignored) {
            }
        }
        return true;
    }

    /** Unbound by Android: the user turned the helper off, so Home doesn't put it back (ServiceRepair). */
    @Override
    public boolean onUnbind(Intent intent) {
        running = false;
        if (repairRecord) ServiceRepair.disconnected(this, getClass());
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        running = false;
        if (gamepads != null) gamepads.stop();
        if (consumeVolumeKeys) VolumeKeys.stop();
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }
}
