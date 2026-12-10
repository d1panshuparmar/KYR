package com.kyr.ai;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.kyr.ai.LlmService.Turn;
import com.kyr.config.KyrProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Client for any OpenAI-compatible chat-completions API. This covers free options such as a local
 * Ollama server, Groq, Google Gemini (OpenAI-compatible endpoint) and OpenRouter's free models.
 *
 * <p>The answer is requested as JSON matching the {@link LegalAnswer} schema. Servers that reject
 * {@code json_schema} response formats are retried with plain JSON mode; the schema is also written
 * into the system prompt so smaller models know the expected shape either way.
 */
class OpenAiCompatibleClient {

    private static final Logger log = LoggerFactory.getLogger(OpenAiCompatibleClient.class);

    private final KyrProperties.OpenAi cfg;
    private final HttpClient http;
    private final ObjectMapper mapper = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
            .configure(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES, false);
    private final ObjectNode schema;
    private final String systemPrompt;

    OpenAiCompatibleClient(KyrProperties.OpenAi cfg) {
        this.cfg = cfg;
        this.http = HttpClient.newBuilder().build();
        this.schema = schemaFor(LegalAnswer.class);
        this.systemPrompt = PromptBuilder.SYSTEM_PROMPT + """

                Output format: reply with ONE JSON object and nothing else (no markdown, no code fences). \
                It must match this JSON schema; include every property, using "" or [] when you have nothing:
                """ + schema.toString() + """

                Keep the answer concise so the complete JSON fits in one response. Include at most 3 relevant laws,
                4 action steps, 3 documents, and 3 items in each remaining list. Keep each law explanation to 2
                sentences or fewer. Do not repeat the same advice across fields; never omit urgent safety guidance.
                """;
    }

    String describe() { return cfg.model() + " @ " + cfg.baseUrl(); }

