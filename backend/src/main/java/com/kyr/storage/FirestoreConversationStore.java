package com.kyr.storage;

import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Query;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.WriteBatch;
import com.kyr.security.CryptoService;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;

/**
 * Firestore layout:
 * <pre>
 * users/{uid}/conversations/{conversationId}            { title*, legalArea, createdAt, updatedAt }
 * users/{uid}/conversations/{conversationId}/messages/* { role, text*, answer*, ts }
 * </pre>
 * Fields marked * are AES-GCM encrypted with the uid bound as associated data.
 * Only the backend (Admin SDK) touches these collections; Firestore rules deny all client access.
 */
public class FirestoreConversationStore implements ConversationStore {

    private final Firestore db;
    private final CryptoService crypto;

    public FirestoreConversationStore(Firestore db, CryptoService crypto) {
        this.db = db;
        this.crypto = crypto;
    }

    private CollectionReference convs(String uid) {
        return db.collection("users").document(uid).collection("conversations");
    }

    @Override
    public String append(String uid, String conversationId, String title, String legalArea, List<StoredMessage> messages) {
        try {
            long now = System.currentTimeMillis();
            DocumentReference ref = conversationId == null ? null : convs(uid).document(conversationId);
            boolean exists = ref != null && ref.get().get().exists();
            if (!exists) ref = convs(uid).document();

            WriteBatch batch = db.batch();
            Map<String, Object> conv = new HashMap<>();
            conv.put("updatedAt", now);
            if (legalArea != null) conv.put("legalArea", legalArea);
            if (!exists) {
                conv.put("title", crypto.encrypt(title, uid));
                conv.put("createdAt", now);
                batch.set(ref, conv);
            } else {
                batch.update(ref, conv);
            }
            for (StoredMessage m : messages) {
                Map<String, Object> doc = new HashMap<>();
                doc.put("role", m.role());
                doc.put("text", crypto.encrypt(m.text(), uid));
                if (m.answerJson() != null) doc.put("answer", crypto.encrypt(m.answerJson(), uid));
                doc.put("ts", m.timestamp());
                batch.set(ref.collection("messages").document(), doc);
            }
            batch.commit().get();
            return ref.getId();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new StorageException("Interrupted", e);
        } catch (ExecutionException e) {
            throw new StorageException("Could not save conversation", e);
        }
    }

    @Override
    public List<ConversationSummary> list(String uid) {
        try {
            List<ConversationSummary> out = new ArrayList<>();
            for (QueryDocumentSnapshot d : convs(uid).orderBy("updatedAt", Query.Direction.DESCENDING).limit(100).get().get()) {
                out.add(new ConversationSummary(d.getId(), crypto.decrypt(d.getString("title"), uid),
                        d.getString("legalArea"), num(d, "createdAt"), num(d, "updatedAt")));
            }
            return out;
        } catch (Exception e) {
            throw new StorageException("Could not list conversations", e);
        }
    }

    @Override
    public Optional<List<StoredMessage>> messages(String uid, String conversationId) {
        try {
            DocumentReference ref = convs(uid).document(conversationId);
            if (!ref.get().get().exists()) return Optional.empty();
            List<StoredMessage> out = new ArrayList<>();
            for (QueryDocumentSnapshot d : ref.collection("messages").orderBy("ts").get().get()) {
                out.add(new StoredMessage(d.getString("role"), crypto.decrypt(d.getString("text"), uid),
                        crypto.decrypt(d.getString("answer"), uid), num(d, "ts")));
            }
            return Optional.of(out);
        } catch (Exception e) {
            throw new StorageException("Could not read conversation", e);
        }
    }

    @Override
    public boolean delete(String uid, String conversationId) {
        try {
            DocumentReference ref = convs(uid).document(conversationId);
            if (!ref.get().get().exists()) return false;
            db.recursiveDelete(ref).get();
            return true;
        } catch (Exception e) {
            throw new StorageException("Could not delete conversation", e);
        }
    }

    @Override
    public void deleteAll(String uid) {
        try {
            db.recursiveDelete(db.collection("users").document(uid)).get();
        } catch (Exception e) {
            throw new StorageException("Could not delete user data", e);
        }
    }

    private static long num(DocumentSnapshot d, String field) {
        Long v = d.getLong(field);
        return v == null ? 0 : v;
    }
}
