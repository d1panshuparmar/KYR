package com.kyr.knowledge;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.kyr.config.KyrProperties;
import com.kyr.knowledge.KnowledgeModels.Provision;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class OllamaEmbeddingClient {

    record Hit(Provision provision, double score) {}

    private final KyrProperties.Embeddings cfg;
    private final HttpClient http;
    private final ObjectMapper mapper = new ObjectMapper();
    private List<String> indexedIds = List.of();
    private List<float[]> documentVectors = List.of();
    private long retryAfterMillis;

    OllamaEmbeddingClient(KyrProperties.Embeddings cfg) {
        this.cfg = cfg;
        this.http = HttpClient.newBuilder().build();
    }

    synchronized List<Hit> search(String query, List<Provision> provisions, int topK)
            throws IOException, InterruptedException {
        if (!cfg.enabled() || query == null || query.isBlank() || topK < 1
                || System.currentTimeMillis() < retryAfterMillis) {
            return List.of();
        }

        try {
            ensureDocumentsIndexed(provisions);
            float[] queryVector = embed(List.of("search_query: " + query)).get(0);
            List<Hit> hits = new ArrayList<>(provisions.size());
            for (int i = 0; i < provisions.size(); i++) {
                hits.add(new Hit(provisions.get(i), cosine(queryVector, documentVectors.get(i))));
            }
            return hits.stream()
                    .sorted(Comparator.comparingDouble(Hit::score).reversed())
                    .limit(topK)
                    .toList();
        } catch (IOException e) {
            retryAfterMillis = System.currentTimeMillis() + 60_000;
            throw e;
        }
    }

    private void ensureDocumentsIndexed(List<Provision> provisions) throws IOException, InterruptedException {
        List<String> ids = provisions.stream().map(Provision::id).toList();
        if (ids.equals(indexedIds)) return;

        List<String> documents = provisions.stream()
                .map(p -> "search_document: " + String.join(" ",
                        p.act(), p.section(), p.title(), p.text(),
                        p.annotation() == null ? "" : p.annotation(),
                        String.join(" ", p.keywords())))
                .toList();
        List<float[]> vectors = embed(documents);
        indexedIds = ids;
        documentVectors = vectors;
    }

    private List<float[]> embed(List<String> input) throws IOException, InterruptedException {
        ObjectNode body = mapper.createObjectNode().put("model", cfg.model());
        ArrayNode inputNode = body.putArray("input");
        input.forEach(inputNode::add);

        String baseUrl = cfg.baseUrl().replaceAll("/+$", "");
        HttpRequest.Builder requestBuilder = HttpRequest.newBuilder(URI.create(baseUrl + "/api/embed"));
        if (cfg.timeoutSeconds() > 0) requestBuilder.timeout(Duration.ofSeconds(cfg.timeoutSeconds()));
        HttpRequest request = requestBuilder.header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)))
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() / 100 != 2) {
            throw new IOException("Ollama embeddings returned HTTP " + response.statusCode());
        }

        JsonNode embeddings = mapper.readTree(response.body()).path("embeddings");
        if (!embeddings.isArray() || embeddings.size() != input.size()) {
            throw new IOException("Ollama returned an unexpected number of embeddings");
        }

        List<float[]> vectors = new ArrayList<>(embeddings.size());
        int dimensions = -1;
        for (JsonNode embedding : embeddings) {
            if (!embedding.isArray() || embedding.isEmpty()
                    || (dimensions >= 0 && embedding.size() != dimensions)) {
                throw new IOException("Ollama returned an invalid embedding vector");
            }
            dimensions = embedding.size();
            float[] vector = new float[dimensions];
            for (int i = 0; i < dimensions; i++) {
                JsonNode value = embedding.get(i);
                if (!value.isNumber() || !Float.isFinite(value.floatValue())) {
                    throw new IOException("Ollama returned a non-numeric embedding value");
                }
                vector[i] = value.floatValue();
            }
            vectors.add(vector);
        }
        return List.copyOf(vectors);
    }

    private static double cosine(float[] a, float[] b) throws IOException {
        if (a.length != b.length) throw new IOException("Ollama embedding dimensions do not match");
        double dot = 0, normA = 0, normB = 0;
        for (int i = 0; i < a.length; i++) {
            dot += (double) a[i] * b[i];
            normA += (double) a[i] * a[i];
            normB += (double) b[i] * b[i];
        }
        if (normA == 0 || normB == 0) throw new IOException("Ollama returned a zero-length embedding");
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }
}
