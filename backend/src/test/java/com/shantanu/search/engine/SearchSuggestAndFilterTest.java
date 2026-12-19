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
class SearchSuggestAndFilterTest {

    @Autowired SearchEngine engine;
    @Autowired SuggestService suggestService;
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
    void filtersByDomainAndLanguageAndSuggestsPrefixes() {
        Page enAlpha = save("https://alpha.test.local/doc", "en", "Zyxunique Alpha", "Zyxunique guide in English");
        Page frBeta = save("https://beta.test.local/doc", "fr", "Zyxunique Beta", "Zyxunique guide en Francais");

        indexer.indexPage(enAlpha);
        indexer.indexPage(frBeta);
        indexer.refreshStats();

        SearchResponse onlyAlpha = engine.search("zyxunique", 0, 10, "alpha.test.local", null);
        assertEquals(1L, onlyAlpha.total());
        assertEquals(enAlpha.getId(), onlyAlpha.results().get(0).pageId());

        SearchResponse onlyFr = engine.search("zyxunique", 0, 10, null, "fr");
        assertEquals(1L, onlyFr.total());
        assertEquals(frBeta.getId(), onlyFr.results().get(0).pageId());

        List<String> suggestions = suggestService.suggest("zyxuni", 5);
        assertTrue(suggestions.contains("zyxuniqu"));
    }

    private Page save(String url, String lang, String title, String content) {
        Page p = new Page();
        p.setUrl(url);
        p.setUrlHash(Hashing.sha256Hex(url));
        p.setContentHash(Hashing.sha256Hex(content));
        p.setTitle(title);
        p.setContent(content);
        p.setLang(lang);
        p.setDocLength(0L);
        p.setHttpStatus(200);
        p.setIsDeleted("N");
        p.setFetchedAt(LocalDateTime.now());
        Page saved = pageRepo.save(p);
        createdIds.add(saved.getId());
        return saved;
    }
}
