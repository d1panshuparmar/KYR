package com.kyr.chat;

import com.kyr.ai.LegalAnswer;
import com.kyr.knowledge.KnowledgeModels.Helpline;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

public final class ChatDtos {
    private ChatDtos() {}

    public record GuestTurn(
            @Pattern(regexp = "user|assistant") String role,
            @Size(max = 4000) String text) {}

    public record ChatRequest(
            @NotBlank @Size(max = 4000) String message,
            @Pattern(regexp = "[A-Za-z0-9_-]{1,64}") String conversationId,
            @Pattern(regexp = "en|hi") String language,
            @Size(max = 60) String state,
            /** Only used for guests (signed-in history is loaded from the database). */
            @Valid @Size(max = 12) List<GuestTurn> guestHistory) {}

    public record Citation(String provisionId, String act, String section, String title, String sourceUrl,
                           /** true when the provision exists in the curated knowledge base. */
                           boolean verified) {}

    public record AreaGuess(String id, String name, double confidence) {}

    public record ChatResponse(
            String conversationId,
            /** "ai" (Claude + knowledge base) or "offline" (knowledge base only). */
            String mode,
            LegalAnswer answer,
            List<Citation> citations,
            List<AreaGuess> classifier,
            List<Helpline> helplines,
            boolean persisted,
            String disclaimer) {}
}
