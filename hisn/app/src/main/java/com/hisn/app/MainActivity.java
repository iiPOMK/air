package com.hisn.app;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.app.admin.DevicePolicyManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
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
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

public class MainActivity extends Activity {
    private static final int REQUEST_VPN = 1;
    private static final int SCENE_BEHIND_BAR =
        View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;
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
    private boolean onProtection;

    /** One thing to set up. Steps that are not needed for the lock are only recommended. */
    private static final class Step {
        final int row;
        final int title;
        final int detail;
        final boolean done;
        final Runnable action;

        Step(int row, int title, int detail, boolean done, Runnable action) {
            this.row = row;
            this.title = title;
            this.detail = detail;
            this.done = done;
            this.action = action;
        }
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        store = new Store(this);
        getWindow().getDecorView().setSystemUiVisibility(SCENE_BEHIND_BAR);
        if (state != null) onProtection = state.getBoolean("protection");
        // People who set version 2 up have nothing to be welcomed to.
        if (store.welcomed() || store.enabled()) showMain();
        else showWelcome();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("protection", onProtection);
    }

    private void showWelcome() {
        setContentView(R.layout.welcome);
        ((SceneView) findViewById(R.id.welcome_scene)).setFortress(18, 5, 1);
        Insets.pad(findViewById(R.id.welcome_sheet), false, true);
        ((EditText) findViewById(R.id.welcome_reason)).setText(store.reason());
        findViewById(R.id.welcome_start).setOnClickListener(v -> {
            EditText reason = findViewById(R.id.welcome_reason);
            store.setReason(reason.getText().toString().trim());
            store.setWelcomed();
            showMain();
            render();
        });
    }

    private void showMain() {
        setContentView(R.layout.main);
        Insets.pad(findViewById(R.id.tabs), false, true);
        View scene = findViewById(R.id.scene_box); // leaves the main button in sight on small phones
        scene.getLayoutParams().height = Math.min(scene.getLayoutParams().height,
            Math.round(getResources().getDisplayMetrics().heightPixels * .54f));
        findViewById(R.id.tab_home).setOnClickListener(v -> select(false));
        findViewById(R.id.tab_protection).setOnClickListener(v -> select(true));
        findViewById(R.id.primary).setOnClickListener(v -> onPrimary());
        findViewById(R.id.turn_off).setOnClickListener(v -> pledge(0));
        findViewById(R.id.reason_card).setOnClickListener(v -> editReason());
        findViewById(R.id.preview).setOnClickListener(v -> preview());
        findViewById(R.id.slipped).setOnClickListener(v -> slipped());
        findViewById(R.id.request_off).setOnClickListener(v -> requestOff());
        select(onProtection);
    }

    private void select(boolean protection) {
        onProtection = protection;
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
            == Configuration.UI_MODE_NIGHT_YES;
        getWindow().getDecorView().setSystemUiVisibility(SCENE_BEHIND_BAR
            | (protection && !night ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR : 0));
        show(R.id.home, !protection);
        show(R.id.protection, protection);
        tint(R.id.tab_home, !protection);
        tint(R.id.tab_protection, protection);
        render();
    }

    private void tint(int id, boolean selected) {
        Button b = findViewById(id);
        int color = getColor(selected ? R.color.accent : R.color.muted);
        b.setTextColor(color);
        b.setCompoundDrawableTintList(ColorStateList.valueOf(color));
        b.setSelected(selected);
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

    // ---- drawing the state ----------------------------------------------------------------

    private boolean active() {
        return store.enabled() && (store.usesDns() ? PrivateDns.on(this) : HisnVpnService.running);
    }

    private List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(new Step(R.id.step_vpn, R.string.step_vpn, R.string.step_vpn_detail,
            PrivateDns.supported() ? store.usesDns() && PrivateDns.on(this) : active(), this::turnOn));
        steps.add(new Step(R.id.step_guard, R.string.step_guard, R.string.step_guard_detail,
            GuardService.active(), this::enableGuard));
        steps.add(new Step(R.id.step_admin, R.string.step_admin, R.string.step_admin_detail,
            isAdmin(), this::requestAdmin));
        if (!PrivateDns.supported() && Build.VERSION.SDK_INT >= 29) { // older versions cannot tell whether it is on
            steps.add(new Step(R.id.step_always_on, R.string.step_always_on,
                R.string.step_always_on_detail, HisnVpnService.alwaysOn,
                () -> open(new Intent(Settings.ACTION_VPN_SETTINGS))));
        }
        steps.add(new Step(R.id.step_lock, R.string.step_lock, R.string.step_lock_detail,
            store.locked(), this::lock));
        return steps;
    }

