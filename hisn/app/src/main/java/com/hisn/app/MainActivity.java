package com.hisn.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.admin.DevicePolicyManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.Uri;
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputFilter;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

public class MainActivity extends Activity {
    private static final int REQUEST_VPN = 1;
    /** Longest text a keyboard adds at once (a suggested word); a paste is longer. */
    private static final int MAX_INSERT = 12;
    private static final int[] DELAYS = {24, 72, 168, 336, 720};

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            render();
            handler.postDelayed(this, 1000);
        }
    };
    private Store store;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        store = new Store(this);
        setContentView(R.layout.main);
        findViewById(R.id.primary).setOnClickListener(v -> onPrimary());
        findViewById(R.id.turn_off).setOnClickListener(v -> {
            if (store.offTimer().state == OffTimer.State.READY) pledge(0);
            else confirmRequest();
        });
        findViewById(R.id.guard).setOnClickListener(v -> enableGuard());
        findViewById(R.id.scan).setOnClickListener(v -> toggleScan());
        findViewById(R.id.lock).setOnClickListener(v -> lock());
        findViewById(R.id.slipped).setOnClickListener(v -> slipped());
        findViewById(R.id.reason).setOnClickListener(v -> editReason());
        findViewById(R.id.delay).setOnClickListener(v -> chooseDelay());
        findViewById(R.id.always_on).setOnClickListener(v ->
            open(new Intent(Settings.ACTION_VPN_SETTINGS)));
        findViewById(R.id.private_dns).setOnClickListener(v ->
            open(new Intent(Settings.ACTION_WIRELESS_SETTINGS)));
        findViewById(R.id.admin).setOnClickListener(v -> requestAdmin());
        findViewById(R.id.add).setOnClickListener(v -> addCustom());
        findViewById(R.id.custom_list).setOnClickListener(v -> removeCustom());
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (HisnVpnService.running) HisnVpnService.send(this, HisnVpnService.ACTION_RELOAD);
        handler.post(refresh);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(refresh);
        super.onPause();
    }

    private void render() {
        boolean enabled = store.enabled();
        boolean active = enabled && HisnVpnService.running;
        OffTimer timer = store.offTimer();

        text(R.id.status, active ? R.string.status_on
            : enabled ? R.string.status_interrupted : R.string.status_off);
        findViewById(R.id.header).setBackgroundResource(
            active ? R.drawable.header_on : R.drawable.header_off);
        if (!active) {
            text(R.id.detail, enabled ? R.string.detail_interrupted : R.string.detail_off);
        } else if (timer.state == OffTimer.State.WAITING) {
            long s = (timer.remaining + 999) / 1000;
            text(R.id.detail, getString(R.string.detail_waiting, String.format(
                Locale.ROOT, "\u2066%d:%02d:%02d\u2069", s / 3600, s / 60 % 60, s % 60)));
        } else if (timer.state == OffTimer.State.READY) {
            text(R.id.detail, R.string.detail_ready);
        } else {
            text(R.id.detail, getString(R.string.detail_on, store.blocked()));
        }

        text(R.id.primary, !active ? (enabled ? R.string.restart : R.string.turn_on)
            : timer.state == OffTimer.State.NONE ? R.string.request_off : R.string.keep_on);
        // If the VPN cannot start, the way out must still work.
        boolean stuck = enabled && !active && timer.state == OffTimer.State.NONE;
        show(R.id.turn_off, enabled && timer.state == OffTimer.State.READY || stuck);
        text(R.id.turn_off, stuck ? R.string.request_off : R.string.turn_off);

        int days = store.streakDays();
        int level = Streak.level(days);
        String[] levels = getResources().getStringArray(R.array.levels);
        text(R.id.streak_days, String.valueOf(days));
        text(R.id.resisted, String.valueOf(store.resisted()));
        text(R.id.level, level + 1 < levels.length
            ? getString(R.string.level_next, levels[level], levels[level + 1],
                Streak.LEVELS[level + 1], store.bestDays())
            : getString(R.string.level_last, levels[level], store.bestDays()));
        show(R.id.slipped, enabled);

        String reason = store.reason();
        text(R.id.reason, reason.isEmpty() ? getString(R.string.reason_empty) : reason);
        step(R.id.guard, GuardService.active(), R.string.guard);
        step(R.id.scan, GuardService.active() && store.scanImages(), R.string.scan);
        show(R.id.scan, Build.VERSION.SDK_INT >= 30);
        step(R.id.lock, store.locked(), store.locked() ? R.string.locked : R.string.lock);
        show(R.id.lock, enabled);

        text(R.id.delay, getString(R.string.delay, delayName(store.delayHours())));
        step(R.id.always_on, HisnVpnService.alwaysOn, R.string.always_on);
        show(R.id.always_on, active);
        show(R.id.lockdown, HisnVpnService.lockdown);
        step(R.id.admin, isAdmin(), R.string.admin);
        show(R.id.private_dns, hasStrictPrivateDns());

        Set<String> custom = new TreeSet<>(store.custom());
        show(R.id.custom_list, !custom.isEmpty());
        text(R.id.custom_list, String.join("\n", custom));
    }

    private void onPrimary() {
        if (!store.enabled() || !HisnVpnService.running) {
            Intent consent = VpnService.prepare(this);
            if (consent == null) startProtection();
            else startActivityForResult(consent, REQUEST_VPN);
        } else if (store.offTimer().state != OffTimer.State.NONE) {
            store.cancelOff();
            render();
        } else {
            confirmRequest();
        }
    }

    private void confirmRequest() {
        new AlertDialog.Builder(this)
            .setTitle(R.string.request_title)
            .setMessage(getString(R.string.request_message, delayName(store.delayHours())))
            .setPositiveButton(R.string.keep_on, null)
            .setNegativeButton(R.string.request_confirm, (d, w) -> {
                store.requestOff();
                render();
            })
            .show();
    }

    /** The last step before turning off: every sentence is typed by hand, in order. */
    private void pledge(int index) {
        if (store.offTimer().state != OffTimer.State.READY) return;
        String[] sentences = getResources().getStringArray(R.array.pledge);
        if (index == sentences.length) {
            turnOff();
            return;
        }
        EditText input = new EditText(this);
        input.setSaveEnabled(false);
        input.setFilters(new InputFilter[] {(src, start, end, dest, ds, de) ->
            (end - start) - (de - ds) > MAX_INSERT ? "" : null}); // refuses a pasted sentence
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle(getString(R.string.pledge_title, index + 1, sentences.length))
            .setMessage(sentences[index])
            .setView(input)
            .setPositiveButton(R.string.keep_on, (d, w) -> {
                store.cancelOff();
                render();
            })
            .setNegativeButton(R.string.pledge_next, null)
            .setCancelable(false) // a stray touch must not throw the typing away
            .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> {
            if (sameText(input.getText().toString(), sentences[index])) {
                dialog.dismiss();
                pledge(index + 1);
            } else {
                toast(R.string.pledge_wrong);
            }
        });
    }

    private static boolean sameText(String typed, String wanted) {
        return typed.trim().replaceAll("\\s+", " ").equals(wanted);
    }

    private void enableGuard() {
        if (GuardService.active()) return;
        AlertDialog.Builder b = new AlertDialog.Builder(this)
            .setTitle(R.string.guard)
            .setMessage(Build.VERSION.SDK_INT >= 33
                ? getString(R.string.guard_why) + "\n\n" + getString(R.string.guard_restricted)
                : getString(R.string.guard_why))
            .setPositiveButton(R.string.open_settings, (d, w) ->
                open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        if (Build.VERSION.SDK_INT >= 33) {
            b.setNeutralButton(R.string.open_app_info, (d, w) ->
                open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null))));
        }
        b.show();
    }

    private void toggleScan() {
        if (store.scanImages() && !GuardService.active()) {
            enableGuard(); // already wanted, but it cannot work yet
        } else if (store.scanImages() && store.locked()) {
            toast(R.string.scan_locked);
        } else {
            store.setScanImages(!store.scanImages());
            render();
        }
    }

    private void lock() {
        if (store.locked()) return;
        if (!HisnVpnService.running || !GuardService.active() || !isAdmin()) {
            toast(R.string.lock_needs);
            return;
        }
        new AlertDialog.Builder(this)
            .setTitle(R.string.lock)
            .setMessage(getString(R.string.lock_message, delayName(store.delayHours())))
            .setPositiveButton(R.string.lock_confirm, (d, w) -> {
                store.lock();
                render();
            })
            .setNegativeButton(R.string.cancel, null)
            .show();
    }

    private void slipped() {
        new AlertDialog.Builder(this)
            .setTitle(R.string.slipped_title)
            .setMessage(R.string.slipped_message)
            .setPositiveButton(R.string.slipped_confirm, (d, w) -> {
                store.endStreak();
                render();
            })
            .setNegativeButton(R.string.cancel, null)
            .show();
    }

    private void editReason() {
        EditText input = new EditText(this);
        input.setText(store.reason());
        input.setHint(R.string.reason_hint);
        new AlertDialog.Builder(this)
            .setTitle(R.string.reason_title)
            .setView(input)
            .setPositiveButton(R.string.save, (d, w) -> {
                store.setReason(input.getText().toString().trim());
                render();
            })
            .setNegativeButton(R.string.cancel, null)
            .show();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == REQUEST_VPN && result == RESULT_OK) startProtection();
    }

    private void startProtection() {
        store.setEnabled(true);
        HisnVpnService.start(this);
        if (Build.VERSION.SDK_INT >= 33
            && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 2);
        }
    }

    private void turnOff() {
        if (store.offTimer().state != OffTimer.State.READY) return;
        store.setEnabled(false);
        HisnVpnService.send(this, HisnVpnService.ACTION_STOP);
        render();
    }

    private void chooseDelay() {
        String[] names = new String[DELAYS.length];
        int current = -1;
        for (int i = 0; i < DELAYS.length; i++) {
            names[i] = delayName(DELAYS[i]);
            if (DELAYS[i] == store.delayHours()) current = i;
        }
        new AlertDialog.Builder(this)
            .setTitle(R.string.delay_title)
            .setSingleChoiceItems(names, current, (d, i) -> {
                if (store.enabled() && DELAYS[i] < store.delayHours()) {
                    toast(R.string.delay_only_longer);
                } else {
                    store.setDelayHours(DELAYS[i]);
                    render();
                }
                d.dismiss();
            })
            .show();
    }

    private void addCustom() {
        EditText input = findViewById(R.id.domain);
        String domain = DomainFilter.normalize(input.getText().toString());
        if (domain == null) {
            toast(R.string.bad_domain);
            return;
        }
        Set<String> custom = store.custom();
        custom.add(domain);
        store.setCustom(custom);
        input.setText("");
        customChanged();
    }

    private void removeCustom() {
        if (store.enabled()) {
            toast(R.string.remove_locked);
            return;
        }
        String[] items = new TreeSet<>(store.custom()).toArray(new String[0]);
        new AlertDialog.Builder(this)
            .setTitle(R.string.remove_title)
            .setItems(items, (d, i) -> {
                Set<String> custom = store.custom();
                custom.remove(items[i]);
                store.setCustom(custom);
                customChanged();
            })
            .show();
    }

    private void customChanged() {
        if (HisnVpnService.running) HisnVpnService.send(this, HisnVpnService.ACTION_RELOAD);
        render();
    }

    private ComponentName adminName() {
        return new ComponentName(this, AdminReceiver.class);
    }

    private boolean isAdmin() {
        return getSystemService(DevicePolicyManager.class).isAdminActive(adminName());
    }

    private void requestAdmin() {
        if (isAdmin()) return;
        open(new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
            .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminName())
            .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, getString(R.string.admin_why)));
    }

    /** A private DNS provider chosen by name makes Android skip the VPN's DNS server. */
    private boolean hasStrictPrivateDns() {
        if (Build.VERSION.SDK_INT < 28) return false;
        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        for (Network n : cm.getAllNetworks()) {
            LinkProperties l = cm.getLinkProperties(n);
            if (l != null && l.getPrivateDnsServerName() != null) return true;
        }
        return false;
    }

    private String delayName(int hours) {
        int i = Arrays.binarySearch(DELAYS, hours);
        return getResources().getStringArray(R.array.delays)[Math.max(i, 0)];
    }

    private void open(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            toast(R.string.no_settings);
        }
    }

    private void step(int id, boolean done, int text) {
        text(id, (done ? "✓  " : "○  ") + getString(text));
    }

    private void text(int id, int text) {
        text(id, getString(text));
    }

    /** Leaves unchanged text alone, so the refresh every second does not disturb screen readers. */
    private void text(int id, String text) {
        TextView v = findViewById(id);
        if (!text.contentEquals(v.getText())) v.setText(text);
    }

    private void show(int id, boolean visible) {
        findViewById(id).setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private void toast(int text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }
}
