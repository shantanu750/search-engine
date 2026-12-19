package com.shantanu.search.index;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/** Tokenizes text, removes stop words, and applies Porter stemming with sequential positions. */
@Component
public class TextAnalyzer {

    private static final Pattern NON_ALNUM = Pattern.compile("[^a-z0-9]+");
    private static final int MIN_LEN = 2;
    private static final int MAX_LEN = 64;

    public record Token(String term, int position) {}

    public List<Token> analyze(String text) {
        if (text == null || text.isBlank()) return List.of();
        String[] raw = NON_ALNUM.split(text.toLowerCase(Locale.ROOT));
        List<Token> result = new ArrayList<>(raw.length);
        int pos = 0;
        for (String part : raw) {
            if (part.length() < MIN_LEN || part.length() > MAX_LEN) continue;
            if (StopWords.isStopWord(part)) continue;
            String stemmed = PorterStemmer.stem(part);
            if (stemmed.length() < MIN_LEN) continue;
            result.add(new Token(stemmed, pos++));
        }
        return result;
    }
}