    private void render() {
        if (findViewById(R.id.home) == null) return;
        store.adoptDns();
        List<Step> steps = steps();
        if (onProtection) renderProtection(steps);
        else renderHome(steps);
    }

    private void renderHome(List<Step> steps) {
        int days = store.streakDays();
        int level = Streak.level(days);
        String[] levels = getResources().getStringArray(R.array.levels);
        ((SceneView) findViewById(R.id.fortress))
            .setFortress(Scene.hourNow(), level, Streak.progress(days));
        text(R.id.days, days == 0 ? getString(R.string.days_none)
            : Streak.days(days, "يومان"));
        text(R.id.level, getString(R.string.level_now, levels[level]));
        ((ProgressBar) findViewById(R.id.progress)).setProgress(Math.round(100 * Streak.progress(days)));
        int left = level + 1 < levels.length ? Streak.LEVELS[level + 1] - days : 0;
        text(R.id.next_level, left == 0 ? getString(R.string.last_level)
            : getString(R.string.next_level, levels[level + 1], Streak.days(left, "يومين")));

        OffTimer timer = store.offTimer();
        Step next = null;
        for (Step s : steps) if (next == null && !s.done && s.row != R.id.step_lock) next = s;
        int status;
        String detail;
        int primary = 0;
        if (!store.enabled()) {
            status = R.string.status_off;
            detail = getString(R.string.detail_off);
            primary = R.string.turn_on;
        } else if (!active()) {
            status = R.string.status_broken;
            detail = getString(R.string.detail_broken);
            primary = R.string.repair;
        } else if (timer.state == OffTimer.State.WAITING) {
            status = R.string.status_waiting;
            long s = (timer.remaining + 999) / 1000;
            detail = getString(R.string.detail_waiting, String.format(
                Locale.ROOT, "\u2066%d:%02d:%02d\u2069", s / 3600, s / 60 % 60, s % 60));
            primary = R.string.keep_on;
        } else if (timer.state == OffTimer.State.READY) {
            status = R.string.status_can_stop;
            detail = getString(R.string.detail_can_stop);
            primary = R.string.keep_on;
        } else if (PrivateDns.supported() && !store.usesDns()) {
            status = R.string.status_switch;
            detail = getString(R.string.detail_switch);
            primary = R.string.switch_dns;
        } else if (store.locked()) {
            status = R.string.status_locked;
            detail = getString(R.string.detail_locked);
        } else if (next != null) {
            status = R.string.status_partial;
            detail = getString(R.string.detail_partial, getString(next.title));
            primary = R.string.continue_setup;
        } else {
            status = R.string.status_ready;
            detail = getString(R.string.detail_ready);
            primary = R.string.lock;
        }
        text(R.id.status, getString(status));
        text(R.id.detail, detail);
        show(R.id.primary, primary != 0);
        if (primary != 0) text(R.id.primary, getString(primary));
        show(R.id.turn_off, timer.state == OffTimer.State.READY);

        text(R.id.resisted, String.valueOf(store.resisted()));
        text(R.id.best, String.valueOf(store.bestDays()));
        text(R.id.blocked, String.valueOf(store.blocked()));
        String reason = store.reason();
        text(R.id.reason, reason.isEmpty() ? getString(R.string.reason_empty) : reason);
        show(R.id.slipped, store.enabled());
    }

