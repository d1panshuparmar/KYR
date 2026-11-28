package com.kyr.knowledge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Okapi BM25 index. Runs fully in-process: no embedding service is needed, which keeps the
 * retriever deterministic, explainable (we can show why a section matched) and free to run.
 */
final class Bm25Index<T> {

    record Hit<T>(T item, double score) {}

    private static final double K1 = 1.4;
    private static final double B = 0.75;

    private final List<T> docs = new ArrayList<>();
    private final List<Map<String, Integer>> termFreqs = new ArrayList<>();
    private final List<Integer> lengths = new ArrayList<>();
    private final Map<String, Integer> docFreq = new HashMap<>();
    private double avgLen;

    Bm25Index(List<T> items, Function<T, String> textOf) {
        long total = 0;
        for (T item : items) {
            List<String> tokens = TextTokenizer.tokenize(textOf.apply(item));
            Map<String, Integer> tf = new HashMap<>();
            for (String t : tokens) tf.merge(t, 1, Integer::sum);
            for (String t : tf.keySet()) docFreq.merge(t, 1, Integer::sum);
            docs.add(item);
            termFreqs.add(tf);
            lengths.add(tokens.size());
            total += tokens.size();
        }
        avgLen = docs.isEmpty() ? 1 : (double) total / docs.size();
    }

    List<Hit<T>> search(String query, int k) {
        List<String> q = TextTokenizer.tokenize(query);
        List<Hit<T>> hits = new ArrayList<>();
        int n = docs.size();
        for (int i = 0; i < n; i++) {
            Map<String, Integer> tf = termFreqs.get(i);
            double score = 0;
            for (String term : q) {
                Integer f = tf.get(term);
                if (f == null) continue;
                int df = docFreq.getOrDefault(term, 0);
                double idf = Math.log(1 + (n - df + 0.5) / (df + 0.5));
                score += idf * (f * (K1 + 1)) / (f + K1 * (1 - B + B * lengths.get(i) / avgLen));
            }
            if (score > 0) hits.add(new Hit<>(docs.get(i), score));
        }
        hits.sort(Comparator.comparingDouble((Hit<T> h) -> h.score).reversed());
        return hits.size() > k ? hits.subList(0, k) : hits;
    }
}
