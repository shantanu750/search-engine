package com.shantanu.search.engine;

import com.shantanu.search.dto.ResultItem;
import com.shantanu.search.dto.SearchResponse;
import com.shantanu.search.entity.IndexStats;
import com.shantanu.search.index.TextAnalyzer;
import com.shantanu.search.repository.IndexStatsRepository;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Custom inverted-index SearchEngine backed by Oracle and ranked with Okapi BM25 + PageRank. */
@Primary
@Service
public class OracleIndexEngine implements SearchEngine {

    private static final double PAGERANK_WEIGHT = 0.2;
    private static final int ORACLE_IN_CHUNK = 900;

    private final TextAnalyzer analyzer;
    private final Bm25Scorer scorer;
    private final SnippetGenerator snippetGenerator;
    private final IndexStatsRepository statsRepo;
    private final JdbcTemplate jdbc;

    private record ScoredDoc(long pageId, double score) {}

    private record PageContent(long pageId, String url, String title, String content) {}

    public OracleIndexEngine(
            TextAnalyzer analyzer,
            Bm25Scorer scorer,
            SnippetGenerator snippetGenerator,
            IndexStatsRepository statsRepo,
            JdbcTemplate jdbc) {
        this.analyzer = analyzer;
        this.scorer = scorer;
        this.snippetGenerator = snippetGenerator;
        this.statsRepo = statsRepo;
        this.jdbc = jdbc;
    }

    @Override
    public SearchResponse search(String query, int page, int size) {
        return search(query, page, size, null, null);
    }

