package com.shantanu.search.controller;

import com.shantanu.search.engine.PageRankService;
import com.shantanu.search.engine.SearchCacheService;
import com.shantanu.search.entity.IndexStats;
import com.shantanu.search.index.InvertedIndexer;
import com.shantanu.search.repository.IndexStatsRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/index")
public class IndexController {

    private final InvertedIndexer indexer;
    private final IndexStatsRepository statsRepo;
    private final PageRankService pageRankService;
    private final SearchCacheService cache;

    public IndexController(
            InvertedIndexer indexer,
            IndexStatsRepository statsRepo,
            PageRankService pageRankService,
            SearchCacheService cache) {
        this.indexer = indexer;
        this.statsRepo = statsRepo;
        this.pageRankService = pageRankService;
        this.cache = cache;
    }

    @PostMapping("/rebuild")
    public InvertedIndexer.IndexResult rebuild() {
        InvertedIndexer.IndexResult res = indexer.indexAllPages();
        cache.evictAll();
        return res;
    }

    @PostMapping("/incremental")
    public InvertedIndexer.IncrementalResult incremental(
            @RequestParam(defaultValue = "250") int batchSize,
            @RequestParam(defaultValue = "0") long afterPageId) {
        return indexer.indexUnindexedBatch(batchSize, afterPageId);
    }

    @PostMapping("/refresh-stats")
    public IndexStats refreshStats() {
        IndexStats stats = indexer.refreshStats();
        cache.evictAll();
        return stats;
    }

    @PostMapping("/pagerank")
    public PageRankService.PageRankResult recomputePageRank() {
        PageRankService.PageRankResult res = pageRankService.recompute();
        cache.evictAll();
        return res;
    }

    @GetMapping("/stats")
    public ResponseEntity<IndexStats> stats() {
        return statsRepo.findById(1L)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }
}
