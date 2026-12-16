package com.shantanu.search.crawler;

import com.shantanu.search.entity.CrawlQueue;
import com.shantanu.search.repository.CrawlQueueRepository;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * YOUR PIECE. The queue of URLs waiting to be crawled, stored in the crawl_queue table
 * so a crawl can stop and resume. Many crawler threads will call this at the same time.
 */
@Component
public class UrlFrontier {

    private final CrawlQueueRepository queue;

    public UrlFrontier(CrawlQueueRepository queue) {
        this.queue = queue;
    }

    /**
     * Add a URL to the queue unless this job has seen it before.
     * Hints: normalize it, hash it with Hashing.sha256Hex, and rely on the unique
     * constraint (job_id, url_hash) or an exists-check. Return true only if newly added.
     */
    public boolean offer(long jobId, String url, int depth) {
        throw new UnsupportedOperationException("TODO");
    }

    /**
     * Take one PENDING row and mark it IN_PROGRESS. Two threads must never get the same row.
     * Hint: Oracle supports SELECT ... FETCH FIRST 1 ROW ONLY FOR UPDATE SKIP LOCKED,
     * inside a transaction (look up @Transactional and native queries in Spring Data).
     */
    public Optional<CrawlQueue> claimNext(long jobId) {
        throw new UnsupportedOperationException("TODO");
    }

    /** Mark the row DONE. */
    public void markDone(long queueId) {
        throw new UnsupportedOperationException("TODO");
    }

    /** Add 1 to retry_count; back to PENDING if retry_count < 3, otherwise FAILED. */
    public void markFailed(long queueId) {
        throw new UnsupportedOperationException("TODO");
    }

    /** After a crash or restart: move IN_PROGRESS rows back to PENDING so the crawl can resume. */
    public void recoverStuck(long jobId) {
        throw new UnsupportedOperationException("TODO");
    }
}
