package com.eventease.controller;

import java.util.List;

import com.eventease.dto.ai.KnowledgeSourceResponse;
import com.eventease.service.AiService.ChatMessage;
import com.eventease.service.AiService.ChatResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.eventease.service.AiService;

@RestController
@ConditionalOnProperty(name = "spring.ai.model.chat", havingValue = "google-genai")
@RequestMapping("/api/v1/ai")
public class AiController {

    private final AiService aiService;

    public AiController(AiService aiService) {
        this.aiService = aiService;
    }

    public record ChatRequest(@NotEmpty @Size(max = 10) List<@Valid ChatMessageRequest> messages) {
    }

    public record ChatMessageRequest(
            @NotBlank @Pattern(regexp = "user|assistant") String role,
            @NotBlank @Size(max = 2000) String content) {
    }

    public record ChatResponse(String response, List<KnowledgeSourceResponse> sources) {
    }

    @PostMapping("/chat")
    public ResponseEntity<ChatResponse> chat(@Valid @RequestBody ChatRequest request) {
        List<ChatMessage> messages = request.messages().stream()
                .map(message -> new ChatMessage(message.role(), message.content()))
                .toList();
        ChatResult result = aiService.chat(messages);
        return ResponseEntity.ok(new ChatResponse(result.response(), result.sources()));
    }
}
