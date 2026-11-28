package com.kyr.storage;

import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Query;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.storage.Blob;
import com.google.cloud.storage.Bucket;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Files in Cloud Storage for Firebase at users/{uid}/documents/{docId}; metadata in Firestore at
 * users/{uid}/documents/{docId}. Files are never public: they are streamed through the backend
 * after the caller's identity is checked, and Storage rules deny direct client access.
 */
public class FirebaseDocumentStore implements DocumentStore {

    private final Firestore db;
    private final Bucket bucket;

    public FirebaseDocumentStore(Firestore db, Bucket bucket) {
        this.db = db;
        this.bucket = bucket;
    }

    private CollectionReference docs(String uid) {
        return db.collection("users").document(uid).collection("documents");
    }

    private static String path(String uid, String id) { return "users/" + uid + "/documents/" + id; }

    @Override
    public DocumentMeta save(String uid, String fileName, String contentType, byte[] bytes, String note) {
        try {
            DocumentReference ref = docs(uid).document();
            bucket.create(path(uid, ref.getId()), bytes, contentType);
            long now = System.currentTimeMillis();
            ref.set(Map.of("fileName", fileName, "contentType", contentType, "size", (long) bytes.length,
                    "note", note == null ? "" : note, "uploadedAt", now)).get();
            return new DocumentMeta(ref.getId(), fileName, contentType, bytes.length, note, now);
        } catch (Exception e) {
            throw new StorageException("Upload failed", e);
        }
    }

    @Override
    public List<DocumentMeta> list(String uid) {
        try {
            List<DocumentMeta> out = new ArrayList<>();
            for (QueryDocumentSnapshot d : docs(uid).orderBy("uploadedAt", Query.Direction.DESCENDING).get().get()) {
                out.add(meta(d));
            }
            return out;
        } catch (Exception e) {
            throw new StorageException("Could not list documents", e);
        }
    }

    @Override
    public Optional<DocumentContent> get(String uid, String id) {
        try {
            DocumentSnapshot d = docs(uid).document(id).get().get();
            if (!d.exists()) return Optional.empty();
            Blob blob = bucket.get(path(uid, id));
            if (blob == null) return Optional.empty();
            return Optional.of(new DocumentContent(meta(d), blob.getContent()));
        } catch (Exception e) {
            throw new StorageException("Could not read document", e);
        }
    }

    @Override
    public boolean delete(String uid, String id) {
        try {
            DocumentReference ref = docs(uid).document(id);
            if (!ref.get().get().exists()) return false;
            Blob blob = bucket.get(path(uid, id));
            if (blob != null) blob.delete();
            ref.delete().get();
            return true;
        } catch (Exception e) {
            throw new StorageException("Could not delete document", e);
        }
    }

    @Override
    public void deleteAll(String uid) {
        for (Blob b : bucket.list(com.google.cloud.storage.Storage.BlobListOption.prefix("users/" + uid + "/")).iterateAll()) {
            b.delete();
        }
        // Firestore metadata is removed by ConversationStore.deleteAll (recursive delete of users/{uid}).
    }

    private static DocumentMeta meta(DocumentSnapshot d) {
        Long size = d.getLong("size");
        Long at = d.getLong("uploadedAt");
        return new DocumentMeta(d.getId(), d.getString("fileName"), d.getString("contentType"),
                size == null ? 0 : size, d.getString("note"), at == null ? 0 : at);
    }
}
