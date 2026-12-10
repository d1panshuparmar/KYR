package com.kyr.chat;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kyr.ai.LegalAnswer;
import com.kyr.ai.LlmService;
import com.kyr.ai.LlmService.Turn;
import com.kyr.ai.PromptBuilder;
import com.kyr.chat.ChatDtos.AreaGuess;
import com.kyr.chat.ChatDtos.ChatRequest;
import com.kyr.chat.ChatDtos.ChatResponse;
import com.kyr.chat.ChatDtos.Citation;
import com.kyr.config.KyrProperties;
import com.kyr.knowledge.KnowledgeBaseService;
import com.kyr.knowledge.KnowledgeModels.Helpline;
import com.kyr.knowledge.KnowledgeModels.Procedure;
import com.kyr.security.AuthUser;
import com.kyr.security.PiiRedactor;
import com.kyr.storage.ConversationStore;
import com.kyr.storage.ConversationStore.StoredMessage;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * The RAG pipeline:
 * redact PII -> classify legal area + retrieve provisions (BM25) -> ground Claude with that context ->
 * validate citations against the knowledge base -> persist (signed-in users only, encrypted).
 */
@Service
public class ChatService {

    static final String DISCLAIMER = "KYR provides legal information, not legal advice. Laws and their interpretation "
            + "change and vary by State; verify sections on indiacode.nic.in and consult a lawyer or your District Legal "
            + "Services Authority (free legal aid: 15100) before acting. In an emergency call 112.";

    private final KnowledgeBaseService kb;
    private final LlmService llm;
    private final ConversationStore store;
    private final KyrProperties props;
    private final ObjectMapper mapper = new ObjectMapper();

    public ChatService(KnowledgeBaseService kb, LlmService llm, ConversationStore store, KyrProperties props) {
        this.kb = kb;
        this.llm = llm;
        this.store = store;
        this.props = props;
    }

    public ChatResponse chat(AuthUser user, ChatRequest req) {
        String language = req.language() == null ? "en" : req.language();
        String safeMessage = PiiRedactor.redact(req.message().trim());

        // History for multi-turn context
        List<Turn> history = new ArrayList<>();
        String conversationId = user.guest() ? null : req.conversationId();
        String retrievalQuery = safeMessage;
        if (!user.guest() && conversationId != null) {
            Optional<List<StoredMessage>> stored = store.messages(user.uid(), conversationId);
            if (stored.isEmpty()) conversationId = null; // unknown id -> start a new conversation
            else stored.get().forEach(m -> history.add(new Turn(m.role(), PiiRedactor.redact(m.text()))));
        } else if (user.guest() && req.guestHistory() != null) {
            req.guestHistory().forEach(t -> history.add(new Turn(t.role(), PiiRedactor.redact(t.text()))));
        }
        List<Turn> recent = trimHistory(history, props.ai().historyTurns());
        // Short follow-ups ("what documents do I need?") are retrieved together with the previous user turn.
        if (safeMessage.length() < 120) {
            String prevUser = recent.stream().filter(t -> "user".equals(t.role())).map(Turn::text)
                    .reduce((a, b) -> b).orElse("");
            retrievalQuery = prevUser + " " + safeMessage;
        }

        // Retrieval
        var retrieval = kb.retrieve(retrievalQuery, props.ai().topK());
        String primaryArea = retrieval.primary().map(a -> a.area().id()).orElse(null);
        Optional<Procedure> procedure = primaryArea == null ? Optional.empty() : kb.procedure(primaryArea);

        // Generation
        String grounded = PromptBuilder.buildContext(safeMessage, retrieval, kb.areas(), procedure, language, req.state());
        LegalAnswer answer = llm.answer(recent, grounded).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "The local language model did not return an answer. Check the backend log and Ollama status, then try again."));

        // Procedure/helplines follow the area the model settled on (it may override the classifier)
        String finalArea = kb.area(answer.legalArea()).isPresent() ? answer.legalArea() : primaryArea;
        List<Helpline> helplines = new ArrayList<>(finalArea == null ? List.of()
                : kb.procedure(finalArea).map(Procedure::helplines).orElse(List.of()));
        if (helplines.stream().noneMatch(h -> "15100".equals(h.number()))) {
            helplines.add(new Helpline("NALSA free legal aid", "15100", "https://nalsa.gov.in"));
        }

        // Citation validation: every cited provision is checked against the curated KB
        List<Citation> citations = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (var law : answer.applicableLaws()) {
            var p = kb.provision(law.provisionId());
            if (p.isPresent() && seen.add(p.get().id())) {
                var pv = p.get();
                citations.add(new Citation(pv.id(), pv.act(), pv.section(), pv.title(), pv.sourceUrl(), true));
            } else if (p.isEmpty()) {
                citations.add(new Citation("external", law.act(), law.section(), law.title(), "https://www.indiacode.nic.in", false));
            }
        }

        List<AreaGuess> guesses = retrieval.areas().stream()
                .map(a -> new AreaGuess(a.area().id(), a.area().name(), round(a.confidence()))).toList();

        // Persistence (signed-in users only)
        boolean persisted = false;
        if (!user.guest()) {
            String title = req.message().length() > 60 ? req.message().substring(0, 57) + "..." : req.message();
            long now = System.currentTimeMillis();
            conversationId = store.append(user.uid(), conversationId, PiiRedactor.redact(title), finalArea, List.of(
                    new StoredMessage("user", req.message(), null, now),
                    new StoredMessage("assistant", answer.spokenSummary(), toJson(answer), now + 1)));
            persisted = true;
        }

        return new ChatResponse(conversationId, "ai", answer, citations, guesses, helplines, persisted, DISCLAIMER);
    }

    private static List<Turn> trimHistory(List<Turn> all, int turns) {
        int keep = Math.max(0, turns * 2);
        List<Turn> tail = all.size() > keep ? all.subList(all.size() - keep, all.size()) : all;
        List<Turn> out = new ArrayList<>(tail);
        // Messages API requires the first message to be from the user
        while (!out.isEmpty() && !"user".equals(out.get(0).role())) out.remove(0);
        // and roles to alternate; merge accidental duplicates
        List<Turn> merged = new ArrayList<>();
        for (Turn t : out) {
            if (!merged.isEmpty() && merged.get(merged.size() - 1).role().equals(t.role())) {
                Turn last = merged.remove(merged.size() - 1);
                merged.add(new Turn(t.role(), last.text() + "\n" + t.text()));
            } else merged.add(t);
        }
        // the grounded user message is appended next, so history must end with an assistant turn
        if (!merged.isEmpty() && "user".equals(merged.get(merged.size() - 1).role())) merged.remove(merged.size() - 1);
        return merged;
    }

    private String toJson(LegalAnswer a) {
        try { return mapper.writeValueAsString(a); } catch (JsonProcessingException e) { return null; }
    }

    private static double round(double d) { return Math.round(d * 100) / 100.0; }
}
