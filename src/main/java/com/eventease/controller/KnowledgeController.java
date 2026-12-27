package com.eventease.controller;

import com.eventease.dto.ai.KnowledgeDocumentRequest;
import com.eventease.dto.ai.KnowledgeDocumentResult;
import com.eventease.service.KnowledgeIngestionService;
import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/ai/knowledge")
@ConditionalOnProperty(name = "spring.ai.model.embedding.text", havingValue = "google-genai")
public class KnowledgeController {

    private final KnowledgeIngestionService ingestionService;

    public KnowledgeController(KnowledgeIngestionService ingestionService) {
        this.ingestionService = ingestionService;
    }

    @PostMapping
    public ResponseEntity<KnowledgeDocumentResult> upsert(@Valid @RequestBody KnowledgeDocumentRequest request) {
        return ResponseEntity.ok(ingestionService.upsert(request));
    }

    @DeleteMapping("/{sourceId}")
    public ResponseEntity<Void> delete(@PathVariable String sourceId) {
        ingestionService.delete(sourceId);
        return ResponseEntity.noContent().build();
    }
}
