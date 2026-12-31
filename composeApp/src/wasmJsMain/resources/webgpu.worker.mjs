import { CreateMLCEngine, deleteModelAllInfoInCache, hasModelInCache, prebuiltAppConfig } from "@mlc-ai/web-llm";
import { generate } from "./webgpu-stream.mjs";

// This community conversion is not in WebLLM's built-in catalogue. Pin the package and executable.
const medicalBase = "https://huggingface.co/adrboaventura/medgemma-2-E4B-it-q4f16_1-MLC/resolve/860afc12874d10a79bb8b6967c9f87668cbec0bc/";
const medical = {
    model: medicalBase,
    model_id: "medgemma-2-E4B-it-q4f16_1-MLC",
    model_lib: medicalBase + "medgemma-2-E4B-it-q4f16_1-webgpu.wasm",
    model_manifest: "mlc-model-manifest.json",
    buffer_size_required_bytes: 320 * 1024 * 1024,
    required_features: ["shader-f16"],
    integrity: {
        model_lib: "sha256-KSGgxOQLXt919RLvxxg5oJubmmwH8Bkpiey+Plf0CqM=",
        config: "sha256-NljxFduZV/Jl3Fj4KfqgObQSYlYghAjfrkS+T6Pu3VU=",
        tokenizer: {
            "tokenizer.json": "sha256-zI06DONkZszBJ4v5h99fcdsXGbnKa0EYJk9Fy2J7/g8=",
            "tokenizer_config.json": "sha256-4TYuok5hMVnYjIV7EJwD0PTp5RNNP229xGoqRcqovs8=",
        },
    },
};
// The nine shards match WebLLM's Qwen3 0.6B q4f16_1 tensor layout, not the stock FP32 route.
const communityQwen = {
    model: "https://huggingface.co/Jay0628/Qwen3-0.6B-abliterated-MLC-q4f16_1/resolve/21cd3471cec408100b67b2eb30796c5753c3b11e/",
    model_id: "Qwen3-0.6B-abliterated-q4f16_1-MLC",
    model_lib: "https://raw.githubusercontent.com/mlc-ai/binary-mlc-llm-libs/031aa891fe09882276f106a580f29161fc1968e2/web-llm-models/v0_2_87/base/Qwen3-0.6B-q4f16_1_cs1k-webgpu.wasm",
    required_features: ["shader-f16"],
    integrity: {
        model_lib: "sha256-snd5f/8SQLqrpngre6Zxg0+GECK5KDyT/LS7fAbQNz0=",
        config: "sha256-hMLmTomTjMmpXbECanRNUOj70h91CoPgRTS4rginGBY=",
        tokenizer: {
            "tokenizer.json": "sha256-rrEzB6cazY/oGGHZStVKtonfdzMYgJ7tPL55S0SS2uQ=",
            "tokenizer_config.json": "sha256-JTFT0HOM60xmjS7/lXcU3SvqC1bedyqf3M2Wy/UX5qA=",
        },
    },
};
const appConfig = { ...prebuiltAppConfig, model_list: [...prebuiltAppConfig.model_list, medical, communityQwen] };

const models = new Map([
    ["qwen3-0.6b", "Qwen3-0.6B-q4f32_1-MLC"],
    ["qwen3-0.6b-abliterated-webgpu", communityQwen.model_id],
    ["gemma-4-e2b", "gemma-4-E2B-it-q4f32_1-MLC"],
    ["medgemma-2-e4b", medical.model_id],
]);
let engine;

async function load(model) {
    if (!engine) {
        engine = await CreateMLCEngine(model, {
            appConfig,
            initProgressCallback: ({ progress }) => self.postMessage({ progress }),
        });
    }
}

async function status(model) {
    // Probe the same adapter preference WebLLM uses when loading the model.
    const cached = await hasModelInCache(model, appConfig);
    const adapter = await navigator.gpu?.requestAdapter({ powerPreference: "high-performance" }).catch(() => null);
    if (!adapter) return { cached, unsupported: true };
    const record = appConfig.model_list.find(entry => entry.model_id === model);
    if (record.required_features?.some(feature => !adapter.features.has(feature))) {
        return { cached, failure: "features" };
    }
    const required = record.buffer_size_required_bytes ?? 0;
    const { maxStorageBufferBindingSize, maxBufferSize } = adapter.limits;
    if (Math.min(maxStorageBufferBindingSize, maxBufferSize) < required) {
        return { cached, bufferMiB: required / (1024 * 1024) };
    }
    return { cached };
}

async function run({ command, modelId, messages }) {
    const model = models.get(modelId);
    if (!model) throw new Error("Unknown model");
    switch (command) {
        case "status":
            return status(model);
        case "warmup":
            if (!engine && !(await hasModelInCache(model, appConfig))) return { cached: false };
            await load(model);
            return { cached: true };
        case "download":
            await load(model);
            return { cached: true };
        case "delete":
            await engine?.unload();
            engine = undefined;
            await deleteModelAllInfoInCache(model, appConfig);
            return { cached: false };
        case "generate":
            if (!engine && !(await hasModelInCache(model, appConfig))) throw new Error("Model evicted");
            await load(model);
            await generate(engine, model, messages, data => self.postMessage(data));
            return {};
        default:
            throw new Error("Unknown model command");
    }
}

self.onmessage = async ({ data }) => {
    try {
        self.postMessage({ ...await run(data), done: true });
    } catch (error) {
        // Runtime errors may contain prompt text or URLs; keep them out of logs.
        const failure = error?.name === "QuotaExceededError" ? "quota" : "load";
        self.postMessage({ failed: true, done: true, failure });
    }
};
