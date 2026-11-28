package com.kyr.storage;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class InMemoryDocumentStore implements DocumentStore {

    private final Map<String, Map<String, DocumentContent>> data = new ConcurrentHashMap<>();

    @Override
    public DocumentMeta save(String uid, String fileName, String contentType, byte[] bytes, String note) {
        var meta = new DocumentMeta(UUID.randomUUID().toString(), fileName, contentType, bytes.length, note, System.currentTimeMillis());
        data.computeIfAbsent(uid, k -> new ConcurrentHashMap<>()).put(meta.id(), new DocumentContent(meta, bytes));
        return meta;
    }

    @Override
    public List<DocumentMeta> list(String uid) {
        return data.getOrDefault(uid, Map.of()).values().stream().map(DocumentContent::meta)
                .sorted(Comparator.comparingLong(DocumentMeta::uploadedAt).reversed()).toList();
    }

    @Override
    public Optional<DocumentContent> get(String uid, String id) {
        return Optional.ofNullable(data.getOrDefault(uid, Map.of()).get(id));
    }

    @Override
    public boolean delete(String uid, String id) {
        var m = data.get(uid);
        return m != null && m.remove(id) != null;
    }

    @Override
    public void deleteAll(String uid) { data.remove(uid); }
}
