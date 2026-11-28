package com.kyr.storage;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Used in local dev mode (no Firebase). Data is lost on restart. */
public class InMemoryConversationStore implements ConversationStore {

    private record Conv(String id, String title, String area, long created, long updated, List<StoredMessage> msgs) {}

    private final Map<String, Map<String, Conv>> data = new ConcurrentHashMap<>();

    @Override
    public synchronized String append(String uid, String conversationId, String title, String legalArea, List<StoredMessage> messages) {
        Map<String, Conv> userConvs = data.computeIfAbsent(uid, k -> new ConcurrentHashMap<>());
        long now = System.currentTimeMillis();
        Conv c = conversationId == null ? null : userConvs.get(conversationId);
        if (c == null) {
            String id = UUID.randomUUID().toString();
            c = new Conv(id, title, legalArea, now, now, new ArrayList<>());
        }
        List<StoredMessage> msgs = new ArrayList<>(c.msgs());
        msgs.addAll(messages);
        Conv updated = new Conv(c.id(), c.title(), legalArea != null ? legalArea : c.area(), c.created(), now, msgs);
        userConvs.put(updated.id(), updated);
        return updated.id();
    }

    @Override
    public List<ConversationSummary> list(String uid) {
        return data.getOrDefault(uid, Map.of()).values().stream()
                .sorted(Comparator.comparingLong(Conv::updated).reversed())
                .map(c -> new ConversationSummary(c.id(), c.title(), c.area(), c.created(), c.updated()))
                .toList();
    }

    @Override
    public Optional<List<StoredMessage>> messages(String uid, String conversationId) {
        Conv c = data.getOrDefault(uid, Map.of()).get(conversationId);
        return c == null ? Optional.empty() : Optional.of(List.copyOf(c.msgs()));
    }

    @Override
    public boolean delete(String uid, String conversationId) {
        return data.getOrDefault(uid, new ConcurrentHashMap<>()).remove(conversationId) != null;
    }

    @Override
    public void deleteAll(String uid) {
        data.remove(uid);
    }
}
