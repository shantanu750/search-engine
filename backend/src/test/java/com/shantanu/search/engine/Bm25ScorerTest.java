package com.shantanu.search.engine;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class Bm25ScorerTest {

    private final Bm25Scorer scorer = new Bm25Scorer();

    @Test
    void rareTermsHaveHigherIdfAndCommonTermsStayPositive() {
        double rare = scorer.idf(1000, 5);
        double common = scorer.idf(1000, 800);
        assertTrue(rare > common);
        assertTrue(common > 0.0, "IDF should never be negative even when df > N/2");
    }

    @Test
    void termFrequencySaturatesAndShorterDocsScoreHigher() {
        double tf1 = scorer.termScore(1, 100, 100.0, 100, 10, false);
        double tf5 = scorer.termScore(5, 100, 100.0, 100, 10, false);
        double tf50 = scorer.termScore(50, 100, 100.0, 100, 10, false);
        assertTrue(tf5 > tf1);
        assertTrue((tf50 - tf5) < (tf5 - tf1), "BM25 TF should saturate");

        double shortDoc = scorer.termScore(2, 50, 100.0, 100, 10, false);
        double longDoc = scorer.termScore(2, 400, 100.0, 100, 10, false);
        assertTrue(shortDoc > longDoc);
    }

    @Test
    void titleBoostDoublesScore() {
        double bodyOnly = scorer.termScore(2, 100, 100.0, 100, 10, false);
        double withTitle = scorer.termScore(2, 100, 100.0, 100, 10, true);
        assertEquals(bodyOnly * Bm25Scorer.TITLE_BOOST, withTitle, 1e-9);
    }
}
