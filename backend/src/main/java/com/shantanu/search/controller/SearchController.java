package com.shantanu.search.controller;

import com.shantanu.search.dto.SearchResponse;
import com.shantanu.search.engine.SearchCacheService;
import com.shantanu.search.engine.SearchEngine;
import com.shantanu.search.engine.SuggestService;
import java.util.List;
import java.util.Optional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class SearchController {

    private final SearchEngine engine;
    private final SuggestService suggestService;
    private final SearchCacheService cache;

    public SearchController(
            SearchEngine engine,
            SuggestService suggestService,
            SearchCacheService cache) {
        this.engine = engine;
        this.suggestService = suggestService;
        this.cache = cache;
    }

    @GetMapping("/search")
    public SearchResponse search(@RequestParam String q,
                                 @RequestParam(defaultValue = "0") int page,
                                 @RequestParam(defaultValue = "10") int size,
                                 @RequestParam(required = false) String domain,
                                 @RequestParam(required = false) String lang) {
        String key = cache.keyFor(q, page, size, domain, lang);
        Optional<SearchResponse> cached = cache.get(key);
        if (cached.isPresent()) {
            SearchResponse hit = cached.get();
            return new SearchResponse(hit.query(), hit.results(), hit.total(), 1L);
        }
        SearchResponse fresh = engine.search(q, page, size, domain, lang);
        cache.put(key, fresh);
        return fresh;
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
