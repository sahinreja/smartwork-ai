import { lazy, memo, Suspense } from "react";
import { Bot, TriangleAlert } from "lucide-react";
import type { Message } from "../types/chat";

// The Markdown renderer and code highlighter are loaded on first use, in a separate file,
// so the page itself opens quickly. Until it has loaded, the answer is shown as plain text.
const Markdown = lazy(() => import("./Markdown"));

/**
 * memo: a message re-renders only when its own object changes. While an answer streams in,
 * only that one bubble updates; the rest of the conversation is left alone.
 */
export const MessageBubble = memo(function MessageBubble({ message }: { message: Message }) {
    if (message.role === "USER") {
        return (
            <div className="row user">
                <div className="bubble">{message.content}</div>
            </div>
        );
    }
    const isError = message.role === "ERROR";
    const waiting = message.streaming && !message.content;
    const stoppedEmpty = message.stopped && !message.content;
    return (
        <div className={`row assistant${isError ? " error" : ""}`}>
            <div className="avatar" aria-hidden="true">
                {isError ? <TriangleAlert size={16} /> : <Bot size={16} />}
            </div>
            {waiting ? (
                <div className="typing" aria-label="Qwen is thinking"><span /><span /><span /></div>
            ) : stoppedEmpty ? (
                <div className="bubble stopped-note">Stopped before an answer was written.</div>
            ) : (
                <div className={`bubble${message.streaming ? " streaming" : ""}`}>
                    {isError ? message.content : (
                        <Suspense fallback={<div className="plain">{message.content}</div>}>
                            <Markdown text={message.content} />
                        </Suspense>
                    )}
                    {message.stopped && <span className="stopped-tag">Stopped</span>}
                </div>
            )}
        </div>
    );
});
