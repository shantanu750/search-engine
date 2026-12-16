package com.shantanu.search.crawler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RobotsTxtCheckerTest {

    private static final String ROBOTS = """
            # comment
            User-agent: *
            Disallow: /private/
            Allow: /private/public.html
            Disallow: /*.pdf$
            Crawl-delay: 2

            User-agent: badbot
            Disallow: /
            """;

    @Test
    void wildcardGroupRules() {
        var rules = RobotsTxtChecker.parse(ROBOTS, "MySearchBot");
        assertFalse(rules.isAllowed("/private/secret.html"));
        assertTrue(rules.isAllowed("/private/public.html"));
        assertTrue(rules.isAllowed("/docs/index.html"));
        assertFalse(rules.isAllowed("/files/guide.pdf"));
        assertTrue(rules.isAllowed("/files/guide.pdf?page=2"));
        assertEquals(2000, rules.crawlDelayMs());
    }

    @Test
    void specificAgentBeatsWildcard() {
        var rules = RobotsTxtChecker.parse(ROBOTS, "badbot");
        assertFalse(rules.isAllowed("/"));
        assertFalse(rules.isAllowed("/docs/index.html"));
    }

    @Test
    void emptyDisallowAllowsEverything() {
        var rules = RobotsTxtChecker.parse("User-agent: *\nDisallow:\n", "MySearchBot");
        assertTrue(rules.isAllowed("/anything"));
    }
}
