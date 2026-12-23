import { env, pipeline, TextStreamer } from "@huggingface/transformers";

const models = new Map([
    ["qwen3-0.6b", {
        repo: "onnx-community/Qwen3-0.6B-ONNX",
        revision: "79346d370dfae34801d26993fda9ae2372900fd0",
        cacheName: "apagar-qwen3-int8-v1",
        dtype: "int8",
        weightBytes: 617687478,
        templateOptions: { enable_thinking: false },
    }],
    ["gemma-3-270m", {
        repo: "onnx-community/gemma-3-270m-it-ONNX",
        revision: "2dbbfdb1b59bd034eb959428c6a7da9dd7ea27f0",
        cacheName: "apagar-gemma3-270m-q4-v1",
        dtype: "q4",
        weightBytes: 322933248,
        external: true,
    }],
    ["gemma-3-1b", {
        repo: "onnx-community/gemma-3-1b-it-ONNX",
        revision: "a58439f40017d3b99c7d378ff525e54e0ba08ebf",
        cacheName: "apagar-gemma3-1b-q4-v1",
        dtype: "q4",
        weightBytes: 859106816,
        external: true,
    }],
]);
let generator;
let loadedModel;
let phase;
let loadMs;

env.allowLocalModels = false;
env.useBrowserCache = true;
// Keep the pthread module at a same-origin URL instead of a cached blob URL.
env.useWasmCache = false;
env.backends.onnx.wasm.wasmPaths = {
    wasm: new URL("onnxruntime-web/ort-wasm-simd-threaded.wasm", import.meta.url).href,
    mjs: new URL("onnxruntime-web/ort-wasm-simd-threaded.mjs", import.meta.url).href,
};

async function cached(model) {
    const base = `https://huggingface.co/${model.repo}/resolve/${model.revision}/`;
    const graph = `onnx/model_${model.dtype}.onnx`;
    const required = ["config.json", "tokenizer.json", "tokenizer_config.json", graph];
    if (model.external) required.push(`${graph}_data`);
    const cache = await caches.open(model.cacheName);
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

async function load(model, download) {
    // BrowserLlmEngine terminates the worker on a switch.
    if (loadedModel === model) return;
    if (generator) throw new Error("Model switch requires a fresh worker");
    const started = performance.now();
    env.cacheKey = model.cacheName;
    // Transformers.js 4.3 probes tokenizer_config.json and config.json without passing
    // revision. Route those /main/ probes to the same pinned cache keys as the weights.
    env.remotePathTemplate = `{model}/resolve/${model.revision}/`;
    const weights = `onnx/model_${model.dtype}.onnx${model.external ? "_data" : ""}`;
    // Do not silently fetch missing weights after cache eviction or during generation.
    env.fetch = download ? self.fetch.bind(self) : async () => new Response(null, { status: 404 });
    generator = await pipeline("text-generation", model.repo, {
        revision: model.revision,
        device: "wasm",
        dtype: model.dtype,
        use_external_data_format: !!model.external,
        progress_callback: ({ status, file, loaded }) => {
            if (status === "progress" && file === weights) {
                self.postMessage({ progress: loaded / model.weightBytes });
            }
        },
    });
    if (!generator.tokenizer) {
        phase = "tokenizer";
        throw new Error("Missing tokenizer");
    }
    loadedModel = model;
    loadMs = download ? null : Math.round(performance.now() - started);
}

async function generate(model, messages) {
    const started = performance.now();
    phase = "cache";
    if (!generator && !await cached(model)) throw new Error("Incomplete cache");
    phase = "load";
    await load(model, false);
    phase = "tokenizer";
    let answer = "";
    let output = 0;
    let first;
    let lastToken;
    let firstCount;
    const streamer = new TextStreamer(generator.tokenizer, {
        skip_prompt: true,
        // Text callbacks buffer whole words, so count generated IDs before decoding.
        token_callback_function: tokens => {
            if (!tokens.length) return;
            lastToken = performance.now();
            first ??= lastToken;
            firstCount ??= tokens.length;
            output += tokens.length;
        },
        callback_function: text => {
            if (!text) return;
            answer += text;
            self.postMessage({ text: answer, output });
        },
    });
    phase = "generate";
    const [result] = await generator(messages, {
        streamer,
        tokenizer_encode_kwargs: model.templateOptions ?? {},
        max_new_tokens: 256,
        return_full_text: false,
    });
    // The streamer can stop at a word boundary. Only accept a continuation from
    // the newly appended assistant turn, never an earlier reply or the prompt.
    const chat = result?.generated_text;
    const last = Array.isArray(chat) && chat.length > messages.length ? chat.at(-1) : null;
    const final = last?.role === "assistant" && typeof last.content === "string" ? last.content : "";
    const prefix = answer.trim();
    if (final.trim().length > prefix.length && final.trimStart().startsWith(prefix)) {
        answer = final;
        self.postMessage({ text: answer, output: output || null });
    }
    if (!answer.trim()) {
        phase = "empty";
        throw new Error("No visible output");
    }
    if (output) self.postMessage({
        output, loadMs, threads: env.backends.onnx.wasm.numThreads,
        firstMs: Math.round(first - started),
        decodeRate: lastToken > first ? (output - firstCount) * 1000 / (lastToken - first) : null,
    });
}

async function run({ command, modelId, messages }) {
    const model = models.get(modelId);
    if (!model) throw new Error("Unsupported CPU model");
    switch (command) {
        case "status":
            if (!hasSimd()) return { unsupported: true };
            return { cached: await cached(model) };
        case "download":
            await load(model, true);
            if (!await cached(model)) throw new Error("Model cache incomplete");
            return { cached: true };
        case "warmup":
            if (!generator && await cached(model)) await load(model, false);
            return {};
        case "generate":
            await generate(model, messages);
            return {};
        case "delete":
            await generator?.dispose();
            generator = undefined;
            loadedModel = undefined;
            await caches.delete(model.cacheName);
            return { cached: false };
        default:
            throw new Error("Unknown model command");
    }
}

self.onmessage = async ({ data }) => {
    phase = data.command;
    try {
        if (!generator) {
            const shared = self.crossOriginIsolated && typeof SharedArrayBuffer !== "undefined";
            env.backends.onnx.wasm.numThreads = shared ? data.threads : 1;
        }
        self.postMessage({ ...await run(data), done: true });
    } catch (error) {
        // Never forward raw exception text: it can include user input or resource URLs.
        const message = error?.message ?? "";
        let failure = phase;
        if (/out of memory|allocation failed|cannot enlarge memory/i.test(message)) failure = "memory";
        else if (/chat_template|jinja|conversation roles/i.test(message)) failure = "template";
        else if (/onnxruntime|failed to call ortRun|session\.run/i.test(message)) failure = "inference";
        const retrySingle = !generator && data.threads > 1 && ["load", "warmup", "download"].includes(phase)
            && failure !== "memory" && /wasm|worker|thread|sharedarraybuffer|backend/i.test(message);
        self.postMessage({ done: true, failed: true, failure: retrySingle ? "threads" : failure });
    }
};
