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
  native message roles and browser payloads.

## Chrome Nano follow-up

The Chrome Prompt API also echoed the literal `Assistant:` label with flat
history. Seed fresh follow-up sessions with `initialPrompts` and stream only
the new request. Retain the warmed first turn and explicit download gate.
Verify the real Chrome path and reset behavior.

## Android Nano follow-up

Use the same bounded exchanges with ML Kit's `GenerateContentRequest`. Keep
prior user and model content separate, attach the optional instructions only
to the current question, and exclude partial replies if generation fails.
Check ML Kit request roles and first-turn defaults without requiring AICore.
