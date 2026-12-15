import { memo } from "react";
import { MessageSquare, Plus, Sparkles, Trash2, X } from "lucide-react";
import type { ConversationSummary } from "../types/chat";

interface Props {
    conversations: ConversationSummary[];
    activeId: string | null;
    error: string | null;
    open: boolean;
    onClose: () => void;
    onNewChat: () => void;
    onSelect: (id: string) => void;
    onDelete: (id: string) => void;
}

const formatTime = (iso: string) =>
    new Date(iso).toLocaleString(undefined, { dateStyle: "medium", timeStyle: "short" });

/** Past conversations. On small screens it slides in over the chat. */
export const Sidebar = memo(function Sidebar(props: Props) {
    const { conversations, activeId, error, open, onClose, onNewChat, onSelect, onDelete } = props;
    return (
        <>
            <aside className={`sidebar${open ? " open" : ""}`}>
                <div className="brand">
                    <div className="logo"><Sparkles size={18} /></div>
                    <div className="brand-text">
                        <h1>SmartWork AI</h1>
                        <p>Local Qwen3 1.7B via Ollama</p>
                    </div>
                    <button type="button" className="icon-btn close" onClick={onClose} aria-label="Close sidebar">
                        <X size={18} />
                    </button>
                </div>

                <button type="button" className="new-chat" onClick={onNewChat}>
                    <Plus size={16} /> New chat
                </button>

                <h2 className="section-title">
                    Conversations <span className="count">{conversations.length}</span>
                </h2>
                <ul className="conversations">
                    {error && <li className="list-note error">{error}</li>}
                    {!error && conversations.length === 0 && <li className="list-note">No conversations yet.</li>}
                    {conversations.map(c => (
                        <li key={c.conversationId}>
                            <button
                                type="button"
                                className={`conversation${c.conversationId === activeId ? " active" : ""}`}
                                onClick={() => onSelect(c.conversationId)}
                                title={c.title}
                            >
                                <MessageSquare size={16} className="conversation-icon" />
                                <span className="conversation-text">
                                    <span className="conversation-title">{c.title}</span>
                                    <span className="conversation-meta">
                                        {c.messageCount} messages · {formatTime(c.lastMessageAt)}
                                    </span>
                                </span>
                            </button>
                            <button
                                type="button"
                                className="icon-btn delete"
                                aria-label={`Delete "${c.title}"`}
                                onClick={() => {
                                    if (confirm(`Delete the conversation "${c.title}"?`)) onDelete(c.conversationId);
                                }}
                            >
                                <Trash2 size={15} />
                            </button>
                        </li>
                    ))}
                </ul>
            </aside>
            {open && <div className="backdrop" onClick={onClose} />}
        </>
    );
});
