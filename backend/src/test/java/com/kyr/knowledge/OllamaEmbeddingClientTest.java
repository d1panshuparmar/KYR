package com.kyr.knowledge;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kyr.config.KyrProperties;
import com.kyr.knowledge.KnowledgeModels.Provision;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class OllamaEmbeddingClientTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final AtomicInteger requestCount = new AtomicInteger();
    private final AtomicReference<JsonNode> lastRequest = new AtomicReference<>();
    private HttpServer server;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/embed", exchange -> {
            JsonNode request = mapper.readTree(exchange.getRequestBody());
            lastRequest.set(request);
            requestCount.incrementAndGet();
            var embeddings = mapper.createArrayNode();
            for (JsonNode input : request.path("input")) {
                String text = input.asText();
                if (text.startsWith("search_query:")) embeddings.add(mapper.createArrayNode().add(1).add(0));
                else if (text.contains("deposit")) embeddings.add(mapper.createArrayNode().add(0.8).add(0.6));
                else embeddings.add(mapper.createArrayNode().add(0).add(1));
            }
            byte[] body = mapper.createObjectNode().set("embeddings", embeddings).toString()
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void ranksSemanticallyRelevantProvisionAndCachesDocumentVectors() throws Exception {
        var client = new OllamaEmbeddingClient(new KyrProperties.Embeddings(
                true, baseUrl(), "nomic-embed-text:latest", 5));
        Provision deposit = provision("deposit", "Tenant security deposit return");
        Provision other = provision("other", "Police complaint process");

        var first = client.search("landlord kept my rent deposit", List.of(deposit, other), 2);
        var second = client.search("refund rent deposit", List.of(deposit, other), 2);

        assertThat(first).extracting(hit -> hit.provision().id()).containsExactly("deposit", "other");
        assertThat(second).extracting(hit -> hit.provision().id()).containsExactly("deposit", "other");
        assertThat(requestCount).hasValue(3);
        assertThat(lastRequest.get().path("model").asText()).isEqualTo("nomic-embed-text:latest");
        assertThat(lastRequest.get().path("input").get(0).asText()).startsWith("search_query:");
    }

    @Test
    void semanticRetrievalAddsKnowledgeWhenBm25HasNoMatch() throws Exception {
        var embeddings = new KyrProperties.Embeddings(true, baseUrl(), "nomic-embed-text:latest", 5);
        var ai = new KyrProperties.Ai("none", "", "", 128, 1, 2, null, embeddings);
        var knowledgeBase = new KnowledgeBaseService(new KyrProperties("", ai, null, null, null));
        knowledgeBase.load();
        assertThat(knowledgeBase.search("zxqv qqqzz", 40)).isEmpty();

        var retrieval = knowledgeBase.retrieve("zxqv qqqzz", 1);

        assertThat(retrieval.provisions()).isNotEmpty();
        assertThat(requestCount).hasValue(2);
    }

    private Provision provision(String id, String title) {
        return new Provision(id, "Test Act", "s.1", title, title, "", "", List.of(), "", "test");
    }

    private String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }
}
