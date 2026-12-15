package com.smartwork.ai.chat.dto;

import java.time.Instant;
import java.util.UUID;

public record ChatResponse(
        UUID conversationId,
        String userMessage,
        String aiResponse,
        String model,
        Instant createdAt
) {}
