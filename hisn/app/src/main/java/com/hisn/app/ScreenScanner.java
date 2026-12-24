package com.hisn.app;

import android.accessibilityservice.AccessibilityService;
import android.annotation.TargetApi;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.hardware.HardwareBuffer;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import android.view.Display;
import android.view.accessibility.AccessibilityNodeInfo;
import java.io.IOException;
import java.util.Arrays;

/** Looks at the open app every few seconds and reports indecent pictures. Needs Android 11. */
@TargetApi(30)
final class ScreenScanner {
    private static final String TAG = "Hisn";
    private static final long INTERVAL_MS = 3000;
    /** A suspicion must be confirmed by a second look before the app is closed. */
    private static final long CONFIRM_MS = 1100; // Android refuses screenshots under a second apart

    private final AccessibilityService service;
    private final Store store;
    private final Runnable onFound;
    private final HandlerThread thread = new HandlerThread("hisn-scan");
    private final Handler handler;
    private final Runnable look = this::look;
    private ImageJudge judge;
    private int[] lastSeen;
    private boolean suspicious;
    private volatile long quietUntil;

    ScreenScanner(AccessibilityService service, Store store, Runnable onFound) {
        this.service = service;
        this.store = store;
        this.onFound = onFound;
        thread.start();
        handler = new Handler(thread.getLooper());
        handler.postDelayed(look, INTERVAL_MS);
    }

    void pause(long ms) {
        quietUntil = SystemClock.elapsedRealtime() + ms;
    }

    void stop() {
        handler.removeCallbacksAndMessages(null);
        handler.post(() -> {
            if (judge != null) judge.close();
            thread.quit();
        });
    }

    private void next(long delay) {
        handler.removeCallbacks(look);
        handler.postDelayed(look, delay);
    }

    private void look() {
        next(INTERVAL_MS);
        if (!store.scanImages() || !store.enabled() || SystemClock.elapsedRealtime() < quietUntil
            || !service.getSystemService(PowerManager.class).isInteractive() || !isAppOpen()) {
            suspicious = false;
            return;
        }
        service.takeScreenshot(Display.DEFAULT_DISPLAY, handler::post,
            new AccessibilityService.TakeScreenshotCallback() {
                @Override public void onSuccess(AccessibilityService.ScreenshotResult result) {
                    Bitmap screen;
                    try (HardwareBuffer b = result.getHardwareBuffer()) {
                        Bitmap wrapped = Bitmap.wrapHardwareBuffer(b, result.getColorSpace());
                        if (wrapped == null) return;
                        screen = wrapped.copy(Bitmap.Config.ARGB_8888, false);
                        wrapped.recycle();
                    }
                    if (screen != null) judge(screen);
                }

                @Override public void onFailure(int error) {
                    Log.d(TAG, "No screenshot: " + error);
                }
            });
    }

    private void judge(Bitmap screen) {
        int[] now = thumbnail(screen);
        if (!suspicious && Arrays.equals(now, lastSeen)) return; // nothing moved: save the battery
        lastSeen = now;
        boolean indecent;
        try {
            if (judge == null) judge = new ImageJudge(service);
            indecent = judge.isIndecent(screen);
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Could not check the screen", e);
            return;
        } finally {
            screen.recycle();
        }
        if (indecent && suspicious) {
            suspicious = false;
            lastSeen = null;
            onFound.run();
        } else {
            suspicious = indecent;
            if (indecent) next(CONFIRM_MS);
        }
    }

    private static int[] thumbnail(Bitmap screen) {
        int[] p = new int[32 * 64];
        // Leaves the status bar out, where the clock changes by itself.
        int top = screen.getHeight() / 20;
        Bitmap body = Bitmap.createBitmap(
            screen, 0, top, screen.getWidth(), screen.getHeight() - top);
        Bitmap.createScaledBitmap(body, 32, 64, true).getPixels(p, 0, 32, 0, 0, 32, 64);
        return p;
    }

    /** False for the home screen, Android's own panels and settings, and Hisn. */
    private boolean isAppOpen() {
        AccessibilityNodeInfo root = service.getRootInActiveWindow();
        if (root == null || root.getPackageName() == null) return true; // some games and players
        String pkg = root.getPackageName().toString();
        ResolveInfo home = service.getPackageManager().resolveActivity(
            new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0);
        return !pkg.equals(service.getPackageName()) && !pkg.equals("com.android.systemui")
            && !GuardService.isSettings(pkg)
            && (home == null || !pkg.equals(home.activityInfo.packageName));
    }
}
