package com.kyr.knowledge;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kyr.config.KyrProperties;
import com.kyr.knowledge.KnowledgeModels.AreaFile;
import com.kyr.knowledge.KnowledgeModels.Institution;
import com.kyr.knowledge.KnowledgeModels.LegalArea;
import com.kyr.knowledge.KnowledgeModels.Procedure;
import com.kyr.knowledge.KnowledgeModels.Provision;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The legal knowledge base: legal areas, statutory provisions with annotations, standard
 * procedures and national legal-service institutions. Provides the "R" in RAG:
 * area classification + BM25 and optional Ollama embedding retrieval of relevant provisions.
 */
@Service
public class KnowledgeBaseService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeBaseService.class);
    private static final double BM25_WEIGHT = 0.55;
    private static final double SEMANTIC_WEIGHT = 0.45;
    private static final double RRF_K = 60;

    private final ObjectMapper mapper = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private final Map<String, LegalArea> areas = new LinkedHashMap<>();
    private final Map<String, Procedure> procedures = new HashMap<>();
    private final Map<String, Provision> provisions = new LinkedHashMap<>();
    private final OllamaEmbeddingClient embeddings;
    private List<Institution> institutions = List.of();
    private Bm25Index<Provision> index;

    public KnowledgeBaseService(KyrProperties props) {
        this.embeddings = new OllamaEmbeddingClient(props.ai().embeddings());
    }

    public record AreaScore(LegalArea area, double score, double confidence) {}

    public record ScoredProvision(Provision provision, double score) {}

    public record Retrieval(List<AreaScore> areas, List<ScoredProvision> provisions) {
        public Optional<AreaScore> primary() { return areas.isEmpty() ? Optional.empty() : Optional.of(areas.get(0)); }
    }

    @PostConstruct
    void load() throws Exception {
        var resolver = new PathMatchingResourcePatternResolver();
        Resource[] files = resolver.getResources("classpath:kb/areas/*.json");
        for (Resource r : files) {
            try (InputStream in = r.getInputStream()) {
                AreaFile f = mapper.readValue(in, AreaFile.class);
                areas.put(f.area().id(), f.area());
                procedures.put(f.area().id(), f.procedure());
                for (Provision p : f.provisions()) {
                    if (provisions.containsKey(p.id())) throw new IllegalStateException("Duplicate provision id " + p.id());
                    provisions.put(p.id(), p.withArea(f.area().id()));
                }
            }
        }
        try (InputStream in = resolver.getResource("classpath:kb/institutions.json").getInputStream()) {
            institutions = mapper.readValue(in, new TypeReference<>() {});
        }
        index = new Bm25Index<>(new ArrayList<>(provisions.values()), this::indexText);
        log.info("Knowledge base loaded: {} areas, {} provisions, {} institutions",
                areas.size(), provisions.size(), institutions.size());
    }

    private String indexText(Provision p) {
        LegalArea a = areas.get(p.areaId());
        // Title and keywords are repeated to weight them above the long body text.
        return String.join(" ",
                p.act(), p.section(), p.title(), p.title(),
                String.join(" ", p.keywords()), String.join(" ", p.keywords()),
                p.text(), p.annotation() == null ? "" : p.annotation(),
                a == null ? "" : a.name());
    }

    /** Classify the problem into legal areas and retrieve the most relevant provisions. */
    public Retrieval retrieve(String query, int topK) {
        String lower = " " + query.toLowerCase(Locale.ROOT) + " ";
        List<ScoredProvision> lexicalHits = index.search(query, 40).stream()
                .map(h -> new ScoredProvision(h.item(), h.score()))
                .toList();
        List<OllamaEmbeddingClient.Hit> semanticHits;
        try {
            semanticHits = embeddings.search(query, new ArrayList<>(provisions.values()), 40);
        } catch (IOException e) {
            log.warn("Ollama semantic retrieval unavailable; continuing with BM25 only: {}", e.getMessage());
            semanticHits = List.of();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("Ollama semantic retrieval interrupted; continuing with BM25 only");
            semanticHits = List.of();
        }
        List<ScoredProvision> hits = combineHits(lexicalHits, semanticHits);

        // 1. Area classification: keyword/phrase evidence + retrieval evidence.
        Map<String, Double> areaScore = new HashMap<>();
        for (LegalArea a : areas.values()) {
            double s = 0;
            for (String kw : a.keywords()) {
                String k = kw.toLowerCase(Locale.ROOT);
                if (containsTerm(lower, k)) s += k.contains(" ") ? 3.0 : 2.0;
            }
            areaScore.put(a.id(), s);
        }
        for (int i = 0; i < Math.min(10, hits.size()); i++) {
            var h = hits.get(i);
            areaScore.merge(h.provision().areaId(), h.score() / (1 + i * 0.5), Double::sum);
        }
        double total = areaScore.values().stream().mapToDouble(Double::doubleValue).sum();
        List<AreaScore> ranked = areaScore.entrySet().stream()
                .filter(e -> e.getValue() > 0)
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .map(e -> new AreaScore(areas.get(e.getKey()), e.getValue(), total == 0 ? 0 : e.getValue() / total))
                .limit(3)
                .toList();

        // 2. Re-rank provisions: boost those in the top predicted areas.
        Map<String, Double> boost = new HashMap<>();
        if (ranked.size() > 0) boost.put(ranked.get(0).area().id(), 1.6);
        if (ranked.size() > 1) boost.put(ranked.get(1).area().id(), 1.25);
        List<ScoredProvision> scored = new ArrayList<>(hits.stream()
                .map(h -> new ScoredProvision(h.provision(),
                        h.score() * boost.getOrDefault(h.provision().areaId(), 1.0)))
                .sorted(Comparator.comparingDouble(ScoredProvision::score).reversed())
                .toList());

        // 3. Guarantee a few provisions from the primary area even when wording is unusual.
        List<ScoredProvision> result = new ArrayList<>(scored.subList(0, Math.min(topK, scored.size())));
        if (!ranked.isEmpty()) {
            String primary = ranked.get(0).area().id();
            long inPrimary = result.stream().filter(sp -> sp.provision().areaId().equals(primary)).count();
            if (inPrimary < 2) {
                provisions.values().stream()
                        .filter(p -> p.areaId().equals(primary))
                        .filter(p -> result.stream().noneMatch(sp -> sp.provision().id().equals(p.id())))
                        .limit(2 - inPrimary)
                        .forEach(p -> result.add(new ScoredProvision(p, 0.1)));
            }
        }
        return new Retrieval(ranked, result);
    }

    private static List<ScoredProvision> combineHits(
            List<ScoredProvision> lexical, List<OllamaEmbeddingClient.Hit> semantic) {
        if (semantic.isEmpty()) return lexical;

        // Reciprocal rank fusion avoids mixing BM25 and cosine similarity score scales.
        Map<String, Provision> candidates = new LinkedHashMap<>();
        Map<String, Double> scores = new HashMap<>();
        for (int i = 0; i < lexical.size(); i++) {
            Provision p = lexical.get(i).provision();
            candidates.put(p.id(), p);
            scores.merge(p.id(), BM25_WEIGHT * RRF_K / (RRF_K + i + 1), Double::sum);
        }
        for (int i = 0; i < semantic.size(); i++) {
            Provision p = semantic.get(i).provision();
            candidates.put(p.id(), p);
            scores.merge(p.id(), SEMANTIC_WEIGHT * RRF_K / (RRF_K + i + 1), Double::sum);
        }
        return scores.entrySet().stream()
                .map(e -> new ScoredProvision(candidates.get(e.getKey()), e.getValue()))
                .sorted(Comparator.comparingDouble(ScoredProvision::score).reversed())
                .toList();
    }

    private static boolean containsTerm(String paddedLower, String term) {
        // whole-word match for latin terms, substring for others (Devanagari etc.)
        if (term.chars().allMatch(c -> c < 128)) {
            return paddedLower.matches("(?s).*(?<![\\p{L}\\p{N}])" + java.util.regex.Pattern.quote(term) + "(?:s|es|ed|ing)?(?![\\p{L}\\p{N}]).*");
        }
        return paddedLower.contains(term);
    }

    public List<ScoredProvision> search(String query, int k) {
        return index.search(query, k).stream().map(h -> new ScoredProvision(h.item(), h.score())).toList();
    }

    public List<LegalArea> areas() { return List.copyOf(areas.values()); }
    public Optional<LegalArea> area(String id) { return Optional.ofNullable(areas.get(id)); }
    public Optional<Procedure> procedure(String areaId) { return Optional.ofNullable(procedures.get(areaId)); }
    public Optional<Provision> provision(String id) { return Optional.ofNullable(provisions.get(id)); }
    public List<Provision> provisionsInArea(String areaId) {
        return provisions.values().stream().filter(p -> p.areaId().equals(areaId)).toList();
    }
    public List<Institution> institutions() { return institutions; }
}
