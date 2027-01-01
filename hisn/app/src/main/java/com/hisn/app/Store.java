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

    private static volatile String excusedApp;
    private static volatile long excusedUntil;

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
        if (!on) e.putBoolean("locked", false).remove("uses_dns").remove("wants_dns");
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

    boolean welcomed() {
        return prefs.getBoolean("welcomed", false);
    }

    void setWelcomed() {
        prefs.edit().putBoolean("welcomed", true).apply();
    }

    /** Which reminder view comes next, so that the same one never shows twice in a row. */
    int nextView(int count) {
        int view = prefs.getInt("next_view", 0) % count;
        prefs.edit().putInt("next_view", view + 1).apply();
        return view;
    }

    int nextVerse(int count) {
        int verse = prefs.getInt("next_verse", 0) % count;
        prefs.edit().putInt("next_verse", verse + 1).apply();
        return verse;
    }

    boolean canReportFalseAlarm() {
        return prefs.getLong("alarm_day", 0) != today() || prefs.getInt("alarm_count", 0) < 2;
    }

    /** Leaves one app unchecked for five minutes; twice a day at most, or it would be a way out. */
    void falseAlarm(String app) {
        int count = prefs.getLong("alarm_day", 0) == today() ? prefs.getInt("alarm_count", 0) : 0;
        prefs.edit().putLong("alarm_day", today()).putInt("alarm_count", count + 1).apply();
        excusedApp = app;
        excusedUntil = SystemClock.elapsedRealtime() + 5 * 60 * 1000;
    }

    boolean isExcused(String app) {
        return app.equals(excusedApp) && SystemClock.elapsedRealtime() < excusedUntil;
    }

    private static long today() {
        return java.time.LocalDate.now().toEpochDay();
    }

    /** Whether protection is the private DNS one, without a VPN. */
    boolean usesDns() {
        return prefs.getBoolean("uses_dns", false);
    }

    /** The person asked for it: turn on as soon as the setting is seen. */
    void wantDns() {
        prefs.edit().putBoolean("wants_dns", true)
            .putLong("dns_dialog_until", SystemClock.elapsedRealtime() + 3 * 60 * 1000).apply();
    }

    /** A few minutes in which the private DNS dialog stays open although a VPN is still running. */
    boolean dnsDialogAllowed() {
        long left = prefs.getLong("dns_dialog_until", 0) - SystemClock.elapsedRealtime();
        return left > 0 && left <= 3 * 60 * 1000;
    }

    /**
     * Notices that the private DNS now filters. Protection then counts as on, and a VPN that is
     * still running from before is no longer needed.
     */
    void adoptDns() {
        if (!PrivateDns.on(context) || !(enabled() || prefs.getBoolean("wants_dns", false))) return;
        if (!usesDns()) {
            setEnabled(true);
            resumed();
            prefs.edit().putBoolean("uses_dns", true).remove("wants_dns").apply();
        }
        if (HisnVpnService.running) HisnVpnService.send(context, HisnVpnService.ACTION_STOP);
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
