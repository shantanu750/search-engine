package com.shantanu.search.eval;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class IrMetricsTest {

    @Test
    void perfectRankingScoresOneAndInvertedRankingScoresLower() {
        Map<Long, Integer> grades = Map.of(1L, 3, 2L, 2, 3L, 0);

        double perfect = IrMetrics.ndcgAtK(List.of(1L, 2L, 3L), grades, 10);
        double swapped = IrMetrics.ndcgAtK(List.of(3L, 2L, 1L), grades, 10);

        assertEquals(1.0, perfect, 1e-9);
        assertTrue(swapped < perfect && swapped > 0.0);
    }

    @Test
    void mrrAndPercentilesComputeAccurately() {
        Map<Long, Integer> grades = Map.of(10L, 0, 20L, 2);
        assertEquals(0.5, IrMetrics.mrr(List.of(10L, 20L), grades), 1e-9);
        assertEquals(0.0, IrMetrics.mrr(List.of(10L), grades), 1e-9);

        assertEquals(50L, IrMetrics.percentile(List.of(10L, 20L, 50L, 80L, 100L), 50));
        assertEquals(100L, IrMetrics.percentile(List.of(10L, 20L, 50L, 80L, 100L), 95));
    }
}
