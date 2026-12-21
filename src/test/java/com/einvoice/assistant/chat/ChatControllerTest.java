package com.einvoice.assistant.chat;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.google.genai.errors.GenAiIOException;
import java.io.InterruptedIOException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Web layer test: controller + validation + GlobalExceptionHandler. The model is never called. */
@WebMvcTest(ChatController.class)
class ChatControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ChatService chatService;

    @Test
    void validQuestion_returns200WithAnswer() throws Exception {
        when(chatService.ask(any())).thenReturn(new ChatAnswer("Hello", "test-model", 5, List.of()));

        postQuestion("\"Hi\"")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("Hello"))
                .andExpect(jsonPath("$.model").value("test-model"))
                .andExpect(jsonPath("$.durationMs").value(5));

        verify(chatService).ask(new ChatRequest("Hi"));
    }

    @Test
    void answerWithSources_returnsTheSourcesAsJson() throws Exception {
        when(chatService.ask(any())).thenReturn(new ChatAnswer("301 is export [1].", "test-model", 900, List.of(
                new Source(1, "codes.pdf", 10, 0.71),
                new Source(2, "notes.md", null, 0.65))));

        postQuestion("\"What is 301?\"")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sources.length()").value(2))
                .andExpect(jsonPath("$.sources[0].number").value(1))
                .andExpect(jsonPath("$.sources[0].filename").value("codes.pdf"))
                .andExpect(jsonPath("$.sources[0].page").value(10))
                .andExpect(jsonPath("$.sources[0].score").value(0.71))
                // Markdown has no pages: the client gets null, not a made-up page number.
                .andExpect(jsonPath("$.sources[1].page").value(nullValue()));
    }

    @Test
    void notFoundAnswer_returnsEmptySources_andNoModel() throws Exception {
        when(chatService.ask(any())).thenReturn(new ChatAnswer(PromptBuilder.NOT_FOUND_BOTH, null, 450, List.of()));

        postQuestion("\"What is the weather?\"")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value(PromptBuilder.NOT_FOUND_BOTH))
                .andExpect(jsonPath("$.model").value(nullValue()))
                // An empty list, not a missing field: clients can always loop over "sources".
                .andExpect(jsonPath("$.sources").isArray())
                .andExpect(jsonPath("$.sources").isEmpty());
    }

    @Test
    void blankQuestion_returns400_andModelIsNotCalled() throws Exception {
        postQuestion("\"   \"")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.question").value("question must not be blank"));

        verifyNoInteractions(chatService);
    }

    @Test
    void missingQuestion_returns400_andModelIsNotCalled() throws Exception {
        mockMvc.perform(post("/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.question").value("question must not be blank"));

        verifyNoInteractions(chatService);
    }

    @Test
    void tooLongQuestion_returns400_andModelIsNotCalled() throws Exception {
        postQuestion("\"" + "a".repeat(2001) + "\"")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.question").value("question must be at most 2000 characters"));

        verifyNoInteractions(chatService);
    }

    @Test
    void modelError_returns503_withoutInternalDetails() throws Exception {
        when(chatService.ask(any())).thenThrow(new TransientAiException("quota exceeded"));

        postQuestion("\"Hi\"")
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value(containsString("not available")))
                .andExpect(content().string(not(containsString("quota"))));
    }

    @Test
    void modelTimeout_returns503() throws Exception {
        // Same shape as the real error: Gemini wraps the SDK error in a plain RuntimeException.
        RuntimeException timeout = new RuntimeException("Failed to generate content",
                new GenAiIOException("Failed to execute HTTP request.", new InterruptedIOException("timeout")));
        when(chatService.ask(any())).thenThrow(timeout);

        postQuestion("\"Hi\"")
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void unexpectedError_returns500_withoutLeakingMessage() throws Exception {
        when(chatService.ask(any())).thenThrow(new IllegalStateException("db password=secret123"));

        postQuestion("\"Hi\"")
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.detail").value("Something went wrong."))
                .andExpect(content().string(not(containsString("secret123"))));
    }

    private ResultActions postQuestion(String questionJson) throws Exception {
        return mockMvc.perform(post("/api/chat")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"question\":" + questionJson + "}"));
    }
}
