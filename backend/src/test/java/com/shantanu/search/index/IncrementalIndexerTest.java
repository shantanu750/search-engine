package com.shantanu.search.index;

import static org.junit.jupiter.api.Assertions.*;

import com.shantanu.search.crawler.Hashing;
import com.shantanu.search.entity.Page;
import com.shantanu.search.repository.PageRepository;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
class IncrementalIndexerTest {

    @Autowired InvertedIndexer indexer;
    @Autowired PageRepository pageRepo;
    @Autowired JdbcTemplate jdbc;

    private final List<Long> createdIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (Long id : createdIds) {
            jdbc.update("DELETE FROM posting_position WHERE page_id = ?", id);
            jdbc.update("DELETE FROM posting WHERE page_id = ?", id);
            pageRepo.deleteById(id);
        }
        createdIds.clear();
    }

    @Test
    void indexesOnlyUnindexedPagesAndSkipsAlreadyIndexed() {
        long p1 = savePage("inc-1", "Spring Boot Incremental Indexing Guide");
        long p2 = savePage("inc-2", "Oracle Database Batch Transactions");

        indexer.indexPage(pageRepo.findById(p1).orElseThrow());

        InvertedIndexer.IncrementalResult res = indexer.indexUnindexedBatch(50, p1 - 1);
        assertTrue(res.pagesIndexed() >= 1);
        assertEquals(0L, res.remainingUnindexed());

        Integer p2Postings = jdbc.queryForObject(
                "SELECT COUNT(*) FROM posting WHERE page_id = ?", Integer.class, p2);
        assertNotNull(p2Postings);
        assertTrue(p2Postings > 0);

        InvertedIndexer.IncrementalResult res2 = indexer.indexUnindexedBatch(50, p1 - 1);
        assertEquals(0, res2.pagesIndexed());
    }

    @Test
    void concurrentIncrementalCallsDoNotCollideOnSamePage() throws Exception {
        long p1 = savePage("conc-1", "Concurrent Oracle inverted index lock verification");
        long p2 = savePage("conc-2", "Concurrent batch safety with ReentrantLock");

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<InvertedIndexer.IncrementalResult> f1 =
                    pool.submit(() -> indexer.indexUnindexedBatch(50, p1 - 1));
            Future<InvertedIndexer.IncrementalResult> f2 =
                    pool.submit(() -> indexer.indexUnindexedBatch(50, p1 - 1));
            int totalIndexed = f1.get().pagesIndexed() + f2.get().pagesIndexed();
            assertEquals(2, totalIndexed);
        } finally {
            pool.shutdownNow();
        }
    }

    private long savePage(String slug, String content) {
        Page p = new Page();
        String url = "https://inc.test.local/" + slug + "/" + System.nanoTime();
        p.setUrl(url);
        p.setUrlHash(Hashing.sha256Hex(url));
        p.setContentHash(Hashing.sha256Hex(content + System.nanoTime()));
        p.setTitle(slug);
        p.setContent(content);
        p.setLang("en");
        p.setHttpStatus(200);
        p.setIsDeleted("N");
        p.setFetchedAt(LocalDateTime.now());
        p = pageRepo.save(p);
        createdIds.add(p.getId());
        return p.getId();
    }
}
