package com.kyr.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonValue;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.models.messages.CacheControlEphemeral;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.StructuredMessage;
import com.anthropic.models.messages.StructuredMessageCreateParams;
import com.anthropic.models.messages.TextBlockParam;
import com.kyr.config.KyrProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * Calls the configured LLM with the retrieved legal context and returns a schema-validated {@link LegalAnswer}.
 * Providers: Claude (Anthropic SDK) or any OpenAI-compatible API such as a free local Ollama server.
 */
@Service
public class LlmService {

    private static final Logger log = LoggerFactory.getLogger(LlmService.class);

    public record Turn(String role, String text) {}

    private final KyrProperties.Ai cfg;
    private final AnthropicClient client;
    private final OpenAiCompatibleClient openai;

    public LlmService(KyrProperties props) {
        this.cfg = props.ai();
        String provider = cfg.effectiveProvider();
        if (provider.equals("claude") && !cfg.claudeKeySet()) {
            log.warn("KYR_AI_PROVIDER=claude but ANTHROPIC_API_KEY is not set.");
        }
        this.client = provider.equals("claude") && cfg.claudeKeySet()
                ? AnthropicOkHttpClient.builder().apiKey(cfg.apiKey()).build() : null;
        this.openai = provider.equals("openai") && cfg.openai() != null ? new OpenAiCompatibleClient(cfg.openai()) : null;

        if (client != null) log.info("LLM provider: Claude ({})", cfg.model());
        else if (openai != null) log.info("LLM provider: OpenAI-compatible ({})", openai.describe());
        else log.warn("No LLM configured: assistant runs in offline (knowledge-base only) mode.");
    }

    public boolean enabled() { return client != null || openai != null; }

    /** Short name of the active provider, for the status endpoint. */
    public String providerName() { return client != null ? "claude" : openai != null ? "openai" : "none"; }

    /**
     * @return the answer, or empty if the model declined / failed (caller falls back to the offline answer).
     */
    public Optional<LegalAnswer> answer(List<Turn> history, String groundedUserMessage) {
        if (openai != null) return openai.answer(history, groundedUserMessage);
        if (client == null) return Optional.empty();

        MessageCreateParams.Builder base = MessageCreateParams.builder()
                .model(cfg.model())
                .maxTokens(cfg.maxTokens())
                // Static system prompt first so it can be served from the prompt cache.
                .systemOfTextBlockParams(List.of(TextBlockParam.builder()
                        .text(PromptBuilder.SYSTEM_PROMPT)
                        .cacheControl(CacheControlEphemeral.builder().build())
                        .build()))
                // Server-side refusal fallback: if the primary model declines, the API retries on a
                // model chosen for that refusal category instead of returning nothing.
                .putAdditionalHeader("anthropic-beta", "server-side-fallback-2026-07-01")
                .putAdditionalBodyProperty("fallbacks", JsonValue.from("default"));

        for (Turn t : history) {
            if ("assistant".equals(t.role())) base.addAssistantMessage(t.text());
            else base.addUserMessage(t.text());
        }
        base.addUserMessage(groundedUserMessage);

        StructuredMessageCreateParams<LegalAnswer> params = base.outputConfig(LegalAnswer.class).build();

        try {
            StructuredMessage<LegalAnswer> msg = client.messages().create(params);
            Optional<StopReason> stop = msg.stopReason();
            if (stop.isPresent() && stop.get().equals(StopReason.REFUSAL)) {
                log.info("Model declined the request");
                return Optional.empty();
            }
            if (stop.isPresent() && stop.get().equals(StopReason.MAX_TOKENS)) {
                log.warn("Answer hit max_tokens; using offline fallback");
                return Optional.empty();
            }
            return msg.content().stream()
                    .flatMap(cb -> cb.text().stream())
                    .map(typed -> typed.text())
                    .findFirst();
        } catch (RateLimitException e) {
            log.warn("Claude rate limit reached");
            return Optional.empty();
        } catch (AnthropicServiceException e) {
            log.error("Claude API error: status={} type={}", e.statusCode(), e.errorType().orElse(null));
            return Optional.empty();
        } catch (RuntimeException e) {
            log.error("LLM call failed: {}", e.toString());
            return Optional.empty();
        }
    }
}
