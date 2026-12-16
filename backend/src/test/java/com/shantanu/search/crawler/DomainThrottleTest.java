package com.shantanu.search.crawler;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DomainThrottleTest {

    @Test
    void secondRequestToSameHostWaits() throws Exception {
        DomainThrottle t = new DomainThrottle();
        long start = System.currentTimeMillis();
        t.awaitTurn("a.com", 300);
        t.awaitTurn("a.com", 300);
        assertTrue(System.currentTimeMillis() - start >= 250);
    }

    @Test
    void differentHostsDoNotWaitForEachOther() throws Exception {
        DomainThrottle t = new DomainThrottle();
        t.awaitTurn("a.com", 500);
        long start = System.currentTimeMillis();
        t.awaitTurn("b.com", 500);
        assertTrue(System.currentTimeMillis() - start < 100);
    }
}
