package com.shantanu.search.engine;

import com.shantanu.search.dto.ResultItem;
import com.shantanu.search.dto.SearchResponse;
import com.shantanu.search.entity.IndexStats;
import com.shantanu.search.index.TextAnalyzer;
import com.shantanu.search.repository.IndexStatsRepository;
import java.net.URI;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Service;

/** Custom inverted-index SearchEngine backed by Oracle and ranked with Okapi BM25 + PageRank. */
@Primary
@Service
public class OracleIndexEngine implements SearchEngine {

    private static final double PAGERANK_WEIGHT = 0.2;
    private static final int FETCH_SIZE = 2000;
    private static final int ORACLE_IN_CHUNK = 900;

    private final TextAnalyzer analyzer;
    private final Bm25Scorer scorer;
    private final SnippetGenerator snippetGenerator;
    private final IndexStatsRepository statsRepo;
    private final JdbcTemplate jdbc;

    private record TermMeta(long termId, String term, long docFreq) {}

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

        // Resolve positive terms once (term_id + doc_freq)
        List<String> termList = new ArrayList<>(parsed.positiveTerms());
        Map<String, TermMeta> termMap = resolveTermMeta(termList);
        if (termMap.isEmpty()) {
            return new SearchResponse(query, List.of(), 0, elapsedMs(startNs));
        }

        // Phase 1A: if phrases exist, resolve matching page IDs in Oracle first via IOT self-join
        Set<Long> phraseAllowedPages = null;
        if (!parsed.phrases().isEmpty()) {
            for (List<QueryParser.PhraseToken> phrase : parsed.phrases()) {
                Set<Long> matched = findPagesMatchingPhraseInSql(phrase, termMap);
                if (matched.isEmpty()) {
                    return new SearchResponse(query, List.of(), 0, elapsedMs(startNs));
                }
                if (phraseAllowedPages == null) {
                    phraseAllowedPages = matched;
                } else {
                    phraseAllowedPages.retainAll(matched);
                    if (phraseAllowedPages.isEmpty()) {
                        return new SearchResponse(query, List.of(), 0, elapsedMs(startNs));
                    }
                }
            }
        }

        // Phase 1B: score candidate pages using covering index on page + indexed domain filter
        List<TermMeta> resolvedTerms = new ArrayList<>(termMap.values());
        resolvedTerms.sort(Comparator.comparingLong(TermMeta::docFreq));

        String idPlaceholders = String.join(",", Collections.nCopies(resolvedTerms.size(), "?"));
        StringBuilder sql = new StringBuilder(
                "SELECT p.term_id, p.page_id, p.term_freq, p.in_title, pg.doc_length, NVL(pg.pagerank, 0) AS pagerank "
                        + "FROM posting p "
                        + "JOIN page pg ON pg.page_id = p.page_id "
                        + "WHERE pg.is_deleted = 'N' AND p.term_id IN (" + idPlaceholders + ")");

        List<Object> params = new ArrayList<>(resolvedTerms.size() + 2);
        Map<Long, Long> dfByTermId = new HashMap<>(resolvedTerms.size());
        for (TermMeta tm : resolvedTerms) {
            params.add(tm.termId());
            dfByTermId.put(tm.termId(), tm.docFreq());
        }

        String normDomain = normalizeDomain(domain);
        if (normDomain != null) {
            sql.append(" AND pg.domain = ?");
            params.add(normDomain);
        }
        if (lang != null && !lang.isBlank()) {
            sql.append(" AND LOWER(pg.lang) = ?");
            params.add(lang.trim().toLowerCase(Locale.ROOT));
        }

        Map<Long, Double> bm25Scores = new HashMap<>();
        Map<Long, Double> pageRanks = new HashMap<>();
        Set<Long> allowedRef = phraseAllowedPages;

        queryWithFetchSize(sql.toString(), params, rs -> {
            long pageId = rs.getLong("page_id");
            if (allowedRef != null && !allowedRef.contains(pageId)) {
                return;
            }
            long termId = rs.getLong("term_id");
            long tf = rs.getLong("term_freq");
            long df = dfByTermId.getOrDefault(termId, 1L);
            long dl = rs.getLong("doc_length");
            boolean inTitle = "Y".equalsIgnoreCase(rs.getString("in_title"));
            double s = scorer.termScore(tf, dl, avgDl, totalDocs, df, inTitle);
            bm25Scores.merge(pageId, s, Double::sum);
            pageRanks.putIfAbsent(pageId, rs.getDouble("pagerank"));
        });

