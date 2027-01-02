package com.eventease.dto.ai;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record KnowledgeDocumentRequest(
        @NotBlank
        @Size(max = 128)
        @Pattern(regexp = "[A-Za-z0-9._:-]+")
        String sourceId,
        @NotBlank
        @Size(max = 255)
        String title,
        @NotBlank
        @Pattern(regexp = "event-description|venue|policy|faq|cancellation|other")
        String documentType,
        @NotBlank
        @Size(max = 30000)
        String content) {
}
