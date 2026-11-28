package com.kyr.storage;

import com.kyr.config.FirebaseServices;
import com.kyr.security.CryptoService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class StorageConfig {

    @Bean
    ConversationStore conversationStore(FirebaseServices firebase, CryptoService crypto) {
        return firebase.firestore() != null
                ? new FirestoreConversationStore(firebase.firestore(), crypto)
                : new InMemoryConversationStore();
    }

    @Bean
    DocumentStore documentStore(FirebaseServices firebase) {
        return (firebase.firestore() != null && firebase.bucket() != null)
                ? new FirebaseDocumentStore(firebase.firestore(), firebase.bucket())
                : new InMemoryDocumentStore();
    }
}
