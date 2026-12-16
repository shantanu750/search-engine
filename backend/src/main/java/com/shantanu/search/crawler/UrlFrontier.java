package com.shantanu.search.crawler;

import com.shantanu.search.entity.CrawlQueue;
import com.shantanu.search.repository.CrawlQueueRepository;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

/** The crawl queue, stored in crawl_queue so a crawl can stop and resume. Safe for many threads. */
@Component
public class UrlFrontier {

    private static final int MAX_CLAIM_ATTEMPTS = 20;

    private final CrawlQueueRepository queue;

    public UrlFrontier(CrawlQueueRepository queue) {
        this.queue = queue;
    }

    /** Adds a URL unless this job has already seen it. True only if it was newly added. */
    public boolean offer(long jobId, String url, int depth) {
        Optional<String> normalized = UrlNormalizer.normalize(null, url);
        if (normalized.isEmpty()) return false;
        String hash = Hashing.sha256Hex(normalized.get());
        if (queue.existsByJobIdAndUrlHash(jobId, hash)) return false;

        CrawlQueue row = new CrawlQueue();
        row.setJobId(jobId);
        row.setUrl(normalized.get());
        row.setUrlHash(hash);
        row.setDepth(depth);
        row.setStatus("PENDING");
        row.setRetryCount(0);
        try {
            queue.saveAndFlush(row);
            return true;
        } catch (DataIntegrityViolationException e) {
            return false; // another thread inserted it first; uq_queue (job_id, url_hash) protects us
        }
    }

    /**
     * Takes one PENDING row and marks it IN_PROGRESS. Two threads can pick the same candidate,
     * but the atomic UPDATE ... WHERE status = 'PENDING' succeeds for only one of them.
     * Empty means nothing PENDING right now (rows may still be IN_PROGRESS elsewhere).
     */
    public Optional<CrawlQueue> claimNext(long jobId) {
        for (int attempt = 0; attempt < MAX_CLAIM_ATTEMPTS; attempt++) {
            Optional<CrawlQueue> candidate =
                    queue.findFirstByJobIdAndStatusOrderByDepthAscIdAsc(jobId, "PENDING");
            if (candidate.isEmpty()) return Optional.empty();
            CrawlQueue row = candidate.get();
            if (queue.claim(row.getId()) == 1) {
                row.setStatus("IN_PROGRESS");
                return Optional.of(row);
            }
            // lost the race for this row: try the next one
        }
        return Optional.empty();
    }

    public void markDone(long queueId) {
        queue.markDone(queueId);
    }

    /** Adds 1 to retry_count; back to PENDING if under 3 attempts, otherwise FAILED. */
    public void markFailed(long queueId) {
        queue.markFailed(queueId);
    }

    /** After a crash or restart: IN_PROGRESS rows go back to PENDING so the crawl resumes. */
    public void recoverStuck(long jobId) {
        queue.recoverStuck(jobId);
    }
}
