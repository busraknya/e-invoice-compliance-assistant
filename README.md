# e-Invoice Compliance Assistant

An AI assistant that answers questions about e-invoice rules and checks sample invoices.
It uses Spring Boot, Spring AI and PostgreSQL (pgvector).

> Work in progress. This project uses only synthetic (fake) invoice data.

## What it will do

1. Answer questions about e-invoice documents and show the sources (RAG).
2. Say "I don't know" when the documents do not have the answer.
3. Mask personal data (tax number, national ID, IBAN, e-mail) before it goes to the model or to the logs.
4. Check a sample UBL invoice XML for required fields and VAT (tool use).
5. Offer its tools through an MCP server.

## Requirements

- Java 21
- Docker (for PostgreSQL + pgvector)
- One model provider:
  - **Gemini** (default): a free API key from Google AI Studio
  - **Ollama**: a running Ollama server

## Run

```bash
cp .env.example .env        # then add your own values
docker compose up -d        # start PostgreSQL
./mvnw spring-boot:run      # start the app (Gemini profile)
```

First upload a document (PDF or Markdown, `language` is `tr` or `en`):

```bash
curl -X POST localhost:8080/api/documents \
  -F "file=@notes.md" \
  -F "language=en"
```

| Answer | When |
|---|---|
| 201 | The document is stored. You get its id and the number of chunks. |
| 400 | Wrong file type, broken file, no text, bad language, or more than 500 chunks |
| 409 | The same file was uploaded before. You get the id of the stored document. |
| 413 | The file is larger than 10 MB |
| 503 | The AI model (for example the embedding quota) is not available |

Then ask a question:

```bash
curl -X POST localhost:8080/api/chat \
  -H "Content-Type: application/json" \
  -d '{"question":"What is an e-invoice?"}'
```

The answer has this shape (example values):

```json
{
  "answer": "An e-invoice is ... [1]. It is sent through ... [2].",
  "model": "gemini-3.5-flash-lite",
  "durationMs": 1850,
  "sources": [
    {"number": 1, "filename": "e-fatura-guide.pdf", "page": 4, "score": 0.71},
    {"number": 2, "filename": "notes.md", "page": null, "score": 0.65}
  ]
}
```

- `[1]` in the answer is `sources[0]`, `[2]` is `sources[1]`, and so on.
- `page` is `null` for Markdown files.
- `score` is the cosine similarity between the question and the chunk (higher is closer).

How it works:

1. The app finds the 6 chunks that are closest to the question (similarity at least 0.60).
   Change this with `RAG_TOP_K` and `RAG_SIMILARITY_THRESHOLD`.
2. If no chunk is close enough, the model is **not** called. The answer is a fixed
   "not found" sentence, `model` is `null` and `sources` is empty.
3. Otherwise the model gets the chunks and the question. It must answer only from the chunks
   and cite them. If they do not have the answer, it uses the same "not found" sentence,
   and `sources` is empty.

| Answer | When |
|---|---|
| 200 | You get an answer (or the "not found" sentence) |
| 400 | The question is empty or longer than 2000 characters |
| 503 | The AI model is not available (quota, timeout) |

## Known limitations

- **No login and no rate limit.** The app listens only on `127.0.0.1`. Do not open it to a network.
- **Slow uploads on the free Gemini tier.** The free tier allows 30,000 embedding tokens per minute.
  The app sends 10 chunks, then waits 20 seconds (change it with `INGESTION_BATCH_SIZE` and
  `INGESTION_PAUSE`). In our test, a 25-page PDF (100 chunks) took about 3 minutes (197 s).
  A document at the 500-chunk limit can take about 13 minutes. The request waits until the end.
- **One upload at a time.** Each upload waits between its own batches, but two uploads at the same
  time share one quota and can still get `429`. Upload documents one after another, with about
  one minute between them.
- **Large PDFs.** A document can have at most 500 chunks (about 125 pages). The limit is checked
  after the PDF is read, so a very large PDF still costs a few seconds.
- **Scanned PDFs** (images, no text layer) are rejected. There is no OCR.
- **Ollama profile:** the chat model runs on Ollama, but embeddings still use Gemini
  (internet and a Gemini key are needed).
- **Answers are not always complete.** With 8 test questions and `gemini-3.5-flash-lite`,
  5 answers were correct. The model sometimes says "not found" when the documents have the
  answer. `gemini-3.5-flash` gave better answers but took 14–21 seconds. A bigger test comes
  in stage 7.
- **Citations are not checked.** The app does not check that every `[n]` in the answer
  matches a real source.
- **No masking yet.** Questions go to the model as they are. Do not write real personal data
  (tax number, national ID, IBAN, e-mail). Masking comes in stage 4.

## Roadmap

- [x] 1. Skeleton: Spring Boot, Docker Compose, model connection, `/chat` endpoint, error handling
- [x] 2. Document upload: PDF/Markdown, chunking, embeddings, pgvector
- [x] 3. RAG: find related chunks, answer with sources, "I don't know"
- [ ] 4. Guardrails: masking, off-topic questions, prompt injection
- [ ] 5. Tool use: `validate_invoice` for UBL XML (safe XML parsing)
- [ ] 6. MCP server: `search_docs` and `validate_invoice`
- [ ] 7. Evaluation and performance: test set, measured results, one optimization
- [ ] 8. Tests and CI: Testcontainers, dependency scan, GitHub Actions
- [ ] 9. Documentation: architecture, results, security, limits
