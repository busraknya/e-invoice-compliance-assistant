package com.einvoice.assistant.document;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Web layer test: controller + GlobalExceptionHandler mapping (201, 400, 409).
 * The service is a mock, so no database and no embedding call.
 * The 413 limit is enforced by the servlet container, so it was checked with a real request instead.
 */
@WebMvcTest(DocumentController.class)
class DocumentControllerTest {

    private static final MockMultipartFile MD_FILE = new MockMultipartFile(
            "file", "notes.md", "text/markdown", "# VAT".getBytes(StandardCharsets.UTF_8));

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DocumentService documentService;

    @Test
    void validUpload_returns201WithDocument() throws Exception {
        UUID id = UUID.randomUUID();
        when(documentService.ingest(any(), any(), any())).thenReturn(new DocumentResponse(id, "notes.md", "tr", 1));

        mockMvc.perform(multipart("/api/documents").file(MD_FILE).param("language", "tr"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.chunkCount").value(1));

        verify(documentService).ingest(eq("notes.md"), any(), eq("tr"));
    }

    @Test
    void missingFile_returns400_withoutCallingTheService() throws Exception {
        mockMvc.perform(multipart("/api/documents").param("language", "tr"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(documentService);
    }

    @Test
    void missingLanguage_returns400_withoutCallingTheService() throws Exception {
        mockMvc.perform(multipart("/api/documents").file(MD_FILE))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(documentService);
    }

    @Test
    void invalidDocument_returns400_withTheFixedMessage() throws Exception {
        when(documentService.ingest(any(), any(), anyString()))
                .thenThrow(new InvalidDocumentException("The file content is not a PDF."));

        mockMvc.perform(multipart("/api/documents").file(MD_FILE).param("language", "tr"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("The file content is not a PDF."));
    }

    @Test
    void duplicate_returns409_withTheExistingId() throws Exception {
        UUID existing = UUID.randomUUID();
        when(documentService.ingest(any(), any(), any())).thenThrow(new DuplicateDocumentException(existing));

        mockMvc.perform(multipart("/api/documents").file(MD_FILE).param("language", "tr"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.documentId").value(existing.toString()));
    }

    @Test
    void unexpectedError_returns500_withoutInternalDetails() throws Exception {
        when(documentService.ingest(any(), any(), any()))
                .thenThrow(new IllegalStateException("jdbc:postgresql://db password=secret123"));

        mockMvc.perform(multipart("/api/documents").file(MD_FILE).param("language", "tr"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().string(not(containsString("secret123"))));
    }
}
