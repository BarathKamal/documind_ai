/*
 * Exposes authenticated question submission and paginated conversation history APIs.
 */
package com.documind.controller;

import com.documind.dto.request.ChatRequest;
import com.documind.security.AuthenticatedUser;
import com.documind.service.ChatService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/chat")
public class ChatController {
    private final ChatService chat;

    // Injects the chat application service.
    public ChatController(ChatService chat) { this.chat = chat; }

    // Submits a question using the authenticated user's identity.
    @PostMapping
    public Object ask(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody ChatRequest request) {
        return chat.ask(user.id(), request);
    }

    // Returns an owned conversation list or one conversation's paginated messages.
    @GetMapping("/history")
    public Object history(@AuthenticationPrincipal AuthenticatedUser user,
                          @RequestParam(required = false) @Positive Long conversationId,
                          @RequestParam(defaultValue = "0") @Min(0) int page,
                          @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return chat.history(user.id(), conversationId, page, size);
    }
}
