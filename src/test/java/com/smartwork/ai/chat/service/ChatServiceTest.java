package com.smartwork.ai.chat.service;

import com.smartwork.ai.chat.dto.ChatRequest;
import com.smartwork.ai.chat.dto.ChatResponse;
import com.smartwork.ai.chat.dto.ChatStreamEvent;
import com.smartwork.ai.chat.entity.ChatMessageEntity;
import com.smartwork.ai.chat.repository.ChatMessageRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.data.domain.Limit;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ChatServiceTest {

    // Deep stubs let us mock the fluent chain chatClient.prompt().messages(...).call().content()
    private final ChatClient chatClient = mock(ChatClient.class, RETURNS_DEEP_STUBS);
    private final ChatMessageRepository repository = mock(ChatMessageRepository.class);
    private final ChatService service = new ChatService(chatClient, repository, "qwen3:1.7b", 4);

    @Test
    @SuppressWarnings("unchecked")
    void sendsOnlyRecentHistoryOldestFirstPlusTheNewQuestion() {
        UUID conv = UUID.randomUUID();
        // The repository returns the newest messages first
        when(repository.findByConversationIdOrderByCreatedAtDesc(conv, Limit.of(4))).thenReturn(List.of(
                new ChatMessageEntity(conv, "ASSISTANT", "answer 2"),
                new ChatMessageEntity(conv, "USER", "question 2"),
                new ChatMessageEntity(conv, "ASSISTANT", "answer 1"),
                new ChatMessageEntity(conv, "USER", "question 1")));
        when(chatClient.prompt().messages(anyList()).call().content()).thenReturn("answer 3");

        ChatResponse response = service.chat(new ChatRequest(conv, "question 3"));

        ArgumentCaptor<List<Message>> sent = ArgumentCaptor.forClass(List.class);
        // atLeastOnce: the when(...) stubbing above also counted as a call; getValue() is the service's (last) one
        verify(chatClient.prompt(), atLeastOnce()).messages(sent.capture());
        assertThat(sent.getValue()).extracting(Message::getText)
                .containsExactly("question 1", "answer 1", "question 2", "answer 2", "question 3");
        assertThat(response.aiResponse()).isEqualTo("answer 3");
        assertThat(response.model()).isEqualTo("qwen3:1.7b");
    }

    @Test
    @SuppressWarnings("unchecked")
    void savesQuestionAndAnswerTogetherAfterTheModelAnswers() {
        when(chatClient.prompt().messages(anyList()).call().content()).thenReturn("Hello!");

        ChatResponse response = service.chat(new ChatRequest(null, "Hi"));

        ArgumentCaptor<List<ChatMessageEntity>> saved = ArgumentCaptor.forClass(List.class);
        verify(repository).saveAll(saved.capture());
        assertThat(saved.getValue()).extracting(ChatMessageEntity::getRole, ChatMessageEntity::getContent)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("USER", "Hi"),
                        org.assertj.core.groups.Tuple.tuple("ASSISTANT", "Hello!"));
        assertThat(saved.getValue()).allMatch(m -> m.getConversationId().equals(response.conversationId()));
        verify(repository, never()).save(any());
    }

    @Test
    void savesNothingWhenTheModelCallFails() {
        when(chatClient.prompt().messages(anyList()).call().content())
                .thenThrow(new IllegalStateException("Ollama is not running"));

        assertThatThrownBy(() -> service.chat(new ChatRequest(null, "Hi")))
                .hasMessage("Ollama is not running");

        verify(repository, never()).saveAll(any());
        verify(repository, never()).save(any());
    }

    // ---------- streaming ----------

    @Test
    @SuppressWarnings("unchecked")
    void streamsStartTokensDoneAndSavesTheJoinedAnswer() {
        when(chatClient.prompt().messages(anyList()).stream().content()).thenReturn(Flux.just("Hel", "", "lo!"));

        List<ChatStreamEvent> events = service.stream(new ChatRequest(null, "Hi")).collectList().block();

        assertThat(events).hasSize(4);
        assertThat(events.get(0)).isInstanceOf(ChatStreamEvent.Started.class);
        assertThat(events.subList(1, 3)).containsExactly(
                new ChatStreamEvent.Token("Hel"), new ChatStreamEvent.Token("lo!")); // empty piece skipped
        assertThat(events.get(3)).isEqualTo(new ChatStreamEvent.Done("qwen3:1.7b"));

        ArgumentCaptor<List<ChatMessageEntity>> saved = ArgumentCaptor.forClass(List.class);
        verify(repository).saveAll(saved.capture());
        assertThat(saved.getValue()).extracting(ChatMessageEntity::getRole, ChatMessageEntity::getContent)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("USER", "Hi"),
                        org.assertj.core.groups.Tuple.tuple("ASSISTANT", "Hello!"));
        UUID conversationId = ((ChatStreamEvent.Started) events.get(0)).conversationId();
        assertThat(saved.getValue()).allMatch(m -> m.getConversationId().equals(conversationId));
    }

    @Test
    void streamFailureSendsAnErrorEventAndSavesNothing() {
        when(chatClient.prompt().messages(anyList()).stream().content()).thenReturn(Flux.concat(
                Flux.just("Partial"), Flux.error(new IllegalStateException("connection refused"))));

        List<ChatStreamEvent> events = service.stream(new ChatRequest(null, "Hi")).collectList().block();

        assertThat(events.getLast()).isInstanceOfSatisfying(ChatStreamEvent.Failed.class,
                f -> assertThat(f.message()).contains("connection refused", "qwen3:1.7b"));
        verify(repository, never()).saveAll(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void stoppedStreamSavesThePartialAnswer() {
        when(chatClient.prompt().messages(anyList()).stream().content()).thenReturn(Flux.just("Par", "tial", "never sent"));

        // take(3) = the browser disconnects (Stop button) after Started and two tokens
        service.stream(new ChatRequest(null, "Hi")).take(3).blockLast();

        ArgumentCaptor<List<ChatMessageEntity>> saved = ArgumentCaptor.forClass(List.class);
        verify(repository, timeout(2000)).saveAll(saved.capture()); // saved on another thread
        assertThat(saved.getValue()).extracting(ChatMessageEntity::getRole, ChatMessageEntity::getContent)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("USER", "Hi"),
                        org.assertj.core.groups.Tuple.tuple("ASSISTANT", "Partial"));
    }

    @Test
    void streamStoppedBeforeAnyTextSavesNothing() throws InterruptedException {
        when(chatClient.prompt().messages(anyList()).stream().content()).thenReturn(Flux.just("a", "b"));

        // take(1) = only Started was received
        service.stream(new ChatRequest(null, "Hi")).take(1).blockLast();

        Thread.sleep(300);
        verify(repository, never()).saveAll(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void finishedStreamSavesOnlyOnce() throws InterruptedException {
        when(chatClient.prompt().messages(anyList()).stream().content()).thenReturn(Flux.just("a", "b"));

        service.stream(new ChatRequest(null, "Hi")).collectList().block();

        Thread.sleep(300);
        verify(repository, org.mockito.Mockito.times(1)).saveAll(any());
    }

    @Test
    void conversationTitlesAreShortenedToOneLine() {
        var row = mock(ChatMessageRepository.ConversationRow.class);
        when(row.getTitle()).thenReturn("  Explain\n\n" + "x".repeat(200));
        when(repository.findConversations(any())).thenReturn(List.of(row));

        String title = service.conversations().getFirst().title();

        assertThat(title).startsWith("Explain x").endsWith("…").hasSize(81);
    }
}
