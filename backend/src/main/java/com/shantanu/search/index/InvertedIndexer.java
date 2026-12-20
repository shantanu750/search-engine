package com.shantanu.search.index;

import com.shantanu.search.entity.IndexStats;
import com.shantanu.search.entity.Page;
import com.shantanu.search.repository.IndexStatsRepository;
import com.shantanu.search.repository.PageRepository;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Builds and updates the Oracle inverted index using JDBC batching for high throughput. */
@Service
public class InvertedIndexer {

    private static final int TERM_CHUNK = 500;
    private static final int POSTING_BATCH = 500;
    private static final int POSITION_BATCH = 1000;

    private final TextAnalyzer analyzer;
    private final JdbcTemplate jdbc;
    private final PageRepository pageRepo;
    private final IndexStatsRepository statsRepo;
    private final TransactionTemplate txTemplate;
    private final Map<String, Long> termCache = new ConcurrentHashMap<>();
    private final ReentrantLock indexLock = new ReentrantLock();

    public record IndexResult(int pagesIndexed, long totalDocs, double avgDocLength, long durationMs) {}

    public record IncrementalResult(
            int pagesIndexed, long lastPageId, long remainingUnindexed, long durationMs) {}

    private record PostingRow(long termId, long pageId, long termFreq, String inTitle) {}

    private record PositionRow(long termId, long pageId, long pos) {}

    public InvertedIndexer(
            TextAnalyzer analyzer,
            JdbcTemplate jdbc,
            PageRepository pageRepo,
            IndexStatsRepository statsRepo,
            PlatformTransactionManager txManager) {
        this.analyzer = analyzer;
        this.jdbc = jdbc;
        this.pageRepo = pageRepo;
        this.statsRepo = statsRepo;
        this.txTemplate = new TransactionTemplate(txManager);
    }

    /** Indexes or re-indexes a single page cleanly inside one transaction. */
    @Transactional
    public void indexPage(Page page) {
        indexPageInternal(page);
    }

    private void indexPageInternal(Page page) {
        long pageId = page.getId();

        Set<String> titleTerms = new HashSet<>();
        for (TextAnalyzer.Token t : analyzer.analyze(page.getTitle())) {
            titleTerms.add(t.term());
        }

        List<TextAnalyzer.Token> bodyTokens = analyzer.analyze(page.getContent());
        Map<String, Set<Integer>> termPositions = new LinkedHashMap<>();
        for (TextAnalyzer.Token t : bodyTokens) {
            termPositions.computeIfAbsent(t.term(), k -> new LinkedHashSet<>()).add(t.position());
        }
        for (String titleTerm : titleTerms) {
            termPositions.computeIfAbsent(titleTerm, k -> Set.of());
        }

        jdbc.update("DELETE FROM posting_position WHERE page_id = ?", pageId);
        jdbc.update("DELETE FROM posting WHERE page_id = ?", pageId);

        long docLength = bodyTokens.size();
        jdbc.update("UPDATE page SET doc_length = ? WHERE page_id = ?", docLength, pageId);

        if (termPositions.isEmpty()) return;

        Map<String, Long> termIds = resolveTermIds(termPositions.keySet());

        List<PostingRow> postings = new ArrayList<>(termPositions.size());
        List<PositionRow> positions = new ArrayList<>(bodyTokens.size());

        for (Map.Entry<String, Set<Integer>> entry : termPositions.entrySet()) {
            Long termId = termIds.get(entry.getKey());
            if (termId == null) continue;
            Set<Integer> posSet = entry.getValue();
            long tf = posSet.isEmpty() ? 1L : posSet.size();
            String inTitle = titleTerms.contains(entry.getKey()) ? "Y" : "N";
            postings.add(new PostingRow(termId, pageId, tf, inTitle));
            for (int pos : posSet) {
                positions.add(new PositionRow(termId, pageId, pos));
            }
        }

        jdbc.batchUpdate(
                "INSERT INTO posting (term_id, page_id, term_freq, in_title) VALUES (?, ?, ?, ?)",
                postings,
                POSTING_BATCH,
                (ps, row) -> {
                    ps.setLong(1, row.termId());
                    ps.setLong(2, row.pageId());
                    ps.setLong(3, row.termFreq());
                    ps.setString(4, row.inTitle());
                });

        if (!positions.isEmpty()) {
            jdbc.batchUpdate(
                    "INSERT INTO posting_position (term_id, page_id, pos) VALUES (?, ?, ?)",
                    positions,
                    POSITION_BATCH,
                    (ps, row) -> {
                        ps.setLong(1, row.termId());
                        ps.setLong(2, row.pageId());
                        ps.setLong(3, row.pos());
                    });
        }
    }

    /** Recomputes term.doc_freq and upserts the singleton index_stats row (stat_id = 1). */
    @Transactional
    public IndexStats refreshStats() {
        jdbc.update("UPDATE term t SET doc_freq = (SELECT COUNT(*) FROM posting p WHERE p.term_id = t.term_id)");
        jdbc.update(
                "MERGE INTO index_stats s "
                        + "USING (SELECT 1 AS stat_id, COUNT(*) AS total_docs, NVL(AVG(doc_length), 0) AS avg_doc_length "
                        + "FROM page WHERE is_deleted = 'N' AND doc_length IS NOT NULL AND doc_length > 0) src "
                        + "ON (s.stat_id = src.stat_id) "
                        + "WHEN MATCHED THEN UPDATE SET s.total_docs = src.total_docs, "
                        + "s.avg_doc_length = src.avg_doc_length, s.updated_at = CURRENT_TIMESTAMP "
                        + "WHEN NOT MATCHED THEN INSERT (stat_id, total_docs, avg_doc_length, updated_at) "
                        + "VALUES (src.stat_id, src.total_docs, src.avg_doc_length, CURRENT_TIMESTAMP)");
        return statsRepo.findById(1L).orElseThrow();
    }

