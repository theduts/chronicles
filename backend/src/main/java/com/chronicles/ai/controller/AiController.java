package com.chronicles.ai.controller;

import com.chronicles.ai.dto.AiAssistRequest;
import com.chronicles.ai.dto.AiAssistResponse;
import com.chronicles.ai.dto.AiProviderCatalogResponse;
import com.chronicles.ai.dto.AiTestRequest;
import com.chronicles.ai.dto.AiTestResponse;
import com.chronicles.ai.service.AiService;
import com.chronicles.domain.User;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
public class AiController {

    public static final String API_KEY_HEADER = "X-AI-Api-Key";

    private final AiService aiService;

    @GetMapping("/providers")
    public ResponseEntity<AiProviderCatalogResponse> getProviders() {
        return ResponseEntity.ok(aiService.getProviderCatalog());
    }

    @PostMapping("/test")
    public ResponseEntity<AiTestResponse> testConnection(
            @AuthenticationPrincipal User user,
            @RequestHeader(value = API_KEY_HEADER, required = false) String apiKey,
            @Valid @RequestBody AiTestRequest request
    ) {
        return ResponseEntity.ok(aiService.testConnection(user.getId(), request, apiKey));
    }

    @PostMapping("/assist")
    public ResponseEntity<AiAssistResponse> assist(
            @AuthenticationPrincipal User user,
            @RequestHeader(value = API_KEY_HEADER, required = false) String apiKey,
            @Valid @RequestBody AiAssistRequest request
    ) {
        return ResponseEntity.ok(aiService.assist(user.getId(), request, apiKey));
    }
}