    Optional<LegalAnswer> answer(List<Turn> history, String groundedUserMessage) {
        ArrayNode messages = mapper.createArrayNode();
        messages.addObject().put("role", "system").put("content", systemPrompt);
        for (Turn t : history) {
            messages.addObject().put("role", "assistant".equals(t.role()) ? "assistant" : "user").put("content", t.text());
        }
        messages.addObject().put("role", "user").put("content", groundedUserMessage);

        try {
            HttpResponse<String> res = post(body(messages, true));
            if (res.statusCode() == 400 || res.statusCode() == 422) {
                log.info("Server rejected json_schema response format ({}); retrying with JSON mode", res.statusCode());
                res = post(body(messages, false));
            }
            if (res.statusCode() / 100 != 2) {
                log.error("LLM API error: status={} body={}", res.statusCode(), abbreviate(res.body()));
                return Optional.empty();
            }
            JsonNode response = mapper.readTree(res.body());
            JsonNode choice = isLocalOllama() ? response : response.path("choices").path(0);
            if ("length".equals(choice.path(isLocalOllama() ? "done_reason" : "finish_reason").asText())) {
                log.warn("Answer hit max_tokens; returning no answer");
                return Optional.empty();
            }
            String content = stripFences(choice.path("message").path("content").asText(""));
            if (content.isBlank()) {
                log.warn("LLM returned an empty answer");
                return Optional.empty();
            }
            return Optional.of(normalize(mapper.readValue(content, LegalAnswer.class)));
        } catch (java.net.ConnectException e) {
            log.warn("LLM server not reachable at {}. Is it running?", cfg.baseUrl());
            return Optional.empty();
        } catch (java.net.http.HttpTimeoutException e) {
            log.warn("LLM call timed out after {}s", cfg.timeoutSeconds());
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (Exception e) {
            log.error("LLM call failed: {}", e.toString());
            return Optional.empty();
        }
    }

    private ObjectNode body(ArrayNode messages, boolean withSchema) {
        ObjectNode body = mapper.createObjectNode();
        body.put("model", cfg.model());
        body.set("messages", messages);
        if (isLocalOllama()) {
            body.put("stream", false);
            ObjectNode options = body.putObject("options").put("temperature", 0.2);
            options.put("num_ctx", 8192);
            if (cfg.maxTokens() > 0) options.put("num_predict", cfg.maxTokens());
            if (withSchema) body.set("format", schema);
            else body.put("format", "json");
            return body;
        }
        body.put("temperature", 0.2);
        if (cfg.maxTokens() > 0) body.put("max_tokens", cfg.maxTokens());
        ObjectNode format = body.putObject("response_format");
        if (withSchema) {
            format.put("type", "json_schema");
            ObjectNode js = format.putObject("json_schema");
            js.put("name", "legal_answer");
            js.put("strict", true);
            js.set("schema", schema);
        } else {
            format.put("type", "json_object");
        }
        return body;
    }

    private HttpResponse<String> post(ObjectNode body) throws Exception {
        String base = cfg.baseUrl().replaceAll("/+$", "");
        String url = isLocalOllama()
                ? base.replaceFirst("/v1$", "") + "/api/chat"
                : base + "/chat/completions";
        HttpRequest.Builder req = HttpRequest.newBuilder(URI.create(url));
        if (cfg.timeoutSeconds() > 0) req.timeout(Duration.ofSeconds(cfg.timeoutSeconds()));
        req
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)));
        if (cfg.apiKey() != null && !cfg.apiKey().isBlank()) req.header("Authorization", "Bearer " + cfg.apiKey());
        return http.send(req.build(), HttpResponse.BodyHandlers.ofString());
    }

    private boolean isLocalOllama() {
        String base = cfg.baseUrl() == null ? "" : cfg.baseUrl().toLowerCase();
        return base.matches("https?://(localhost|127\\.0\\.0\\.1)(:\\d+)?(/v1)?/?");
    }

    // ---------------------------------------------------------------- helpers

    private static String stripFences(String s) {
        String t = s.trim();
        if (t.startsWith("```")) {
            t = t.replaceFirst("^```[a-zA-Z]*\\s*", "").replaceFirst("\\s*```$", "");
        }
        int start = t.indexOf('{'), end = t.lastIndexOf('}');
        return start >= 0 && end > start ? t.substring(start, end + 1) : t;
    }

    private static String abbreviate(String s) {
        return s == null ? "" : s.length() > 500 ? s.substring(0, 500) + "..." : s;
    }

    /** Smaller models sometimes leave fields out; replace nulls so the rest of the pipeline is safe. */
    static LegalAnswer normalize(LegalAnswer a) {
        List<LegalAnswer.AppliedLaw> laws = list(a.applicableLaws()).stream()
                .filter(l -> l != null)
                .map(l -> new LegalAnswer.AppliedLaw(str(l.provisionId()).isEmpty() ? "external" : l.provisionId(),
                        str(l.act()), str(l.section()), str(l.title()), str(l.explanation()),
                        str(l.annotation()), str(l.howItApplies())))
                .toList();
        List<LegalAnswer.ActionStep> steps = new ArrayList<>();
        int i = 1;
        for (LegalAnswer.ActionStep s : list(a.steps())) {
            if (s == null) continue;
            steps.add(new LegalAnswer.ActionStep(s.order() > 0 ? s.order() : i, str(s.title()), str(s.details()),
                    str(s.timeline()), str(s.authority())));
            i++;
        }
        List<LegalAnswer.RequiredDocument> docs = list(a.documents()).stream()
                .filter(d -> d != null)
                .map(d -> new LegalAnswer.RequiredDocument(str(d.name()), str(d.purpose()), str(d.howToObtain())))
                .toList();
        String area = str(a.legalArea()).isEmpty() ? "general" : a.legalArea();
        return new LegalAnswer(str(a.understanding()), area, str(a.legalAreaName()), strings(a.subIssues()),
                laws, steps, docs, strings(a.informationNeeded()), strings(a.urgentWarnings()),
                places(a.placesToVisit()), strings(a.followUpQuestions()), a.needsLawyer(),
                str(a.spokenSummary()).isEmpty() ? str(a.understanding()) : a.spokenSummary());
    }

    /** Maps free-text place names ("Civil court", "DLSA office") onto the app's fixed place categories. */
    static List<String> places(List<String> raw) {
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        for (String s : strings(raw)) {
            String p = s.toLowerCase();
            if (p.matches("court|police|legal_aid|lawyer|consumer_commission|labour_office|government_office|notary")) out.add(p);
            else if (p.contains("consumer")) out.add("consumer_commission");
            else if (p.contains("legal aid") || p.contains("legal service") || p.contains("dlsa") || p.contains("nalsa")) out.add("legal_aid");
            else if (p.contains("police") || p.contains("cyber cell")) out.add("police");
            else if (p.contains("court") || p.contains("tribunal") || p.contains("lok adalat")) out.add("court");
            else if (p.contains("lawyer") || p.contains("advocate")) out.add("lawyer");
            else if (p.contains("labour") || p.contains("labor")) out.add("labour_office");
            else if (p.contains("notary")) out.add("notary");
            else if (p.contains("office") || p.contains("authority") || p.contains("tahsil") || p.contains("collector")) out.add("government_office");
        }
        return List.copyOf(out);
    }

    private static String str(String s) { return s == null ? "" : s; }

    private static <T> List<T> list(List<T> l) { return l == null ? List.of() : l; }

    private static List<String> strings(List<String> l) {
        return list(l).stream().filter(s -> s != null && !s.isBlank()).toList();
    }

    /** Builds a strict JSON schema from a record, using its @JsonPropertyDescription annotations. */
    static ObjectNode schemaFor(Class<?> record) {
        ObjectMapper m = new ObjectMapper();
        ObjectNode node = m.createObjectNode();
        node.put("type", "object");
        ObjectNode props = node.putObject("properties");
        ArrayNode required = node.putArray("required");
        for (RecordComponent rc : record.getRecordComponents()) {
            ObjectNode p = typeSchema(rc.getGenericType());
            JsonPropertyDescription d = rc.getAccessor().getAnnotation(JsonPropertyDescription.class);
            if (d != null) p.put("description", d.value());
            int maxItems = maxItems(record, rc.getName());
            if (maxItems > 0) p.put("maxItems", maxItems);
            int maxLength = maxLength(record, rc.getName());
            if (maxLength > 0) p.put("maxLength", maxLength);
            if (maxItems > 0 && p.path("items").path("type").asText().equals("string")) {
                ((ObjectNode) p.get("items")).put("maxLength", maxStringItemLength(rc.getName()));
            }
            props.set(rc.getName(), p);
            required.add(rc.getName());
        }
        node.put("additionalProperties", false);
        return node;
    }

    private static ObjectNode typeSchema(Type t) {
        ObjectNode n = new ObjectMapper().createObjectNode();
        if (t instanceof ParameterizedType pt && pt.getRawType() == List.class) {
            n.put("type", "array");
            n.set("items", typeSchema(pt.getActualTypeArguments()[0]));
        } else if (t == String.class) {
            n.put("type", "string");
        } else if (t == boolean.class || t == Boolean.class) {
            n.put("type", "boolean");
        } else if (t == int.class || t == Integer.class || t == long.class || t == Long.class) {
            n.put("type", "integer");
        } else if (t instanceof Class<?> c && c.isRecord()) {
            return schemaFor(c);
        } else {
            n.put("type", "string");
        }
        return n;
    }

    private static int maxItems(Class<?> record, String field) {
        if (record != LegalAnswer.class) return 0;
        return switch (field) {
            case "subIssues", "informationNeeded", "urgentWarnings", "followUpQuestions",
                    "applicableLaws", "documents" -> 3;
            case "steps" -> 4;
            case "placesToVisit" -> 5;
            default -> 0;
        };
    }

    private static int maxLength(Class<?> record, String field) {
        if (record == LegalAnswer.class) {
            return switch (field) {
                case "understanding", "spokenSummary" -> 220;
                case "legalArea" -> 60;
                case "legalAreaName" -> 100;
                default -> 0;
            };
        }
        if (record == LegalAnswer.AppliedLaw.class) {
            return switch (field) {
                case "provisionId" -> 80;
                case "act" -> 120;
                case "section" -> 100;
                case "title" -> 140;
                case "explanation", "annotation", "howItApplies" -> 200;
                default -> 0;
            };
        }
        if (record == LegalAnswer.ActionStep.class) {
            return switch (field) {
                case "title" -> 100;
                case "details" -> 200;
                case "timeline" -> 80;
                case "authority" -> 100;
                default -> 0;
            };
        }
        if (record == LegalAnswer.RequiredDocument.class) {
            return switch (field) {
                case "name" -> 120;
                case "purpose", "howToObtain" -> 160;
                default -> 0;
            };
        }
        return 0;
    }

    private static int maxStringItemLength(String field) {
        return switch (field) {
            case "subIssues" -> 80;
            case "informationNeeded", "followUpQuestions" -> 120;
            case "urgentWarnings" -> 160;
            case "placesToVisit" -> 40;
            default -> 120;
        };
    }
}
