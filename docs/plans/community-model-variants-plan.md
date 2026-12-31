# Community model variants

Keep one row per model family in **Modelos locales**. Expand the existing motor
control to show standard routes and optional community editions. For families
with just one standard runtime, offer the same control for choosing an edition.
Do not add controls to the chat header.

- Use distinct model IDs for independently modified weights. A change of edition
  starts a new conversation, while changing only the standard backend retains it.
  Never choose a community download automatically or replace a standard file.
- Pin the four browser CPU GGUF files, the Qwen3 0.6B WebGPU FP16 conversion and
  the Gemma 4 E2B Android LiteRT-LM file. Keep downloads explicit and removable.
  Use the existing WebLLM executable for Qwen, not code supplied by the converter.
- Check default routing, independent files, unavailable devices, narrow touch
  layouts and the development builds. Keep Android llama.cpp JNI out of this
  change: it needs its own native packaging and on-device validation.
