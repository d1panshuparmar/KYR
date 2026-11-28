package com.kyr.storage;

import java.util.List;
import java.util.Optional;

/** Private evidence locker: users can keep copies of their legal documents (notices, receipts, FIR copies). */
public interface DocumentStore {

    record DocumentMeta(String id, String fileName, String contentType, long size, String note, long uploadedAt) {}

    record DocumentContent(DocumentMeta meta, byte[] bytes) {}

    DocumentMeta save(String uid, String fileName, String contentType, byte[] bytes, String note);

    List<DocumentMeta> list(String uid);

    Optional<DocumentContent> get(String uid, String id);

    boolean delete(String uid, String id);

    void deleteAll(String uid);
}
