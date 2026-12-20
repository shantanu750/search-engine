package com.shantanu.search.crawler;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.shantanu.search.entity.CrawlJob;
import com.shantanu.search.entity.CrawlSource;
import com.shantanu.search.repository.CrawlJobRepository;
import com.shantanu.search.repository.CrawlQueueRepository;
import com.shantanu.search.repository.CrawlSourceRepository;
import com.shantanu.search.repository.PageLinkRepository;
import com.shantanu.search.repository.PageRepository;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest
class CrawlerWorkerTest {

    @Autowired CrawlerWorker worker;
    @Autowired CrawlSourceRepository sourceRepo;
    @Autowired CrawlJobRepository jobRepo;
    @Autowired CrawlQueueRepository queueRepo;
    @Autowired PageRepository pageRepo;
    @Autowired PageLinkRepository linkRepo;

    @MockitoBean PageFetcher fetcher;
    @MockitoBean RobotsTxtChecker robots;

    @BeforeEach
    void setUp() {
        worker.setDefaultDelayMs(0);
        when(robots.isAllowed(anyString())).thenReturn(true);
        when(robots.crawlDelayMs(anyString())).thenReturn(0L);
    }

    @Test
    void crawlsInDomainRespectsMaxDepthAndSavesPages() throws Exception {
        Map<String, PageFetcher.FetchResult> site = Map.of(
                "https://docs.spring.io/root",
                new PageFetcher.FetchResult(200, "https://docs.spring.io/root", "Root", "Spring Boot root page",
                        null, "en", List.of(
                        "https://docs.spring.io/child1",
                        "https://docs.spring.io/child2",
                        "https://external.example.com/skip")),
                "https://docs.spring.io/child1",
                new PageFetcher.FetchResult(200, "https://docs.spring.io/child1", "Child 1", "Child one content",
                        null, "en", List.of("https://docs.spring.io/too-deep")),
                "https://docs.spring.io/child2",
                new PageFetcher.FetchResult(200, "https://docs.spring.io/child2", "Child 2", "Child two content",
                        null, "en", List.of("https://docs.spring.io/root")),
                "https://docs.spring.io/too-deep",
                new PageFetcher.FetchResult(200, "https://docs.spring.io/too-deep", "Too Deep", "Should not crawl",
                        null, "en", List.of())
        );

        when(fetcher.fetch(anyString())).thenAnswer(inv -> {
            String u = inv.getArgument(0);
            return site.getOrDefault(u, new PageFetcher.FetchResult(404, u, "", "", null, "en", List.of()));
        });

        CrawlSource src = new CrawlSource();
        src.setSeedUrl("https://docs.spring.io/root");
        src.setDomain("docs.spring.io");
        src.setMaxDepth(1);
        src.setActive("Y");
        src = sourceRepo.save(src);

        CrawlJob job = worker.startJob(src.getId(), 10, 4);
        waitUntilFinished(job.getId());

        CrawlJob done = jobRepo.findById(job.getId()).orElseThrow();
        assertEquals("COMPLETED", done.getStatus());
        assertEquals(3L, done.getPagesFetched());
        assertTrue(pageRepo.findByUrlHash(Hashing.sha256Hex("https://docs.spring.io/root")).isPresent());
        assertTrue(pageRepo.findByUrlHash(Hashing.sha256Hex("https://docs.spring.io/child1")).isPresent());
        assertTrue(pageRepo.findByUrlHash(Hashing.sha256Hex("https://docs.spring.io/child2")).isPresent());
        assertTrue(pageRepo.findByUrlHash(Hashing.sha256Hex("https://docs.spring.io/too-deep")).isEmpty());
        assertTrue(pageRepo.findByUrlHash(Hashing.sha256Hex("https://external.example.com/skip")).isEmpty());
    }

    @Test
    void respectsPathPrefixAndSkipsOtherLanguagesAndSections() throws Exception {
        Map<String, PageFetcher.FetchResult> site = Map.of(
                "https://docs.example.com/en/java/index.html",
                new PageFetcher.FetchResult(200, "https://docs.example.com/en/java/index.html", "Java Index",
                        "English Java docs", null, "en", List.of(
                        "https://docs.example.com/en/java/streams.html",
                        "https://docs.example.com/fr/java/index.html",
                        "https://docs.example.com/en/javascript/index.html")),
                "https://docs.example.com/en/java/streams.html",
                new PageFetcher.FetchResult(200, "https://docs.example.com/en/java/streams.html", "Streams",
                        "Java Streams API guide", null, "en", List.of()),
                "https://docs.example.com/fr/java/index.html",
                new PageFetcher.FetchResult(200, "https://docs.example.com/fr/java/index.html", "French",
                        "Should be skipped", null, "fr", List.of()),
                "https://docs.example.com/en/javascript/index.html",
                new PageFetcher.FetchResult(200, "https://docs.example.com/en/javascript/index.html", "JS",
                        "Should be skipped", null, "en", List.of())
        );

        when(fetcher.fetch(anyString())).thenAnswer(inv -> {
            String u = inv.getArgument(0);
            return site.getOrDefault(u, new PageFetcher.FetchResult(404, u, "", "", null, "en", List.of()));
        });

        CrawlSource src = new CrawlSource();
        src.setSeedUrl("https://docs.example.com/en/java/index.html");
        src.setDomain("docs.example.com");
        src.setPathPrefix("/en/java");
        src.setMaxDepth(2);
        src.setActive("Y");
        src = sourceRepo.save(src);

        CrawlJob job = worker.startJob(src.getId(), 10, 2);
        waitUntilFinished(job.getId());

        CrawlJob done = jobRepo.findById(job.getId()).orElseThrow();
        assertEquals("COMPLETED", done.getStatus());
        assertEquals(2L, done.getPagesFetched());
        assertTrue(pageRepo.findByUrlHash(Hashing.sha256Hex("https://docs.example.com/en/java/index.html")).isPresent());
        assertTrue(pageRepo.findByUrlHash(Hashing.sha256Hex("https://docs.example.com/en/java/streams.html")).isPresent());
        assertTrue(pageRepo.findByUrlHash(Hashing.sha256Hex("https://docs.example.com/fr/java/index.html")).isEmpty());
        assertTrue(pageRepo.findByUrlHash(Hashing.sha256Hex("https://docs.example.com/en/javascript/index.html")).isEmpty());
    }

    @Test
    void pathPrefixMatchingHandlesBoundariesCleanly() {
        assertTrue(CrawlerWorker.matchesPathPrefix("https://docs.example.com/anything", null));
        assertTrue(CrawlerWorker.matchesPathPrefix("https://docs.example.com/anything", "  "));
        assertTrue(CrawlerWorker.matchesPathPrefix("https://docs.example.com/en/java", "/en/java"));
        assertTrue(CrawlerWorker.matchesPathPrefix("https://docs.example.com/en/java/api", "/en/java"));
        assertFalse(CrawlerWorker.matchesPathPrefix("https://docs.example.com/en/javascript", "/en/java"));
        assertFalse(CrawlerWorker.matchesPathPrefix("https://docs.example.com/fr/java/api", "/en/java"));
        assertTrue(CrawlerWorker.matchesPathPrefix("https://docs.example.com/en/java/api", "en/java/"));
    }

    private void waitUntilFinished(long jobId) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < deadline) {
            if (!worker.isRunning(jobId)) return;
            Thread.sleep(50);
        }
        fail("Crawl job did not finish in time");
    }
}
