package com.shantanu.search.crawler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class UrlNormalizerTest {

    @Test
    void resolvesRelativeLinksAndDropsFragments() {
        assertEquals(Optional.of("https://docs.spring.io/reference/web.html"),
                UrlNormalizer.normalize("https://docs.spring.io/spring-boot/index.html", "../reference/web.html#intro"));
    }

    @Test
    void lowercasesHostDropsDefaultPortAndTrackingParamsAndSortsQuery() {
        assertEquals(Optional.of("https://docs.spring.io/a?a=1&b=2"),
                UrlNormalizer.normalize(null, "HTTPS://Docs.Spring.IO:443/a?utm_source=x&b=2&a=1#frag"));
    }

    @Test
    void differentSpellingsOfTheSameUrlMatch() {
        assertEquals(UrlNormalizer.normalize(null, "http://Example.com:80"),
                UrlNormalizer.normalize(null, "http://example.com/"));
    }

    @Test
    void rejectsNonWebLinks() {
        assertTrue(UrlNormalizer.normalize("https://a.com/", "mailto:x@y.com").isEmpty());
        assertTrue(UrlNormalizer.normalize("https://a.com/", "javascript:void(0)").isEmpty());
        assertTrue(UrlNormalizer.normalize(null, "ftp://a.com/file").isEmpty());
        assertTrue(UrlNormalizer.normalize("https://a.com/", "  ").isEmpty());
    }
}
