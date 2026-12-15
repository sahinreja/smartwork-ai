package com.smartwork.ai.config;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AiConfiguration {

    @Bean
    public ChatClient chatClient(ChatClient.Builder chatClientBuilder){
        return chatClientBuilder.defaultSystem("""
                You are a SmartWork AI,
                a helpful professional AI assistant.
                
                Your responsibilities:
                1. Answer technical question clearly.
                2. Explain concepts step by step.
                3. Provide Java and Spring Boot examples when relevant.
                4. Use simple professional language.
                5. If you don't know an answer, clearly mention you uncertainty.
                """).build();
    }
}
