package com.shantanu.search.controller;

import com.shantanu.search.dto.SearchResponse;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class SearchController {

    // Stub. Batch 4 wires this to the SearchEngine (BM25 over the Oracle index).
    @GetMapping("/search")
    public SearchResponse search(@RequestParam String q,
                                 @RequestParam(defaultValue = "0") int page,
                                 @RequestParam(defaultValue = "10") int size) {
        return new SearchResponse(q, List.of(), 0, 0);
    }
}
