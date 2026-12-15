package com.smartwork.ai.chat.dto;

import java.time.Instant;

public record ChatMessageView(
        String role,
        String content,
        Instant createdAt
) {
}
