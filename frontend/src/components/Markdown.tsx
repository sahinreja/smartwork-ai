import { useRef, useState, type ComponentPropsWithoutRef } from "react";
import ReactMarkdown, { type Components, type ExtraProps } from "react-markdown";
import remarkGfm from "remark-gfm";
import rehypeHighlight from "rehype-highlight";
import { Check, Copy } from "lucide-react";

/*
 * Renders a model answer written in Markdown.
 * - remark-gfm adds GitHub-style tables, strikethrough, task lists and bare links.
 * - rehype-highlight colours code blocks that name their language (```java). The colours are in index.css.
 * - Raw HTML in the answer is shown as text, never run: react-markdown ignores HTML by default,
 *   so a model answer can't inject scripts into the page.
 * The plugin lists are defined once, outside the component, so they aren't rebuilt on every streamed token.
 */
const remarkPlugins = [remarkGfm];
const rehypePlugins = [rehypeHighlight];

/** A code block with its language name and a Copy button above it. */
function CodeBlock({ node, children, ...props }: ComponentPropsWithoutRef<"pre"> & ExtraProps) {
    const preRef = useRef<HTMLPreElement>(null);
    const [copied, setCopied] = useState(false);

    // The <code> inside has class "language-java" (from ```java); show that name in the header.
    const code = node?.children[0];
    const classes = code?.type === "element" ? code.properties.className : undefined;
    const language = Array.isArray(classes)
        ? classes.map(String).find(c => c.startsWith("language-"))?.slice("language-".length)
        : undefined;

    const copy = async () => {
        await navigator.clipboard.writeText(preRef.current?.textContent ?? "");
        setCopied(true);
        setTimeout(() => setCopied(false), 1500);
    };

    return (
        <div className="code-block">
            <div className="code-header">
                <span>{language ?? "code"}</span>
                <button type="button" onClick={copy} aria-label="Copy code">
                    {copied ? <Check size={14} /> : <Copy size={14} />}
                    {copied ? "Copied" : "Copy"}
                </button>
            </div>
            <pre ref={preRef} {...props}>{children}</pre>
        </div>
    );
}

/** react-markdown also passes its syntax-tree node; it must not end up as an HTML attribute. */
function withoutNode<T extends ExtraProps>({ node, ...props }: T) {
    void node;
    return props;
}

const components: Components = {
    pre: CodeBlock,
    // Links open in a new tab, so the chat stays open.
    a: props => <a {...withoutNode(props)} target="_blank" rel="noopener noreferrer" />,
    // Wide tables scroll sideways instead of stretching the page.
    table: props => <div className="table-wrap"><table {...withoutNode(props)} /></div>,
};

export default function Markdown({ text }: { text: string }) {
    return (
        <div className="markdown">
            <ReactMarkdown remarkPlugins={remarkPlugins} rehypePlugins={rehypePlugins} components={components}>
                {text}
            </ReactMarkdown>
        </div>
    );
}