    private void renderProtection(List<Step> steps) {
        int done = 0;
        show(R.id.step_always_on, false);
        for (Step s : steps) {
            if (s.done) done++;
            row(s.row, s.done ? R.drawable.state_done : R.drawable.state_open,
                getString(s.title), getString(s.detail), s.done ? null : s.action);
        }
        text(R.id.steps_title, done == steps.size() ? getString(R.string.steps_complete)
            : getString(R.string.steps_title, String.valueOf(done), String.valueOf(steps.size())));
        text(R.id.steps_detail, getString(R.string.steps_detail));

        show(R.id.warning_dns, false);
        if (hasStrictPrivateDns(this) && !PrivateDns.on(this)) {
            row(R.id.warning_dns, R.drawable.state_warning, getString(R.string.warning_dns),
                getString(R.string.warning_dns_detail),
                () -> open(new Intent(Settings.ACTION_WIRELESS_SETTINGS)));
        }
        show(R.id.warning_lockdown, false);
        if (HisnVpnService.lockdown) {
            row(R.id.warning_lockdown, R.drawable.state_warning, getString(R.string.warning_lockdown),
                getString(R.string.warning_lockdown_detail),
                () -> open(new Intent(Settings.ACTION_VPN_SETTINGS)));
        }

        boolean canScan = Build.VERSION.SDK_INT >= 30;
        show(R.id.scan, false);
        if (canScan) {
            boolean on = store.scanImages() && GuardService.active();
            row(R.id.scan, on ? R.drawable.state_done : R.drawable.state_open,
                getString(R.string.scan), getString(on ? R.string.scan_on
                    : GuardService.active() ? R.string.scan_off : R.string.scan_needs_guard),
                this::toggleScan);
        }
        row(R.id.delay, 0, getString(R.string.delay), delayName(store.delayHours()), this::chooseDelay);
        Set<String> custom = new TreeSet<>(store.custom());
        row(R.id.custom, 0, getString(R.string.custom), custom.isEmpty()
            ? getString(R.string.custom_none) : "\u2068" + String.join("، ", custom) + "\u2069",
            this::editCustom);
        show(R.id.request_off, store.enabled() && store.offTimer().state == OffTimer.State.NONE);
    }

    private void row(int id, int state, String title, String detail, Runnable action) {
        View row = findViewById(id);
        row.setVisibility(View.VISIBLE);
        ImageView icon = row.findViewById(R.id.row_state);
        icon.setVisibility(state == 0 ? View.GONE : View.VISIBLE);
        if (state != 0 && !Integer.valueOf(state).equals(icon.getTag())) {
            icon.setImageResource(state);
            icon.setTag(state);
        }
        text(row.findViewById(R.id.row_title), title);
        text(row.findViewById(R.id.row_detail), detail);
        row.findViewById(R.id.row_chevron).setVisibility(action == null ? View.INVISIBLE : View.VISIBLE);
        row.setOnClickListener(action == null ? null : v -> action.run());
        row.setClickable(action != null);
    }

    // ---- steps ----------------------------------------------------------------------------

    private void onPrimary() {
        if (!active()) {
            turnOn();
        } else if (store.offTimer().state != OffTimer.State.NONE) {
            store.cancelOff();
        } else if (PrivateDns.supported() && !store.usesDns()) {
            turnOn();
        } else {
            for (Step s : steps()) {
                if (!s.done) {
                    s.action.run();
                    break;
                }
            }
        }
        render();
    }

