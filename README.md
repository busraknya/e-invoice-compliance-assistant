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

## Roadmap

- [x] 1. Skeleton: Spring Boot, Docker Compose, model connection, `/chat` endpoint, error handling
- [ ] 2. Document upload: PDF/Markdown, chunking, embeddings, pgvector
- [ ] 3. RAG: find related chunks, answer with sources, "I don't know"
- [ ] 4. Guardrails: masking, off-topic questions, prompt injection
- [ ] 5. Tool use: `validate_invoice` for UBL XML (safe XML parsing)
- [ ] 6. MCP server: `search_docs` and `validate_invoice`
- [ ] 7. Evaluation and performance: test set, measured results, one optimization
- [ ] 8. Tests and CI: Testcontainers, dependency scan, GitHub Actions
- [ ] 9. Documentation: architecture, results, security, limits
