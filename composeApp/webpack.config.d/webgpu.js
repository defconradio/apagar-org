// A separate worker entry keeps the WebLLM runtime out of the initial app download.
config.entry.webgpu = [require("path").resolve(__dirname, "kotlin/webgpu.worker.mjs")];
