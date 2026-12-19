package com.shantanu.search.controller;

import com.shantanu.search.dto.SearchResponse;
import com.shantanu.search.engine.SearchEngine;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class SearchController {

    private final SearchEngine engine;

    public SearchController(SearchEngine engine) {
        this.engine = engine;
    }

    @GetMapping("/search")
    public SearchResponse search(@RequestParam String q,
                                 @RequestParam(defaultValue = "0") int page,
                                 @RequestParam(defaultValue = "10") int size) {
        return engine.search(q, page, size);
    }
}
