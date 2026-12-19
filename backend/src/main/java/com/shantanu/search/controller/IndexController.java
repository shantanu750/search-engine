package com.shantanu.search.controller;

import com.shantanu.search.entity.IndexStats;
import com.shantanu.search.index.InvertedIndexer;
import com.shantanu.search.repository.IndexStatsRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/index")
public class IndexController {

    private final InvertedIndexer indexer;
    private final IndexStatsRepository statsRepo;

    public IndexController(InvertedIndexer indexer, IndexStatsRepository statsRepo) {
        this.indexer = indexer;
        this.statsRepo = statsRepo;
    }

    @PostMapping("/rebuild")
    public InvertedIndexer.IndexResult rebuild() {
        return indexer.indexAllPages();
    }

    @GetMapping("/stats")
    public ResponseEntity<IndexStats> stats() {
        return statsRepo.findById(1L)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }
}
