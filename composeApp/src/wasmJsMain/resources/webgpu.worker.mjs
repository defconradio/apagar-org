import { CreateMLCEngine, deleteModelAllInfoInCache, hasModelInCache, prebuiltAppConfig } from "@mlc-ai/web-llm";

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
const appConfig = { ...prebuiltAppConfig, model_list: [...prebuiltAppConfig.model_list, medical] };

const models = new Map([
    ["qwen3-0.6b", "Qwen3-0.6B-q4f32_1-MLC"],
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

async function generate(model, messages) {
    if (!engine && !(await hasModelInCache(model, appConfig))) throw new Error("Model evicted");
    await load(model);
    // Discard the previous answer's KV cache but keep the model weights loaded.
    await engine.resetChat();
    const stream = await engine.chat.completions.create({
        messages,
        stream: true,
        stream_options: { include_usage: true },
        extra_body: { enable_thinking: false },
        max_tokens: 512,
    });
    let answer = "";
    for await (const chunk of stream) {
        const delta = chunk.choices[0]?.delta?.content;
        if (delta) {
            answer += delta;
            self.postMessage({ text: answer });
        }
        if (chunk.usage) {
            self.postMessage({ output: chunk.usage.completion_tokens, input: chunk.usage.prompt_tokens });
        }
    }
}

async function status(model) {
    // Probe the same adapter preference WebLLM uses when loading the model.
    const adapter = await navigator.gpu?.requestAdapter({ powerPreference: "high-performance" });
    if (!adapter) return { unsupported: true };
    const record = appConfig.model_list.find(entry => entry.model_id === model);
    if (record.required_features?.some(feature => !adapter.features.has(feature))) {
        return { failure: "features" };
    }
    const required = record.buffer_size_required_bytes ?? 0;
    const { maxStorageBufferBindingSize, maxBufferSize } = adapter.limits;
    if (Math.min(maxStorageBufferBindingSize, maxBufferSize) < required) {
        return { bufferMiB: required / (1024 * 1024) };
    }
    return { cached: await hasModelInCache(model, appConfig) };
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
            await generate(model, messages);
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
