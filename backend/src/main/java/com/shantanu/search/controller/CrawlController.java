package com.shantanu.search.controller;

import com.shantanu.search.crawler.CrawlerWorker;
import com.shantanu.search.entity.CrawlJob;
import com.shantanu.search.entity.CrawlSource;
import com.shantanu.search.repository.CrawlJobRepository;
import com.shantanu.search.repository.CrawlSourceRepository;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/crawl")
public class CrawlController {

    private final CrawlSourceRepository sourceRepo;
    private final CrawlJobRepository jobRepo;
    private final CrawlerWorker worker;

    public CrawlController(
            CrawlSourceRepository sourceRepo,
            CrawlJobRepository jobRepo,
            CrawlerWorker worker) {
        this.sourceRepo = sourceRepo;
        this.jobRepo = jobRepo;
        this.worker = worker;
    }

    public record CreateSourceRequest(String seedUrl, String domain, Integer maxDepth, String pathPrefix) {}

    public record StartCrawlRequest(Long sourceId, Integer maxPages, Integer threads) {}

    @PostMapping("/sources")
    public CrawlSource createSource(@RequestBody CreateSourceRequest req) {
        CrawlSource s = new CrawlSource();
        s.setSeedUrl(req.seedUrl());
        String domain = (req.domain() != null && !req.domain().isBlank())
                ? req.domain()
                : URI.create(req.seedUrl()).getHost();
        s.setDomain(domain);
        s.setMaxDepth(req.maxDepth() == null ? 3 : req.maxDepth());
        if (req.pathPrefix() != null && !req.pathPrefix().isBlank()) {
            String prefix = req.pathPrefix().trim();
            s.setPathPrefix(prefix.startsWith("/") ? prefix : "/" + prefix);
        }
        s.setActive("Y");
        return sourceRepo.save(s);
    }

    @GetMapping("/sources")
    public List<CrawlSource> listSources() {
        return sourceRepo.findAll();
    }

    @PostMapping("/jobs/start")
    public CrawlJob startCrawl(@RequestBody StartCrawlRequest req) {
        int maxPages = req.maxPages() == null ? 1000 : req.maxPages();
        int threads = req.threads() == null ? 4 : req.threads();
        return worker.startJob(req.sourceId(), maxPages, threads);
    }

    @PostMapping("/jobs/{jobId}/stop")
    public CrawlJob stopCrawl(@PathVariable long jobId) {
        return worker.stopJob(jobId);
    }

    @PostMapping("/jobs/{jobId}/resume")
    public CrawlJob resumeCrawl(
            @PathVariable long jobId,
            @RequestParam(defaultValue = "1000") int maxPages,
            @RequestParam(defaultValue = "4") int threads) {
        return worker.resumeJob(jobId, maxPages, threads);
    }

    @GetMapping("/jobs/{jobId}")
    public ResponseEntity<CrawlJob> getJob(@PathVariable long jobId) {
        return jobRepo.findById(jobId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }
}
