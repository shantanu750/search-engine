package com.shantanu.search.crawler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.shantanu.search.entity.CrawlJob;
import com.shantanu.search.entity.CrawlQueue;
import com.shantanu.search.repository.CrawlJobRepository;
import com.shantanu.search.repository.CrawlQueueRepository;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class UrlFrontierTest {

    @Autowired UrlFrontier frontier;
    @Autowired CrawlQueueRepository queue;
    @Autowired CrawlJobRepository jobs;

    long jobId;

    @BeforeEach
    void createJob() {
        CrawlJob job = new CrawlJob();
        job.setStatus("QUEUED");
        jobId = jobs.save(job).getId();
    }

    @AfterEach
    void cleanUp() {
        queue.deleteByJobId(jobId);
        jobs.deleteById(jobId);
    }

    @Test
    void duplicateUrlsAreIgnored() {
        assertTrue(frontier.offer(jobId, "https://Docs.Spring.io/a#x", 0));
        assertFalse(frontier.offer(jobId, "https://docs.spring.io:443/a", 1)); // same page after normalizing
        assertFalse(frontier.offer(jobId, "mailto:someone@x.com", 0));
    }

    @Test
    void manyThreadsNeverClaimTheSameRow() throws Exception {
        int total = 60;
        for (int i = 0; i < total; i++) frontier.offer(jobId, "https://a.com/page" + i, 0);

        List<Long> claimed = Collections.synchronizedList(new ArrayList<>());
        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Future<?>> futures = new ArrayList<>();
        for (int t = 0; t < 8; t++) {
            futures.add(pool.submit(() -> {
                Optional<CrawlQueue> row;
                while ((row = frontier.claimNext(jobId)).isPresent()) claimed.add(row.get().getId());
            }));
        }
        for (Future<?> f : futures) f.get();
        pool.shutdown();

        Optional<CrawlQueue> rest;
        while ((rest = frontier.claimNext(jobId)).isPresent()) claimed.add(rest.get().getId()); // leftovers, if any

        assertEquals(total, claimed.size());
        assertEquals(total, new HashSet<>(claimed).size()); // no row handed out twice
    }

    @Test
    void failedRowRetriesThenGivesUp() {
        frontier.offer(jobId, "https://a.com/x", 0);
        long id = frontier.claimNext(jobId).orElseThrow().getId();

        frontier.markFailed(id);
        assertEquals("PENDING", queue.findById(id).orElseThrow().getStatus());
        frontier.markFailed(id);
        assertEquals("PENDING", queue.findById(id).orElseThrow().getStatus());
        frontier.markFailed(id);
        assertEquals("FAILED", queue.findById(id).orElseThrow().getStatus());
    }

    @Test
    void recoverStuckPutsRowsBackAndDoneRowsStayDone() {
        frontier.offer(jobId, "https://a.com/1", 0);
        frontier.offer(jobId, "https://a.com/2", 0);
        long first = frontier.claimNext(jobId).orElseThrow().getId();
        long second = frontier.claimNext(jobId).orElseThrow().getId();
        frontier.markDone(first);

        frontier.recoverStuck(jobId);

        assertEquals("DONE", queue.findById(first).orElseThrow().getStatus());
        assertEquals("PENDING", queue.findById(second).orElseThrow().getStatus());
    }
}
