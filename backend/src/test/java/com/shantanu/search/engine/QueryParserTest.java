package com.shantanu.search.engine;

import static org.junit.jupiter.api.Assertions.*;

import com.shantanu.search.index.TextAnalyzer;
import org.junit.jupiter.api.Test;

class QueryParserTest {

    private final TextAnalyzer analyzer = new TextAnalyzer();

    @Test
    void parsesQuotedPhrasePositiveAndExcludedTerms() {
        QueryParser.ParsedQuery parsed =
                QueryParser.parse("\"spring boot\" actuator -gradle -xml", analyzer);

        assertEquals(1, parsed.phrases().size());
        assertEquals(2, parsed.phrases().get(0).size());
        assertEquals(0, parsed.phrases().get(0).get(0).relativeOffset());
        assertTrue(parsed.phrases().get(0).get(1).relativeOffset() >= 1);
        assertTrue(parsed.positiveTerms().contains("spring"));
        assertTrue(parsed.positiveTerms().contains("boot"));
        assertTrue(parsed.positiveTerms().contains("actuat"));
        assertTrue(parsed.excludedTerms().contains("gradl"));
        assertTrue(parsed.excludedTerms().contains("xml"));
        assertFalse(parsed.positiveTerms().contains("gradl"));
    }

    @Test
    void handlesExcludeOnlyQueryGracefully() {
        QueryParser.ParsedQuery parsed = QueryParser.parse("-gradle", analyzer);
        assertTrue(parsed.positiveTerms().isEmpty());
        assertTrue(parsed.excludedTerms().contains("gradl"));
    }
}
