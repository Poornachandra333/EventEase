package com.eventease.service;

import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.google.genai.text.GoogleGenAiTextEmbeddingOptions;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KnowledgeEmbeddingServiceTest {

    @Test
    void documentBatchUsesRetrievalDocumentTaskType() {
        EmbeddingModel model = mock(EmbeddingModel.class);
        when(model.call(any(EmbeddingRequest.class))).thenReturn(new EmbeddingResponse(List.of(
                new Embedding(new float[]{1.0f, 0.0f}, 0),
                new Embedding(new float[]{0.0f, 1.0f}, 1))));

        var vectors = new KnowledgeEmbeddingService(model).embedDocuments(List.of("first", "second"));

        assertThat(vectors).hasSize(2);
        verify(model).call(org.mockito.ArgumentMatchers.argThat(request ->
                request.getInstructions().equals(List.of("first", "second"))
                        && ((GoogleGenAiTextEmbeddingOptions) request.getOptions()).getTaskType()
                        == GoogleGenAiTextEmbeddingOptions.TaskType.RETRIEVAL_DOCUMENT));
    }

    @Test
    void queryUsesRetrievalQueryTaskType() {
        EmbeddingModel model = mock(EmbeddingModel.class);
        when(model.call(any(EmbeddingRequest.class))).thenReturn(new EmbeddingResponse(List.of(
                new Embedding(new float[]{1.0f, 0.0f}, 0))));

        assertThat(new KnowledgeEmbeddingService(model).embedQuery("question"))
                .containsExactly(1.0f, 0.0f);
        verify(model).call(org.mockito.ArgumentMatchers.argThat(request ->
                request.getInstructions().equals(List.of("question"))
                        && ((GoogleGenAiTextEmbeddingOptions) request.getOptions()).getTaskType()
                        == GoogleGenAiTextEmbeddingOptions.TaskType.RETRIEVAL_QUERY));
    }

    @Test
    void documentEmbeddingsAreSplitIntoProviderSizedBatches() {
        EmbeddingModel model = mock(EmbeddingModel.class);
        when(model.call(any(EmbeddingRequest.class))).thenAnswer(invocation -> {
            EmbeddingRequest request = invocation.getArgument(0);
            return new EmbeddingResponse(request.getInstructions().stream()
                    .map(text -> new Embedding(new float[]{1.0f, 0.0f}, 0))
                    .toList());
        });

        var documents = java.util.stream.IntStream.range(0, 101)
                .mapToObj(index -> "document-" + index)
                .toList();

        assertThat(new KnowledgeEmbeddingService(model).embedDocuments(documents)).hasSize(101);
        verify(model, times(2)).call(any(EmbeddingRequest.class));
    }
}
