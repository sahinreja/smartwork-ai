package com.smartwork.ai.chat.controller;

import com.smartwork.ai.chat.dto.ChatStreamEvent;
import com.smartwork.ai.chat.dto.ConversationSummary;
import com.smartwork.ai.chat.service.ChatService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import reactor.core.publisher.Flux;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ChatController.class)
class ChatControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    ChatService chatService;

    @Test
    void streamsServerSentEvents() throws Exception {
        UUID id = UUID.randomUUID();
        when(chatService.stream(any())).thenReturn(Flux.just(
                new ChatStreamEvent.Started(id), new ChatStreamEvent.Token("Hi "), new ChatStreamEvent.Token("there"),
                new ChatStreamEvent.Done("qwen3:1.7b")));

        MvcResult result = mvc.perform(post("/api/v1/chat/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Hello\"}"))
                .andExpect(request().asyncStarted())
                .andReturn();

        mvc.perform(asyncDispatch(result))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
                .andExpect(content().string(containsString("event:start\ndata: {\"conversationId\":\"" + id + "\"}")))
                .andExpect(content().string(containsString("event:token\ndata: {\"text\":\"Hi \"}")))
                .andExpect(content().string(containsString("event:done\ndata: {\"model\":\"qwen3:1.7b\"}")));
    }

    @Test
    void rejectsBlankMessageWithReadableDetail() throws Exception {
        mvc.perform(post("/api/v1/chat/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"  \"}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(chatService);
    }

    @Test
    void listsConversations() throws Exception {
        UUID id = UUID.randomUUID();
        when(chatService.conversations()).thenReturn(List.of(
                new ConversationSummary(id, "What is Spring Boot?", 4, Instant.parse("2026-12-15T10:00:00Z"))));

        mvc.perform(get("/api/v1/chat/conversations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].conversationId").value(id.toString()))
                .andExpect(jsonPath("$[0].title").value("What is Spring Boot?"))
                .andExpect(jsonPath("$[0].messageCount").value(4))
                .andExpect(jsonPath("$[0].lastMessageAt").value("2026-12-15T10:00:00Z"));
    }

    @Test
    void deleteReturns404ForUnknownConversation() throws Exception {
        UUID id = UUID.randomUUID();
        when(chatService.deleteConversation(id)).thenReturn(false);

        mvc.perform(delete("/api/v1/chat/{id}", id)).andExpect(status().isNotFound());
    }
}
