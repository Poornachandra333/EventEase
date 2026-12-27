package com.eventease.service;

import com.eventease.config.RagProperties;
import com.eventease.dto.ai.KnowledgeDocumentRequest;
import com.eventease.dto.ai.KnowledgeDocumentResult;
import com.eventease.entity.KnowledgeChunk;
import com.eventease.repository.KnowledgeChunkRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Service
@ConditionalOnProperty(name = "spring.ai.model.embedding.text", havingValue = "google-genai")
public class KnowledgeIngestionService {

    private final KnowledgeEmbeddingService embeddingService;
    private final KnowledgeChunkRepository repository;
    private final ObjectMapper objectMapper;
    private final RagProperties properties;
    private final TransactionTemplate transactionTemplate;

    public KnowledgeIngestionService(
            KnowledgeEmbeddingService embeddingService,
            KnowledgeChunkRepository repository,
            ObjectMapper objectMapper,
            RagProperties properties,
            TransactionTemplate transactionTemplate) {
        this.embeddingService = embeddingService;
        this.repository = repository;
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.transactionTemplate = transactionTemplate;
    }

    public KnowledgeDocumentResult upsert(KnowledgeDocumentRequest request) {
        validate(request);
        List<String> textChunks = split(request.content());
        Instant updatedAt = Instant.now();
        List<float[]> embeddings = embeddingService.embedDocuments(textChunks);
        List<KnowledgeChunk> chunks = new ArrayList<>(textChunks.size());

        for (int index = 0; index < textChunks.size(); index++) {
            String text = textChunks.get(index);
            String embeddingJson = serialize(embeddings.get(index));
            chunks.add(new KnowledgeChunk(request.sourceId(), request.title(), request.documentType(),
                    index, text, embeddingJson, properties.getEmbeddingProfile(), updatedAt));
        }

        transactionTemplate.executeWithoutResult(status -> {
            repository.deleteBySourceId(request.sourceId());
            repository.saveAll(chunks);
        });
        return new KnowledgeDocumentResult(request.sourceId(), chunks.size());
    }

    public void delete(String sourceId) {
        if (!StringUtils.hasText(sourceId) || sourceId.length() > 128) {
            throw new IllegalArgumentException("A valid sourceId is required");
        }
        repository.deleteBySourceId(sourceId);
    }

    List<String> split(String content) {
        String normalized = content.trim();
        if (!StringUtils.hasText(normalized)) {
            throw new IllegalArgumentException("Document content must not be empty");
        }
        if (normalized.length() > properties.getMaxDocumentCharacters()) {
            throw new IllegalArgumentException("Document exceeds the configured character limit");
        }
        if (properties.getChunkSize() <= 0 || properties.getChunkOverlap() < 0
                || properties.getChunkOverlap() >= properties.getChunkSize()) {
            throw new IllegalStateException("RAG chunk size and overlap configuration is invalid");
        }

        List<String> chunks = new ArrayList<>();
        int start = 0;
        while (start < normalized.length()) {
            int end = Math.min(start + properties.getChunkSize(), normalized.length());
            if (end < normalized.length()) {
                int preferredBreak = normalized.lastIndexOf(' ', end);
                if (preferredBreak > start + properties.getChunkSize() / 2) {
                    end = preferredBreak;
                }
            }
            String chunk = normalized.substring(start, end).trim();
            if (!chunk.isEmpty()) {
                chunks.add(chunk);
            }
            if (end == normalized.length()) {
                break;
            }
            start = Math.max(start + 1, end - properties.getChunkOverlap());
        }
        return chunks;
    }

    private void validate(KnowledgeDocumentRequest request) {
        if (request == null || !StringUtils.hasText(request.sourceId())
                || !StringUtils.hasText(request.title()) || !StringUtils.hasText(request.documentType())
                || !StringUtils.hasText(request.content())) {
            throw new IllegalArgumentException("Knowledge document fields are required");
        }
        if (request.content().length() > properties.getMaxDocumentCharacters()) {
            throw new IllegalArgumentException("Document exceeds the configured character limit");
        }
    }

    private String serialize(float[] embedding) {
        try {
            return objectMapper.writeValueAsString(embedding);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize the document embedding", exception);
        }
    }
}
