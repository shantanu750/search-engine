package com.shantanu.search.engine;

import org.springframework.stereotype.Component;

/** Okapi BM25 scorer with non-negative Lucene-style IDF and title boost. */
@Component
public class Bm25Scorer {

    public static final double K1 = 1.2;
    public static final double B = 0.75;
    public static final double TITLE_BOOST = 2.0;

    /** Non-negative IDF: ln((N - df + 0.5) / (df + 0.5) + 1). */
    public double idf(long totalDocs, long docFreq) {
        if (totalDocs <= 0 || docFreq <= 0) return 0.0;
        double numerator = totalDocs - docFreq + 0.5;
        double denominator = docFreq + 0.5;
        return Math.log(Math.max(0.0, numerator / denominator) + 1.0);
    }

    /** BM25 contribution of a single term in a document, boosted if it appears in the title. */
    public double termScore(long termFreq, long docLength, double avgDocLength,
                            long totalDocs, long docFreq, boolean inTitle) {
        if (termFreq <= 0 || totalDocs <= 0 || docFreq <= 0) return 0.0;
        double safeAvgDl = avgDocLength > 0.0 ? avgDocLength : 1.0;
        double safeDl = docLength > 0 ? docLength : 1.0;

        double idf = idf(totalDocs, docFreq);
        double tfPart = (termFreq * (K1 + 1.0))
                / (termFreq + K1 * (1.0 - B + B * (safeDl / safeAvgDl)));
        double boost = inTitle ? TITLE_BOOST : 1.0;
        return idf * tfPart * boost;
    }
}
