package com.kyr.knowledge;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Lowercasing tokenizer with stop-word removal and light English stemming (Unicode-aware, so Hindi tokens pass through). */
final class TextTokenizer {

    private static final Set<String> STOP = Set.of(
            "a", "an", "the", "and", "or", "of", "to", "in", "on", "for", "is", "are", "was", "were", "be", "been",
            "it", "my", "me", "i", "we", "our", "you", "your", "he", "she", "they", "them", "his", "her", "their",
            "this", "that", "these", "those", "with", "by", "at", "from", "as", "not", "no", "do", "does", "did",
            "have", "has", "had", "can", "could", "will", "would", "should", "what", "which", "who", "how", "when",
            "where", "why", "so", "if", "but", "about", "into", "any", "some", "there", "here", "am", "also", "very",
            "under", "per", "him", "us", "after", "before", "because", "want", "need", "please", "help", "tell");

    private TextTokenizer() {}

    static List<String> tokenize(String text) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        String norm = Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        for (String raw : norm.split("[^\\p{L}\\p{M}\\p{N}]+")) {
            if (raw.length() < 2 || STOP.contains(raw)) continue;
            out.add(stem(raw));
        }
        return out;
    }

    static String stem(String w) {
        if (!w.chars().allMatch(c -> c < 128)) return w; // leave non-latin scripts untouched
        if (w.length() > 5 && w.endsWith("ies")) return w.substring(0, w.length() - 3) + "y";
        if (w.length() > 5 && w.endsWith("ing")) return w.substring(0, w.length() - 3);
        if (w.length() > 4 && w.endsWith("ed")) return w.substring(0, w.length() - 2);
        if (w.length() > 4 && w.endsWith("es") && !w.endsWith("ses")) return w.substring(0, w.length() - 2);
        if (w.length() > 3 && w.endsWith("s") && !w.endsWith("ss")) return w.substring(0, w.length() - 1);
        return w;
    }
}
