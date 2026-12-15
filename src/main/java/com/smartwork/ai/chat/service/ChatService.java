package com.smartwork.ai.chat.service;


import com.smartwork.ai.chat.dto.ChatMessageView;
import com.smartwork.ai.chat.dto.ChatRequest;
import com.smartwork.ai.chat.dto.ChatResponse;
import com.smartwork.ai.chat.dto.ChatStreamEvent;
import com.smartwork.ai.chat.dto.ConversationSummary;
import com.smartwork.ai.chat.entity.ChatMessageEntity;
import com.smartwork.ai.chat.repository.ChatMessageRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);

    private static final int MAX_CONVERSATIONS = 100;
    private static final int TITLE_LENGTH = 80;

    private final ChatClient chatClient;
    private final ChatMessageRepository chatMessageRepository;
    private final String modelName;
    private final int maxHistoryMessages;

    public ChatService(ChatClient chatClient,
                       ChatMessageRepository chatMessageRepository,
                       @Value("${spring.ai.ollama.chat.model}") String modelName,
                       @Value("${smartwork.chat.max-history-messages:20}") int maxHistoryMessages) {
        this.chatClient = chatClient;
        this.chatMessageRepository = chatMessageRepository;
        this.modelName = modelName;
        this.maxHistoryMessages = maxHistoryMessages;
    }

    /** Asks the model and returns the whole answer at once. */
    public ChatResponse chat(ChatRequest request){

        // conversation id if present pick that if not then generate new one
        UUID conversationId = conversationId(request);
        ChatMessageEntity userMessage = new ChatMessageEntity(conversationId, "USER", request.message());

        // Call local Qwen model. If this throws, nothing has been saved yet,
        // so a failed call can't leave a question without an answer in the history.
        String aiResponse = chatClient.prompt()
                .messages(promptMessages(conversationId, request.message()))
                .call()
                .content();

        // Save the question and the answer together. saveAll runs in one transaction: both or neither.
        ChatMessageEntity assistantMessage = new ChatMessageEntity(conversationId, "ASSISTANT", aiResponse);
        chatMessageRepository.saveAll(List.of(userMessage, assistantMessage));

        return new ChatResponse(
                conversationId,
                request.message(),
                aiResponse,
                modelName,
                Instant.now()
        );
    }

    /**
     * Same as {@link #chat}, but the answer arrives in pieces while the model writes it.
     *
     * <p>{@code .stream().content()} returns a Flux (a reactive stream) of text pieces instead of one String.
     * The pieces are sent to the browser as they arrive and also collected, so the full answer can be saved
     * when the stream completes:
     * <ul>
     *   <li>the model finishes → the question and the full answer are saved, then Done is sent;</li>
     *   <li>the model fails → a Failed event is sent, nothing is saved;</li>
     *   <li>the browser disconnects (the Stop button, New chat, closed tab) → Spring cancels the Flux, which also
     *       closes the connection to Ollama, so Ollama stops generating. The question and the partial answer are
     *       saved, so what the user saw is still there after a reload (nothing is saved if no text had arrived).</li>
     * </ul>
     */
    public Flux<ChatStreamEvent> stream(ChatRequest request) {
        UUID conversationId = conversationId(request);
        ChatMessageEntity userMessage = new ChatMessageEntity(conversationId, "USER", request.message());
        List<Message> messages = promptMessages(conversationId, request.message());
        StringBuilder answer = new StringBuilder();

        Flux<ChatStreamEvent> tokens = chatClient.prompt()
                .messages(messages)
                .stream()
                .content()
                .filter(text -> !text.isEmpty())
                .doOnNext(answer::append)
                // Fires only if the stream is cancelled while tokens are still arriving (not after they finished),
                // so it can't save twice with saveAndFinish below.
                .doOnCancel(() -> savePartialAnswer(userMessage, answer))
                .map(ChatStreamEvent.Token::new);

        // Runs only after the last token. The database call blocks, so it runs on a thread meant for that.
        Mono<ChatStreamEvent> saveAndFinish = Mono.fromCallable(() -> {
            ChatMessageEntity assistantMessage = new ChatMessageEntity(conversationId, "ASSISTANT", answer.toString());
            chatMessageRepository.saveAll(List.of(userMessage, assistantMessage));
            return (ChatStreamEvent) new ChatStreamEvent.Done(modelName);
        }).subscribeOn(Schedulers.boundedElastic());

        // concat runs these one after another: Started, then the tokens, then save + Done.
        return Flux.concat(
                        Mono.just(new ChatStreamEvent.Started(conversationId)),
                        tokens,
                        saveAndFinish)
                .onErrorResume(error -> {
                    log.warn("Streaming answer failed for conversation {}", conversationId, error);
                    return Mono.just(new ChatStreamEvent.Failed(
                            "The model could not answer: " + rootMessage(error)
                                    + ". Check that Ollama is running and " + modelName + " is pulled."));
                });
    }

    private void savePartialAnswer(ChatMessageEntity userMessage, StringBuilder answer) {
        String partial = answer.toString();
        if (partial.isBlank()) {
            return;
        }
        // The cancel arrives on a web-server thread; the database call blocks, so run it on a thread meant for that.
        Schedulers.boundedElastic().schedule(() -> {
            try {
                ChatMessageEntity assistantMessage =
                        new ChatMessageEntity(userMessage.getConversationId(), "ASSISTANT", partial);
                chatMessageRepository.saveAll(List.of(userMessage, assistantMessage));
                log.info("Answer stopped early for conversation {}; saved {} characters",
                        userMessage.getConversationId(), partial.length());
            } catch (RuntimeException e) {
                log.warn("Could not save the stopped answer for conversation {}", userMessage.getConversationId(), e);
            }
        });
    }

    public List<ChatMessageView> getHistory(UUID conversationId){
        return chatMessageRepository
                .findByConversationIdOrderByCreatedAtAsc(conversationId)
                .stream().map(
                        m -> new ChatMessageView(
                                m.getRole(),
                                m.getContent(),
                                m.getCreatedAt()
                        )
                ).toList();
    }

    /** Past conversations, most recently active first, with the first question shortened for the title. */
    public List<ConversationSummary> conversations() {
        return chatMessageRepository.findConversations(Limit.of(MAX_CONVERSATIONS)).stream()
                .map(c -> new ConversationSummary(
                        c.getConversationId(), shorten(c.getTitle()), c.getMessageCount(), c.getLastMessageAt()))
                .toList();
    }

    /** @return true if the conversation existed */
    @Transactional
    public boolean deleteConversation(UUID conversationId) {
        return chatMessageRepository.deleteByConversationId(conversationId) > 0;
    }

    private static UUID conversationId(ChatRequest request) {
        return request.conversationId() == null ? UUID.randomUUID() : request.conversationId();
    }

    /**
     * The prompt: the conversation's most recent messages (oldest first) plus the new question.
     * Only the last N are sent; the whole conversation would overflow the model's small context window.
     */
    private List<Message> promptMessages(UUID conversationId, String question) {
        List<ChatMessageEntity> recent = chatMessageRepository
                .findByConversationIdOrderByCreatedAtDesc(conversationId, Limit.of(maxHistoryMessages))
                .reversed();

        List<Message> messages = new ArrayList<>();
        for (ChatMessageEntity item : recent) {
            if ("USER".equals(item.getRole())) {
                messages.add(new UserMessage(item.getContent()));
            } else {
                messages.add(new AssistantMessage(item.getContent()));
            }
        }
        messages.add(new UserMessage(question));
        return messages;
    }

    private static String shorten(String text) {
        if (text == null || text.isBlank()) {
            return "Untitled conversation";
        }
        String oneLine = text.strip().replaceAll("\\s+", " ");
        return oneLine.length() > TITLE_LENGTH ? oneLine.substring(0, TITLE_LENGTH) + "…" : oneLine;
    }

    private static String rootMessage(Throwable error) {
        Throwable root = error;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return root.getMessage() == null ? root.getClass().getSimpleName() : root.getMessage();
    }
}