    @Override
    public SearchResponse search(String query, int page, int size, String domain, String lang) {
        long startNs = System.nanoTime();
        int safePage = Math.max(0, page);
        int safeSize = Math.min(50, Math.max(1, size));

        if (query == null || query.isBlank()) {
            return new SearchResponse("", List.of(), 0, elapsedMs(startNs));
        }

        QueryParser.ParsedQuery parsed = QueryParser.parse(query, analyzer);
        if (parsed.positiveTerms().isEmpty()) {
            return new SearchResponse(query, List.of(), 0, elapsedMs(startNs));
        }

        IndexStats stats = statsRepo.findById(1L).orElse(null);
        long totalDocs = (stats != null && stats.getTotalDocs() != null) ? stats.getTotalDocs() : 0L;
        double avgDl = (stats != null && stats.getAvgDocLength() != null) ? stats.getAvgDocLength() : 1.0;
        if (totalDocs <= 0) {
            return new SearchResponse(query, List.of(), 0, elapsedMs(startNs));
        }

        // Phase 1: score candidate pages without reading CLOB content
        List<String> termList = new ArrayList<>(parsed.positiveTerms());
        String placeholders = String.join(",", Collections.nCopies(termList.size(), "?"));
        StringBuilder sql = new StringBuilder(
                "SELECT t.doc_freq, p.page_id, p.term_freq, p.in_title, pg.doc_length, NVL(pg.pagerank, 0) AS pagerank "
                        + "FROM term t "
                        + "JOIN posting p ON p.term_id = t.term_id "
                        + "JOIN page pg ON pg.page_id = p.page_id "
                        + "WHERE pg.is_deleted = 'N' AND t.term IN (" + placeholders + ")");

        List<Object> params = new ArrayList<>(termList);
        if (domain != null && !domain.isBlank()) {
            sql.append(" AND LOWER(pg.url) LIKE ?");
            params.add("%://" + domain.trim().toLowerCase(Locale.ROOT) + "%");
        }
        if (lang != null && !lang.isBlank()) {
            sql.append(" AND LOWER(pg.lang) = ?");
            params.add(lang.trim().toLowerCase(Locale.ROOT));
        }

        Map<Long, Double> bm25Scores = new HashMap<>();
        Map<Long, Double> pageRanks = new HashMap<>();
        jdbc.query(sql.toString(), rs -> {
            long pageId = rs.getLong("page_id");
            long tf = rs.getLong("term_freq");
            long df = rs.getLong("doc_freq");
            long dl = rs.getLong("doc_length");
            boolean inTitle = "Y".equalsIgnoreCase(rs.getString("in_title"));
            double s = scorer.termScore(tf, dl, avgDl, totalDocs, df, inTitle);
            bm25Scores.merge(pageId, s, Double::sum);
            pageRanks.putIfAbsent(pageId, rs.getDouble("pagerank"));
        }, params.toArray());

        // Phase 1B: remove pages containing any -excluded term
        if (!bm25Scores.isEmpty() && !parsed.excludedTerms().isEmpty()) {
            Set<Long> excludedPages = findPagesWithAnyTerm(bm25Scores.keySet(), parsed.excludedTerms());
            bm25Scores.keySet().removeAll(excludedPages);
        }

        // Phase 1C: verify exact phrase adjacency using posting_position
        if (!bm25Scores.isEmpty() && !parsed.phrases().isEmpty()) {
            for (List<QueryParser.PhraseToken> phrase : parsed.phrases()) {
                Set<Long> matchingPages = findPagesMatchingPhrase(bm25Scores.keySet(), phrase);
                bm25Scores.keySet().retainAll(matchingPages);
                if (bm25Scores.isEmpty()) break;
            }
        }

        long totalHits = bm25Scores.size();
        if (totalHits == 0) {
            return new SearchResponse(query, List.of(), 0, elapsedMs(startNs));
        }

        List<ScoredDoc> ranked = new ArrayList<>(bm25Scores.size());
        bm25Scores.forEach((id, bm25) -> {
            double pr = pageRanks.getOrDefault(id, 0.0);
            double blended = bm25 * (1.0 + PAGERANK_WEIGHT * Math.log1p(pr * totalDocs));
            ranked.add(new ScoredDoc(id, blended));
        });
        ranked.sort((a, b) -> {
            int cmp = Double.compare(b.score(), a.score());
            return cmp != 0 ? cmp : Long.compare(a.pageId(), b.pageId());
        });

        int fromIndex = safePage * safeSize;
        if (fromIndex >= ranked.size()) {
            return new SearchResponse(query, List.of(), totalHits, elapsedMs(startNs));
        }
        int toIndex = Math.min(ranked.size(), fromIndex + safeSize);
        List<ScoredDoc> slice = ranked.subList(fromIndex, toIndex);

        // Phase 2: hydrate URL, title, and CLOB content only for the winning page slice
        List<Long> pageIds = slice.stream().map(ScoredDoc::pageId).toList();
        String idPlaceholders = String.join(",", Collections.nCopies(pageIds.size(), "?"));
        String hydrateSql = "SELECT page_id, url, title, content FROM page WHERE page_id IN (" + idPlaceholders + ")";

        Map<Long, PageContent> pages = new HashMap<>(pageIds.size());
        jdbc.query(hydrateSql, rs -> {
            long id = rs.getLong("page_id");
            pages.put(id, new PageContent(
                    id,
                    rs.getString("url"),
                    rs.getString("title"),
                    rs.getString("content")));
        }, pageIds.toArray());

        List<String> snippetTerms = new ArrayList<>(parsed.highlightTerms());
        snippetTerms.addAll(termList);

        List<ResultItem> items = new ArrayList<>(slice.size());
        for (ScoredDoc doc : slice) {
            PageContent pc = pages.get(doc.pageId());
            if (pc == null) continue;
            String snippet = snippetGenerator.generate(pc.content(), snippetTerms);
            double roundedScore = Math.round(doc.score() * 10_000.0) / 10_000.0;
            items.add(new ResultItem(pc.pageId(), pc.url(), pc.title(), snippet, roundedScore));
        }

        return new SearchResponse(query, items, totalHits, elapsedMs(startNs));
    }

