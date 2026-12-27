package com.eventease.service;

import com.eventease.config.RagProperties;
import com.eventease.dto.ai.KnowledgeSourceResponse;
import com.eventease.dto.ai.RetrievedKnowledge;
import com.eventease.entity.KnowledgeChunk;
import com.eventease.repository.KnowledgeChunkRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@ConditionalOnProperty(name = "spring.ai.model.embedding.text", havingValue = "google-genai")
public class KnowledgeRetrievalService {

    private final KnowledgeEmbeddingService embeddingService;
    private final KnowledgeChunkRepository repository;
    private final ObjectMapper objectMapper;
    private final RagProperties properties;

    public KnowledgeRetrievalService(
            KnowledgeEmbeddingService embeddingService,
            KnowledgeChunkRepository repository,
            ObjectMapper objectMapper,
            RagProperties properties) {
        this.embeddingService = embeddingService;
        this.repository = repository;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    public RetrievedKnowledge retrieve(String question) {
        if (!StringUtils.hasText(question)) {
            return RetrievedKnowledge.empty();
        }

        float[] queryEmbedding = embeddingService.embedQuery(question);
        List<ScoredChunk> matches = new ArrayList<>();
        for (KnowledgeChunk chunk : repository.findByEmbeddingProfile(properties.getEmbeddingProfile())) {
            if (!properties.getEmbeddingProfile().equals(chunk.getEmbeddingProfile())) {
                continue;
            }
            float[] storedEmbedding = deserialize(chunk.getEmbeddingJson());
            double similarity = cosineSimilarity(queryEmbedding, storedEmbedding);
            if (similarity >= properties.getMinimumSimilarity()) {
                matches.add(new ScoredChunk(chunk, similarity));
            }
        }
        matches.sort(Comparator.comparingDouble(ScoredChunk::similarity).reversed());

        List<String> passages = new ArrayList<>();
        Map<String, KnowledgeSourceResponse> sources = new LinkedHashMap<>();
        for (ScoredChunk match : matches.stream().limit(properties.getRetrievalLimit()).toList()) {
            KnowledgeChunk chunk = match.chunk();
            passages.add("[Source: " + chunk.getTitle() + "; id=" + chunk.getSourceId()
                    + "; type=" + chunk.getDocumentType() + "]\n" + chunk.getContent());
            sources.putIfAbsent(chunk.getSourceId(),
                    new KnowledgeSourceResponse(chunk.getSourceId(), chunk.getTitle(), chunk.getDocumentType()));
        }
        if (passages.isEmpty()) {
            return RetrievedKnowledge.empty();
        }
        return new RetrievedKnowledge(String.join("\n\n", passages), List.copyOf(sources.values()));
    }

    private float[] deserialize(String embeddingJson) {
        try {
            float[] embedding = objectMapper.readValue(embeddingJson, float[].class);
            if (embedding.length == 0) {
                throw new IllegalStateException("Stored knowledge embedding is empty");
            }
            return embedding;
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Stored knowledge embedding is invalid", exception);
        }
    }

    private double cosineSimilarity(float[] left, float[] right) {
        if (left.length != right.length) {
            throw new IllegalStateException("Stored and query embedding dimensions do not match");
        }
        double dotProduct = 0;
        double leftMagnitude = 0;
        double rightMagnitude = 0;
        for (int index = 0; index < left.length; index++) {
            dotProduct += left[index] * right[index];
            leftMagnitude += left[index] * left[index];
            rightMagnitude += right[index] * right[index];
        }
        if (leftMagnitude == 0 || rightMagnitude == 0) {
            return 0;
        }
        return dotProduct / (Math.sqrt(leftMagnitude) * Math.sqrt(rightMagnitude));
    }

    private record ScoredChunk(KnowledgeChunk chunk, double similarity) {
    }
}
