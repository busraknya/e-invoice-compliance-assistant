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

Test it:

```bash
curl -X POST localhost:8080/api/chat \
  -H "Content-Type: application/json" \
  -d '{"question":"What is an e-invoice?"}'
```

Upload a document (PDF or Markdown, `language` is `tr` or `en`):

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

## Roadmap

- [x] 1. Skeleton: Spring Boot, Docker Compose, model connection, `/chat` endpoint, error handling
- [x] 2. Document upload: PDF/Markdown, chunking, embeddings, pgvector
- [ ] 3. RAG: find related chunks, answer with sources, "I don't know"
- [ ] 4. Guardrails: masking, off-topic questions, prompt injection
- [ ] 5. Tool use: `validate_invoice` for UBL XML (safe XML parsing)
- [ ] 6. MCP server: `search_docs` and `validate_invoice`
- [ ] 7. Evaluation and performance: test set, measured results, one optimization
- [ ] 8. Tests and CI: Testcontainers, dependency scan, GitHub Actions
- [ ] 9. Documentation: architecture, results, security, limits
