package com.einvoice.assistant.document;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.stream.IntStream;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.dao.DuplicateKeyException;

/** Flow rules of the upload, with fake (mock) chunker, database and vector store. */
@ExtendWith(MockitoExtension.class)
class DocumentServiceTest {

    private static final byte[] MD = "# VAT\nRate is 20 percent.".getBytes(StandardCharsets.UTF_8);

    @Mock DocumentChunker chunker;
    @Mock DocumentRepository repository;
    @Mock VectorStore vectorStore;
    @Captor ArgumentCaptor<List<Document>> sentBatches;

    private DocumentService service;

    @BeforeEach
    void setUp() {
        service = new DocumentService(new UploadValidator(), chunker, repository, vectorStore,
                new IngestionProperties(20, Duration.ZERO));
    }

    private void chunkerReturnsTwoChunks() {
        when(chunker.split(any(), any(), anyMap())).thenReturn(List.of(new Document("a"), new Document("b")));
    }

    @Test
    void newDocument_isStored_andEmbedded() {
        chunkerReturnsTwoChunks();

        DocumentResponse response = service.ingest("notes.md", MD, "tr");

        assertEquals(2, response.chunkCount());
        verify(repository).insert(eq(response.id()), eq("notes.md"), eq(DocumentType.MARKDOWN), eq("tr"),
                anyString(), eq((long) MD.length), eq(2));
        verify(vectorStore).add(any());
    }

    private List<Document> chunkerReturns(int count) {
        List<Document> chunks = IntStream.range(0, count).mapToObj(i -> new Document("chunk " + i)).toList();
        when(chunker.split(any(), any(), anyMap())).thenReturn(chunks);
        return chunks;
    }

    @Test
    void manyChunks_areSentInBatches_inTheSameOrder() {
        List<Document> chunks = chunkerReturns(45); // batch size is 20 (see setUp)

        service.ingest("notes.md", MD, "tr");

        // Three calls to the embedding model: 20 + 20 + 5 chunks.
        verify(vectorStore, times(3)).add(sentBatches.capture());
        List<List<Document>> batches = sentBatches.getAllValues();
        assertEquals(List.of(20, 20, 5), batches.stream().map(List::size).toList());
        // No chunk is lost, sent twice or reordered.
        assertEquals(chunks, batches.stream().flatMap(List::stream).toList());
    }

    @Test
    void failureInTheMiddle_stopsSending_andRemovesTheWholeDocument() {
        chunkerReturns(45); // 3 batches: 20 + 20 + 5
        RuntimeException quota = new RuntimeException("429 quota");
        // 1st call works, 2nd call fails.
        doNothing().doThrow(quota).when(vectorStore).add(any());

        RuntimeException thrown = assertThrows(RuntimeException.class, () -> service.ingest("notes.md", MD, "tr"));

        assertSame(quota, thrown, "the client must see the real cause");
        // The 3rd batch is never sent: no money spent after a failure.
        verify(vectorStore, times(2)).add(any());
        // Batch 1 is already in the database, so cleanup must remove the vectors of THIS document.
        ArgumentCaptor<UUID> insertedId = ArgumentCaptor.forClass(UUID.class);
        verify(repository).insert(insertedId.capture(), any(), any(), any(), any(), anyLong(), anyInt());
        Filter.Expression thisDocument =
                new FilterExpressionBuilder().eq("document_id", insertedId.getValue().toString()).build();
        verify(vectorStore).delete(thisDocument);
        verify(repository).deleteById(insertedId.getValue());
    }

    @Test
    void knownHash_gives409_withoutParsingOrEmbedding() {
        UUID existing = UUID.randomUUID();
        when(repository.findIdBySha256(anyString())).thenReturn(Optional.of(existing));

        DuplicateDocumentException ex = assertThrows(DuplicateDocumentException.class,
                () -> service.ingest("notes.md", MD, "tr"));

        assertEquals(existing, ex.existingId());
        verifyNoInteractions(chunker, vectorStore);
    }

    @Test
    void raceOnInsert_gives409_withoutEmbedding() {
        // Both requests passed the fast check; the database lets only one insert win.
        chunkerReturnsTwoChunks();
        doThrow(new DuplicateKeyException("sha256")).when(repository)
                .insert(any(), any(), any(), any(), any(), anyLong(), anyInt());

        assertThrows(DuplicateDocumentException.class, () -> service.ingest("notes.md", MD, "tr"));

        verifyNoInteractions(vectorStore);
    }

    @Test
    void embeddingFailure_undoesTheInsert_andKeepsTheOriginalError() {
        chunkerReturnsTwoChunks();
        RuntimeException modelDown = new RuntimeException("model down");
        doThrow(modelDown).when(vectorStore).add(any());

        RuntimeException thrown = assertThrows(RuntimeException.class, () -> service.ingest("notes.md", MD, "tr"));

        assertSame(modelDown, thrown, "the client must see the real cause (it becomes 503 or 500)");
        ArgumentCaptor<UUID> insertedId = ArgumentCaptor.forClass(UUID.class);
        verify(repository).insert(insertedId.capture(), any(), any(), any(), any(), anyLong(), anyInt());
        verify(repository).deleteById(insertedId.getValue());
        verify(vectorStore).delete(any(Filter.Expression.class));
    }

    @Test
    void invalidFile_neverTouchesTheDatabase() {
        assertThrows(InvalidDocumentException.class, () -> service.ingest("run.exe", MD, "tr"));

        verifyNoInteractions(repository, chunker, vectorStore);
    }

    @Test
    void cleanupFailure_doesNotHideTheOriginalError() {
        chunkerReturnsTwoChunks();
        RuntimeException modelDown = new RuntimeException("model down");
        doThrow(modelDown).when(vectorStore).add(any());
        doThrow(new RuntimeException("db down")).when(repository).deleteById(any());

        RuntimeException thrown = assertThrows(RuntimeException.class, () -> service.ingest("notes.md", MD, "tr"));

        assertSame(modelDown, thrown);
        assertEquals("db down", thrown.getSuppressed()[0].getMessage());
    }
}
