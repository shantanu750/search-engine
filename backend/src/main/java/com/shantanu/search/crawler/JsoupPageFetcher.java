package com.shantanu.search.crawler;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;

@Component
public class JsoupPageFetcher implements PageFetcher {

    private static final int TIMEOUT_MS = 10_000;
    private static final int MAX_BODY_BYTES = 2 * 1024 * 1024; // 2 MB cap per page

    @Override
    public FetchResult fetch(String url) throws IOException {
        Connection.Response res = Jsoup.connect(url)
                .userAgent(RobotsTxtChecker.USER_AGENT)
                .timeout(TIMEOUT_MS)
                .maxBodySize(MAX_BODY_BYTES)
                .followRedirects(true)
                .ignoreHttpErrors(true)
                .ignoreContentType(true)
                .execute();

        int status = res.statusCode();
        String contentType = res.contentType();
        if (status != 200 || contentType == null || !contentType.toLowerCase().contains("text/html")) {
            return new FetchResult(status, res.url().toString(), "", "", null, "en", List.of());
        }

        Document doc = res.parse();
        String title = truncate(doc.title(), 500);
        String text = doc.body() != null ? doc.body().text() : "";

        Element canonicalEl = doc.selectFirst("link[rel=canonical]");
        String canonical = (canonicalEl != null && !canonicalEl.absUrl("href").isBlank())
                ? truncate(canonicalEl.absUrl("href"), 2000)
                : null;

        Element htmlEl = doc.selectFirst("html");
        String lang = (htmlEl != null && !htmlEl.attr("lang").isBlank())
                ? truncate(htmlEl.attr("lang"), 10)
                : "en";

        List<String> links = new ArrayList<>();
        for (Element a : doc.select("a[href]")) {
            String abs = a.absUrl("href");
            if (!abs.isBlank()) links.add(abs);
        }

        return new FetchResult(status, res.url().toString(), title, text, canonical, lang, links);
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max);
    }
}
