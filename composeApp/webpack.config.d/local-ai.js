// Only the selected runtime is loaded; neither belongs in the initial calculator bundle.
config.entry.webgpu = [require("path").resolve(__dirname, "kotlin/webgpu.worker.mjs")];
config.entry.cpu = [require("path").resolve(__dirname, "kotlin/cpu.worker.mjs")];

// Emit both builds locally. Wllama fetches only the one this browser needs.
config.module.rules.push({ test: /wllama\.wasm$/, type: "asset/resource" });
