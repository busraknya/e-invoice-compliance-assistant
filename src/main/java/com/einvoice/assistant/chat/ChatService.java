package com.einvoice.assistant.chat;

import com.einvoice.assistant.guardrail.PiiMasker;
import java.util.List;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

/**
 * RAG flow: mask personal data, find the closest chunks, then ask the model to answer only from them.
 * If no chunk passes the threshold, the model is not called (cheaper, and no chance to make things up).
 */
@Service
public class ChatService {

    private final ChatClient chatClient;
    private final VectorStore vectorStore;
    private final PromptBuilder promptBuilder;
    private final RagProperties rag;
    private final PiiMasker piiMasker;

    public ChatService(ChatClient.Builder builder, VectorStore vectorStore,
                       PromptBuilder promptBuilder, RagProperties rag, PiiMasker piiMasker) {
        this.chatClient = builder.build();
        this.vectorStore = vectorStore;
        this.promptBuilder = promptBuilder;
        this.rag = rag;
        this.piiMasker = piiMasker;
    }

    public ChatAnswer ask(ChatRequest request) {
        long start = System.nanoTime();

        // Use only this masked text below, never request.question(): search and chat both call Gemini.
        String question = piiMasker.mask(request.question());

        // 1. Retrieve (one embedding call + one pgvector query).
        List<Document> chunks = vectorStore.similaritySearch(SearchRequest.builder()
                .query(question)
                .topK(rag.topK())
                .similarityThreshold(rag.similarityThreshold())
                .build());

        // 2. Nothing relevant: answer without the model.
        if (chunks.isEmpty()) {
            return new ChatAnswer(PromptBuilder.NOT_FOUND_BOTH, null, elapsedMs(start), List.of());
        }

        // 3. Generate.
        ChatResponse response = chatClient.prompt()
                .system(promptBuilder.systemPrompt())
                .user(promptBuilder.userMessage(question, chunks))
                .call()
                .chatResponse();

        String answer = response.getResult().getOutput().getText();
        String model = response.getMetadata().getModel();
        // 4. A not-found answer did not use the chunks: no sources, and our fixed sentence in both languages.
        if (PromptBuilder.isNotFound(answer)) {
            return new ChatAnswer(PromptBuilder.NOT_FOUND_BOTH, model, elapsedMs(start), List.of());
        }
        return new ChatAnswer(answer, model, elapsedMs(start), promptBuilder.sources(chunks));
    }

    private static long elapsedMs(long start) {
        return (System.nanoTime() - start) / 1_000_000;
    }
}
