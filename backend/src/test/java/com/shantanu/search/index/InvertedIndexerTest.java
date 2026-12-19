package com.shantanu.search.index;

import static org.junit.jupiter.api.Assertions.*;

import com.shantanu.search.crawler.Hashing;
import com.shantanu.search.entity.IndexStats;
import com.shantanu.search.entity.Page;
import com.shantanu.search.repository.PageRepository;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
class InvertedIndexerTest {

    @Autowired InvertedIndexer indexer;
    @Autowired PageRepository pageRepo;
    @Autowired JdbcTemplate jdbc;

    private final List<Long> createdPageIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (Long id : createdPageIds) {
            jdbc.update("DELETE FROM posting_position WHERE page_id = ?", id);
            jdbc.update("DELETE FROM posting WHERE page_id = ?", id);
            pageRepo.deleteById(id);
        }
        createdPageIds.clear();
        indexer.refreshStats();
    }

    @Test
    void indexesTermsPostingsPositionsAndStatsIdempotently() {
        Page p1 = saveTestPage("https://test.local/idx-1", "Zyxalpha Guide",
                "Zyxalpha powers zyxbeta and zyxalpha scales");
        Page p2 = saveTestPage("https://test.local/idx-2", "Zyxgamma Overview",
                "Zyxbeta connects with zyxgamma");

        indexer.indexPage(p1);
        indexer.indexPage(p2);
        indexer.indexPage(p1);
        IndexStats stats = indexer.refreshStats();

        assertTrue(stats.getTotalDocs() >= 2);
        assertTrue(stats.getAvgDocLength() > 0);

        Long alphaTermId = jdbc.queryForObject(
                "SELECT term_id FROM term WHERE term = ?", Long.class, "zyxalpha");
        Long betaTermId = jdbc.queryForObject(
                "SELECT term_id FROM term WHERE term = ?", Long.class, "zyxbeta");

        assertEquals(1L, jdbc.queryForObject(
                "SELECT doc_freq FROM term WHERE term_id = ?", Long.class, alphaTermId));
        assertEquals(2L, jdbc.queryForObject(
                "SELECT doc_freq FROM term WHERE term_id = ?", Long.class, betaTermId));

        assertEquals(2L, jdbc.queryForObject(
                "SELECT term_freq FROM posting WHERE term_id = ? AND page_id = ?",
                Long.class, alphaTermId, p1.getId()));
        assertEquals("Y", jdbc.queryForObject(
                "SELECT in_title FROM posting WHERE term_id = ? AND page_id = ?",
                String.class, alphaTermId, p1.getId()));
        assertEquals("N", jdbc.queryForObject(
                "SELECT in_title FROM posting WHERE term_id = ? AND page_id = ?",
                String.class, betaTermId, p1.getId()));

        List<Long> alphaPositions = jdbc.queryForList(
                "SELECT pos FROM posting_position WHERE term_id = ? AND page_id = ? ORDER BY pos",
                Long.class, alphaTermId, p1.getId());
        assertEquals(List.of(0L, 3L), alphaPositions);
    }

    private Page saveTestPage(String url, String title, String content) {
        Page p = new Page();
        p.setUrl(url);
        p.setUrlHash(Hashing.sha256Hex(url));
        p.setContentHash(Hashing.sha256Hex(content));
        p.setTitle(title);
        p.setContent(content);
        p.setLang("en");
        p.setDocLength(0L);
        p.setHttpStatus(200);
        p.setIsDeleted("N");
        p.setFetchedAt(LocalDateTime.now());
        Page saved = pageRepo.save(p);
        createdPageIds.add(saved.getId());
        return saved;
    }
}
