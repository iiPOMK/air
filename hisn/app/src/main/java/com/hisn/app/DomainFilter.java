package com.hisn.app;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Decides what happens to a host name. Listing a name covers all of its subdomains. */
final class DomainFilter {
    static final String FORWARD = "";
    static final String BLOCK = "!";

    private static final Set<String> ADULT_TLDS = Set.of("porn", "xxx", "sex", "adult");
    private static final String[] KEYWORDS = {
        "porn", "xvideos", "xnxx", "xhamster", "hentai", "redtube", "chaturbate"
    };
    /** Recovery sites whose names would trip the keywords. */
    private static final Set<String> ALLOWED = Set.of(
        "yourbrainonporn.com", "noporn.com", "quitporn.com", "antipornography.org");
    /** Encrypted DNS endpoints a browser could use to go around this filter. */
    private static final Set<String> DNS_BYPASS = Set.of(
        "use-application-dns.net", "dns.google", "dns.google.com", "dns64.dns.google",
        "cloudflare-dns.com", "one.one.one.one", "1dot1dot1dot1.cloudflare-dns.com",
        "cloudflare-gateway.com", "dns.quad9.net", "dns9.quad9.net", "dns10.quad9.net",
        "dns11.quad9.net", "doh.opendns.com", "dns.opendns.com", "dns.umbrella.com",
        "dns.nextdns.io", "adguard-dns.com", "adguard-dns.io", "dns.adguard.com",
        "doh.cleanbrowsing.org", "dns.controld.com", "freedns.controld.com", "doh.mullvad.net",
        "dns.mullvad.net", "dns0.eu", "doh.dns.sb", "doh.sb", "doh.libredns.gr",
        "doh.applied-privacy.net", "chrome.cloudflare-dns.com");
    /** Search engines on which safe search cannot be forced. */
    private static final Set<String> UNSAFE_SEARCH = Set.of(
        "search.brave.com", "search.yahoo.com", "startpage.com", "ecosia.org", "qwant.com",
        "mojeek.com", "dogpile.com", "search.aol.com", "ask.com", "metager.org", "searx.be",
        "html.duckduckgo.com", "lite.duckduckgo.com");
    /** Advertisers that ordinary sites load too: blocked, but not a sign that anyone tried. */
    private static final Set<String> AD_NETWORKS = Set.of(
        "exoclick.com", "exosrv.com", "exdynsrv.com", "realsrv.com", "magsrv.com",
        "trafficjunky.com", "trafficjunky.net", "juicyads.com", "trafficstars.com",
        "tsyndicate.com", "popads.net", "ero-advertising.com", "plugrush.com",
        "trafficfactory.biz", "crakrevenue.com");
    /** Web proxies and browser VPNs that would fetch a blocked site for the person. */
    private static final Set<String> PROXIES = Set.of(
        "sec-tunnel.com", "croxyproxy.com", "croxyproxy.net", "croxy.network", "croxy.org",
        "blockaway.net", "proxysite.com", "proxyium.com", "kproxy.com", "hidester.com",
        "4everproxy.com", "genmirror.com", "proxyscrape.com", "hide.me", "hidemyass.com",
        "whoer.net", "vpnbook.com", "filterbypass.me", "unblockvideos.com", "zend2.com",
        "psiphon3.com", "psiphon.ca", "torproject.org", "ultrasurf.us");
    private static final String TRANSLATED = ".translate.goog";
    private static final Pattern GOOGLE =
        Pattern.compile("www\\.google\\.(com|[a-z]{2}|com?\\.[a-z]{2})");
    private static final Set<String> YANDEX = Set.of(
        "yandex.com", "www.yandex.com", "yandex.ru", "www.yandex.ru", "ya.ru", "www.ya.ru",
        "yandex.com.tr", "www.yandex.com.tr", "yandex.kz", "yandex.by", "yandex.eu");

    private final long[] hashes;
    private volatile Set<String> custom = Set.of();

