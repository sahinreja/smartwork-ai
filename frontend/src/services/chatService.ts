import axios from "axios";
import type { ChatRequest, ConversationSummary, HistoryMessage, StreamEvent } from "../types/chat";

/**
 * In development, "/api" is forwarded to the Spring Boot backend by the Vite proxy (see vite.config.ts),
 * so the browser sees one origin and no CORS setup is needed. Set VITE_API_BASE_URL to call another server.
 */
const BASE_URL: string = import.meta.env.VITE_API_BASE_URL ?? "/api/v1";

const api = axios.create({ baseURL: BASE_URL, timeout: 30_000 });

const UNREACHABLE = "Can't reach the SmartWork AI server. Check that the backend is running on port 8080.";

/** An error whose message is already written for the user. */
class ApiError extends Error {}

export const listConversations = async (signal?: AbortSignal): Promise<ConversationSummary[]> =>
    (await api.get<ConversationSummary[]>("/chat/conversations", { signal })).data;

export const getHistory = async (conversationId: string, signal?: AbortSignal): Promise<HistoryMessage[]> =>
    (await api.get<HistoryMessage[]>(`/chat/${conversationId}/messages`, { signal })).data;

export const deleteConversation = async (conversationId: string): Promise<void> => {
    await api.delete(`/chat/${conversationId}`);
};

/**
 * Sends a question and calls onEvent for each Server-Sent Event as it arrives.
 * fetch is used here, not axios: in the browser, axios can't hand over a response while it is still arriving.
 * (EventSource can't be used either: it only supports GET.) Each event looks like "event:token\ndata: {...}\n\n".
 * Aborting the signal closes the connection; the backend then stops the model.
 */
export async function streamChat(
    request: ChatRequest,
    signal: AbortSignal,
    onEvent: (event: StreamEvent) => void,
): Promise<void> {
    let response: Response;
    try {
        response = await fetch(`${BASE_URL}/chat/stream`, {
            method: "POST",
            headers: { "Content-Type": "application/json", Accept: "text/event-stream" },
            body: JSON.stringify(request),
            signal,
        });
    } catch (error) {
        if (signal.aborted) throw error;
        throw new ApiError(UNREACHABLE);
    }
    if (!response.ok || !response.body) {
        throw new ApiError(await describeFailedResponse(response));
    }

    const reader = response.body.pipeThrough(new TextDecoderStream()).getReader();
    let buffer = "";
    for (;;) {
        const { value, done } = await reader.read();
        if (done) break;
        buffer += value.replace(/\r\n/g, "\n");
        let end;
        while ((end = buffer.indexOf("\n\n")) >= 0) {
            const block = buffer.slice(0, end);
            buffer = buffer.slice(end + 2);
            let name = "message";
            let data = "";
            for (const line of block.split("\n")) {
                if (line.startsWith("event:")) name = line.slice(6).trim();
                else if (line.startsWith("data:")) data += line.slice(5).replace(/^ /, "");
            }
            if (data) onEvent({ event: name, data: JSON.parse(data) } as StreamEvent);
        }
    }
}

async function describeFailedResponse(response: Response): Promise<string> {
    if ([502, 503, 504].includes(response.status)) return UNREACHABLE; // the dev proxy can't reach the backend
    try {
        const body = await response.json() as { detail?: string; message?: string };
        if (body.detail || body.message) return (body.detail || body.message)!;
    } catch { /* not JSON */ }
    return response.status >= 500
        ? `The server had an error (${response.status}). Check that Ollama is running.`
        : `The server rejected the request (${response.status}).`;
}

/** Turns any request error into a sentence the user can act on. */
export const errorMessage = (error: unknown): string => {
    if (error instanceof ApiError) return error.message;
    if (!axios.isAxiosError(error)) return "Something went wrong. Please try again.";
    if (error.code === "ECONNABORTED") return "The server took too long to answer. Please try again.";
    // No response at all, or 502–504 from the dev proxy: the backend itself is not reachable.
    if (!error.response || [502, 503, 504].includes(error.response.status)) return UNREACHABLE;
    const data = error.response.data as { detail?: string; message?: string } | undefined;
    if (data?.detail || data?.message) return (data.detail || data.message)!;
    return `The server returned an error (${error.response.status}).`;
};
