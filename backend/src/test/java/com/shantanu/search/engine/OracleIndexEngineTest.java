package com.shantanu.search.engine;

import static org.junit.jupiter.api.Assertions.*;

import com.shantanu.search.crawler.Hashing;
import com.shantanu.search.dto.SearchResponse;
import com.shantanu.search.entity.Page;
import com.shantanu.search.index.InvertedIndexer;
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
class OracleIndexEngineTest {

    @Autowired SearchEngine engine;
    @Autowired InvertedIndexer indexer;
    @Autowired PageRepository pageRepo;
    @Autowired JdbcTemplate jdbc;

    private final List<Long> createdIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (Long id : createdIds) {
            jdbc.update("DELETE FROM posting_position WHERE page_id = ?", id);
            jdbc.update("DELETE FROM posting WHERE page_id = ?", id);
            pageRepo.deleteById(id);
        }
        createdIds.clear();
        indexer.refreshStats();
    }

    @Test
    void ranksTitleMatchFirstSupportsPaginationAndGeneratesSnippets() {
        Page titleMatch = save("https://test.local/bm25-1", "Qzxkernel Architecture",
                "Qzxkernel handles scheduling and memory allocation cleanly.");
        Page bodyOnly = save("https://test.local/bm25-2", "General Systems Notes",
                "This long note mentions qzxkernel once among many unrelated paragraphs. " + "filler ".repeat(80));
        Page unrelated = save("https://test.local/bm25-3", "Cooking Guide",
                "Boil water and add pasta.");

        indexer.indexPage(titleMatch);
        indexer.indexPage(bodyOnly);
        indexer.indexPage(unrelated);
        indexer.refreshStats();

        SearchResponse page0 = engine.search("qzxkernel", 0, 1);
        assertEquals(2L, page0.total());
        assertEquals(1, page0.results().size());
        assertEquals(titleMatch.getId(), page0.results().get(0).pageId());
        assertTrue(page0.results().get(0).snippet().toLowerCase().contains("qzxkernel"));

        SearchResponse page1 = engine.search("qzxkernel", 1, 1);
        assertEquals(2L, page1.total());
        assertEquals(1, page1.results().size());
        assertEquals(bodyOnly.getId(), page1.results().get(0).pageId());
        assertTrue(page0.results().get(0).score() > page1.results().get(0).score());
    }

    private Page save(String url, String title, String content) {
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
        createdIds.add(saved.getId());
        return saved;
    }
}
