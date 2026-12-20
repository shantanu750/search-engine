package com.shantanu.search.eval;

import com.shantanu.search.dto.ResultItem;
import com.shantanu.search.dto.SearchResponse;
import com.shantanu.search.engine.LuceneEngine;
import com.shantanu.search.engine.OracleIndexEngine;
import com.shantanu.search.engine.SearchEngine;
import com.shantanu.search.entity.JudgedQuery;
import com.shantanu.search.entity.RelevanceJudgment;
import com.shantanu.search.repository.JudgedQueryRepository;
import com.shantanu.search.repository.RelevanceJudgmentRepository;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Runs judged queries against OracleIndexEngine and LuceneEngine and reports nDCG@k, MRR, and latency. */
@Service
public class EvaluationService {

    public record EngineReport(
            String engine,
            int queriesEvaluated,
            double ndcgAtK,
            double mrr,
            long p50LatencyMs,
            long p95LatencyMs
    ) {}

    public record ComparisonReport(int k, List<EngineReport> engines) {}

    private final JudgedQueryRepository queryRepo;
    private final RelevanceJudgmentRepository judgmentRepo;
    private final OracleIndexEngine oracleEngine;
    private final LuceneEngine luceneEngine;

    public EvaluationService(
            JudgedQueryRepository queryRepo,
            RelevanceJudgmentRepository judgmentRepo,
            OracleIndexEngine oracleEngine,
            LuceneEngine luceneEngine) {
        this.queryRepo = queryRepo;
        this.judgmentRepo = judgmentRepo;
        this.oracleEngine = oracleEngine;
        this.luceneEngine = luceneEngine;
    }

    @Transactional
    public RelevanceJudgment addJudgment(String queryText, long pageId, int grade) {
        String clean = queryText.trim();
        JudgedQuery jq = queryRepo.findByQueryText(clean).orElseGet(() -> {
            JudgedQuery created = new JudgedQuery();
            created.setQueryText(clean);
            return queryRepo.save(created);
        });
        RelevanceJudgment rj = new RelevanceJudgment();
        rj.setId(new RelevanceJudgment.Id(jq.getId(), pageId));
        rj.setGrade(Math.max(0, Math.min(3, grade)));
        return judgmentRepo.save(rj);
    }

    public Map<String, Object> poolCandidates(String queryText, int k) {
        int safeK = Math.max(1, Math.min(20, k));
        SearchResponse oracleRes = oracleEngine.search(queryText, 0, safeK);
        SearchResponse luceneRes = luceneEngine.search(queryText, 0, safeK);
        Map<Long, ResultItem> union = new java.util.LinkedHashMap<>();
        for (ResultItem item : oracleRes.results()) union.putIfAbsent(item.pageId(), item);
        for (ResultItem item : luceneRes.results()) union.putIfAbsent(item.pageId(), item);
        return Map.of(
                "query", queryText,
                "oracleIds", oracleRes.results().stream().map(ResultItem::pageId).toList(),
                "luceneIds", luceneRes.results().stream().map(ResultItem::pageId).toList(),
                "pool", new ArrayList<>(union.values()));
    }

    public ComparisonReport compareEngines(int k) {
        int safeK = Math.max(1, Math.min(50, k));
        EngineReport oracle = evaluate("oracle_bm25", oracleEngine, safeK);
        EngineReport lucene = evaluate("lucene_bm25", luceneEngine, safeK);
        return new ComparisonReport(safeK, List.of(oracle, lucene));
    }

    public EngineReport evaluate(String name, SearchEngine engine, int k) {
        List<JudgedQuery> queries = queryRepo.findAll();
        if (queries.isEmpty()) {
            return new EngineReport(name, 0, 0.0, 0.0, 0L, 0L);
        }

        double ndcgSum = 0.0;
        double mrrSum = 0.0;
        int evaluated = 0;
        List<Long> latencies = new ArrayList<>();

        for (JudgedQuery jq : queries) {
            List<RelevanceJudgment> judgments = judgmentRepo.findByIdQueryId(jq.getId());
            if (judgments.isEmpty()) continue;

            Map<Long, Integer> grades = new HashMap<>();
            for (RelevanceJudgment rj : judgments) {
                grades.put(rj.getId().getPageId(), rj.getGrade());
            }

            SearchResponse res = engine.search(jq.getQueryText(), 0, k);
            List<Long> rankedIds = res.results().stream().map(ResultItem::pageId).toList();

            ndcgSum += IrMetrics.ndcgAtK(rankedIds, grades, k);
            mrrSum += IrMetrics.mrr(rankedIds, grades);
            latencies.add(res.latencyMs());
            evaluated++;
        }

        if (evaluated == 0) {
            return new EngineReport(name, 0, 0.0, 0.0, 0L, 0L);
        }

        double meanNdcg = Math.round((ndcgSum / evaluated) * 10_000.0) / 10_000.0;
        double meanMrr = Math.round((mrrSum / evaluated) * 10_000.0) / 10_000.0;
        return new EngineReport(
                name,
                evaluated,
                meanNdcg,
                meanMrr,
                IrMetrics.percentile(latencies, 50),
                IrMetrics.percentile(latencies, 95));
    }
}
