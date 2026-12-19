package com.shantanu.search.index;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class TextAnalyzerTest {

    private final TextAnalyzer analyzer = new TextAnalyzer();

    @Test
    void tokenizesLowercasesRemovesStopWordsAndStems() {
        List<TextAnalyzer.Token> tokens =
                analyzer.analyze("The Spring Boot configurations are running quickly!");

        List<String> terms = tokens.stream().map(TextAnalyzer.Token::term).toList();
        assertEquals(List.of("spring", "boot", "configur", "run", "quickli"), terms);
        assertEquals(List.of(0, 1, 2, 3, 4), tokens.stream().map(TextAnalyzer.Token::position).toList());
    }

    @Test
    void porterStemmerNormalizesCommonForms() {
        assertEquals("connect", PorterStemmer.stem("connected"));
        assertEquals("connect", PorterStemmer.stem("connecting"));
        assertEquals("connect", PorterStemmer.stem("connection"));
        assertEquals("run", PorterStemmer.stem("running"));
        assertEquals("poni", PorterStemmer.stem("ponies"));
    }

    @Test
    void handlesBlankAndShortTokens() {
        assertTrue(analyzer.analyze("   ").isEmpty());
        assertEquals(List.of("java", "21"),
                analyzer.analyze("a I java 21!").stream().map(TextAnalyzer.Token::term).toList());
    }
}