    /** Indexes all non-deleted pages in batches of 100 and refreshes global index statistics. */
    public IndexResult indexAllPages() {
        indexLock.lock();
        try {
            long start = System.currentTimeMillis();
            int indexed = 0;
            int pageNum = 0;
            while (true) {
                var slice = pageRepo.findAll(PageRequest.of(pageNum++, 100));
                if (slice.isEmpty()) break;
                for (Page p : slice.getContent()) {
                    if (!"Y".equalsIgnoreCase(p.getIsDeleted())) {
                        txTemplate.executeWithoutResult(status -> indexPageInternal(p));
                        indexed++;
                    }
                }
                if (!slice.hasNext()) break;
            }
            IndexStats stats = refreshStats();
            return new IndexResult(
                    indexed,
                    stats.getTotalDocs() == null ? 0L : stats.getTotalDocs(),
                    stats.getAvgDocLength() == null ? 0.0 : stats.getAvgDocLength(),
                    System.currentTimeMillis() - start);
        } finally {
            indexLock.unlock();
        }
    }

    /**
     * Incrementally indexes up to batchSize non-deleted, non-empty pages that have no postings yet.
     * Serialized with indexLock so overlapping calls never race on the same page_id.
     */
    public IncrementalResult indexUnindexedBatch(int batchSize, long afterPageId) {
        indexLock.lock();
        try {
            long start = System.currentTimeMillis();
            int safeBatch = Math.min(1000, Math.max(1, batchSize));

            List<Long> pageIds = jdbc.queryForList(
                    "SELECT pg.page_id FROM page pg "
                            + "WHERE pg.is_deleted = 'N' "
                            + "AND pg.content IS NOT NULL "
                            + "AND DBMS_LOB.GETLENGTH(pg.content) > 0 "
                            + "AND pg.page_id > ? "
                            + "AND NOT EXISTS (SELECT 1 FROM posting p WHERE p.page_id = pg.page_id) "
                            + "ORDER BY pg.page_id ASC "
                            + "FETCH FIRST ? ROWS ONLY",
                    Long.class,
                    afterPageId,
                    safeBatch);

            int indexed = 0;
            long lastId = afterPageId;
            if (!pageIds.isEmpty()) {
                List<Page> pages = new ArrayList<>(pageRepo.findAllById(pageIds));
                pages.sort(Comparator.comparingLong(Page::getId));
                for (Page p : pages) {
                    txTemplate.executeWithoutResult(status -> indexPageInternal(p));
                    indexed++;
                    lastId = p.getId();
                }
            }

            Long remainingObj = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM page pg "
                            + "WHERE pg.is_deleted = 'N' "
                            + "AND pg.content IS NOT NULL "
                            + "AND DBMS_LOB.GETLENGTH(pg.content) > 0 "
                            + "AND pg.page_id > ? "
                            + "AND NOT EXISTS (SELECT 1 FROM posting p WHERE p.page_id = pg.page_id)",
                    Long.class,
                    lastId);
            long remaining = remainingObj == null ? 0L : remainingObj;

            return new IncrementalResult(indexed, lastId, remaining, System.currentTimeMillis() - start);
        } finally {
            indexLock.unlock();
        }
    }

    private Map<String, Long> resolveTermIds(Set<String> terms) {
        Map<String, Long> resolved = new HashMap<>(terms.size());
        List<String> unknown = new ArrayList<>();
        for (String t : terms) {
            Long id = termCache.get(t);
            if (id != null) resolved.put(t, id);
            else unknown.add(t);
        }
        if (unknown.isEmpty()) return resolved;

        fetchTermsIntoMap(unknown, resolved);

        List<String> missing = new ArrayList<>();
        for (String t : unknown) {
            if (!resolved.containsKey(t)) missing.add(t);
        }

        if (!missing.isEmpty()) {
            jdbc.batchUpdate(
                    "MERGE INTO term t USING (SELECT ? AS term FROM dual) s ON (t.term = s.term) "
                            + "WHEN NOT MATCHED THEN INSERT (term, doc_freq) VALUES (s.term, 0)",
                    missing,
                    TERM_CHUNK,
                    (ps, term) -> ps.setString(1, term));
            fetchTermsIntoMap(missing, resolved);
        }

        return resolved;
    }

    private void fetchTermsIntoMap(List<String> terms, Map<String, Long> target) {
        for (int i = 0; i < terms.size(); i += TERM_CHUNK) {
            List<String> chunk = terms.subList(i, Math.min(i + TERM_CHUNK, terms.size()));
            String placeholders = String.join(",", Collections.nCopies(chunk.size(), "?"));
            String sql = "SELECT term_id, term FROM term WHERE term IN (" + placeholders + ")";
            jdbc.query(sql, rs -> {
                long id = rs.getLong("term_id");
                String term = rs.getString("term");
                target.put(term, id);
                termCache.put(term, id);
            }, chunk.toArray());
        }
    }
}
