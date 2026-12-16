package com.shantanu.search.engine;

import com.shantanu.search.dto.SearchResponse;

/** Implementations: OracleIndexEngine (Batch 4), LuceneEngine and OracleTextEngine (Batch 8). */
public interface SearchEngine {
    SearchResponse search(String query, int page, int size);
}