    DomainFilter(InputStream list) throws IOException {
        long[] h = new long[65536];
        int n = 0;
        try (BufferedReader r =
                 new BufferedReader(new InputStreamReader(list, StandardCharsets.US_ASCII))) {
            for (String line; (line = r.readLine()) != null; ) {
                if (line.isEmpty()) continue;
                if (n == h.length) h = Arrays.copyOf(h, n * 2);
                h[n++] = hash(line, 0);
            }
        }
        hashes = Arrays.copyOf(h, n);
        Arrays.sort(hashes);
    }

    void setCustom(Set<String> domains) {
        custom = Set.copyOf(domains);
    }

    /** FORWARD, BLOCK, or the safe-search host whose address must be answered instead. */
    String decide(String rawHost) {
        String host = rawHost.toLowerCase(Locale.ROOT);
        if (matches(custom, host) || matches(DNS_BYPASS, host) || matches(UNSAFE_SEARCH, host)
            || matches(PROXIES, host)
            || isAdult(host)) return BLOCK;
        if (GOOGLE.matcher(host).matches()) return "forcesafesearch.google.com";
        if (host.equals("bing.com") || host.equals("www.bing.com")) return "strict.bing.com";
        if (host.equals("duckduckgo.com") || host.equals("www.duckduckgo.com")) {
            return "safe.duckduckgo.com";
        }
        if (YANDEX.contains(host)) return "familysearch.yandex.ru";
        return FORWARD;
    }

    /** A search engine that cannot be held to safe search. */
    boolean isUnsafeSearch(String host) {
        return matches(UNSAFE_SEARCH, host.toLowerCase(Locale.ROOT));
    }

    /** The host in what a browser's address bar shows, or null if it shows something else. */
    static String addressHost(CharSequence shown) {
        String s = shown == null ? "" : shown.toString().trim();
        return s.isEmpty() || s.contains(" ") ? null : normalize(s);
    }

    /** Whether a blocked name suggests that a person opened the site, not that a page embeds it. */
    boolean isAttempt(String rawHost) {
        String host = rawHost.toLowerCase(Locale.ROOT);
        return isAdult(host) && !matches(AD_NETWORKS, host)
            || custom.contains(host.replaceFirst("^(www|m)\\.", ""));
    }

    private boolean isAdult(String host) {
        if (host.endsWith(TRANSLATED)) { // example-site.com is served as example--site-com
            return isAdult(host.substring(0, host.length() - TRANSLATED.length())
                .replace("--", "\n").replace('-', '.').replace('\n', '-'));
        }
        if (matches(ALLOWED, host)) return false;
        if (ADULT_TLDS.contains(host.substring(host.lastIndexOf('.') + 1))) return true;
        for (String k : KEYWORDS) if (host.contains(k)) return true;
        for (int i = 0; i >= 0; i = nextLabel(host, i)) {
            if (Arrays.binarySearch(hashes, hash(host, i)) >= 0) return true;
        }
        return false;
    }

    /** Turns what a person types or pastes ("https://www.Site.com/x") into a domain, or null. */
    static String normalize(String input) {
        String s = input.trim().toLowerCase(Locale.ROOT)
            .replaceFirst("^[a-z][a-z0-9+.-]*://", "").replaceFirst("[/?#:].*$", "")
            .replaceFirst("^www\\.", "").replaceFirst("\\.$", "");
        return s.length() <= 253 && s.matches("([a-z0-9_-]{1,63}\\.)+[a-z][a-z0-9-]{1,62}")
            ? s : null;
    }

    private static boolean matches(Set<String> set, String host) {
        for (int i = 0; i >= 0; i = nextLabel(host, i)) {
            if (set.contains(host.substring(i))) return true;
        }
        return false;
    }

    private static int nextLabel(String host, int from) {
        int dot = host.indexOf('.', from);
        return dot < 0 ? -1 : dot + 1;
    }

    private static long hash(String s, int from) { // FNV-1a, 64 bit
        long h = 0xcbf29ce484222325L;
        for (int i = from; i < s.length(); i++) h = (h ^ s.charAt(i)) * 0x100000001b3L;
        return h;
    }
}
