package com.einvoice.assistant.chat;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.stereotype.Service;

/** Sends the user's question to the chat model and measures the duration. */
@Service
public class ChatService {

    private final ChatClient chatClient;

    public ChatService(ChatClient.Builder builder) {
        this.chatClient = builder.build();
    }

    public ChatAnswer ask(ChatRequest request) {
        long start = System.nanoTime();

        ChatResponse response = chatClient.prompt().user(request.question()).call().chatResponse();

        long durationMs = (System.nanoTime() - start) / 1_000_000;

        String answer = response.getResult().getOutput().getText();

        String model = response.getMetadata().getModel();

        return new ChatAnswer(answer, model, durationMs);
    }

}
