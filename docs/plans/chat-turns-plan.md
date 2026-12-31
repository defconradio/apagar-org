# Preserve chat turns

The Firefox follow-up regression reproduced with the installed 270M GGUF:
one user message containing a transcript repeated the earlier answer, whereas
separate messages answered the latest request and recalled the previous fact.

- Keep complete exchanges in shared Kotlin. Select the same bounded suffix as
  before. Only the text-only engine path should format a labeled transcript.
- Supply real user and assistant messages to Wllama and WebLLM. Seed each fresh
  LiteRT-LM conversation with the same history, then send just the new request.
  Keep the user's optional instructions once, with the current request.
- Check literal role labels, budget trimming, cancellation, failures, resets,
  native message roles and browser payloads. Leave Nano's prompt unchanged.
