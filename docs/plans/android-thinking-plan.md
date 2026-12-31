# Android Thinking

1. Separate the active model's Thinking capability from browser CPU thread
   settings. Reuse the chat header, with no control for unsupported runtimes.
2. Persist a choice per LiteRT model. Default Qwen3 to on and Gemma 4 and
   MedGemma to off. Set the native reasoning budget per turn and keep the
   thought channel out of the transcript and history.
3. Run shared and Android tests and compile the Wasm source without replacing
   the running web distribution. Build debug APKs only. Use installed weights
   and fixed prompts for isolated GPU comparisons on the phone.
