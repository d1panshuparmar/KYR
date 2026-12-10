package com.kyr.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Arrays;
import java.util.List;

@ConfigurationProperties(prefix = "kyr")
public record KyrProperties(
        String corsOrigins,
        Ai ai,
        Firebase firebase,
        Security security,
        Places places) {

    /**
     * @param provider "auto" (Claude when ANTHROPIC_API_KEY is set, otherwise the OpenAI-compatible
     *                 server), "claude", "openai" (any OpenAI-compatible API, e.g. Ollama/Groq/Gemini), or "none".
     */
    public record Ai(String provider, String apiKey, String model, long maxTokens, int topK, int historyTurns,
                     OpenAi openai, Embeddings embeddings) {
        public boolean claudeKeySet() { return apiKey != null && !apiKey.isBlank(); }

        public String effectiveProvider() {
            String p = provider == null ? "auto" : provider.trim().toLowerCase();
            if (p.equals("auto")) return claudeKeySet() ? "claude" : (openai != null ? "openai" : "none");
            return p;
        }
    }

    /** An OpenAI-compatible chat-completions endpoint (free: local Ollama, Groq, Gemini, OpenRouter). */
    public record OpenAi(String baseUrl, String apiKey, String model, int maxTokens, int timeoutSeconds) {}

    /** Ollama embedding endpoint used to augment lexical RAG retrieval with semantic search. */
    public record Embeddings(boolean enabled, String baseUrl, String model, int timeoutSeconds) {}

    public record Firebase(String credentialsPath, String projectId, String storageBucket) {}

    public record Security(String dataEncryptionKey, int rateLimitPerMinute, boolean allowGuestChat) {}

    /** @param nominatimUrl fallback search used when every Overpass mirror fails; blank disables it. */
    public record Places(String overpassUrl, int maxRadiusMeters, String nominatimUrl) {}

    public List<String> corsOriginList() {
        return Arrays.stream(corsOrigins.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }
}
