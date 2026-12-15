import { useCallback, useEffect, useRef, useState } from "react";
import { LoaderCircle, Menu, Sparkles } from "lucide-react";
import { ChatInput } from "../components/ChatInput";
import { MessageBubble } from "../components/MessageBubble";
import { Sidebar } from "../components/Sidebar";
import { useChat } from "../hooks/useChat";

const SUGGESTIONS = [
    "Explain dependency injection in Spring Boot",
    "What is the difference between a record and a class in Java?",
    "Show a simple REST controller example",
];

export default function ChatPage() {
    const chat = useChat();
    const { messages, conversations, conversationId, streaming, loadingHistory } = chat;
    const [sidebarOpen, setSidebarOpen] = useState(false);
    const scrollRef = useRef<HTMLElement>(null);

    // Follow the newest text while it streams in, unless the user has scrolled up to read something.
    const stickToBottom = useRef(true);
    useEffect(() => {
        const box = scrollRef.current;
        if (box && stickToBottom.current) box.scrollTop = box.scrollHeight;
    }, [messages]);
    const onScroll = () => {
        const box = scrollRef.current;
        if (box) stickToBottom.current = box.scrollHeight - box.scrollTop - box.clientHeight < 80;
    };

    // Stable callbacks, so the memoized Sidebar doesn't re-render on every streamed token.
    const { openConversation, newChat, deleteConversation, send, stop } = chat;
    const closeSidebar = useCallback(() => setSidebarOpen(false), []);
    const select = useCallback((id: string) => {
        stickToBottom.current = true;
        openConversation(id);
        setSidebarOpen(false);
    }, [openConversation]);
    const startNewChat = useCallback(() => {
        newChat();
        setSidebarOpen(false);
    }, [newChat]);
    const ask = useCallback((text: string) => {
        stickToBottom.current = true;
        send(text);
    }, [send]);

    const title = conversations.find(c => c.conversationId === conversationId)?.title
        ?? (messages.find(m => m.role === "USER")?.content || "New chat");
    const empty = messages.length === 0 && !loadingHistory;

    return (
        <div className="app">
            <Sidebar
                conversations={conversations}
                activeId={conversationId}
                error={chat.listError}
                open={sidebarOpen}
                onClose={closeSidebar}
                onNewChat={startNewChat}
                onSelect={select}
                onDelete={deleteConversation}
            />

            <div className="main">
                <header className="topbar">
                    <button type="button" className="icon-btn menu" onClick={() => setSidebarOpen(true)}
                            aria-label="Show conversations">
                        <Menu size={20} />
                    </button>
                    <h2 className="chat-title">{title}</h2>
                </header>

                <main className="messages" ref={scrollRef} onScroll={onScroll} aria-live="polite">
                    {loadingHistory && (
                        <p className="status"><LoaderCircle size={16} className="spin" /> Loading conversation…</p>
                    )}

                    {empty && (
                        <div className="welcome">
                            <div className="logo large"><Sparkles size={26} /></div>
                            <h2>How can I help?</h2>
                            <p>Ask a technical question. Java and Spring Boot examples included.</p>
                            <div className="chips">
                                {SUGGESTIONS.map(s => (
                                    <button key={s} type="button" className="chip" onClick={() => ask(s)}>{s}</button>
                                ))}
                            </div>
                        </div>
                    )}

                    {messages.map(m => <MessageBubble key={m.id} message={m} />)}
                </main>

                <ChatInput disabled={loadingHistory} streaming={streaming} onSend={ask} onStop={stop} />
            </div>
        </div>
    );
}
