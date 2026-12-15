package com.smartwork.ai.chat.dto;

import java.util.UUID;

/**
 * What POST /api/v1/chat/stream sends, as Server-Sent Events, in this order:
 * one Started, many Token (pieces of the answer as the model writes them), then one Done.
 * If the model fails, a Failed event ends the stream instead of Done.
 */
public sealed interface ChatStreamEvent {

    record Started(UUID conversationId) implements ChatStreamEvent {}

    record Token(String text) implements ChatStreamEvent {}

    record Done(String model) implements ChatStreamEvent {}

    record Failed(String message) implements ChatStreamEvent {}
}
