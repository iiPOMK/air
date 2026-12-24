package com.hisn.app;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.graphics.PixelFormat;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Closes the app in which an adult site was opened and shows the reminder. While the fortress is
 * locked it also leaves the Android settings pages that would switch Hisn off. It reads the text of
 * settings pages only; {@link ScreenScanner} looks at pictures.
 */
public class GuardService extends AccessibilityService {
    private static final int REMINDER_SECONDS = 20;
    /** Time to close the offending tab without being sent out again; the site stays blocked. */
    private static final long GRACE_MS = 60_000;
    /** The same for pictures, which nothing else hides in the meantime. */
    private static final long SCAN_GRACE_MS = 10_000;
    private static final long STEP_MS = 400;

    private static volatile GuardService instance;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Store store;
    private View reminder;
    private int secondsLeft;
    private long quietUntil;
    private long lastLeave;
    private ScreenScanner scanner;

    static boolean active() {
        return instance != null;
    }

    /** Returns false if the service is off, so that the caller can remind in another way. */
    static boolean onAttempt() {
        GuardService s = instance;
        return s != null && s.handler.post(s::onSiteOpened);
    }

    @Override
    protected void onServiceConnected() {
        store = new Store(this);
        instance = this;
        if (scanner == null && Build.VERSION.SDK_INT >= 30) {
            // The model can be wrong, so this does not restart the wait.
            scanner = new ScreenScanner(this, store, () -> handler.post(this::closeAndShow));
        }
    }

    @Override
    public void onDestroy() {
        instance = null;
        if (scanner != null) scanner.stop();
        closeReminder();
        super.onDestroy();
    }

    @Override
    public void onInterrupt() {}

    private void onSiteOpened() {
        if (reminder != null || SystemClock.elapsedRealtime() < quietUntil) return;
        store.attemptDuringWait();
        closeAndShow();
    }

    private void closeAndShow() {
        if (reminder != null || inCall()) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || !getPackageName().contentEquals(root.getPackageName())) {
            // Drop the page, leave the app, and only then cover the screen: "back" goes to
            // whichever window is on top.
            quietUntil = SystemClock.elapsedRealtime() + 2 * STEP_MS;
            performGlobalAction(GLOBAL_ACTION_BACK);
            handler.postDelayed(() -> {
                performGlobalAction(GLOBAL_ACTION_HOME);
                showReminder();
            }, STEP_MS);
        } else {
            showReminder();
        }
    }

    private void showReminder() {
        if (reminder != null) return;
        View v = LayoutInflater.from(this).inflate(R.layout.reminder, null);
        String[] verses = getResources().getStringArray(R.array.verses);
        ((TextView) v.findViewById(R.id.verse))
            .setText(verses[ThreadLocalRandom.current().nextInt(verses.length)]);
        String reason = store.reason();
        v.findViewById(R.id.reason_box).setVisibility(reason.isEmpty() ? View.GONE : View.VISIBLE);
        ((TextView) v.findViewById(R.id.reason)).setText(reason);
        v.findViewById(R.id.done).setOnClickListener(b -> {
            store.countResisted();
            closeReminder();
        });
        v.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE);
        getSystemService(WindowManager.class).addView(v, p);
        reminder = v;
        secondsLeft = REMINDER_SECONDS;
        countDown();
    }

    private void countDown() {
        if (reminder == null) return;
        if (inCall()) { // never stand between the person and a phone call
            closeReminder();
            return;
        }
        Button done = reminder.findViewById(R.id.done);
        done.setEnabled(secondsLeft <= 0);
        done.setText(secondsLeft > 0
            ? getString(R.string.reminder_wait, secondsLeft) : getString(R.string.reminder_done));
        secondsLeft--;
        handler.postDelayed(this::countDown, 1000);
    }

    private void closeReminder() {
        handler.removeCallbacksAndMessages(null);
        if (reminder == null) return;
        getSystemService(WindowManager.class).removeView(reminder);
        reminder = null;
        quietUntil = SystemClock.elapsedRealtime() + GRACE_MS;
        if (scanner != null) scanner.pause(SCAN_GRACE_MS);
    }

    private boolean inCall() {
        return ((AudioManager) getSystemService(Context.AUDIO_SERVICE)).getMode()
            != AudioManager.MODE_NORMAL;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        CharSequence pkg = event.getPackageName();
        if (pkg == null || !isSettings(pkg.toString()) || !store.locked()) return;
        if (SystemClock.elapsedRealtime() - lastLeave < STEP_MS || !isDangerous()) return;
        lastLeave = SystemClock.elapsedRealtime();
        performGlobalAction(GLOBAL_ACTION_BACK);
        Toast.makeText(this, R.string.guarded, Toast.LENGTH_LONG).show();
        handler.postDelayed(() -> {
            if (isDangerous()) performGlobalAction(GLOBAL_ACTION_HOME);
        }, 2 * STEP_MS);
    }

    static boolean isSettings(String pkg) {
        return pkg.contains("settings") || pkg.contains("vpndialogs")
            || pkg.contains("securitycenter") || pkg.contains("systemmanager")
            || pkg.contains("safecenter") || pkg.equals("com.samsung.accessibility");
    }

    private boolean isDangerous() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || root.getPackageName() == null) return false;
        String pkg = root.getPackageName().toString();
        if (!isSettings(pkg)) return false;
        // Disconnecting this VPN, or letting another one replace it.
        if (pkg.contains("vpndialogs")) return HisnVpnService.running;
        // A named private DNS provider would go around the filter.
        if (!root.findAccessibilityNodeInfosByViewId(pkg + ":id/private_dns_mode_provider")
            .isEmpty()) return true;
        String name = getString(R.string.app_name);
        for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText(name)) {
            CharSequence t = n.getText() != null ? n.getText() : n.getContentDescription();
            // "Use Hisn", "Stop Hisn?" and a bare title mean the page is about Hisn; a clickable
            // row with just the name is a list of apps, which stays usable.
            if (t != null && (!t.toString().trim().equals(name) || !isInRow(n))) return true;
        }
        return false;
    }

    private static boolean isInRow(AccessibilityNodeInfo node) {
        for (AccessibilityNodeInfo n = node; n != null; n = n.getParent()) {
            if (n.isClickable()) return true;
        }
        return false;
    }
}
