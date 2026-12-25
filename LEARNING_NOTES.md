# Learning Notes

Short notes about what I learned in each stage of this project.

## Stage 1 – Skeleton (2026-12-06)

- **Validation comes first.** In Spring Boot, `@Valid` runs before the controller method. A bad request never reaches the model. This saves money and makes the attack surface smaller.
- **One place for errors.** All errors go through one `@RestControllerAdvice` and use the `ProblemDetail` format. The client gets a short, safe message. Internal details and the user's input are not sent back; they go only to the log.
- **Libraries have hidden defaults.** I set the Spring AI retry to 2 attempts, but my measurements showed it did not work for Gemini. The real retry was inside the Google SDK (5 attempts by default). After I limited it there, the wait on errors went from 10–13 s to about 1–2 s.
- **Rule:** Do not assume a setting works. Measure it.

## Stage 2 – Document upload (2026-12-16)

- **Cheap checks first, expensive calls last.** The upload is checked in order: file type, size, SHA-256 duplicate check, chunk limit. Only then do we call the embedding model. A duplicate file returns `409` in about 8 ms, without any model call.
- **No long transactions around a model call.** The embedding call is slow, so it does not run inside a database transaction. If it fails, the code deletes the saved document row by hand (compensation). A real `429` from Gemini showed that this works: nothing stayed in the database.
- **Chunking has a cost.** I split text into 800-token chunks with 100 tokens of overlap. A 1500-page PDF became about 6000 chunks and took about 5 s to read, so I added a limit of 500 chunks.
- **Small inputs can be dangerous too.** A file name with control characters could write fake lines into the log (log injection). I wrote a failing test first, then fixed it.

## Stage 3 – RAG with sources (2026-12-21)

- **"I don't know" has two layers.** First, a similarity threshold (0.60): if no chunk is close enough, the model is not called at all. This is cheaper and the model has no chance to make things up. Second, the system prompt gives the model one exact "not found" sentence. When the model uses it, the app returns an empty source list.
- **Too strict is also a failure.** My first prompt was very strict ("only this sentence and nothing else"). The model then refused 3 of 4 questions that the documents could answer. Broad rules like "never" are often applied too widely. I changed one thing at a time and measured each change with the same 8 questions.
- **Model choice is a trade-off.** `gemini-3.5-flash` gave better answers than `flash-lite`, but it took 14–21 s and half of the questions hit our 20 s timeout. I kept `flash-lite` and moved the decision to stage 7, where a bigger test set will give better numbers.
- **Mock less, test more.** My first service test mocked the whole `ChatClient` call chain, so it broke when the call order changed. Now the test uses the real `ChatClient` with a fake `ChatModel`. It checks the exact prompt that goes to the model.

## Stage 4 – Guardrails (2026-12-25)

- **Mask before the first external call.** The question goes to Gemini twice: for the embedding and for the answer. So I mask it before the search, not only before the chat model.
- **In masking, a miss is worse than a false alarm.** I do not require a valid checksum, because a mistyped national ID is still personal data. For numbers written in groups I need a context word like "VKN", or a list of tax codes would be masked too.
- **Replace, do not delete.** Deleting a tag from `</sou</sources>rces>` built a new `</sources>` tag. Replacing it with `[TAG]` fixed this.
- **A system prompt is a request, not a guarantee.** The model sometimes ignored the language rule. So important checks are in code, and the prompt is only one of the layers.
