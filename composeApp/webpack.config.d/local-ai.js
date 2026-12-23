// Only the selected runtime is loaded; neither belongs in the initial calculator bundle.
config.entry.webgpu = [require("path").resolve(__dirname, "kotlin/webgpu.worker.mjs")];
config.entry.cpu = [require("path").resolve(__dirname, "kotlin/cpu.worker.mjs")];

// Transformers.js imports the WebGPU build by default. Use the CPU-only ORT bundle
// with its matching, same-origin Wasm binary instead of fetching a runtime from a CDN.
config.resolve.alias = {
    ...config.resolve.alias,
    "onnxruntime-web/webgpu$": "onnxruntime-web/wasm",
};
config.module.rules.push({ test: /ort-wasm-simd-threaded\.wasm$/, type: "asset/resource" });
