import { useRef, useState, type KeyboardEvent } from "react";
import { ArrowUp, Square } from "lucide-react";

const MAX_LENGTH = 10_000; // same limit as the backend's @Size on ChatRequest.message

interface Props {
    /** true while a conversation is loading: nothing can be sent */
    disabled: boolean;
    /** true while an answer is being written: the send button becomes a stop button */
    streaming: boolean;
    onSend: (text: string) => void;
    onStop: () => void;
}

/**
 * The text box keeps its own state, so typing re-renders only this component, not the message list.
 * Enter sends, Shift+Enter adds a new line, Esc stops an answer; the box grows with its text up to a limit.
 * You can type the next question while an answer is still being written.
 */
export function ChatInput({ disabled, streaming, onSend, onStop }: Props) {
    const [text, setText] = useState("");
    const textareaRef = useRef<HTMLTextAreaElement>(null);

    const resize = () => {
        const el = textareaRef.current;
        if (!el) return;
        el.style.height = "auto";
        el.style.height = `${Math.min(el.scrollHeight, 200)}px`;
    };

    const submit = () => {
        if (disabled || streaming || !text.trim()) return;
        onSend(text);
        setText("");
        requestAnimationFrame(resize);
    };

    const onKeyDown = (e: KeyboardEvent<HTMLTextAreaElement>) => {
        if (e.key === "Escape" && streaming) {
            e.preventDefault();
            onStop();
            return;
        }
        // isComposing: don't send while an input method (e.g. for Bengali or Hindi) is still composing a word
        if (e.key === "Enter" && !e.shiftKey && !e.nativeEvent.isComposing) {
            e.preventDefault();
            submit();
        }
    };

    return (
        <div className="composer">
            <form className="composer-box" onSubmit={e => { e.preventDefault(); submit(); }}>
                <textarea
                    ref={textareaRef}
                    rows={1}
                    value={text}
                    maxLength={MAX_LENGTH}
                    onChange={e => { setText(e.target.value); resize(); }}
                    onKeyDown={onKeyDown}
                    placeholder="Ask SmartWork AI anything…"
                    aria-label="Message"
                    autoFocus
                />
                {streaming ? (
                    <button type="button" className="send stop" onClick={onStop}
                            aria-label="Stop generating" title="Stop generating (Esc)">
                        <Square size={14} fill="currentColor" />
                    </button>
                ) : (
                    <button type="submit" className="send" disabled={disabled || !text.trim()} aria-label="Send">
                        <ArrowUp size={18} />
                    </button>
                )}
            </form>
            <p className="hint">
                {streaming
                    ? "Writing an answer… press Esc or the stop button to stop it"
                    : "Enter to send · Shift + Enter for a new line · Runs locally on Qwen3 1.7B"}
            </p>
        </div>
    );
}
