import { env, pipeline, TextStreamer } from "@huggingface/transformers";

const model = "onnx-community/Qwen3-0.6B-ONNX";
const revision = "79346d370dfae34801d26993fda9ae2372900fd0";
const cacheName = "apagar-qwen3-int8-v1";
const base = `https://huggingface.co/${model}/resolve/${revision}/`;
const required = ["config.json", "tokenizer.json", "tokenizer_config.json", "onnx/model_int8.onnx"];
const system = { role: "system", content: "Responde en español, de forma clara y breve." };
let generator;
let history = [];

env.allowLocalModels = false;
env.useBrowserCache = true;
env.cacheKey = cacheName;
env.backends.onnx.wasm.numThreads = 1;
env.backends.onnx.wasm.wasmPaths = {
    wasm: new URL("onnxruntime-web/ort-wasm-simd-threaded.wasm", import.meta.url).href,
};

async function cached() {
    const cache = await caches.open(cacheName);
    const urls = new Set((await cache.keys()).map(request => request.url));
    return required.every(file => urls.has(base + file));
}

// Validate a tiny module returning i8x16.splat(0) before offering a large download.
function hasSimd() {
    return WebAssembly.validate(new Uint8Array([
        0, 97, 115, 109, 1, 0, 0, 0, 1, 5, 1, 96, 0, 1, 123,
        3, 2, 1, 0, 10, 8, 1, 6, 0, 65, 0, 253, 15, 11,
    ]));
}

async function load(download) {
    if (generator) return;
    // Do not silently fetch missing weights after cache eviction or during generation.
    env.fetch = download ? self.fetch.bind(self) : async () => new Response(null, { status: 404 });
    generator = await pipeline("text-generation", model, {
        revision,
        device: "wasm",
        dtype: "int8",
        progress_callback: ({ status, file, loaded }) => {
            if (status === "progress" && file === "onnx/model_int8.onnx") {
                self.postMessage({ progress: loaded / 617687478 });
            }
        },
    });
}

async function generate(prompt) {
    await load(false);
    const user = { role: "user", content: prompt };
    let answer = "";
    const streamer = new TextStreamer(generator.tokenizer, {
        skip_prompt: true,
        callback_function: text => {
            answer += text;
            self.postMessage({ text: answer });
        },
    });
    await generator([system, ...history, user], {
        streamer,
        tokenizer_encode_kwargs: { enable_thinking: false },
        max_new_tokens: 256,
        return_full_text: false,
    });
    if (answer) history = [...history, user, { role: "assistant", content: answer }].slice(-4);
}

async function run({ command, modelId, prompt }) {
    if (modelId !== "qwen3-0.6b") throw new Error("Unsupported CPU model");
    switch (command) {
        case "status":
            if (!hasSimd()) return { unsupported: true };
            return { cached: await cached() };
        case "download":
            await load(true);
            if (!await cached()) throw new Error("Model cache incomplete");
            return { cached: true };
        case "generate":
            await generate(prompt);
            return {};
        case "delete":
            await generator?.dispose();
            generator = undefined;
            history = [];
            await caches.delete(cacheName);
            return { cached: false };
        default:
            throw new Error("Unknown model command");
    }
}

self.onmessage = async ({ data }) => {
    try {
        self.postMessage({ ...await run(data), done: true });
    } catch {
        self.postMessage({ done: true, failed: true });
    }
};
