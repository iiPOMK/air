package com.hisn.app;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.graphics.PixelFormat;
import android.media.AudioManager;
import android.net.Uri;
import android.net.VpnService;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.telecom.TelecomManager;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.Toast;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Closes the app in which an adult site was opened and shows the reminder. While the fortress is
 * locked it also leaves the Android pages that would switch Hisn off, and brings the VPN back when
 * something took it down. It reads the text of settings pages only; {@link ScreenScanner} looks at
 * pictures.
 */
public class GuardService extends AccessibilityService {
    private static final long STEP_MS = 400;
    /** Time to close the offending tab without being sent out again; the site stays blocked. */
    private static final long SITE_GRACE_MS = 60_000;
    /** The same for pictures, which nothing else hides in the meantime. */
    private static final long PICTURE_GRACE_MS = 6_000;
    private static final long CHECK_MS = 15_000;
    private static final long ADDRESS_MS = 500;
    /** View ids of the address bar in Chrome and its relatives, Samsung, Firefox, Opera and others. */
    private static final String[] ADDRESS_BARS = {"url_bar", "location_bar_edit_text",
        "mozac_browser_toolbar_url_view", "url_field", "omnibarTextInput"};
    /** A feed is closed when it shows this many indecent pictures within FEED_SPAN_MS. */
    private static final int FEED_LIMIT = 3;
    private static final long FEED_SPAN_MS = 10 * 60 * 1000L;

    /** Endless feeds, where one bad picture is not the person's choice. */
    private static final Set<String> FEEDS = Set.of(
        "com.instagram.android", "com.instagram.barcelona", "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill", "com.google.android.youtube", "com.facebook.katana",
        "com.snapchat.android", "com.twitter.android", "com.pinterest");
    /** Apps that carry traffic around the filter. */
    private static final Set<String> BYPASS_APPS = Set.of(
        "org.torproject.torbrowser", "org.torproject.torbrowser_alpha", "org.torproject.android",
        "com.psiphon3", "com.psiphon3.subscription", "ultrasurf.mobile.browser",
        "org.lantern.mobile", "com.privateinternetaccess.android", "net.openvpn.openvpn",
        "com.wireguard.android", "com.v2ray.ang", "com.cloudflare.onedotonedotonedotone");

    private static volatile GuardService instance;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<String, Boolean> browsers = new HashMap<>();
    private volatile DomainFilter filter;
    private long lastAddress;
    private Store store;
    private ScreenScanner scanner;
    private Cover cover;
    private long quietUntil;
    private long lastLeave;
    private String feed;
    private long feedSince;
    private int feedHits;

    static boolean active() {
        return instance != null;
    }

    /** Returns false if the service is off, so that the caller can remind in another way. */
    static boolean onAttempt() {
        GuardService s = instance;
        return s != null && s.handler.post(s::onSiteOpened);
    }

    /** Called when the VPN was taken away. Returns false if nobody will bring it back. */
    static boolean repairSoon() {
        GuardService s = instance;
        return s != null && s.store.locked() && s.handler.postDelayed(s::repair, 1500);
    }

    @Override
    protected void onServiceConnected() {
        store = new Store(this);
        instance = this;
        if (scanner == null && Build.VERSION.SDK_INT >= 30) {
            scanner = new ScreenScanner(this, store, app -> handler.post(() -> onPicture(app)));
        }
        handler.postDelayed(this::check, CHECK_MS);
        new Thread(() -> {
            try {
                filter = new DomainFilter(getAssets().open("blocklist.txt"));
            } catch (IOException e) {
                Log.e("Hisn", "No block list", e);
            }
        }).start();
    }

    @Override
    public void onDestroy() {
        instance = null;
        handler.removeCallbacksAndMessages(null);
        if (scanner != null) scanner.stop();
        removeCover();
        super.onDestroy();
    }

    @Override
    public void onInterrupt() {}

    // ---- what was opened or seen ----------------------------------------------------------

    private void onSiteOpened() {
        if (cover != null || SystemClock.elapsedRealtime() < quietUntil || inCall()) return;
        // Other apps look up addresses that nobody chose to open: a link in a feed, an advert, a
        // background refresh. There the site just stays blocked.
        if (!isBrowser(openApp())) return;
        store.attemptDuringWait();
        leaveAndCover(Cover.Kind.SITE, null);
    }

    private void onPicture(String app) {
        if (cover != null || inCall()) return;
        // The models can be wrong, so this never restarts the wait.
        long now = SystemClock.elapsedRealtime();
        if (!app.equals(feed) || now - feedSince > FEED_SPAN_MS) {
            feed = app;
            feedSince = now;
            feedHits = 0;
        }
        if (FEEDS.contains(app) && ++feedHits < FEED_LIMIT) {
            cover(Cover.Kind.FEED, app);
        } else {
            feedHits = 0;
            leaveAndCover(Cover.Kind.PICTURE, app);
        }
    }

