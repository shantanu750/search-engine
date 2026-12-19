package com.shantanu.search.engine;

import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;

/** Builds a ~200-character preview centered around the first matching query term. */
@Component
public class SnippetGenerator {

    private static final int WINDOW = 200;

    public String generate(String content, List<String> queryTerms) {
        if (content == null || content.isBlank()) return "";
        String clean = content.replaceAll("\\s+", " ").trim();
        if (clean.length() <= WINDOW) return clean;

        String lower = clean.toLowerCase(Locale.ROOT);
        int hit = -1;
        if (queryTerms != null) {
            for (String term : queryTerms) {
                if (term == null || term.isBlank()) continue;
                int idx = lower.indexOf(term.toLowerCase(Locale.ROOT));
                if (idx >= 0 && (hit < 0 || idx < hit)) {
                    hit = idx;
                }
            }
        }

        int start = (hit < 0) ? 0 : Math.max(0, hit - WINDOW / 3);
        int end = Math.min(clean.length(), start + WINDOW);

        if (start > 0) {
            int nextSpace = clean.indexOf(' ', start);
            if (nextSpace > 0 && nextSpace < start + 25) start = nextSpace + 1;
        }
        if (end < clean.length()) {
            int prevSpace = clean.lastIndexOf(' ', end);
            if (prevSpace > start + WINDOW / 2) end = prevSpace;
        }

        StringBuilder sb = new StringBuilder();
        if (start > 0) sb.append("...");
        sb.append(clean, start, end);
        if (end < clean.length()) sb.append("...");
        return sb.toString();
    }
}
