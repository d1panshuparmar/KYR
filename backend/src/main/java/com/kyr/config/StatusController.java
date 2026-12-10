package com.kyr.config;

import com.kyr.ai.LlmService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class StatusController {

    private final LlmService llm;
    private final FirebaseServices firebase;
    private final KyrProperties props;

    public StatusController(LlmService llm, FirebaseServices firebase, KyrProperties props) {
        this.llm = llm;
        this.firebase = firebase;
        this.props = props;
    }

    @GetMapping("/api/status")
    public Map<String, Object> status() {
        boolean openAiProvider = "openai".equals(llm.providerName());
        return Map.of(
                "ai", llm.enabled(),
                "aiProvider", llm.providerName(),
                "aiModel", openAiProvider ? props.ai().openai().model() : props.ai().model(),
                "semanticRetrieval", props.ai().embeddings().enabled(),
                "embeddingModel", props.ai().embeddings().model(),
                "firebase", firebase.enabled(),
                "storage", firebase.bucket() != null,
                "guestChat", props.security().allowGuestChat());
    }
}
