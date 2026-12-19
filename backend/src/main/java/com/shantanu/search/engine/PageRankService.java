package com.shantanu.search.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Computes PageRank over the crawled page_link graph using power iteration. */
@Service
public class PageRankService {

    public static final double DAMPING = 0.85;
    public static final int ITERATIONS = 20;

    public record PageRankResult(int pagesRanked, int edgesUsed, double maxRank, long durationMs) {}

    private final JdbcTemplate jdbc;

    public PageRankService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public PageRankResult recompute() {
        long start = System.currentTimeMillis();

        List<Long> pageIds = jdbc.queryForList(
                "SELECT page_id FROM page WHERE is_deleted = 'N'", Long.class);
        int n = pageIds.size();
        if (n == 0) {
            return new PageRankResult(0, 0, 0.0, System.currentTimeMillis() - start);
        }

        Map<Long, Integer> idToIdx = new HashMap<>(n);
        for (int i = 0; i < n; i++) {
            idToIdx.put(pageIds.get(i), i);
        }

        @SuppressWarnings("unchecked")
        List<Integer>[] outLinks = new List[n];
        for (int i = 0; i < n; i++) outLinks[i] = new ArrayList<>();

        int[] edgeCount = {0};
        jdbc.query("SELECT from_page_id, to_page_id FROM page_link", rs -> {
            Integer from = idToIdx.get(rs.getLong("from_page_id"));
            Integer to = idToIdx.get(rs.getLong("to_page_id"));
            if (from != null && to != null && !from.equals(to)) {
                outLinks[from].add(to);
                edgeCount[0]++;
            }
        });

        double[] rank = new double[n];
        double init = 1.0 / n;
        for (int i = 0; i < n; i++) rank[i] = init;

        double[] next = new double[n];
        for (int iter = 0; iter < ITERATIONS; iter++) {
            double danglingSum = 0.0;
            for (int i = 0; i < n; i++) {
                if (outLinks[i].isEmpty()) danglingSum += rank[i];
            }

            double base = (1.0 - DAMPING) / n + DAMPING * (danglingSum / n);
            for (int i = 0; i < n; i++) next[i] = base;

            for (int i = 0; i < n; i++) {
                List<Integer> targets = outLinks[i];
                if (!targets.isEmpty()) {
                    double share = DAMPING * rank[i] / targets.size();
                    for (int t : targets) {
                        next[t] += share;
                    }
                }
            }

            double[] tmp = rank;
            rank = next;
            next = tmp;
        }

        double maxRank = 0.0;
        List<Object[]> batchArgs = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            if (rank[i] > maxRank) maxRank = rank[i];
            batchArgs.add(new Object[]{rank[i], pageIds.get(i)});
        }

        jdbc.batchUpdate("UPDATE page SET pagerank = ? WHERE page_id = ?", batchArgs);

        return new PageRankResult(n, edgeCount[0], maxRank, System.currentTimeMillis() - start);
    }
}
