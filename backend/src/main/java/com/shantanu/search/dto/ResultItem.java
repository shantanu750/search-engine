package com.shantanu.search.dto;

public record ResultItem(long pageId, String url, String title, String snippet, double score) {}
