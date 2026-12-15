import { useCallback, useEffect, useRef, useState } from "react";
import {
    deleteConversation as deleteConversationApi,
    errorMessage,
    getHistory,
    listConversations,
    streamChat,
} from "../services/chatService";
import type { ConversationSummary, Message } from "../types/chat";

const STORAGE_KEY = "smartwork.conversationId";
// Read once when the app loads: the conversation that was open before the page was reloaded.
const savedConversationId = localStorage.getItem(STORAGE_KEY);

const message = (role: Message["role"], content: string): Message =>
    ({ id: crypto.randomUUID(), role, content });

/**
 * All chat state and logic, kept out of the components:
 * - the list of past conversations, and opening or deleting one
 * - sending a question and showing the answer as it streams in
 * - remembering the open conversation across reloads
 * Only one request runs at a time; opening another conversation or "New chat" cancels it,
 * which also stops the model on the backend.
 */
export function useChat() {
    const [messages, setMessages] = useState<Message[]>([]);
    const [conversations, setConversations] = useState<ConversationSummary[]>([]);
    const [conversationId, setConversationId] = useState<string | null>(savedConversationId);
    const [streaming, setStreaming] = useState(false);
    const [loadingHistory, setLoadingHistory] = useState(savedConversationId !== null);
    const [listError, setListError] = useState<string | null>(null);
    const requestRef = useRef<AbortController | null>(null);

    useEffect(() => {
        if (conversationId) localStorage.setItem(STORAGE_KEY, conversationId);
        else localStorage.removeItem(STORAGE_KEY);
    }, [conversationId]);

    /** Starts a new request, cancelling whatever was running. */
    const beginRequest = () => {
        requestRef.current?.abort();
        const controller = new AbortController();
        requestRef.current = controller;
        return controller;
    };

    const refreshConversations = useCallback(async () => {
        try {
            setConversations(await listConversations());
            setListError(null);
        } catch (error) {
            setListError(errorMessage(error));
        }
    }, []);

    const openConversation = useCallback(async (id: string) => {
        const controller = beginRequest();
        setStreaming(false);
        setConversationId(id);
        setMessages([]);
        setLoadingHistory(true);
        try {
            const history = await getHistory(id, controller.signal);
            setMessages(history.map(m => message(m.role, m.content)));
        } catch (error) {
            if (!controller.signal.aborted) {
                setMessages([message("ERROR", `Couldn't load this conversation. ${errorMessage(error)}`)]);
            }
        } finally {
            if (requestRef.current === controller) {
                requestRef.current = null;
                setLoadingHistory(false);
            }
        }
    }, []);

    const newChat = useCallback(() => {
        requestRef.current?.abort();
        requestRef.current = null;
        setStreaming(false);
        setLoadingHistory(false);
        setMessages([]);
        setConversationId(null);
    }, []);

    const deleteConversation = useCallback(async (id: string) => {
        try {
            await deleteConversationApi(id);
            if (id === conversationId) newChat();
        } catch (error) {
            setListError(errorMessage(error));
        }
        await refreshConversations();
    }, [conversationId, newChat, refreshConversations]);

    // On first load: fetch the sidebar list, and reopen the conversation from before the reload.
    // State is only set once the data arrives (in .then), never synchronously inside the effect.
    useEffect(() => {
        const list = new AbortController();
        listConversations(list.signal)
            .then(setConversations)
            .catch(error => { if (!list.signal.aborted) setListError(errorMessage(error)); });

        const history = new AbortController();
        if (savedConversationId) {
            requestRef.current = history;
            getHistory(savedConversationId, history.signal)
                .then(h => setMessages(h.map(m => message(m.role, m.content))))
                .catch(error => {
                    if (!history.signal.aborted) {
                        setMessages([message("ERROR", `Couldn't load this conversation. ${errorMessage(error)}`)]);
                    }
                })
                .finally(() => {
                    if (requestRef.current === history) {
                        requestRef.current = null;
                        setLoadingHistory(false);
                    }
                });
        }
        return () => {
            list.abort();
            history.abort();
        };
    }, []);

    // Cancel a running request if the page goes away.
    useEffect(() => () => requestRef.current?.abort(), []);

    const send = useCallback(async (text: string) => {
        const question = text.trim();
        if (!question || requestRef.current) return;

        const controller = beginRequest();
        const answerId = crypto.randomUUID();
        const updateAnswer = (change: (m: Message) => Message) =>
            setMessages(prev => prev.map(m => (m.id === answerId ? change(m) : m)));
        // Shows an error: in place of the answer if nothing arrived, otherwise after the partial answer.
        const fail = (text: string) => setMessages(prev => {
            const answer = prev.find(m => m.id === answerId);
            if (answer && !answer.content) {
                return prev.map(m => (m.id === answerId ? { ...m, role: "ERROR", content: text, streaming: false } : m));
            }
            return [...prev.map(m => (m.id === answerId ? { ...m, streaming: false } : m)), message("ERROR", text)];
        });

        setMessages(prev => [...prev, message("USER", question), { id: answerId, role: "ASSISTANT", content: "", streaming: true }]);
        setStreaming(true);
        try {
            await streamChat({ conversationId, message: question }, controller.signal, ({ event, data }) => {
                if (event === "start") setConversationId(data.conversationId);
                else if (event === "token") updateAnswer(m => ({ ...m, content: m.content + data.text }));
                else if (event === "error") fail(data.message);
            });
        } catch (error) {
            if (controller.signal.aborted) updateAnswer(m => ({ ...m, stopped: true }));
            else fail(errorMessage(error));
        } finally {
            const stopped = controller.signal.aborted;
            if (requestRef.current === controller) {
                requestRef.current = null;
                setStreaming(false);
                updateAnswer(m => ({ ...m, streaming: false }));
                // A new conversation now has a title; counts and order changed. After a stop, the backend saves
                // the partial answer a moment after it notices the disconnect, so refresh a little later.
                setTimeout(refreshConversations, stopped ? 800 : 0);
            }
        }
    }, [conversationId, refreshConversations]);

    /**
     * Stops the answer that is being written. Closing the connection is enough: the backend notices,
     * stops the model and saves what was written so far.
     */
    const stop = useCallback(() => {
        requestRef.current?.abort();
    }, []);

    return {
        messages, conversations, conversationId, streaming, loadingHistory, listError,
        send, stop, newChat, openConversation, deleteConversation,
    };
}