    private Set<Long> findPagesWithAnyTerm(Set<Long> candidateIds, Set<String> terms) {
        Set<Long> found = new HashSet<>();
        List<Long> allIds = new ArrayList<>(candidateIds);
        List<String> termList = new ArrayList<>(terms);
        String termPlaceholders = String.join(",", Collections.nCopies(termList.size(), "?"));

        for (int i = 0; i < allIds.size(); i += ORACLE_IN_CHUNK) {
            List<Long> chunk = allIds.subList(i, Math.min(i + ORACLE_IN_CHUNK, allIds.size()));
            String idPlaceholders = String.join(",", Collections.nCopies(chunk.size(), "?"));
            String sql = "SELECT DISTINCT p.page_id FROM term t "
                    + "JOIN posting p ON p.term_id = t.term_id "
                    + "WHERE t.term IN (" + termPlaceholders + ") "
                    + "AND p.page_id IN (" + idPlaceholders + ")";
            List<Object> params = new ArrayList<>(termList.size() + chunk.size());
            params.addAll(termList);
            params.addAll(chunk);
            jdbc.query(sql, rs -> {
                found.add(rs.getLong("page_id"));
            }, params.toArray());
        }
        return found;
    }

    private Set<Long> findPagesMatchingPhrase(
            Set<Long> candidateIds, List<QueryParser.PhraseToken> phrase) {
        Set<String> uniqueTerms = new LinkedHashSet<>();
        for (QueryParser.PhraseToken pt : phrase) uniqueTerms.add(pt.term());
        List<String> termList = new ArrayList<>(uniqueTerms);
        String termPlaceholders = String.join(",", Collections.nCopies(termList.size(), "?"));

        Map<Long, Map<String, Set<Long>>> pageTermPositions = new HashMap<>();
        List<Long> allIds = new ArrayList<>(candidateIds);

        for (int i = 0; i < allIds.size(); i += ORACLE_IN_CHUNK) {
            List<Long> chunk = allIds.subList(i, Math.min(i + ORACLE_IN_CHUNK, allIds.size()));
            String idPlaceholders = String.join(",", Collections.nCopies(chunk.size(), "?"));
            String sql = "SELECT t.term, pp.page_id, pp.pos FROM term t "
                    + "JOIN posting_position pp ON pp.term_id = t.term_id "
                    + "WHERE t.term IN (" + termPlaceholders + ") "
                    + "AND pp.page_id IN (" + idPlaceholders + ")";
            List<Object> params = new ArrayList<>(termList.size() + chunk.size());
            params.addAll(termList);
            params.addAll(chunk);
            jdbc.query(sql, rs -> {
                String term = rs.getString("term");
                long pageId = rs.getLong("page_id");
                long pos = rs.getLong("pos");
                pageTermPositions
                        .computeIfAbsent(pageId, k -> new HashMap<>())
                        .computeIfAbsent(term, k -> new HashSet<>())
                        .add(pos);
            }, params.toArray());
        }

        Set<Long> matches = new HashSet<>();
        QueryParser.PhraseToken first = phrase.get(0);
        for (Map.Entry<Long, Map<String, Set<Long>>> entry : pageTermPositions.entrySet()) {
            Map<String, Set<Long>> byTerm = entry.getValue();
            Set<Long> firstPositions = byTerm.get(first.term());
            if (firstPositions == null || firstPositions.isEmpty()) continue;

            for (long basePos : firstPositions) {
                boolean allMatch = true;
                for (int k = 1; k < phrase.size(); k++) {
                    QueryParser.PhraseToken pt = phrase.get(k);
                    Set<Long> positions = byTerm.get(pt.term());
                    if (positions == null || !positions.contains(basePos + pt.relativeOffset())) {
                        allMatch = false;
                        break;
                    }
                }
                if (allMatch) {
                    matches.add(entry.getKey());
                    break;
                }
            }
        }
        return matches;
    }

    private static long elapsedMs(long startNs) {
        return (System.nanoTime() - startNs) / 1_000_000L;
    }
}
