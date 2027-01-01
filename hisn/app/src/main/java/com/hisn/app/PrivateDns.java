package com.hisn.app;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import java.util.Set;

/**
 * Android's own "Private DNS" setting, pointed at a family resolver. It filters every app without
 * a VPN, which government and bank apps refuse to run beside. No app may change it, so the person
 * sets it and Hisn watches it.
 */
final class PrivateDns {
    /** Refuses adult sites and forces safe search on Google and Bing. */
    static final String HOST = "adult-filter-dns.cleanbrowsing.org";
    private static final Set<String> FAMILY =
        Set.of(HOST, "family-filter-dns.cleanbrowsing.org", "family.cloudflare-dns.com");

    enum State { FAMILY, OTHER, NO_NETWORK }

    private PrivateDns() {}

    static boolean supported() {
        return Build.VERSION.SDK_INT >= 28;
    }

    static boolean isFamily(String name) {
        return name != null && FAMILY.contains(name.toLowerCase(java.util.Locale.ROOT)
            .replaceFirst("\\.$", ""));
    }

    /** NO_NETWORK while there is nothing to ask, so that flight mode is not taken for tampering. */
    static State state(Context context) {
        if (!supported()) return State.OTHER;
        ConnectivityManager cm = context.getSystemService(ConnectivityManager.class);
        State state = State.NO_NETWORK;
        for (Network n : cm.getAllNetworks()) {
            NetworkCapabilities c = cm.getNetworkCapabilities(n);
            LinkProperties l = cm.getLinkProperties(n);
            if (c == null || l == null || c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                || !c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue;
            if (isFamily(l.getPrivateDnsServerName())) return State.FAMILY;
            state = State.OTHER;
        }
        return state;
    }

    /**
     * The family resolver is set, but no network reaches the internet with it: some networks block
     * this kind of DNS, and the person must then be able to take it off.
     */
    static boolean unreachable(Context context) {
        ConnectivityManager cm = context.getSystemService(ConnectivityManager.class);
        boolean seen = false;
        for (Network n : cm.getAllNetworks()) {
            NetworkCapabilities c = cm.getNetworkCapabilities(n);
            if (c == null || c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                || !c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue;
            if (c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return false;
            seen = true;
        }
        return seen;
    }

    static boolean on(Context context) {
        return state(context) == State.FAMILY;
    }
}
