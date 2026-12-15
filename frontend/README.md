# SmartWork AI – frontend

React 19 + TypeScript + Vite chat UI for the `smartwork-ai` Spring Boot backend (local Qwen3 via Ollama).

## Run

1. Start Ollama and the backend (`../backend`, port 8080): see the main README.
2. `npm install` (first time), then `npm run dev` and open http://localhost:5173.

In development, Vite forwards `/api` to `http://localhost:8080` (see `vite.config.ts`), so no CORS setup is needed.
To call a different server, set `VITE_API_BASE_URL` (for example `VITE_API_BASE_URL=https://api.example.com/api/v1`).

## Code layout

| Path | What it does |
|---|---|
| `src/services/chatService.ts` | API calls: streamed answers (fetch + Server-Sent Events), conversation list, history, delete; readable errors |
| `src/hooks/useChat.ts` | Chat state: messages, streaming, past conversations, restoring the last one, "New chat" |
| `src/components/ChatInput.tsx` | Message box (Enter sends, Shift+Enter new line, grows with text) |
| `src/components/MessageBubble.tsx` | One message (memoized, so old messages don't re-render) |
| `src/components/Markdown.tsx` | Renders answers as Markdown: tables, lists, highlighted code with a Copy button |
| `src/components/Sidebar.tsx` | Past conversations (open, delete); slides in on small screens |
| `src/pages/ChatPage.tsx` | Page layout: header, scrolling messages, input pinned to the bottom |

## Scripts

`npm run dev` · `npm run build` (type-check + production build) · `npm run lint` · `npm run preview`
