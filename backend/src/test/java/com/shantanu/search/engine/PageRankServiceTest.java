package com.shantanu.search.engine;

import static org.junit.jupiter.api.Assertions.*;

import com.shantanu.search.crawler.Hashing;
import com.shantanu.search.entity.Page;
import com.shantanu.search.entity.PageLink;
import com.shantanu.search.repository.PageLinkRepository;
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
class PageRankServiceTest {

    @Autowired PageRankService pageRankService;
    @Autowired PageRepository pageRepo;
    @Autowired PageLinkRepository linkRepo;
    @Autowired JdbcTemplate jdbc;

    private final List<Long> createdIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (Long id : createdIds) {
            jdbc.update("DELETE FROM page_link WHERE from_page_id = ? OR to_page_id = ?", id, id);
            pageRepo.deleteById(id);
        }
        createdIds.clear();
    }

    @Test
    void pageWithMoreIncomingLinksGetsHigherPageRank() {
        Page a = save("https://pr.test.local/a");
        Page b = save("https://pr.test.local/b");
        Page hub = save("https://pr.test.local/hub");

        saveLink(a.getId(), hub.getId());
        saveLink(b.getId(), hub.getId());

        PageRankService.PageRankResult res = pageRankService.recompute();
        assertTrue(res.pagesRanked() >= 3);

        Double rankA = pageRepo.findById(a.getId()).orElseThrow().getPagerank();
        Double rankHub = pageRepo.findById(hub.getId()).orElseThrow().getPagerank();
        assertNotNull(rankA);
        assertNotNull(rankHub);
        assertTrue(rankHub > rankA, "Hub with 2 incoming links should outrank leaf page");
    }

    private Page save(String url) {
        Page p = new Page();
        p.setUrl(url);
        p.setUrlHash(Hashing.sha256Hex(url));
        p.setContentHash(Hashing.sha256Hex("body " + url));
        p.setTitle("Page " + url);
        p.setContent("body " + url);
        p.setLang("en");
        p.setDocLength(2L);
        p.setHttpStatus(200);
        p.setIsDeleted("N");
        p.setFetchedAt(LocalDateTime.now());
        Page saved = pageRepo.save(p);
        createdIds.add(saved.getId());
        return saved;
    }

    private void saveLink(long from, long to) {
        PageLink l = new PageLink();
        l.setId(new PageLink.Id(from, to));
        linkRepo.save(l);
    }
}
