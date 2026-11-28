package com.kyr.ai;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import java.util.List;

/**
 * Structured answer produced by the LLM. The JSON schema sent to Claude (structured outputs)
 * is derived from this record, so the descriptions below are part of the prompt.
 */
public record LegalAnswer(
        @JsonPropertyDescription("One or two sentences restating the user's problem in neutral terms, so they can confirm it was understood.")
        String understanding,

        @JsonPropertyDescription("The id of the single best-matching legal area, chosen from the AREAS list in the context.")
        String legalArea,

        @JsonPropertyDescription("Human-readable name of that legal area.")
        String legalAreaName,

        @JsonPropertyDescription("Distinct legal issues inside the problem, e.g. 'unpaid salary', 'wrongful termination'.")
        List<String> subIssues,

        @JsonPropertyDescription("Provisions that apply. Prefer provisions from the CONTEXT and copy their provisionId exactly. Use provisionId 'external' only for a well-known provision missing from the context.")
        List<AppliedLaw> applicableLaws,

        @JsonPropertyDescription("Ordered, practical steps the user can take, starting with the most urgent.")
        List<ActionStep> steps,

        @JsonPropertyDescription("Documents and evidence the user should collect or prepare.")
        List<RequiredDocument> documents,

        @JsonPropertyDescription("Facts that are still missing and would change the advice (dates, amounts, state, relationship, etc.).")
        List<String> informationNeeded,

        @JsonPropertyDescription("Safety warnings and hard deadlines (limitation periods, notice periods). Empty if none.")
        List<String> urgentWarnings,

        @JsonPropertyDescription("Kinds of places the user may need to visit. Only use these values: court, police, legal_aid, lawyer, consumer_commission, labour_office, government_office, notary.")
        List<String> placesToVisit,

        @JsonPropertyDescription("Up to 3 short follow-up questions the user could ask next.")
        List<String> followUpQuestions,

        @JsonPropertyDescription("True if the matter is serious or contested enough that the user should consult a lawyer or legal-aid clinic.")
        boolean needsLawyer,

        @JsonPropertyDescription("A short plain-language summary of the answer, suitable for reading aloud (max ~80 words).")
        String spokenSummary) {

    public record AppliedLaw(
            @JsonPropertyDescription("provisionId from the CONTEXT, or 'external'.")
            String provisionId,
            String act,
            String section,
            String title,
            @JsonPropertyDescription("What the provision says, in plain language.")
            String explanation,
            @JsonPropertyDescription("Annotation: how courts/authorities apply it, key conditions, pitfalls.")
            String annotation,
            @JsonPropertyDescription("How this provision applies to the user's specific facts.")
            String howItApplies) {}

    public record ActionStep(
            int order,
            String title,
            String details,
            @JsonPropertyDescription("Time limit or expected duration, or empty string.")
            String timeline,
            @JsonPropertyDescription("Office or authority involved, or empty string.")
            String authority) {}

    public record RequiredDocument(
            String name,
            String purpose,
            @JsonPropertyDescription("Where or how to obtain it, or empty string.")
            String howToObtain) {}
}
