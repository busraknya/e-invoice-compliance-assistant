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
