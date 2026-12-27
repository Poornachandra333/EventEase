package com.eventease.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Component
@Validated
@ConfigurationProperties(prefix = "app.rag")
public class RagProperties {

    @Min(200)
    @Max(10000)
    private int chunkSize = 1000;

    @Min(0)
    @Max(5000)
    private int chunkOverlap = 150;

    @Min(200)
    @Max(100000)
    private int maxDocumentCharacters = 30000;

    @Min(1)
    @Max(20)
    private int retrievalLimit = 5;

    @DecimalMin("0.0")
    @DecimalMax("1.0")
    private double minimumSimilarity = 0.35;

    @NotBlank
    @Size(max = 128)
    private String embeddingProfile = "gemini-embedding-001/768";

    public int getChunkSize() {
        return chunkSize;
    }

    public void setChunkSize(int chunkSize) {
        this.chunkSize = chunkSize;
    }

    public int getChunkOverlap() {
        return chunkOverlap;
    }

    public void setChunkOverlap(int chunkOverlap) {
        this.chunkOverlap = chunkOverlap;
    }

    public int getMaxDocumentCharacters() {
        return maxDocumentCharacters;
    }

    public void setMaxDocumentCharacters(int maxDocumentCharacters) {
        this.maxDocumentCharacters = maxDocumentCharacters;
    }

    public int getRetrievalLimit() {
        return retrievalLimit;
    }

    public void setRetrievalLimit(int retrievalLimit) {
        this.retrievalLimit = retrievalLimit;
    }

    public double getMinimumSimilarity() {
        return minimumSimilarity;
    }

    public void setMinimumSimilarity(double minimumSimilarity) {
        this.minimumSimilarity = minimumSimilarity;
    }

    public String getEmbeddingProfile() {
        return embeddingProfile;
    }

    public void setEmbeddingProfile(String embeddingProfile) {
        this.embeddingProfile = embeddingProfile;
    }
}
