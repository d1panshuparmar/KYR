package com.kyr.ai;

import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class OpenAiCompatibleClientTest {

    @Test
    void schemaCoversEveryFieldAndNestedRecords() {
        ObjectNode s = OpenAiCompatibleClient.schemaFor(LegalAnswer.class);
        assertEquals(LegalAnswer.class.getRecordComponents().length, s.get("required").size());
        assertFalse(s.get("additionalProperties").asBoolean());
        var laws = s.at("/properties/applicableLaws");
        assertEquals("array", laws.get("type").asText());
        assertEquals("object", laws.at("/items/type").asText());
        assertTrue(laws.at("/items/properties").has("provisionId"));
        assertEquals("boolean", s.at("/properties/needsLawyer/type").asText());
        assertEquals("integer", s.at("/properties/steps/items/properties/order/type").asText());
        assertFalse(s.at("/properties/understanding/description").asText().isBlank());
        assertEquals(3, s.at("/properties/applicableLaws/maxItems").asInt());
        assertEquals(4, s.at("/properties/steps/maxItems").asInt());
        assertEquals(200, s.at("/properties/applicableLaws/items/properties/explanation/maxLength").asInt());
    }

    @Test
    void normalizeFillsMissingFieldsFromSmallModels() {
        LegalAnswer partial = new LegalAnswer("Deposit not returned", null, null, null,
                java.util.List.of(new LegalAnswer.AppliedLaw(null, "Act", "S.1", null, null, null, null)),
                null, null, null, null, null, null, false, null);
        LegalAnswer a = OpenAiCompatibleClient.normalize(partial);
        assertEquals("general", a.legalArea());
        assertEquals("external", a.applicableLaws().get(0).provisionId());
        assertEquals("", a.applicableLaws().get(0).title());
        assertNotNull(a.steps());
        assertNotNull(a.documents());
        assertNotNull(a.placesToVisit());
        assertEquals("Deposit not returned", a.spokenSummary());
    }

    @Test
    void freeTextPlacesMapToCategories() {
        assertEquals(java.util.List.of("government_office", "court", "police", "legal_aid"),
                OpenAiCompatibleClient.places(java.util.List.of(
                        "Rent Authority office", "Civil court", "Local police station", "DLSA", "court", "Somewhere")));
    }
}
