package com.eventease.repository;

import com.eventease.entity.KnowledgeChunk;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface KnowledgeChunkRepository extends JpaRepository<KnowledgeChunk, Long> {

    List<KnowledgeChunk> findByEmbeddingProfile(String embeddingProfile);

    void deleteBySourceId(String sourceId);
}