        // Phase 1C: remove pages containing any -excluded term
        if (!bm25Scores.isEmpty() && !parsed.excludedTerms().isEmpty()) {
            Set<Long> excludedPages = findPagesWithAnyTerm(bm25Scores.keySet(), parsed.excludedTerms());
            bm25Scores.keySet().removeAll(excludedPages);
        }

        long totalHits = bm25Scores.size();
        if (totalHits == 0) {
            return new SearchResponse(query, List.of(), 0, elapsedMs(startNs));
        }

        // Top-K min-heap selection instead of sorting all matching documents
        int fromIndex = safePage * safeSize;
        if (fromIndex >= totalHits) {
            return new SearchResponse(query, List.of(), totalHits, elapsedMs(startNs));
        }
        int needed = Math.min((int) totalHits, fromIndex + safeSize);

        // Min-heap ordered by worst doc first (lowest score, highest pageId)
        Comparator<ScoredDoc> worstFirst = (a, b) -> {
            int cmp = Double.compare(a.score(), b.score());
            return cmp != 0 ? cmp : Long.compare(b.pageId(), a.pageId());
        };
        PriorityQueue<ScoredDoc> topK = new PriorityQueue<>(needed + 1, worstFirst);

        for (Map.Entry<Long, Double> e : bm25Scores.entrySet()) {
            long id = e.getKey();
            double pr = pageRanks.getOrDefault(id, 0.0);
            double blended = e.getValue() * (1.0 + PAGERANK_WEIGHT * Math.log1p(pr * totalDocs));
            ScoredDoc candidate = new ScoredDoc(id, blended);
            if (topK.size() < needed) {
                topK.offer(candidate);
            } else if (worstFirst.compare(candidate, topK.peek()) > 0) {
                topK.poll();
                topK.offer(candidate);
            }
        }

        List<ScoredDoc> topList = new ArrayList<>(topK);
        topList.sort((a, b) -> {
            int cmp = Double.compare(b.score(), a.score());
            return cmp != 0 ? cmp : Long.compare(a.pageId(), b.pageId());
        });
        List<ScoredDoc> slice = topList.subList(fromIndex, Math.min(topList.size(), fromIndex + safeSize));

        // Phase 2: hydrate URL, title, and CLOB content only for the winning page slice
        List<Long> pageIds = slice.stream().map(ScoredDoc::pageId).toList();
        String pageIdPlaceholders = String.join(",", Collections.nCopies(pageIds.size(), "?"));
        String hydrateSql = "SELECT page_id, url, title, content FROM page WHERE page_id IN (" + pageIdPlaceholders + ")";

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

    private Map<String, TermMeta> resolveTermMeta(List<String> terms) {
        if (terms.isEmpty()) return Map.of();
        String placeholders = String.join(",", Collections.nCopies(terms.size(), "?"));
        String sql = "SELECT term_id, term, doc_freq FROM term WHERE term IN (" + placeholders + ")";
        Map<String, TermMeta> result = new HashMap<>(terms.size());
        jdbc.query(sql, rs -> {
            long id = rs.getLong("term_id");
            String term = rs.getString("term");
            long df = rs.getLong("doc_freq");
            result.put(term, new TermMeta(id, term, df));
        }, terms.toArray());
        return result;
    }

