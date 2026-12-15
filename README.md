# SmartWork AI

A private ChatGPT-style assistant that runs entirely on your own computer. It is built with **Spring Boot**,
**Spring AI** and **React**, and answers with a local **Qwen3 1.7B** model through **Ollama**, so no data leaves
your machine and there are no API costs.

## Features

- **Streaming answers**: text appears word by word as the model writes it, sent as Server-Sent Events.
- **Stop button**: stops an answer midway (or press Esc). The model stops generating at once, and the partial
  answer is kept.
- **Conversation memory**: follow-up questions use the earlier messages in the chat.
- **Chat history**: every conversation is saved in PostgreSQL. A sidebar lists past chats, which you can reopen
  or delete.
- **Local and private**: the model runs on your machine through Ollama.

## Tech stack

| Part | Technology |
|------|------------|
| Backend | Java 21, Spring Boot 4, Spring AI 2.1, Spring Web MVC, Project Reactor |
| AI model | Ollama with `qwen3:1.7b` |
| Database | PostgreSQL, Spring Data JPA, Flyway |
| Frontend | React 19, TypeScript, Vite, react-markdown, highlight.js, lucide-react |
| Tests | JUnit 5, Mockito, `@WebMvcTest` |

## How it works

```
React UI ──POST /api/v1/chat/stream──▶ ChatController ──▶ ChatService ──▶ Ollama (qwen3:1.7b)
   ▲                                                         │
   └──────── Server-Sent Events: start, token…, done ◀───────┤
                                                             ▼
                                               PostgreSQL (chat_messages)
```

1. The browser sends the question, plus the conversation id for a follow-up.
2. `ChatService` loads the last 20 messages of that conversation and sends them to the model along with the new
   question.
3. `ChatClient.stream()` returns the answer as a `Flux<String>`, and each piece is forwarded to the browser as a
   `token` event.
4. When the answer is complete, the question and the answer are saved together, then a `done` event is sent.
   - **If the model fails:** an `error` event is sent and nothing is saved.
   - **If the browser disconnects** (Stop, New chat, closed tab): the stream is cancelled, Ollama stops
     generating, and the partial answer is saved.

## Getting started

### Prerequisites

- JDK 21 or newer
- PostgreSQL running on `localhost:5432`
- [Ollama](https://ollama.com) installed
- Node.js 20 or newer (for the frontend)

### 1. Create the database

```bash
createdb -U postgres smartwork_ai
```

Flyway creates the tables automatically when the app starts.

### 2. Start Ollama and pull the model

```bash
ollama serve
```

Then, in another terminal:

```bash
ollama pull qwen3:1.7b
```

### 3. Run the backend

The database connection is read from environment variables. Set them if they differ from the defaults in
`backend/src/main/resources/application.yaml`:

```bash
export DB_URL=jdbc:postgresql://localhost:5432/smartwork_ai DB_USERNAME=postgres DB_PASSWORD=your_password
```

```bash
cd backend && ./mvnw spring-boot:run
```

The API runs on http://localhost:8080. You can check it at http://localhost:8080/actuator/health.

### 4. Run the frontend

```bash
cd frontend && npm install && npm run dev
```

Open http://localhost:5173. The Vite dev server forwards `/api` to the backend on port 8080.

## API

| Method | Path | Description |
|--------|------|-------------|
| `POST` | `/api/v1/chat/stream` | Ask a question; the answer streams back as Server-Sent Events |
| `POST` | `/api/v1/chat` | Ask a question; the whole answer comes back as one JSON response |
| `GET` | `/api/v1/chat/conversations` | Past conversations, newest first (title, message count, last activity) |
| `GET` | `/api/v1/chat/{conversationId}/messages` | All messages of one conversation |
| `DELETE` | `/api/v1/chat/{conversationId}` | Delete a conversation (`204`, or `404` if not found) |

The request body for both `POST` endpoints is:

```json
{ "conversationId": null, "message": "What is dependency injection?" }
```

Leave `conversationId` as `null` to start a new conversation, or pass the id you got back to ask a follow-up.

The stream sends these events:

```
event:start
data: {"conversationId":"3784e24c-..."}

event:token
data: {"text":"Dependency"}

event:done
data: {"model":"qwen3:1.7b"}
```

If the model fails, an `event:error` with `{"message": "..."}` is sent instead of `done`.

You can try the stream from a terminal:

```bash
curl -N -X POST localhost:8080/api/v1/chat/stream -H 'Content-Type: application/json' -d '{"message":"What is a Java record?"}'
```

## Configuration

These settings are in `backend/src/main/resources/application.yaml`:

| Property | Default | Meaning |
|----------|---------|---------|
| `spring.ai.ollama.chat.model` | `qwen3:1.7b` | The Ollama model to use |
| `spring.ai.ollama.chat.temperature` | `0.3` | Lower values give more focused answers |
| `spring.ai.ollama.chat.num-predict` | `1024` | Maximum length of one answer, in tokens |
| `spring.ai.ollama.chat.think` | `false` | Turns off Qwen3's slower "thinking" mode |
| `smartwork.chat.max-history-messages` | `20` | How many recent messages are sent to the model as memory |
| `spring.mvc.async.request-timeout` | `5m` | How long a streamed answer may take |

## Project structure

The repository holds two separate apps. Each one is built, run and tested on its own.

```
smartwork-ai/
├── backend/                 Spring Boot API (Maven)
│   ├── pom.xml
│   └── src/
├── frontend/                React app (Vite + npm)
│   ├── package.json
│   └── src/
└── README.md
```

### Backend (`backend/`)

```
src/main/java/com/smartwork/ai
├── SmartworkAiApplication.java
├── config/AiConfiguration.java          ChatClient with the system prompt
└── chat
    ├── controller/ChatController.java   REST and streaming endpoints
    ├── service/ChatService.java         prompt building, streaming, saving, history
    ├── repository/ChatMessageRepository.java
    ├── entity/ChatMessageEntity.java    one row of chat_messages
    └── dto/                             ChatRequest, ChatResponse, ChatStreamEvent, ConversationSummary, ChatMessageView
src/main/resources
├── application.yaml
└── db/migration/V1__create_chat_messages.sql
```

### Frontend (`frontend/`)

```
src
├── pages/ChatPage.tsx           layout: sidebar, messages, input
├── components/                  Sidebar, MessageBubble, Markdown, ChatInput
├── hooks/useChat.ts             chat state: streaming, stop, conversations
├── services/chatService.ts      API calls and the Server-Sent Events reader
└── types/chat.ts
```

See [frontend/README.md](frontend/README.md) for more detail.

## Running the tests

```bash
cd backend && ./mvnw test
```

The `contextLoads` test needs PostgreSQL running. The other tests mock the model and the database.

For the frontend, check the code style and the production build:

```bash
cd frontend && npm run lint && npm run build
```
