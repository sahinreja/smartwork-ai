package com.smartwork.ai.chat.controller;

import com.smartwork.ai.chat.dto.ChatMessageView;
import com.smartwork.ai.chat.dto.ChatRequest;
import com.smartwork.ai.chat.dto.ChatResponse;
import com.smartwork.ai.chat.dto.ChatStreamEvent;
import com.smartwork.ai.chat.dto.ConversationSummary;
import com.smartwork.ai.chat.service.ChatService;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/chat")
@CrossOrigin(origins = "http://localhost:5173")
public class ChatController {
    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    /** The whole answer in one JSON response. */
    @PostMapping
    public ChatResponse chat(@Valid @RequestBody ChatRequest chatRequest){
        return chatService.chat(chatRequest);
    }

    /**
     * The answer as Server-Sent Events (text/event-stream): "start", then many "token" events, then "done"
     * (or "error"). Spring MVC writes each Flux element to the response as soon as it is produced.
     */
    @PostMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<ChatStreamEvent>> stream(@Valid @RequestBody ChatRequest chatRequest) {
        return chatService.stream(chatRequest)
                .map(event -> ServerSentEvent.<ChatStreamEvent>builder(event).event(eventName(event)).build());
    }

    /** Past conversations for the sidebar, most recent first. */
    @GetMapping("/conversations")
    public List<ConversationSummary> conversations() {
        return chatService.conversations();
    }

    @GetMapping("/{conversationId}/messages")
    public List<ChatMessageView> getHistory(
            @PathVariable UUID conversationId) {
        return chatService.getHistory(conversationId);
    }

    @DeleteMapping("/{conversationId}")
    public ResponseEntity<Void> deleteConversation(@PathVariable UUID conversationId) {
        return chatService.deleteConversation(conversationId)
                ? ResponseEntity.noContent().build()
                : ResponseEntity.notFound().build();
    }

    private static String eventName(ChatStreamEvent event) {
        return switch (event) {
            case ChatStreamEvent.Started s -> "start";
            case ChatStreamEvent.Token t -> "token";
            case ChatStreamEvent.Done d -> "done";
            case ChatStreamEvent.Failed f -> "error";
        };
    }
}
