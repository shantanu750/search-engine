package com.shantanu.search.controller;

import com.shantanu.search.dto.SearchResponse;
import com.shantanu.search.engine.SearchEngine;
import com.shantanu.search.engine.SuggestService;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class SearchController {

    private final SearchEngine engine;
    private final SuggestService suggestService;

    public SearchController(SearchEngine engine, SuggestService suggestService) {
        this.engine = engine;
        this.suggestService = suggestService;
    }

    @GetMapping("/search")
    public SearchResponse search(@RequestParam String q,
                                 @RequestParam(defaultValue = "0") int page,
                                 @RequestParam(defaultValue = "10") int size,
                                 @RequestParam(required = false) String domain,
                                 @RequestParam(required = false) String lang) {
        return engine.search(q, page, size, domain, lang);
    }

    @GetMapping("/suggest")
    public List<String> suggest(@RequestParam String prefix,
                                @RequestParam(defaultValue = "8") int limit) {
        return suggestService.suggest(prefix, limit);
    }

    @GetMapping("/filters")
    public SuggestService.FilterOptions filters() {
        return suggestService.availableFilters();
    }
}
