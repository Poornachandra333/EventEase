package com.eventease.service;

import com.eventease.config.RagProperties;
import com.eventease.entity.KnowledgeChunk;
import com.eventease.repository.KnowledgeChunkRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KnowledgeRetrievalServiceTest {

    @Test
    void retrievalRanksRelevantChunksAndReturnsDocumentAttribution() {
        KnowledgeEmbeddingService embeddingService = mock(KnowledgeEmbeddingService.class);
        KnowledgeChunkRepository repository = mock(KnowledgeChunkRepository.class);
        when(embeddingService.embedQuery("How can I cancel?")).thenReturn(new float[]{1.0f, 0.0f});
        when(repository.findByEmbeddingProfile("gemini-embedding-001/768")).thenReturn(List.of(
                chunk("policy", "Cancellation policy", "policy", "Cancellation requires contacting support.",
                        "[1.0,0.0]", "gemini-embedding-001/768"),
                chunk("venue", "Venue details", "venue", "The venue has accessible seating.",
                        "[0.0,1.0]", "gemini-embedding-001/768")));

        var result = new KnowledgeRetrievalService(
                embeddingService, repository, new ObjectMapper(), new RagProperties())
                .retrieve("How can I cancel?");

        assertThat(result.context()).contains("Cancellation requires contacting support.")
                .doesNotContain("The venue has accessible seating.");
        assertThat(result.sources()).containsExactly(
                new com.eventease.dto.ai.KnowledgeSourceResponse("policy", "Cancellation policy", "policy"));
    }

    @Test
    void irrelevantQuestionReturnsAnEmptyGroundedResult() {
        KnowledgeEmbeddingService embeddingService = mock(KnowledgeEmbeddingService.class);
        KnowledgeChunkRepository repository = mock(KnowledgeChunkRepository.class);
        when(embeddingService.embedQuery("Unrelated topic")).thenReturn(new float[]{1.0f, 0.0f});
        when(repository.findByEmbeddingProfile("gemini-embedding-001/768")).thenReturn(List.of(
                chunk("venue", "Venue details", "venue", "Accessible seating information.",
                        "[0.0,1.0]", "gemini-embedding-001/768")));

        var result = new KnowledgeRetrievalService(
                embeddingService, repository, new ObjectMapper(), new RagProperties())
                .retrieve("Unrelated topic");

        assertThat(result.isEmpty()).isTrue();
        assertThat(result.sources()).isEmpty();
    }

    @Test
    void documentsFromDifferentEmbeddingProfilesAreNotRetrieved() {
        KnowledgeEmbeddingService embeddingService = mock(KnowledgeEmbeddingService.class);
        KnowledgeChunkRepository repository = mock(KnowledgeChunkRepository.class);
        when(embeddingService.embedQuery("Question")).thenReturn(new float[]{1.0f, 0.0f});
        when(repository.findByEmbeddingProfile("gemini-embedding-001/768")).thenReturn(List.of(
                chunk("other-profile", "Other document", "faq", "Different embedding profile.",
                        "[1.0,0.0]", "GEMINI-EMBEDDING-001/768")));

        var result = new KnowledgeRetrievalService(
                embeddingService, repository, new ObjectMapper(), new RagProperties())
                .retrieve("Question");

        assertThat(result.isEmpty()).isTrue();
        verify(repository).findByEmbeddingProfile("gemini-embedding-001/768");
    }

    private KnowledgeChunk chunk(
            String id, String title, String type, String content, String embedding, String profile) {
        return new KnowledgeChunk(id, title, type, 0, content, embedding, profile,
                Instant.parse("2026-01-01T00:00:00Z"));
    }
}
