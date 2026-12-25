package com.einvoice.assistant.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.einvoice.assistant.guardrail.PiiMasker;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;

/**
 * RAG flow with a fake vector store and a fake model.
 * The ChatClient is the real one; only the ChatModel behind it is a mock.
 * So the test does not depend on the order of the fluent calls (system, user, call...),
 * and we can check the exact Prompt that would go to Gemini.
 */
class ChatServiceTest {

    private static final String QUESTION = "What is 301?";

    private final VectorStore vectorStore = mock(VectorStore.class);
    private final ChatModel chatModel = mock(ChatModel.class);
    private final PromptBuilder promptBuilder = new PromptBuilder();
    private ChatService service;

    @BeforeEach
    void setUp() {
        // The real ChatClient copies the model's default options; a plain mock would return null here.
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        service = new ChatService(ChatClient.builder(chatModel), vectorStore, promptBuilder,
                new RagProperties(6, 0.60), new PiiMasker());
    }

    @Test
    void searchUsesTopKAndThreshold() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());

        service.ask(new ChatRequest("KDV?"));

        ArgumentCaptor<SearchRequest> request = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(request.capture());
        assertEquals("KDV?", request.getValue().getQuery());
        assertEquals(6, request.getValue().getTopK());
        assertEquals(0.60, request.getValue().getSimilarityThreshold());
    }

    @Test
    void noChunkAboveThreshold_answersWithoutCallingTheModel() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());

        ChatAnswer answer = service.ask(new ChatRequest("How is the weather?"));

        assertEquals(PromptBuilder.NOT_FOUND_BOTH, answer.answer());
        assertNull(answer.model());
        assertEquals(List.of(), answer.sources());
        verifyNoInteractions(chatModel);
    }

    @Test
    void chunksFound_modelGetsOurPrompt_andSourcesAreReturned() {
        Document chunk = pdfChunk();
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(chunk));
        modelAnswers("301 means export [1].");

        ChatAnswer answer = service.ask(new ChatRequest(QUESTION));

        // What went to the model: our system prompt and our <sources> message, nothing else.
        ArgumentCaptor<Prompt> sent = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(sent.capture());
        assertEquals(promptBuilder.systemPrompt(), sent.getValue().getSystemMessage().getText());
        assertEquals(promptBuilder.userMessage(QUESTION, List.of(chunk)), sent.getValue().getUserMessage().getText());

        // What came back to the user.
        assertEquals("301 means export [1].", answer.answer());
        assertEquals("test-model", answer.model());
        assertEquals(List.of(new Source(1, "codes.pdf", 10, 0.71)), answer.sources());
    }

    @Test
    void personalDataInTheQuestion_isMaskedBeforeSearchAndModel() {
        Document chunk = pdfChunk();
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(chunk));
        modelAnswers("Yes [1].");

        service.ask(new ChatRequest("Is VKN 1234567890 valid?"));

        // The search text goes to the embedding model, so it must be masked too.
        ArgumentCaptor<SearchRequest> search = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(search.capture());
        assertEquals("Is VKN [VKN_1] valid?", search.getValue().getQuery());

        ArgumentCaptor<Prompt> sent = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(sent.capture());
        assertEquals(promptBuilder.userMessage("Is VKN [VKN_1] valid?", List.of(chunk)),
                sent.getValue().getUserMessage().getText());
    }

    @Test
    void modelSaysNotFound_userGetsBothLanguages_andNoSources() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(pdfChunk()));
        modelAnswers(PromptBuilder.NOT_FOUND_EN + "\n");

        ChatAnswer answer = service.ask(new ChatRequest(QUESTION));

        // The model sometimes picks the wrong language, so the user always gets our fixed two-language sentence.
        assertEquals(PromptBuilder.NOT_FOUND_BOTH, answer.answer());
        // The model was called (so we know which model said it), but no chunk is shown as a source.
        assertEquals("test-model", answer.model());
        assertEquals(List.of(), answer.sources());
    }

    private static Document pdfChunk() {
        return Document.builder().text("301 is export.")
                .metadata(Map.of("filename", "codes.pdf", "page_number", 10)).score(0.71).build();
    }

    /** The fake model returns this text, like a real ChatResponse from Gemini. */
    private void modelAnswers(String text) {
        ChatResponse response = new ChatResponse(
                List.of(new Generation(new AssistantMessage(text))),
                ChatResponseMetadata.builder().model("test-model").build());
        when(chatModel.call(any(Prompt.class))).thenReturn(response);
    }
}
