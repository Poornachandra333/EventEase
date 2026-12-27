package com.eventease.service;

import com.eventease.config.RagProperties;
import com.eventease.dto.ai.KnowledgeDocumentRequest;
import com.eventease.entity.KnowledgeChunk;
import com.eventease.repository.KnowledgeChunkRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KnowledgeIngestionServiceTest {

    private KnowledgeEmbeddingService embeddingService;
    private KnowledgeChunkRepository repository;
    private RagProperties properties;
    private KnowledgeIngestionService service;

    @BeforeEach
    void setUp() {
        embeddingService = mock(KnowledgeEmbeddingService.class);
        repository = mock(KnowledgeChunkRepository.class);
        properties = new RagProperties();
        TransactionTemplate transactionTemplate = mock(TransactionTemplate.class);
        doAnswer(invocation -> {
            Consumer<?> action = invocation.getArgument(0);
            ((Consumer<Object>) action).accept(null);
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());
        service = new KnowledgeIngestionService(
                embeddingService, repository, new ObjectMapper(), properties, transactionTemplate);
        when(embeddingService.embedDocuments(anyList())).thenAnswer(invocation ->
                ((List<String>) invocation.getArgument(0)).stream()
                        .map(text -> new float[]{1.0f, 0.0f})
                        .toList());
        when(repository.saveAll(anyList())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void upsertEmbedsChunksAndAtomicallyReplacesPriorSourceChunks() {
        String content = "Updated event policy. ".repeat(80);

        var result = service.upsert(new KnowledgeDocumentRequest(
                "event-policy", "Event policy", "policy", content));

        assertThat(result.sourceId()).isEqualTo("event-policy");
        assertThat(result.chunksStored()).isGreaterThan(1);
        var order = inOrder(repository);
        order.verify(repository).deleteBySourceId("event-policy");
        order.verify(repository).saveAll(anyList());
    }

    @Test
    void oversizedDocumentFailsBeforeDeletingExistingKnowledge() {
        properties.setMaxDocumentCharacters(10);

        assertThatThrownBy(() -> service.upsert(new KnowledgeDocumentRequest(
                "too-large", "Large document", "faq", "This content exceeds the limit")))
                .isInstanceOf(IllegalArgumentException.class);

        verify(repository, never()).deleteBySourceId("too-large");
        verify(repository, never()).saveAll(anyList());
    }
}
