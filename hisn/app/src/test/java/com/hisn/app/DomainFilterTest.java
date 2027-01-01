package com.hisn.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.FileInputStream;
import java.util.Set;
import org.junit.Before;
import org.junit.Test;

public class DomainFilterTest {
    private DomainFilter filter;

    @Before
    public void load() throws Exception { // the list that ships in the app
        filter = new DomainFilter(new FileInputStream("src/main/assets/blocklist.txt"));
    }

    @Test
    public void blocksAdultSitesAndTheirSubdomains() {
        for (String h : new String[] {"pornhub.com", "www.PornHub.com", "ar.xvideos.com",
            "m.youporn.com", "onlyfans.com", "stripchat.com", "anything.xxx", "cdn.new-porn-site.io"}) {
            assertEquals(h, DomainFilter.BLOCK, filter.decide(h));
        }
    }

    @Test
    public void leavesOrdinarySitesAlone() {
        for (String h : new String[] {"google.com", "mail.google.com", "youtube.com", "facebook.com",
            "web.whatsapp.com", "ar.wikipedia.org", "aljazeera.net", "github.com", "amazon.com",
            "essex.ac.uk", "x.com", "t.me", "instagram.com", "tiktok.com", "bbc.co.uk",
            "yourbrainonporn.com", "com", ""}) {
            assertEquals(h, DomainFilter.FORWARD, filter.decide(h));
        }
    }

    @Test
    public void forcesSafeSearch() {
        assertEquals("forcesafesearch.google.com", filter.decide("www.google.com"));
        assertEquals("forcesafesearch.google.com", filter.decide("www.google.com.sa"));
        assertEquals("forcesafesearch.google.com", filter.decide("www.google.co.uk"));
        assertEquals("forcesafesearch.google.com", filter.decide("www.google.jo"));
        assertEquals("strict.bing.com", filter.decide("www.bing.com"));
        assertEquals("safe.duckduckgo.com", filter.decide("duckduckgo.com"));
    }

    @Test
    public void blocksEncryptedDns() {
        assertEquals(DomainFilter.BLOCK, filter.decide("dns.google"));
        assertEquals(DomainFilter.BLOCK, filter.decide("mozilla.cloudflare-dns.com"));
        assertEquals(DomainFilter.BLOCK, filter.decide("use-application-dns.net"));
    }

    @Test
    public void blocksCustomDomains() {
        filter.setCustom(Set.of("x.com"));
        assertEquals(DomainFilter.BLOCK, filter.decide("api.x.com"));
        assertEquals(DomainFilter.FORWARD, filter.decide("netflix.com"));
    }

    @Test
    public void tellsAttemptsFromEmbeddedContent() {
        filter.setCustom(Set.of("reddit.com"));
        for (String h : new String[] {"www.pornhub.com", "xnxx.com", "reddit.com", "www.reddit.com"}) {
            assertTrue(h, filter.isAttempt(h));
        }
        for (String h : new String[] {"dns.google", "embed.reddit.com", "a.exoclick.com",
            "search.brave.com", "example.com", "yourbrainonporn.com"}) {
            assertFalse(h, filter.isAttempt(h));
        }
        assertEquals(DomainFilter.BLOCK, filter.decide("search.brave.com"));
        assertEquals(DomainFilter.FORWARD, filter.decide("mail.yahoo.com"));
    }

    @Test
    public void blocksWaysAround() {
        for (String h : new String[] {"www.croxyproxy.com", "eu0.sec-tunnel.com",
            "www-spankbang-com.translate.goog", "e--hentai-org.translate.goog"}) {
            assertEquals(h, DomainFilter.BLOCK, filter.decide(h));
        }
        assertEquals(DomainFilter.FORWARD, filter.decide("www-bbc-co-uk.translate.goog"));
    }

    @Test
    public void readsWhatTheAddressBarShows() {
        assertEquals("pornhub.com", DomainFilter.addressHost("www.pornhub.com/view?x=1"));
        assertEquals("m.site.xxx", DomainFilter.addressHost("https://m.site.xxx/a"));
        assertEquals(null, DomainFilter.addressHost("Search or type web address"));
        assertEquals(null, DomainFilter.addressHost(null));
        assertTrue(PrivateDns.isFamily("Adult-Filter-DNS.cleanbrowsing.org."));
        assertFalse(PrivateDns.isFamily("dns.google"));
        assertFalse(PrivateDns.isFamily(null));
    }

    @Test
    public void normalizesInput() {
        assertEquals("example.com", DomainFilter.normalize(" https://www.Example.com:443/a?b "));
        assertEquals("a.example.com", DomainFilter.normalize("a.example.com"));
        assertNull(DomainFilter.normalize("com"));
        assertNull(DomainFilter.normalize("موقع"));
        assertNull(DomainFilter.normalize("1.2.3.4"));
    }
}
