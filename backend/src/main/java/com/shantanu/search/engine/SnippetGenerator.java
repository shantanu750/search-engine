package com.shantanu.search.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;

/** Builds a ~200-character preview centered around the densest match of query terms. */
@Component
public class SnippetGenerator {

    private static final int WINDOW = 200;

    public String generate(String content, List<String> queryTerms) {
        if (content == null || content.isBlank()) return "";
        String clean = content.replaceAll("\\s+", " ").trim();
        if (clean.length() <= WINDOW) return clean;

        String lower = clean.toLowerCase(Locale.ROOT);
        List<String> terms = new ArrayList<>();
        if (queryTerms != null) {
            for (String t : queryTerms) {
                if (t != null && t.length() >= 2) {
                    String norm = t.toLowerCase(Locale.ROOT);
                    if (!terms.contains(norm)) terms.add(norm);
                }
            }
        }

        int bestPos = -1;
        int bestScore = -1;

        for (String term : terms) {
            int idx = lower.indexOf(term);
            int checks = 0;
            while (idx >= 0 && checks < 5) {
                int wStart = Math.max(0, idx - WINDOW / 3);
                int wEnd = Math.min(lower.length(), wStart + WINDOW);
                String window = lower.substring(wStart, wEnd);

                int distinctHits = 0;
                int specificity = 0;
                for (String qt : terms) {
                    if (window.contains(qt)) {
                        distinctHits++;
                        specificity += qt.length();
                    }
                }
                int score = distinctHits * 100 + specificity;
                if (score > bestScore || (score == bestScore && (bestPos < 0 || idx < bestPos))) {
                    bestScore = score;
                    bestPos = idx;
                }
                idx = lower.indexOf(term, idx + term.length());
                checks++;
            }
        }

        int start = (bestPos < 0) ? 0 : Math.max(0, bestPos - WINDOW / 3);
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
