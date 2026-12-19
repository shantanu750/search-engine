package com.shantanu.search.engine;

import java.util.List;
import java.util.Locale;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Prefix autocomplete from the Oracle term table and available search filter values. */
@Service
public class SuggestService {

    public record FilterOptions(List<String> domains, List<String> languages) {}

    private final JdbcTemplate jdbc;

    public SuggestService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<String> suggest(String queryPrefix, int limit) {
        if (queryPrefix == null || queryPrefix.isBlank()) return List.of();
        int safeLimit = Math.min(20, Math.max(1, limit));

        String trimmed = queryPrefix.trim();
        int lastSpace = trimmed.lastIndexOf(' ');
        String head = lastSpace >= 0 ? trimmed.substring(0, lastSpace + 1) : "";
        String tail = (lastSpace >= 0 ? trimmed.substring(lastSpace + 1) : trimmed)
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]", "");
        if (tail.length() < 2) return List.of();

        String sql = "SELECT term FROM term WHERE term LIKE ? "
                + "ORDER BY doc_freq DESC, term ASC FETCH FIRST ? ROWS ONLY";
        List<String> terms = jdbc.queryForList(sql, String.class, tail + "%", safeLimit);
        if (head.isEmpty()) return terms;
        return terms.stream().map(t -> head + t).toList();
    }

    public FilterOptions availableFilters() {
        List<String> domains = jdbc.queryForList(
                "SELECT DISTINCT domain FROM crawl_source WHERE domain IS NOT NULL ORDER BY domain",
                String.class);
        List<String> languages = jdbc.queryForList(
                "SELECT DISTINCT LOWER(lang) FROM page WHERE is_deleted = 'N' AND lang IS NOT NULL ORDER BY LOWER(lang)",
                String.class);
        return new FilterOptions(domains, languages);
    }
}
