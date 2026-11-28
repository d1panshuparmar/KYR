package com.kyr.knowledge;

import com.kyr.knowledge.KnowledgeModels.Institution;
import com.kyr.knowledge.KnowledgeModels.LegalArea;
import com.kyr.knowledge.KnowledgeModels.Procedure;
import com.kyr.knowledge.KnowledgeModels.Provision;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/** Public, read-only browsing of the legal knowledge base. */
@RestController
@RequestMapping("/api/kb")
@Validated
public class KnowledgeController {

    public record AreaDetail(LegalArea area, List<Provision> provisions, Procedure procedure) {}

    public record SearchHit(Provision provision, double score) {}

    private final KnowledgeBaseService kb;

    public KnowledgeController(KnowledgeBaseService kb) { this.kb = kb; }

    @GetMapping("/areas")
    public List<LegalArea> areas() { return kb.areas(); }

    @GetMapping("/areas/{id}")
    public AreaDetail area(@PathVariable String id) {
        LegalArea a = kb.area(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return new AreaDetail(a, kb.provisionsInArea(id), kb.procedure(id).orElse(null));
    }

    @GetMapping("/provisions/{id}")
    public Provision provision(@PathVariable String id) {
        return kb.provision(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @GetMapping("/search")
    public List<SearchHit> search(@RequestParam @Size(min = 2, max = 200) String q) {
        return kb.search(q, 15).stream().map(s -> new SearchHit(s.provision(), Math.round(s.score() * 100) / 100.0)).toList();
    }

    @GetMapping("/institutions")
    public List<Institution> institutions() { return kb.institutions(); }
}
