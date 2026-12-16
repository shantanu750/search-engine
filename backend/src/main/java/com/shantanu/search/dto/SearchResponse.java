package com.shantanu.search.dto;

import java.util.List;

public record SearchResponse(String query, List<ResultItem> results, long total, long latencyMs) {}
