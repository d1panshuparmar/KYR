package com.kyr.storage;

import java.util.List;
import java.util.Optional;

/** Persists a signed-in user's conversations. All methods are scoped to a uid. */
public interface ConversationStore {

    record ConversationSummary(String id, String title, String legalArea, long createdAt, long updatedAt) {}

    /** role = "user" | "assistant"; answerJson is the structured answer for assistant turns (may be null). */
    record StoredMessage(String role, String text, String answerJson, long timestamp) {}

    /** Creates the conversation if conversationId is null/unknown. Returns the conversation id. */
    String append(String uid, String conversationId, String title, String legalArea, List<StoredMessage> messages);

    List<ConversationSummary> list(String uid);

    Optional<List<StoredMessage>> messages(String uid, String conversationId);

    boolean delete(String uid, String conversationId);

    void deleteAll(String uid);
}
