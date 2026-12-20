package com.shantanu.search.eval;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Standard Information Retrieval metrics: nDCG@k, MRR, and latency percentiles. */
public final class IrMetrics {
    private IrMetrics() {}

    public static double ndcgAtK(List<Long> rankedPageIds, Map<Long, Integer> grades, int k) {
        if (grades == null || grades.isEmpty() || k <= 0) return 0.0;

        double dcg = 0.0;
        int limit = Math.min(k, rankedPageIds.size());
        for (int i = 0; i < limit; i++) {
            int rel = Math.max(0, grades.getOrDefault(rankedPageIds.get(i), 0));
            if (rel > 0) {
                dcg += (Math.pow(2.0, rel) - 1.0) / log2(i + 2.0);
            }
        }

        List<Integer> ideal = new ArrayList<>();
        for (Integer g : grades.values()) {
            if (g != null && g > 0) ideal.add(g);
        }
        ideal.sort(Collections.reverseOrder());

        double idcg = 0.0;
        int idealLimit = Math.min(k, ideal.size());
        for (int i = 0; i < idealLimit; i++) {
            idcg += (Math.pow(2.0, ideal.get(i)) - 1.0) / log2(i + 2.0);
        }

        return idcg == 0.0 ? 0.0 : dcg / idcg;
    }

    public static double mrr(List<Long> rankedPageIds, Map<Long, Integer> grades) {
        if (grades == null || grades.isEmpty()) return 0.0;
        for (int i = 0; i < rankedPageIds.size(); i++) {
            if (grades.getOrDefault(rankedPageIds.get(i), 0) >= 1) {
                return 1.0 / (i + 1);
            }
        }
        return 0.0;
    }

    public static double precisionAtK(List<Long> rankedPageIds, Map<Long, Integer> grades, int k) {
        if (grades == null || grades.isEmpty() || k <= 0) return 0.0;
        int limit = Math.min(k, rankedPageIds.size());
        if (limit == 0) return 0.0;
        int hits = 0;
        for (int i = 0; i < limit; i++) {
            if (grades.getOrDefault(rankedPageIds.get(i), 0) >= 1) hits++;
        }
        return (double) hits / k;
    }

    public static long percentile(List<Long> values, double p) {
        if (values == null || values.isEmpty()) return 0L;
        List<Long> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        int idx = (int) Math.ceil((p / 100.0) * sorted.size()) - 1;
        idx = Math.max(0, Math.min(sorted.size() - 1, idx));
        return sorted.get(idx);
    }

    private static double log2(double x) {
        return Math.log(x) / Math.log(2.0);
    }
}
