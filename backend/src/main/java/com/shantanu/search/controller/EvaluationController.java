package com.shantanu.search.controller;

import com.shantanu.search.engine.LuceneEngine;
import com.shantanu.search.eval.EvaluationService;
import com.shantanu.search.entity.RelevanceJudgment;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/eval")
public class EvaluationController {

    public record JudgmentRequest(String queryText, long pageId, int grade) {}

    private final LuceneEngine luceneEngine;
    private final EvaluationService evalService;

    public EvaluationController(LuceneEngine luceneEngine, EvaluationService evalService) {
        this.luceneEngine = luceneEngine;
        this.evalService = evalService;
    }

    @PostMapping("/lucene/rebuild")
    public LuceneEngine.RebuildResult rebuildLucene() {
        return luceneEngine.rebuildIndex();
    }

    @PostMapping("/judgments")
    public Map<String, Object> addJudgment(@RequestBody JudgmentRequest req) {
        RelevanceJudgment saved = evalService.addJudgment(req.queryText(), req.pageId(), req.grade());
        return Map.of(
                "queryId", saved.getId().getQueryId(),
                "pageId", saved.getId().getPageId(),
                "grade", saved.getGrade());
    }

    @GetMapping("/pool")
    public Map<String, Object> pool(
            @RequestParam String q,
            @RequestParam(defaultValue = "5") int k) {
        return evalService.poolCandidates(q, k);
    }

    @GetMapping("/compare")
    public EvaluationService.ComparisonReport compare(@RequestParam(defaultValue = "10") int k) {
        return evalService.compareEngines(k);
    }
}
