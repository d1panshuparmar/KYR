package com.kyr;

import com.kyr.chat.ChatDtos.ChatRequest;
import com.kyr.chat.ChatService;
import com.kyr.knowledge.KnowledgeBaseService;
import com.kyr.security.AuthUser;
import com.kyr.security.CryptoService;
import com.kyr.security.PiiRedactor;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@TestPropertySource(properties = {
        "kyr.ai.provider=none",          // offline mode: no network calls in tests
        "kyr.ai.api-key=",
        "kyr.ai.embeddings.enabled=false",
        "kyr.firebase.credentials-path=",
        "kyr.security.data-encryption-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="
})
class KnowledgeAndSecurityTests {

    @Autowired KnowledgeBaseService kb;
    @Autowired ChatService chat;
    @Autowired CryptoService crypto;

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "My employer has not paid my salary for three months and now fired me|employment",
            "Police refused to register my FIR after my phone was stolen|criminal",
            "My husband and in-laws beat me and demand dowry|domestic_violence",
            "I ordered a phone online, it was defective and the seller refuses a refund|consumer",
            "Someone took 40000 rupees from my account through a UPI fraud call|cyber",
            "The cheque my friend gave me bounced due to insufficient funds|banking_cheque",
            "Landlord is not returning my security deposit after I vacated|property",
            "My son took my house by gift deed and now does not take care of me, I am 72|senior_citizens",
            "I want to file an RTI to know the status of my pension file|rti_governance",
            "My father was injured in a road accident by a truck, how to claim compensation|motor_accident",
            "I want a divorce by mutual consent and custody of my daughter|family",
            "A neighbour is sexually abusing a minor child|child_rights",
            "I am abused by caste name in public and cannot afford a lawyer|constitutional_rights"
    })
    void classifiesLegalArea(String problem, String expectedArea) {
        var r = kb.retrieve(problem, 8);
        assertThat(r.primary()).isPresent();
        assertThat(r.primary().get().area().id()).isEqualTo(expectedArea);
        assertThat(r.provisions()).isNotEmpty();
    }

    @Test
    void retrievesTheRightSection() {
        var r = kb.retrieve("cheque bounce legal notice", 5);
        assertThat(r.provisions()).extracting(p -> p.provision().id()).contains("nia-138");
    }

    @Test
    void offlineChatReturnsGroundedAnswer() {
        var res = chat.chat(AuthUser.DEV, new ChatRequest(
                "My employer has not paid my salary for two months", null, "en", "Delhi", null));
        assertThat(res.mode()).isEqualTo("offline");
        assertThat(res.answer().legalArea()).isEqualTo("employment");
        assertThat(res.answer().applicableLaws()).isNotEmpty();
        assertThat(res.answer().steps()).isNotEmpty();
        assertThat(res.citations()).allMatch(c -> c.verified());
        assertThat(res.citations()).allSatisfy(c ->
                assertThat(kb.provision(c.provisionId()).orElseThrow().areaId()).isEqualTo("employment"));
        assertThat(res.conversationId()).isNotNull();
        assertThat(res.persisted()).isTrue();
    }

    @Test
    void guestsAreNotPersisted() {
        var res = chat.chat(AuthUser.guest("1.2.3.4"), new ChatRequest("my cheque bounced", null, "en", null, null));
        assertThat(res.persisted()).isFalse();
        assertThat(res.conversationId()).isNull();
    }

    @Test
    void redactsPersonalIdentifiers() {
        String out = PiiRedactor.redact("Call me on 9876543210 or mail a.b@example.com, Aadhaar 2345 6789 0123, PAN ABCDE1234F");
        assertThat(out).doesNotContain("9876543210", "a.b@example.com", "2345 6789 0123", "ABCDE1234F");
        assertThat(out).contains("[PHONE]", "[EMAIL]", "[AADHAAR]", "[PAN]");
    }

    @Test
    void encryptionRoundTripIsBoundToUser() {
        String enc = crypto.encrypt("my salary was not paid", "user-1");
        assertThat(enc).startsWith("enc:v1:").doesNotContain("salary");
        assertThat(crypto.decrypt(enc, "user-1")).isEqualTo("my salary was not paid");
        assertThat(crypto.decrypt(enc, "user-2")).isEqualTo("[unreadable]");
    }
}
