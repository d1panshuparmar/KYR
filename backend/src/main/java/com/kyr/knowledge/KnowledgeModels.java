package com.kyr.knowledge;

import java.util.List;

/** Data types for the legal knowledge base (loaded from classpath:kb/*.json). */
public final class KnowledgeModels {
    private KnowledgeModels() {}

    /** One area file = area metadata + its provisions + the standard procedure. */
    public record AreaFile(LegalArea area, List<Provision> provisions, Procedure procedure) {}

    public record LegalArea(
            String id,
            String name,
            String description,
            List<String> keywords,
            /** OpenStreetMap / search categories of places that help with this area, e.g. "court", "police", "legal_aid". */
            List<String> helpPlaces) {}

    public record Provision(
            String id,
            String act,
            String section,
            String title,
            /** Plain-language statement of what the provision says. */
            String text,
            /** Practical annotation: how it is used, key case law, pitfalls. */
            String annotation,
            /** Penalty / relief available, if any. */
            String consequence,
            List<String> keywords,
            /** Official source to read the bare text. */
            String sourceUrl,
            /** Filled in at load time from the containing file. */
            String areaId) {

        public Provision withArea(String area) {
            return new Provision(id, act, section, title, text, annotation, consequence, keywords, sourceUrl, area);
        }

        public String citation() { return act + ", " + section; }
    }

    public record Procedure(
            List<Step> steps,
            List<DocumentItem> documents,
            List<String> authorities,
            List<String> timelines,
            List<Helpline> helplines) {}

    public record Step(String title, String details) {}

    public record DocumentItem(String name, String why) {}

    public record Helpline(String name, String number, String url) {}

    public record Institution(String name, String type, String scope, String url, String phone, String note) {}
}
