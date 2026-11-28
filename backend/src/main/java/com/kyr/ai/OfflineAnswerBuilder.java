package com.kyr.ai;

import com.kyr.ai.LegalAnswer.ActionStep;
import com.kyr.ai.LegalAnswer.AppliedLaw;
import com.kyr.ai.LegalAnswer.RequiredDocument;
import com.kyr.knowledge.KnowledgeBaseService.Retrieval;
import com.kyr.knowledge.KnowledgeModels.LegalArea;
import com.kyr.knowledge.KnowledgeModels.Procedure;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Builds an answer purely from the knowledge base when no LLM is configured or the LLM call fails.
 * Less tailored than the AI answer, but every statement in it comes from curated content.
 */
public final class OfflineAnswerBuilder {

    private OfflineAnswerBuilder() {}

    public static LegalAnswer build(Retrieval r, Optional<Procedure> procedure) {
        if (r.areas().isEmpty() || r.provisions().isEmpty()) {
            return new LegalAnswer(
                    "I could not match your message to a legal area in the knowledge base.",
                    "general", "General", List.of(), List.of(), List.of(), List.of(),
                    List.of("Describe what happened, who is involved, when it happened and which State you are in."),
                    List.of(), List.of("legal_aid"),
                    List.of("How do I get free legal aid?", "How do I file a police complaint?"),
                    false,
                    "Please describe your problem in a little more detail, or contact the free legal aid helpline 15100.");
        }
        LegalArea area = r.areas().get(0).area();

        List<AppliedLaw> laws = r.provisions().stream()
                .filter(sp -> sp.score() > 0.5 || sp.provision().areaId().equals(area.id()))
                .limit(6)
                .map(sp -> {
                    var p = sp.provision();
                    return new AppliedLaw(p.id(), p.act(), p.section(), p.title(), p.text(),
                            p.annotation() == null ? "" : p.annotation(),
                            p.consequence() == null ? "" : "Penalty / relief: " + p.consequence());
                }).toList();

        List<ActionStep> steps = new ArrayList<>();
        List<RequiredDocument> docs = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        procedure.ifPresent(proc -> {
            int i = 1;
            for (var s : proc.steps()) steps.add(new ActionStep(i++, s.title(), s.details(), "", ""));
            proc.documents().forEach(d -> docs.add(new RequiredDocument(d.name(), d.why(), "")));
            warnings.addAll(proc.timelines());
        });

        return new LegalAnswer(
                "Your problem appears to relate to " + area.name() + ". (Offline mode: this answer is assembled from the "
                        + "knowledge base and is not tailored to your exact facts.)",
                area.id(), area.name(), List.of(), laws, steps, docs,
                List.of("Dates of the key events", "Names/addresses of the other party", "Your State/UT"),
                warnings, area.helpPlaces(), List.of(), true,
                "This looks like a " + area.name() + " matter. Read the listed provisions and steps, collect the documents, "
                        + "and contact your District Legal Services Authority or call 15100 for free legal help.");
    }
}
