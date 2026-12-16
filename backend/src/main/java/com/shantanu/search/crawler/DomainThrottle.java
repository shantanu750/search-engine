package com.shantanu.search.crawler;

import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/** Politeness: at most one request per host every delayMs, even with many crawler threads. */
@Component
public class DomainThrottle {

    private final ConcurrentHashMap<String, Long> nextFreeAt = new ConcurrentHashMap<>();

    /** Reserves the next time slot for this host and sleeps until it arrives. */
    public void awaitTurn(String host, long delayMs) throws InterruptedException {
        long now = System.currentTimeMillis();
        long[] myStart = new long[1];
        nextFreeAt.compute(host, (h, next) -> {
            myStart[0] = (next == null) ? now : Math.max(now, next);
            return myStart[0] + delayMs;
        });
        long wait = myStart[0] - now;
        if (wait > 0) Thread.sleep(wait);
    }
}
