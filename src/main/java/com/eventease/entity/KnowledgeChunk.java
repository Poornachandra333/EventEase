package com.eventease.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

@Entity
@Table(name = "ai_knowledge_chunks",
        uniqueConstraints = @UniqueConstraint(name = "uk_ai_knowledge_source_chunk",
                columnNames = {"source_id", "chunk_index"}),
        indexes = {
                @Index(name = "idx_ai_knowledge_source", columnList = "source_id"),
                @Index(name = "idx_ai_knowledge_type", columnList = "document_type")
        })
public class KnowledgeChunk {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "source_id", nullable = false, length = 128)
    private String sourceId;

    @Column(name = "source_title", nullable = false, length = 255)
    private String title;

    @Column(name = "document_type", nullable = false, length = 64)
    private String documentType;

    @Column(name = "chunk_index", nullable = false)
    private int chunkIndex;

    @Column(name = "chunk_content", nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "embedding_json", nullable = false, columnDefinition = "JSON")
    private String embeddingJson;

    @Column(name = "embedding_profile", nullable = false, length = 128)
    private String embeddingProfile;

    @Column(name = "source_updated_at", nullable = false)
    private Instant sourceUpdatedAt;

    protected KnowledgeChunk() {
    }

    public KnowledgeChunk(
            String sourceId,
            String title,
            String documentType,
            int chunkIndex,
            String content,
            String embeddingJson,
            String embeddingProfile,
            Instant sourceUpdatedAt) {
        this.sourceId = sourceId;
        this.title = title;
        this.documentType = documentType;
        this.chunkIndex = chunkIndex;
        this.content = content;
        this.embeddingJson = embeddingJson;
        this.embeddingProfile = embeddingProfile;
        this.sourceUpdatedAt = sourceUpdatedAt;
    }

    public Long getId() {
        return id;
    }

    public String getSourceId() {
        return sourceId;
    }

    public String getTitle() {
        return title;
    }

    public String getDocumentType() {
        return documentType;
    }

    public int getChunkIndex() {
        return chunkIndex;
    }

    public String getContent() {
        return content;
    }

    public String getEmbeddingJson() {
        return embeddingJson;
    }

    public String getEmbeddingProfile() {
        return embeddingProfile;
    }

    public Instant getSourceUpdatedAt() {
        return sourceUpdatedAt;
    }
}