    private void leaveAndCover(Cover.Kind kind, String app) {
        // Drop the page, leave the app, and only then cover the screen: "back" goes to whichever
        // window is on top.
        quietUntil = SystemClock.elapsedRealtime() + 2 * STEP_MS;
        performGlobalAction(GLOBAL_ACTION_BACK);
        handler.postDelayed(() -> {
            performGlobalAction(GLOBAL_ACTION_HOME);
            cover(kind, app);
        }, STEP_MS);
    }

    // ---- the cover ------------------------------------------------------------------------

    private void cover(Cover.Kind kind, String app) {
        if (cover != null) return;
        boolean picture = kind == Cover.Kind.PICTURE || kind == Cover.Kind.FEED;
        cover = new Cover(this, store, kind, () -> {
            if (kind == Cover.Kind.REPAIR) openHisn();
            else store.countResisted();
            removeCover();
        }, picture && store.canReportFalseAlarm() ? () -> {
            store.falseAlarm(app);
            removeCover();
        } : null);
        cover.view.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        getSystemService(WindowManager.class).addView(cover.view, new WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE));
        Cover shown = cover;
        handler.postDelayed(() -> countDown(shown), 1000);
        quietUntil = kind == Cover.Kind.SITE ? Long.MAX_VALUE : quietUntil;
    }

    private void countDown(Cover shown) {
        if (cover != shown) return;
        if (inCall()) { // never stand between the person and a phone call
            removeCover();
            return;
        }
        cover.tick();
        handler.postDelayed(() -> countDown(shown), 1000);
    }

    private void removeCover() {
        if (cover == null) return;
        getSystemService(WindowManager.class).removeView(cover.view);
        cover = null;
        if (quietUntil == Long.MAX_VALUE) {
            quietUntil = SystemClock.elapsedRealtime() + SITE_GRACE_MS;
        }
        if (scanner != null) scanner.pause(PICTURE_GRACE_MS);
    }

    // ---- keeping the fortress whole -------------------------------------------------------

    private void check() {
        repair();
        handler.postDelayed(this::check, CHECK_MS);
    }

    private void repair() {
        store.adoptDns();
        if (!store.locked() || cover != null || inCall()) return;
        if (store.usesDns()) {
            if (PrivateDns.state(this) != PrivateDns.State.OTHER) return;
        } else if (HisnVpnService.running) {
            return;
        } else if (VpnService.prepare(this) == null) {
            try {
                HisnVpnService.start(this);
                return;
            } catch (RuntimeException e) { // Android may refuse a start from the background
                Log.w("Hisn", "Could not restart the VPN", e);
            }
        }
        String app = openApp();
        if (app == null || app.equals(getPackageName()) || isSettings(app) || isHome(app)
            || app.equals("com.android.systemui") || isPhone(app)) return;
        cover(Cover.Kind.REPAIR, app);
    }

    private void openHisn() {
        startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        CharSequence name = event.getPackageName();
        if (name == null) return;
        String pkg = name.toString();
        if (!HisnVpnService.running && store.enabled() && !isSettings(pkg)) readAddress(pkg);
        if (!store.locked()) return;
        boolean bypass = event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            && BYPASS_APPS.contains(pkg);
        if (!bypass && !isSettings(pkg) && !pkg.equals("com.android.systemui")) return;
        if (SystemClock.elapsedRealtime() - lastLeave < STEP_MS) return;
        if (!bypass && !isDangerousPage(event) && !isDangerousWindowOpen()) return;
        lastLeave = SystemClock.elapsedRealtime();
        performGlobalAction(bypass ? GLOBAL_ACTION_HOME : GLOBAL_ACTION_BACK);
        Toast.makeText(this, bypass ? R.string.guarded_app : R.string.guarded, Toast.LENGTH_LONG).show();
        if (!bypass) {
            handler.postDelayed(() -> {
                if (isDangerousWindowOpen()) performGlobalAction(GLOBAL_ACTION_HOME);
            }, 2 * STEP_MS);
        }
    }

    /**
     * Without the VPN nothing reports which site was refused, so the address bar of a browser is
     * read here, on the phone, to close the page and show the reminder.
     */
    private void readAddress(String pkg) {
        DomainFilter f = filter;
        long now = SystemClock.elapsedRealtime();
        if (f == null || cover != null || now < quietUntil || now - lastAddress < ADDRESS_MS
            || !browsers.computeIfAbsent(pkg, this::isBrowser)) return;
        lastAddress = now;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        for (String id : ADDRESS_BARS) {
            for (AccessibilityNodeInfo bar : root.findAccessibilityNodeInfosByViewId(pkg + ":id/" + id)) {
                // While it is being typed in, it is not yet a site that was opened.
                String host = bar.isFocused() ? null : DomainFilter.addressHost(bar.getText());
                if (host == null) continue;
                f.setCustom(store.custom());
                if (f.isAttempt(host) && f.decide(host).equals(DomainFilter.BLOCK)) {
                    store.countBlocked();
                    onSiteOpened();
                } else if (f.isUnsafeSearch(host)) {
                    quietUntil = now + 2 * STEP_MS;
                    performGlobalAction(GLOBAL_ACTION_BACK);
                }
                return;
            }
        }
    }

    static boolean isSettings(String pkg) {
        return pkg.contains("settings") || pkg.contains("vpndialogs")
            || pkg.contains("securitycenter") || pkg.contains("systemmanager")
            || pkg.contains("safecenter") || pkg.equals("com.samsung.accessibility")
            || pkg.equals("com.samsung.android.lool");
    }

    /** Another user of the phone, or a computer connected to it, would not have Hisn's rules. */
    private boolean isDangerousPage(AccessibilityEvent event) {
        if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return false;
        String page = String.valueOf(event.getClassName());
        if (page.contains("UserSettings") || page.contains("DevelopmentSettings")) return true;
        // Opened from another page they have a class name that says nothing, but keep their title.
        for (CharSequence title : event.getText()) {
            if (title != null && isSettingsTitle(title.toString(), event.getPackageName().toString())) {
                return true;
            }
        }
        return false;
    }

    private boolean isSettingsTitle(String title, String pkg) {
        try {
            Resources r = getPackageManager().getResourcesForApplication(pkg);
            for (String name : new String[] {"development_settings_title", "user_settings_title"}) {
                int id = r.getIdentifier(name, "string", pkg);
                if (id != 0 && title.equals(r.getString(id))) return true;
            }
        } catch (PackageManager.NameNotFoundException e) {
            Log.w("Hisn", "No settings app " + pkg, e);
        }
        return false;
    }

    /** Looks at every window, because a settings page can also sit in half of a split screen. */
    private boolean isDangerousWindowOpen() {
        List<AccessibilityWindowInfo> windows = getWindows();
        for (AccessibilityWindowInfo w : windows) {
            if (isDangerous(w.getRoot())) return true;
        }
        return windows.isEmpty() && isDangerous(getRootInActiveWindow());
    }

    private boolean isDangerous(AccessibilityNodeInfo root) {
        if (root == null || root.getPackageName() == null) return false;
        String pkg = root.getPackageName().toString();
        String name = getString(R.string.app_name);
        if (pkg.equals("com.android.systemui")) { // the list of active apps, with a stop button
            return has(root, pkg + ":id/fgs_manager_app_item_stop_button")
                && !root.findAccessibilityNodeInfosByText(name).isEmpty();
        }
        if (!isSettings(pkg)) return false;
        // Disconnecting this VPN, or letting another one replace it.
        if (pkg.contains("vpndialogs")) return HisnVpnService.running;
        if (has(root, pkg + ":id/private_dns_mode_provider") && guardsPrivateDns()) return true;
        for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText(name)) {
            CharSequence t = n.getText() != null ? n.getText() : n.getContentDescription();
            // "Use Hisn", "Stop Hisn?" and a bare title mean the page is about Hisn; a clickable
            // row with just the name is a list of apps, which stays usable.
            if (t != null && (!t.toString().trim().equals(name) || !isInRow(n))) return true;
        }
        return false;
    }

    /**
     * The private DNS dialog stays closed while it filters, also in flight mode. It opens when it
     * is wrong, so that it can be put right (repair() then asks for that), and when the family
     * resolver cannot be reached. While the VPN is the filter, a provider would go around it.
     */
    private boolean guardsPrivateDns() {
        if (store.dnsDialogAllowed()) return false;
        PrivateDns.State state = PrivateDns.state(this);
        if (state == PrivateDns.State.FAMILY) return !PrivateDns.unreachable(this);
        if (store.usesDns()) return state == PrivateDns.State.NO_NETWORK;
        return HisnVpnService.running && !MainActivity.hasStrictPrivateDns(this);
    }

    private static boolean has(AccessibilityNodeInfo root, String id) {
        return !root.findAccessibilityNodeInfosByViewId(id).isEmpty();
    }

    private static boolean isInRow(AccessibilityNodeInfo node) {
        for (AccessibilityNodeInfo n = node; n != null; n = n.getParent()) {
            if (n.isClickable()) return true;
        }
        return false;
    }

    // ---- what is on the screen ------------------------------------------------------------

    private String openApp() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        return root == null || root.getPackageName() == null ? null : root.getPackageName().toString();
    }

    private boolean isBrowser(String pkg) {
        if (pkg == null) return false;
        if (pkg.equals("com.google.android.googlequicksearchbox")) return true;
        Intent anySite = new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/"))
            .addCategory(Intent.CATEGORY_BROWSABLE);
        for (ResolveInfo r : getPackageManager().queryIntentActivities(anySite, PackageManager.MATCH_ALL)) {
            if (r.activityInfo.packageName.equals(pkg)) return true;
        }
        return false;
    }

    private boolean isHome(String pkg) {
        ResolveInfo home = getPackageManager().resolveActivity(
            new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0);
        return home != null && home.activityInfo.packageName.equals(pkg);
    }

    private boolean isPhone(String pkg) {
        TelecomManager t = getSystemService(TelecomManager.class);
        return pkg.equals("com.android.server.telecom") || pkg.contains("emergency")
            || t != null && pkg.equals(t.getDefaultDialerPackage());
    }

    private boolean inCall() {
        return ((AudioManager) getSystemService(Context.AUDIO_SERVICE)).getMode()
            != AudioManager.MODE_NORMAL;
    }
}
