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
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

public class MainActivity extends Activity {
    private static final int REQUEST_VPN = 1;
    private static final int[] DELAYS = {1, 6, 24, 72, 168};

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
        findViewById(R.id.turn_off).setOnClickListener(v -> turnOff());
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
        show(R.id.turn_off, active && timer.state == OffTimer.State.READY);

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
        return getResources().getStringArray(R.array.delays)[
            java.util.Arrays.binarySearch(DELAYS, hours)];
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
