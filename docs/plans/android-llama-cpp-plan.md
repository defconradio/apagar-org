# Android CPU inference

Add llama.cpp as an in-process, explicit Android CPU choice, not an Ollama
server. Keep LiteRT-LM as the existing route and do not change Gemini Nano.

- Reuse the browser's GGUF catalogue pins, the resumable Android downloader
  and the model picker. Isolate downloads, removal and per-model preferences.
- Ship CPU-only ARM64 and x86-64 JNI builds using the same prebuilt pattern as
  speech. Preserve matching native symbols separately and check 16 KiB alignment.
- Keep one runtime resident. Use bounded chat turns, clear the KV cache for
  each request, stream visible text, and stop native work on cancellation.
- Exercise actual GGUF inference with cached weights, test selection and
  cancellation, run the quality gate, and inspect the debug APK.
