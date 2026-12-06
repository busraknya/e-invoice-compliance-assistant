# Learning Notes

Short notes about what I learned in each stage of this project.

## Stage 1 – Skeleton (2026-12-06)

- **Validation comes first.** In Spring Boot, `@Valid` runs before the controller method. A bad request never reaches the model. This saves money and makes the attack surface smaller.
- **One place for errors.** All errors go through one `@RestControllerAdvice` and use the `ProblemDetail` format. The client gets a short, safe message. Internal details and the user's input are not sent back; they go only to the log.
- **Libraries have hidden defaults.** I set the Spring AI retry to 2 attempts, but my measurements showed it did not work for Gemini. The real retry was inside the Google SDK (5 attempts by default). After I limited it there, the wait on errors went from 10–13 s to about 1–2 s.
- **Rule:** Do not assume a setting works. Measure it.
