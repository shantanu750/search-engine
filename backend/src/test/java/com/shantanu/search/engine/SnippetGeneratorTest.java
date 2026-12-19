package com.shantanu.search.engine;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class SnippetGeneratorTest {

    private final SnippetGenerator gen = new SnippetGenerator();

    @Test
    void centersAroundMatchedTermWithEllipses() {
        String prefix = "Introductory filler text repeated many times. ".repeat(10);
        String body = prefix + "Spring Boot autoconfiguration simplifies bean wiring." + " Trailing text.".repeat(20);
        String snippet = gen.generate(body, List.of("autoconfiguration"));

        assertTrue(snippet.startsWith("..."));
        assertTrue(snippet.endsWith("..."));
        assertTrue(snippet.toLowerCase().contains("autoconfiguration"));
        assertTrue(snippet.length() <= 230);
    }

    @Test
    void fallsBackToStartWhenNoTermMatches() {
        String text = "Alpha beta gamma delta.";
        assertEquals(text, gen.generate(text, List.of("missing")));
    }
}
