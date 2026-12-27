package com.eventease.service;

import com.eventease.exception.AiProviderUnavailableException;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.google.genai.text.GoogleGenAiTextEmbeddingOptions;
import org.springframework.ai.google.genai.text.GoogleGenAiTextEmbeddingOptions.TaskType;
import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
@ConditionalOnProperty(name = "spring.ai.model.embedding.text", havingValue = "google-genai")
public class KnowledgeEmbeddingService {

    private final EmbeddingModel embeddingModel;

    public KnowledgeEmbeddingService(EmbeddingModel embeddingModel) {
        this.embeddingModel = embeddingModel;
    }

    public List<float[]> embedDocuments(List<String> documents) {
        return embed(documents, TaskType.RETRIEVAL_DOCUMENT);
    }

    public float[] embedQuery(String query) {
        return embed(List.of(query), TaskType.RETRIEVAL_QUERY).getFirst();
    }

    private List<float[]> embed(List<String> texts, TaskType taskType) {
        var options = GoogleGenAiTextEmbeddingOptions.builder()
                .taskType(taskType)
                .build();
        List<float[]> embeddings = new ArrayList<>(texts.size());
        try {
            for (int start = 0; start < texts.size(); start += 100) {
                List<String> batch = texts.subList(start, Math.min(start + 100, texts.size()));
                List<Embedding> results = embeddingModel.call(new EmbeddingRequest(batch, options)).getResults();
                if (results.size() != batch.size()) {
                    throw new IllegalStateException("Embedding provider returned an unexpected number of vectors");
                }
                embeddings.addAll(results.stream().map(Embedding::getOutput).toList());
            }
            return embeddings;
        } catch (TransientAiException | NonTransientAiException exception) {
            throw new AiProviderUnavailableException(exception);
        }
    }
}
