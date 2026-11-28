package com.kyr.privacy;

import com.kyr.config.FirebaseServices;
import com.kyr.security.AuthUser;
import com.kyr.security.CurrentUser;
import com.kyr.storage.ConversationStore;
import com.kyr.storage.DocumentStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Data-subject rights (in the spirit of the Digital Personal Data Protection Act, 2023):
 * access/export everything we hold, and erase it (optionally including the account).
 */
@RestController
@RequestMapping("/api/me")
public class PrivacyController {

    private static final Logger log = LoggerFactory.getLogger(PrivacyController.class);

    private final ConversationStore conversations;
    private final DocumentStore documents;
    private final FirebaseServices firebase;

    public PrivacyController(ConversationStore conversations, DocumentStore documents, FirebaseServices firebase) {
        this.conversations = conversations;
        this.documents = documents;
        this.firebase = firebase;
    }

    @GetMapping
    public Map<String, Object> me() {
        AuthUser u = CurrentUser.require();
        return Map.of("uid", u.uid(), "email", u.email() == null ? "" : u.email(), "devMode", !firebase.enabled());
    }

    @GetMapping("/export")
    public Map<String, Object> export() {
        String uid = CurrentUser.require().uid();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("exportedAt", System.currentTimeMillis());
        out.put("conversations", conversations.list(uid).stream().map(c -> Map.of(
                "summary", c,
                "messages", conversations.messages(uid, c.id()).orElse(List.of()))).toList());
        out.put("documents", documents.list(uid));
        return out;
    }

    @DeleteMapping("/data")
    public ResponseEntity<Void> deleteAll(@RequestParam(defaultValue = "false") boolean deleteAccount) {
        AuthUser u = CurrentUser.require();
        documents.deleteAll(u.uid());
        conversations.deleteAll(u.uid());
        if (deleteAccount && firebase.enabled()) {
            try {
                firebase.auth().deleteUser(u.uid());
            } catch (Exception e) {
                log.warn("Account deletion failed for a user: {}", e.getMessage());
                return ResponseEntity.internalServerError().build();
            }
        }
        return ResponseEntity.noContent().build();
    }
}