    private void turnOn() {
        if (PrivateDns.supported()) {
            dnsSheet().show();
            return;
        }
        Intent consent = VpnService.prepare(this);
        if (consent == null) startProtection();
        else startActivityForResult(consent, REQUEST_VPN);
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

    /** Only the person can set Android's private DNS: copy the name and take them there. */
    Sheet dnsSheet() {
        return new Sheet(this, getString(R.string.dns_title), getString(R.string.dns_text, PrivateDns.HOST))
            .primary(getString(R.string.dns_open), () -> {
                getSystemService(ClipboardManager.class)
                    .setPrimaryClip(ClipData.newPlainText("DNS", PrivateDns.HOST));
                store.wantDns();
                toast(R.string.dns_copied);
                open(new Intent(Settings.ACTION_WIRELESS_SETTINGS));
                return true;
            });
    }

    private void enableGuard() {
        boolean restricted = Build.VERSION.SDK_INT >= 33;
        Sheet s = new Sheet(this, getString(R.string.step_guard), restricted
            ? getString(R.string.guard_text) + "\n\n" + getString(R.string.guard_restricted)
            : getString(R.string.guard_text));
        s.primary(getString(R.string.guard_open), () -> {
            open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            return true;
        });
        if (restricted) {
            s.secondary(getString(R.string.open_app_info), () -> {
                open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null)));
                return true;
            });
        }
        s.show();
    }

    private void requestAdmin() {
        open(new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
            .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminName())
            .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, getString(R.string.admin_why)));
    }

    private void lock() {
        if (!active() || !GuardService.active() || !isAdmin()) {
            toast(R.string.lock_needs);
            return;
        }
        new Sheet(this, getString(R.string.lock),
            getString(R.string.lock_text, delayName(store.delayHours())))
            .primary(getString(R.string.lock_confirm), () -> {
                store.lock();
                render();
                return true;
            }).show();
    }

    private ComponentName adminName() {
        return new ComponentName(this, AdminReceiver.class);
    }

    private boolean isAdmin() {
        return getSystemService(DevicePolicyManager.class).isAdminActive(adminName());
    }

    // ---- turning off ----------------------------------------------------------------------

    /** Works even when the VPN cannot start, so that nobody is locked in by a fault. */
    private void requestOff() {
        new Sheet(this, getString(R.string.off_title),
            getString(R.string.off_text, delayName(store.delayHours())))
            .primary(getString(R.string.keep_on), null)
            .secondary(getString(R.string.off_confirm), () -> {
                store.requestOff();
                select(false);
                return true;
            }).show();
    }

    /** The last step before turning off: every sentence is typed by hand, in order. */
    private void pledge(int index) {
        if (store.offTimer().state != OffTimer.State.READY) return;
        String[] sentences = getResources().getStringArray(R.array.pledge);
        if (index == sentences.length) {
            store.setEnabled(false);
            if (HisnVpnService.running) HisnVpnService.send(this, HisnVpnService.ACTION_STOP);
            render();
            if (PrivateDns.on(this)) { // Hisn cannot change the setting back itself
                new Sheet(this, getString(R.string.dns_off_title), getString(R.string.dns_off_text))
                    .primary(getString(R.string.dns_off_open), () -> {
                        open(new Intent(Settings.ACTION_WIRELESS_SETTINGS));
                        return true;
                    }).show();
            }
            return;
        }
        Sheet s = pledgeSheet(index, sentences);
        s.show();
        s.input.requestFocus();
    }

    Sheet pledgeSheet(int index, String[] sentences) {
        Sheet s = new Sheet(this, getString(R.string.pledge_title,
            String.valueOf(index + 1), String.valueOf(sentences.length)),
            sentences[index]).input("", 0).sticky();
        ((TextView) s.view.findViewById(R.id.sheet_text)).setTextColor(getColor(R.color.ink));
        s.input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
            | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        s.input.setSaveEnabled(false);
        s.input.setFilters(new InputFilter[] {(src, start, end, dest, ds, de) ->
            (end - start) - (de - ds) > MAX_INSERT ? "" : null}); // refuses a pasted sentence
        s.primary(getString(R.string.pledge_next), () -> {
            if (!sameText(s.input.getText().toString(), sentences[index])) {
                s.error(R.string.pledge_wrong);
                return false;
            }
            handler.post(() -> pledge(index + 1));
            return true;
        });
        return s.secondary(getString(R.string.keep_on), () -> {
            store.cancelOff();
            render();
            return true;
        });
    }

    private static boolean sameText(String typed, String wanted) {
        return typed.trim().replaceAll("\\s+", " ").equals(wanted);
    }

    // ---- options --------------------------------------------------------------------------

    private void toggleScan() {
        if (!GuardService.active()) {
            enableGuard();
        } else if (store.scanImages() && store.locked()) {
            toast(R.string.scan_locked);
        } else {
            store.setScanImages(!store.scanImages());
            render();
        }
    }

    private void chooseDelay() {
        delaySheet().show();
    }

    Sheet delaySheet() {
        Sheet s = new Sheet(this, getString(R.string.delay), getString(R.string.delay_only_longer));
        s.view.findViewById(R.id.sheet_text).setVisibility(store.enabled() ? View.VISIBLE : View.GONE);
        for (int hours : DELAYS) {
            if (store.enabled() && hours < store.delayHours()) continue;
            s.choice(delayName(hours), hours == store.delayHours(), () -> {
                store.setDelayHours(hours);
                render();
                return true;
            });
        }
        return s;
    }

    private void editCustom() {
        Sheet s = new Sheet(this, getString(R.string.custom), getString(R.string.custom_text))
            .input("", R.string.custom_hint);
        s.input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        if (!store.enabled()) {
            for (String domain : new TreeSet<>(store.custom())) {
                s.choice(getString(R.string.custom_remove, "\u2066" + domain + "\u2069"), true, () -> {
                    Set<String> custom = store.custom();
                    custom.remove(domain);
                    saveCustom(custom);
                    return true;
                });
            }
        }
        s.primary(getString(R.string.custom_add), () -> {
            String domain = DomainFilter.normalize(s.input.getText().toString());
            if (domain == null) {
                s.error(R.string.custom_bad);
                return false;
            }
            Set<String> custom = store.custom();
            custom.add(domain);
            saveCustom(custom);
            return true;
        }).show();
    }

    private void saveCustom(Set<String> custom) {
        store.setCustom(custom);
        if (HisnVpnService.running) HisnVpnService.send(this, HisnVpnService.ACTION_RELOAD);
        render();
    }

    private void editReason() {
        Sheet s = new Sheet(this, getString(R.string.reason_title), getString(R.string.reason_text))
            .input(store.reason(), R.string.reason_hint);
        s.primary(getString(R.string.save), () -> {
            store.setReason(s.input.getText().toString().trim());
            render();
            return true;
        }).show();
    }

    private void slipped() {
        new Sheet(this, getString(R.string.slipped_title), getString(R.string.slipped_text))
            .primary(getString(R.string.slipped_confirm), () -> {
                store.endStreak();
                render();
                return true;
            }).show();
    }

    /** Shows the reminder without the wait and without counting it. */
    private void preview() {
        Dialog d = new Dialog(this, android.R.style.Theme_Material_NoActionBar_Fullscreen);
        Cover cover = new Cover(this, store, Cover.Kind.SITE, d::dismiss, null);
        for (int i = 0; i <= Cover.Kind.SITE.seconds; i++) cover.tick();
        ((Button) cover.view.findViewById(R.id.done)).setText(R.string.close);
        d.setContentView(cover.view);
        d.show();
    }

    // ---- helpers --------------------------------------------------------------------------

    /** A private DNS provider chosen by name makes Android skip the VPN's DNS server. */
    static boolean hasStrictPrivateDns(Context context) {
        if (Build.VERSION.SDK_INT < 28) return false;
        ConnectivityManager cm = context.getSystemService(ConnectivityManager.class);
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

    private void text(int id, String text) {
        text((TextView) findViewById(id), text);
    }

    /** Leaves unchanged text alone, so the refresh every second does not disturb screen readers. */
    private static void text(TextView v, String text) {
        if (!text.contentEquals(v.getText())) v.setText(text);
    }

    private void show(int id, boolean visible) {
        findViewById(id).setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private void toast(int text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }
}
