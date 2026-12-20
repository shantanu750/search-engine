package com.shantanu.search.engine;

import com.shantanu.search.index.TextAnalyzer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses raw queries into positive terms, exact quoted phrases, and -excluded terms. */
public final class QueryParser {

    private static final Pattern PHRASE_PATTERN = Pattern.compile("\"([^\"]+)\"");

    public record PhraseToken(String term, int relativeOffset) {}

    public record ParsedQuery(
            Set<String> positiveTerms,
            List<List<PhraseToken>> phrases,
            Set<String> excludedTerms,
            List<String> highlightTerms) {}

    private QueryParser() {}

    public static ParsedQuery parse(String rawQuery, TextAnalyzer analyzer) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return new ParsedQuery(Set.of(), List.of(), Set.of(), List.of());
        }

        Set<String> positiveTerms = new LinkedHashSet<>();
        List<List<PhraseToken>> phrases = new ArrayList<>();
        Set<String> excludedTerms = new LinkedHashSet<>();
        List<String> highlightTerms = new ArrayList<>();

        Matcher m = PHRASE_PATTERN.matcher(rawQuery);
        StringBuffer remainder = new StringBuffer();
        while (m.find()) {
            String phraseText = m.group(1).trim();
            if (!phraseText.isEmpty()) {
                List<TextAnalyzer.Token> tokens = analyzer.analyze(phraseText);
                if (!tokens.isEmpty()) {
                    int basePos = tokens.get(0).position();
                    List<PhraseToken> phraseTokens = new ArrayList<>(tokens.size());
                    for (TextAnalyzer.Token t : tokens) {
                        positiveTerms.add(t.term());
                        phraseTokens.add(new PhraseToken(t.term(), t.position() - basePos));
                    }
                    if (phraseTokens.size() >= 2) {
                        phrases.add(phraseTokens);
                    }
                }
                for (String w : phraseText.split("\\s+")) {
                    if (w.length() >= 2) highlightTerms.add(w);
                }
            }
            m.appendReplacement(remainder, " ");
        }
        m.appendTail(remainder);

        for (String token : remainder.toString().trim().split("\\s+")) {
            if (token.isEmpty()) continue;
            if (token.startsWith("-") && token.length() > 1) {
                String negated = token.substring(1);
                for (TextAnalyzer.Token t : analyzer.analyze(negated)) {
                    excludedTerms.add(t.term());
                }
            } else {
                for (TextAnalyzer.Token t : analyzer.analyze(token)) {
                    positiveTerms.add(t.term());
                }
                if (token.length() >= 2) highlightTerms.add(token);
            }
        }

        return new ParsedQuery(positiveTerms, phrases, excludedTerms, highlightTerms);
    }
}
