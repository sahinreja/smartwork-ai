export interface ChatRequest {
    conversationId: string | null;
    message: string;
}

/** One stored message, as returned by GET /api/v1/chat/{conversationId}/messages. */
export interface HistoryMessage {
    role: "USER" | "ASSISTANT";
    content: string;
    createdAt: string;
}

/** One past conversation, as returned by GET /api/v1/chat/conversations. */
export interface ConversationSummary {
    conversationId: string;
    title: string;
    messageCount: number;
    lastMessageAt: string;
}

/** The Server-Sent Events of POST /api/v1/chat/stream, in order: start, token…, done (or error). */
export type StreamEvent =
    | { event: "start"; data: { conversationId: string } }
    | { event: "token"; data: { text: string } }
    | { event: "done"; data: { model: string } }
    | { event: "error"; data: { message: string } };

/** A message shown in the UI. ERROR messages are local only (never sent to the backend). */
export interface Message {
    id: string;
    role: "USER" | "ASSISTANT" | "ERROR";
    content: string;
    /** true while the answer is still arriving */
    streaming?: boolean;
    /** true if the user stopped the answer before it finished */
    stopped?: boolean;
}
