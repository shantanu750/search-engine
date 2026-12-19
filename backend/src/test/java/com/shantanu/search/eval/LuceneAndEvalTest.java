package com.shantanu.search.eval;

import static org.junit.jupiter.api.Assertions.*;

import com.shantanu.search.crawler.Hashing;
import com.shantanu.search.dto.SearchResponse;
import com.shantanu.search.engine.LuceneEngine;
import com.shantanu.search.entity.Page;
import com.shantanu.search.index.InvertedIndexer;
import com.shantanu.search.repository.JudgedQueryRepository;
import com.shantanu.search.repository.PageRepository;
import com.shantanu.search.repository.RelevanceJudgmentRepository;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
class LuceneAndEvalTest {

    @Autowired LuceneEngine luceneEngine;
    @Autowired InvertedIndexer indexer;
    @Autowired EvaluationService evalService;
    @Autowired PageRepository pageRepo;
    @Autowired JudgedQueryRepository queryRepo;
    @Autowired RelevanceJudgmentRepository judgmentRepo;
    @Autowired JdbcTemplate jdbc;

    private final List<Long> createdPageIds = new ArrayList<>();
    private Long createdQueryId;

    @AfterEach
    void cleanUp() {
        if (createdQueryId != null) {
            jdbc.update("DELETE FROM relevance_judgment WHERE query_id = ?", createdQueryId);
            queryRepo.deleteById(createdQueryId);
            createdQueryId = null;
        }
        for (Long id : createdPageIds) {
            jdbc.update("DELETE FROM posting_position WHERE page_id = ?", id);
            jdbc.update("DELETE FROM posting WHERE page_id = ?", id);
            pageRepo.deleteById(id);
        }
        createdPageIds.clear();
        indexer.refreshStats();
    }

    @Test
    void comparesOracleBm25AndLuceneBm25OnJudgedQuery() {
        Page best = save("https://eval.test.local/1", "Qzxeval Actuator Guide",
                "Qzxeval actuator endpoints expose health and metrics.");
        Page secondary = save("https://eval.test.local/2", "General Reference",
                "This page mentions qzxeval briefly in a long paragraph. " + "filler ".repeat(40));

        indexer.indexPage(best);
        indexer.indexPage(secondary);
        indexer.refreshStats();
        luceneEngine.rebuildIndex();

        SearchResponse luceneRes = luceneEngine.search("qzxeval", 0, 10);
        assertEquals(2L, luceneRes.total());
        assertEquals(best.getId(), luceneRes.results().get(0).pageId());

        var rj = evalService.addJudgment("qzxeval", best.getId(), 3);
        createdQueryId = rj.getId().getQueryId();
        evalService.addJudgment("qzxeval", secondary.getId(), 1);

        EvaluationService.ComparisonReport report = evalService.compareEngines(10);
        assertEquals(2, report.engines().size());
        for (EvaluationService.EngineReport er : report.engines()) {
            assertTrue(er.queriesEvaluated() >= 1);
            assertTrue(er.ndcgAtK() > 0.5, er.engine() + " should score well on judged query");
            assertTrue(er.mrr() > 0.5, er.engine() + " should rank relevant doc high");
        }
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
        createdPageIds.add(saved.getId());
        return saved;
    }
}
