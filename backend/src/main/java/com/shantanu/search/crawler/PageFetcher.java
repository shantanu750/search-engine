package com.shantanu.search.crawler;

import java.io.IOException;
import java.util.List;

/** Abstraction over HTTP + HTML parsing so CrawlerWorker is testable without live network calls. */
public interface PageFetcher {

    record FetchResult(
            int statusCode,
            String finalUrl,
            String title,
            String text,
            String canonicalUrl,
            String lang,
            List<String> links
    ) {}

    FetchResult fetch(String url) throws IOException;
}
