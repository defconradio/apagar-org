# Browser CPU Qwen quality

1. Compare the current Qwen3 0.6B export, recommended non-thinking sampling,
   higher precision, and a newer small Qwen with the same Spanish questions.
2. Offer Qwen3 1.7B on browser CPU while keeping the installed 0.6B usable.
   Remember bounded thinking per CPU Qwen model (on for 0.6B, off for 1.7B).
   Do not change Android, WebGPU, Gemini Nano or shared chat context.
3. Check the development worker in Chrome and Firefox, including offline reuse
   and a follow-up question. Report errors and factual limitations separately.
