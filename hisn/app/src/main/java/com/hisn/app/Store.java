package com.hisn.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.provider.Settings;
import java.util.HashSet;
import java.util.Set;

/** Everything the app remembers. */
final class Store {
    private static final long HOUR = 60 * 60 * 1000L;

    private final Context context;
    private final SharedPreferences prefs;

    Store(Context context) {
        this.context = context;
        prefs = context.getSharedPreferences("hisn", Context.MODE_PRIVATE);
    }

    boolean enabled() {
        return prefs.getBoolean("enabled", false);
    }

    void setEnabled(boolean on) {
        SharedPreferences.Editor e = prefs.edit().putBoolean("enabled", on);
        if (on && !prefs.contains("streak_start")) {
            e.putLong("streak_start", System.currentTimeMillis());
        }
        if (!on) e.putBoolean("locked", false);
        e.apply();
        if (!on) {
            endStreak();
            save(OffTimer.none());
        }
    }

    int delayHours() {
        return Math.max(24, prefs.getInt("delay_hours", 72)); // version 1 offered less
    }

    void setDelayHours(int hours) {
        prefs.edit().putInt("delay_hours", hours).apply();
    }

    Set<String> custom() {
        return new HashSet<>(prefs.getStringSet("custom", Set.of()));
    }

    void setCustom(Set<String> domains) {
        prefs.edit().putStringSet("custom", new HashSet<>(domains)).apply();
    }

    long blocked() {
        return prefs.getLong("blocked", 0);
    }

    synchronized void countBlocked() {
        prefs.edit().putLong("blocked", blocked() + 1).apply();
    }

    /** While locked, the settings pages that switch Hisn off are guarded. */
    boolean locked() {
        return prefs.getBoolean("locked", false);
    }

    void lock() {
        prefs.edit().putBoolean("locked", true).apply();
    }

    String reason() {
        return prefs.getString("reason", "");
    }

    void setReason(String reason) {
        prefs.edit().putString("reason", reason).apply();
    }

    boolean scanImages() {
        return prefs.getBoolean("scan_images", true);
    }

    void setScanImages(boolean on) {
        prefs.edit().putBoolean("scan_images", on).apply();
    }

    int streakDays() {
        return Streak.days(prefs.getLong("streak_start", 0), System.currentTimeMillis());
    }

    int bestDays() {
        return Math.max(prefs.getInt("best_days", 0), streakDays());
    }

    /** Keeps the record; the next streak starts now if protection is on. */
    void endStreak() {
        SharedPreferences.Editor e = prefs.edit().putInt("best_days", bestDays());
        if (enabled()) e.putLong("streak_start", System.currentTimeMillis());
        else e.remove("streak_start");
        e.apply();
    }

    void interrupted() {
        prefs.edit().putLong("interrupted_at", System.currentTimeMillis()).apply();
    }

    /** A short interruption is forgiven; more than an hour without protection ends the streak. */
    void resumed() {
        long at = prefs.getLong("interrupted_at", 0);
        if (at == 0) return;
        if (System.currentTimeMillis() - at > HOUR) endStreak();
        prefs.edit().remove("interrupted_at").apply();
    }

    int resisted() {
        return prefs.getInt("resisted", 0);
    }

    void countResisted() {
        prefs.edit().putInt("resisted", resisted() + 1).apply();
    }

    /** Trying to open an adult site while waiting to turn protection off starts the wait again. */
    void attemptDuringWait() {
        if (offTimer().state != OffTimer.State.NONE) requestOff();
    }

    void requestOff() {
        save(OffTimer.of(delayHours() * HOUR, SystemClock.elapsedRealtime(), boot()));
    }

    void cancelOff() {
        save(OffTimer.none());
    }

    /** Brings the wait up to date and stores it, so a restart loses little progress. */
    OffTimer offTimer() {
        if (!prefs.contains("off_remaining")) return OffTimer.none();
        OffTimer t = OffTimer
            .of(prefs.getLong("off_remaining", 0), prefs.getLong("off_seen", 0),
                prefs.getInt("off_boot", 0))
            .tick(SystemClock.elapsedRealtime(), boot());
        save(t);
        return t;
    }

    private void save(OffTimer t) {
        SharedPreferences.Editor e = prefs.edit();
        if (t.state == OffTimer.State.NONE) {
            e.remove("off_remaining").remove("off_seen").remove("off_boot");
        } else {
            e.putLong("off_remaining", t.remaining).putLong("off_seen", t.seenAt)
                .putInt("off_boot", t.boot);
        }
        e.apply();
    }

    private int boot() {
        return Settings.Global.getInt(
            context.getContentResolver(), Settings.Global.BOOT_COUNT, 0);
    }
}