    /**
     * Pushes phrase adjacency verification directly into Oracle via self-joins on the
     * posting_position IOT (PK: term_id, page_id, pos), driven by the rarest phrase term.
     */
    private Set<Long> findPagesMatchingPhraseInSql(
            List<QueryParser.PhraseToken> phrase, Map<String, TermMeta> resolvedTerms) {
        if (phrase.isEmpty()) return Set.of();

        // Ensure every token in the phrase exists in termMap
        List<String> missing = new ArrayList<>();
        for (QueryParser.PhraseToken pt : phrase) {
            if (!resolvedTerms.containsKey(pt.term())) {
                missing.add(pt.term());
            }
        }
        Map<String, TermMeta> allTerms = resolvedTerms;
        if (!missing.isEmpty()) {
            allTerms = new HashMap<>(resolvedTerms);
            allTerms.putAll(resolveTermMeta(missing));
        }
        for (QueryParser.PhraseToken pt : phrase) {
            if (!allTerms.containsKey(pt.term())) {
                return Set.of();
            }
        }

        // Pick rarest token as driving anchor
        int anchorIdx = 0;
        long minDf = Long.MAX_VALUE;
        for (int i = 0; i < phrase.size(); i++) {
            long df = allTerms.get(phrase.get(i).term()).docFreq();
            if (df < minDf) {
                minDf = df;
                anchorIdx = i;
            }
        }

        QueryParser.PhraseToken anchor = phrase.get(anchorIdx);
        long anchorTermId = allTerms.get(anchor.term()).termId();

        StringBuilder sql = new StringBuilder("SELECT DISTINCT p0.page_id FROM posting_position p0");
        List<Object> params = new ArrayList<>(phrase.size() * 2);

        int alias = 1;
        for (int i = 0; i < phrase.size(); i++) {
            if (i == anchorIdx) continue;
            QueryParser.PhraseToken other = phrase.get(i);
            long otherTermId = allTerms.get(other.term()).termId();
            int delta = other.relativeOffset() - anchor.relativeOffset();
            sql.append(" JOIN posting_position p").append(alias)
                    .append(" ON p").append(alias).append(".term_id = ?")
                    .append(" AND p").append(alias).append(".page_id = p0.page_id")
                    .append(" AND p").append(alias).append(".pos = p0.pos + ?");
            params.add(otherTermId);
            params.add(delta);
            alias++;
        }
        sql.append(" WHERE p0.term_id = ?");
        params.add(anchorTermId);

        Set<Long> matches = new HashSet<>();
        queryWithFetchSize(sql.toString(), params, rs -> matches.add(rs.getLong("page_id")));
        return matches;
    }

    private Set<Long> findPagesWithAnyTerm(Set<Long> candidateIds, Set<String> terms) {
        Set<Long> found = new HashSet<>();
        List<String> termList = new ArrayList<>(terms);
        Map<String, TermMeta> exTerms = resolveTermMeta(termList);
        if (exTerms.isEmpty()) return found;

        List<Long> exTermIds = exTerms.values().stream().map(TermMeta::termId).toList();
        String termPlaceholders = String.join(",", Collections.nCopies(exTermIds.size(), "?"));

        if (candidateIds.size() <= ORACLE_IN_CHUNK) {
            List<Long> ids = new ArrayList<>(candidateIds);
            String idPlaceholders = String.join(",", Collections.nCopies(ids.size(), "?"));
            String sql = "SELECT DISTINCT page_id FROM posting "
                    + "WHERE term_id IN (" + termPlaceholders + ") "
                    + "AND page_id IN (" + idPlaceholders + ")";
            List<Object> params = new ArrayList<>(exTermIds.size() + ids.size());
            params.addAll(exTermIds);
            params.addAll(ids);
            queryWithFetchSize(sql, params, rs -> found.add(rs.getLong("page_id")));
        } else {
            String sql = "SELECT DISTINCT page_id FROM posting WHERE term_id IN (" + termPlaceholders + ")";
            List<Object> params = new ArrayList<>(exTermIds);
            queryWithFetchSize(sql, params, rs -> {
                long pid = rs.getLong("page_id");
                if (candidateIds.contains(pid)) found.add(pid);
            });
        }
        return found;
    }

    private void queryWithFetchSize(String sql, List<Object> params, RowCallbackHandler handler) {
        jdbc.query(con -> {
            PreparedStatement ps = con.prepareStatement(sql);
            ps.setFetchSize(FETCH_SIZE);
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
            return ps;
        }, handler);
    }

    private static String normalizeDomain(String domain) {
        if (domain == null || domain.isBlank()) return null;
        String d = domain.trim().toLowerCase(Locale.ROOT);
        if (d.contains("://")) {
            try {
                String host = URI.create(d).getHost();
                if (host != null && !host.isBlank()) return host.toLowerCase(Locale.ROOT);
            } catch (Exception ignored) {
            }
        }
        int slash = d.indexOf('/');
        if (slash > 0) d = d.substring(0, slash);
        return d.isBlank() ? null : d;
    }

    private static long elapsedMs(long startNs) {
        return (System.nanoTime() - startNs) / 1_000_000L;
    }
}
