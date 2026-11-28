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

    public record Ai(String apiKey, String model, long maxTokens, int topK, int historyTurns) {
        public boolean enabled() { return apiKey != null && !apiKey.isBlank(); }
    }

    public record Firebase(String credentialsPath, String projectId, String storageBucket) {}

    public record Security(String dataEncryptionKey, int rateLimitPerMinute, boolean allowGuestChat) {}

    public record Places(String overpassUrl, int maxRadiusMeters) {}

    public List<String> corsOriginList() {
        return Arrays.stream(corsOrigins.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }
}
