package com.kyr.chat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kyr.ai.LegalAnswer;
import com.kyr.chat.ChatDtos.ChatRequest;
import com.kyr.chat.ChatDtos.ChatResponse;
import com.kyr.config.KyrProperties;
import com.kyr.security.AuthUser;
import com.kyr.security.CurrentUser;
import com.kyr.storage.ConversationStore;
import com.kyr.storage.ConversationStore.ConversationSummary;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api")
@Validated
public class ChatController {

    public record MessageView(String role, String text, LegalAnswer answer, long timestamp) {}

    private final ChatService chat;
    private final ConversationStore store;
    private final KyrProperties props;
    private final ObjectMapper mapper = new ObjectMapper();

    public ChatController(ChatService chat, ConversationStore store, KyrProperties props) {
        this.chat = chat;
        this.store = store;
        this.props = props;
    }

    @PostMapping("/chat")
    public ChatResponse chat(@Valid @RequestBody ChatRequest req, HttpServletRequest http) {
        AuthUser user = CurrentUser.orGuest(http, props.security().allowGuestChat());
        return chat.chat(user, req);
    }

    @GetMapping("/conversations")
    public List<ConversationSummary> list() {
        return store.list(CurrentUser.require().uid());
    }

    @GetMapping("/conversations/{id}")
    public List<MessageView> get(@PathVariable @Pattern(regexp = "[A-Za-z0-9_-]{1,64}") String id) {
        var msgs = store.messages(CurrentUser.require().uid(), id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return msgs.stream().map(m -> new MessageView(m.role(), m.text(), parse(m.answerJson()), m.timestamp())).toList();
    }

    @DeleteMapping("/conversations/{id}")
    public ResponseEntity<Void> delete(@PathVariable @Pattern(regexp = "[A-Za-z0-9_-]{1,64}") String id) {
        return store.delete(CurrentUser.require().uid(), id)
                ? ResponseEntity.noContent().build()
                : ResponseEntity.notFound().build();
    }

    private LegalAnswer parse(String json) {
        if (json == null || json.startsWith("[")) return null;
        try { return mapper.readValue(json, LegalAnswer.class); } catch (Exception e) { return null; }
    }
}
