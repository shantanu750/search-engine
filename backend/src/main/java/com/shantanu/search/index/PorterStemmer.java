package com.shantanu.search.index;

/** Classic Porter stemmer (1980) in pure Java with no external dependencies. */
public final class PorterStemmer {
    private PorterStemmer() {}

    public static String stem(String word) {
        if (word == null || word.length() < 3) return word == null ? "" : word;
        String w = word;
        w = step1a(w);
        w = step1b(w);
        w = step1c(w);
        w = step2(w);
        w = step3(w);
        w = step4(w);
        w = step5a(w);
        w = step5b(w);
        return w;
    }

    private static boolean isConsonant(String w, int i) {
        char c = w.charAt(i);
        return switch (c) {
            case 'a', 'e', 'i', 'o', 'u' -> false;
            case 'y' -> i == 0 || !isConsonant(w, i - 1);
            default -> true;
        };
    }

    /** Measure m: number of VC (vowel-consonant) sequences in w. */
    private static int measure(String w) {
        int m = 0, i = 0, n = w.length();
        while (i < n && isConsonant(w, i)) i++;
        while (i < n) {
            while (i < n && !isConsonant(w, i)) i++;
            if (i >= n) break;
            m++;
            while (i < n && isConsonant(w, i)) i++;
        }
        return m;
    }

    private static boolean containsVowel(String w) {
        for (int i = 0; i < w.length(); i++) {
            if (!isConsonant(w, i)) return true;
        }
        return false;
    }

    private static boolean endsWithDoubleConsonant(String w) {
        int n = w.length();
        return n >= 2 && w.charAt(n - 1) == w.charAt(n - 2) && isConsonant(w, n - 1);
    }

    private static boolean endsCvc(String w) {
        int n = w.length();
        if (n < 3) return false;
        char last = w.charAt(n - 1);
        if (last == 'w' || last == 'x' || last == 'y') return false;
        return isConsonant(w, n - 1) && !isConsonant(w, n - 2) && isConsonant(w, n - 3);
    }

    private static String step1a(String w) {
        if (w.endsWith("sses")) return w.substring(0, w.length() - 2);
        if (w.endsWith("ies")) return w.substring(0, w.length() - 2);
        if (w.endsWith("ss")) return w;
        if (w.endsWith("s") && w.length() > 1) return w.substring(0, w.length() - 1);
        return w;
    }

    private static String step1b(String w) {
        boolean secondOrThird = false;
        if (w.endsWith("eed")) {
            String stem = w.substring(0, w.length() - 3);
            return measure(stem) > 0 ? w.substring(0, w.length() - 1) : w;
        } else if (w.endsWith("ed")) {
            String stem = w.substring(0, w.length() - 2);
            if (containsVowel(stem)) { w = stem; secondOrThird = true; }
        } else if (w.endsWith("ing")) {
            String stem = w.substring(0, w.length() - 3);
            if (containsVowel(stem)) { w = stem; secondOrThird = true; }
        }
        if (secondOrThird) {
            if (w.endsWith("at") || w.endsWith("bl") || w.endsWith("iz")) return w + "e";
            if (endsWithDoubleConsonant(w)) {
                char c = w.charAt(w.length() - 1);
                if (c != 'l' && c != 's' && c != 'z') return w.substring(0, w.length() - 1);
            }
            if (measure(w) == 1 && endsCvc(w)) return w + "e";
        }
        return w;
    }

    private static String step1c(String w) {
        if (w.endsWith("y")) {
            String stem = w.substring(0, w.length() - 1);
            if (containsVowel(stem)) return stem + "i";
        }
        return w;
    }

    private static String replaceIfM(String w, String[][] rules, int minM) {
        for (String[] r : rules) {
            if (w.endsWith(r[0])) {
                String stem = w.substring(0, w.length() - r[0].length());
                return measure(stem) > minM ? stem + r[1] : w;
            }
        }
        return w;
    }

    private static String step2(String w) {
        String[][] rules = {
            {"ational", "ate"}, {"tional", "tion"}, {"enci", "ence"}, {"anci", "ance"},
            {"izer", "ize"}, {"abli", "able"}, {"alli", "al"}, {"entli", "ent"},
            {"eli", "e"}, {"ousli", "ous"}, {"ization", "ize"}, {"ation", "ate"},
            {"ator", "ate"}, {"alism", "al"}, {"iveness", "ive"}, {"fulness", "ful"},
            {"ousness", "ous"}, {"aliti", "al"}, {"iviti", "ive"}, {"biliti", "ble"}
        };
        return replaceIfM(w, rules, 0);
    }

    private static String step3(String w) {
        String[][] rules = {
            {"icate", "ic"}, {"ative", ""}, {"alize", "al"}, {"iciti", "ic"},
            {"ical", "ic"}, {"ful", ""}, {"ness", ""}
        };
        return replaceIfM(w, rules, 0);
    }

    private static String step4(String w) {
        String[] suffixes = {
            "al", "ance", "ence", "er", "ic", "able", "ible", "ant", "ement", "ment",
            "ent", "ion", "ou", "ism", "ate", "iti", "ous", "ive", "ize"
        };
        for (String suf : suffixes) {
            if (w.endsWith(suf)) {
                String stem = w.substring(0, w.length() - suf.length());
                if ("ion".equals(suf)) {
                    if (measure(stem) > 1 && !stem.isEmpty()
                            && (stem.endsWith("s") || stem.endsWith("t"))) return stem;
                    return w;
                }
                return measure(stem) > 1 ? stem : w;
            }
        }
        return w;
    }

    private static String step5a(String w) {
        if (w.endsWith("e")) {
            String stem = w.substring(0, w.length() - 1);
            int m = measure(stem);
            if (m > 1 || (m == 1 && !endsCvc(stem))) return stem;
        }
        return w;
    }

    private static String step5b(String w) {
        if (measure(w) > 1 && endsWithDoubleConsonant(w) && w.endsWith("l")) {
            return w.substring(0, w.length() - 1);
        }
        return w;
    }
}
