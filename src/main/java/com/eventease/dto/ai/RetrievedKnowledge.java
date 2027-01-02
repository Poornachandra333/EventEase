package com.eventease.dto.ai;

import java.util.List;

public record RetrievedKnowledge(String context, List<KnowledgeSourceResponse> sources) {

    public static RetrievedKnowledge empty() {
        return new RetrievedKnowledge("", List.of());
    }

    public boolean isEmpty() {
        return sources.isEmpty();
    }
}
