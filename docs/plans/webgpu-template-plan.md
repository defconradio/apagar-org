# WebGPU chat templates

1. Check how WebLLM, Wllama and LiteRT-LM handle the thinking option.
2. Request and remove WebLLM's empty reasoning prefix only for Qwen3.
   Leave Gemma 4 and MedGemma on their native defaults. Preserve streamed
   snapshots, history, usage reporting and the normal 512-token cap.
3. Check split prefixes and ordinary text with synthetic streams. Compare
   short Gemma 4 replies using cached weights in isolated headless Chrome
   on Vulkan. Verify the development bundle and update the device guide.
