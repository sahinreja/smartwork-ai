package com.smartwork.ai.chat.dto;

import java.time.Instant;
import java.util.UUID;

/** One past conversation, for the sidebar. Title = the first question asked (shortened). */
public record ConversationSummary(UUID conversationId, String title, long messageCount, Instant lastMessageAt) {}
