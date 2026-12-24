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
        prefs.edit().putBoolean("enabled", on).apply();
        if (!on) save(OffTimer.none());
    }

    int delayHours() {
        return prefs.getInt("delay_hours", 24);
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
