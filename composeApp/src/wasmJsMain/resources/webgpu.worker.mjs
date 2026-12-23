import { CreateMLCEngine, deleteModelAllInfoInCache, hasModelInCache, prebuiltAppConfig } from "@mlc-ai/web-llm";

// The FP32 variant also works on adapters without the optional shader-f16 feature.
const models = new Map([
    ["qwen3-0.6b", "Qwen3-0.6B-q4f32_1-MLC"],
    ["gemma-4-e2b", "gemma-4-E2B-it-q4f32_1-MLC"],
]);
let engine;

async function load(model) {
    if (!engine) {
        engine = await CreateMLCEngine(model, {
            initProgressCallback: ({ progress }) => self.postMessage({ progress }),
        });
    }
}

async function generate(model, messages) {
    if (!engine && !(await hasModelInCache(model))) throw new Error("Model evicted");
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
    const adapter = await navigator.gpu?.requestAdapter();
    if (!adapter) return { unsupported: true };
    const record = prebuiltAppConfig.model_list.find(entry => entry.model_id === model);
    const required = record.buffer_size_required_bytes ?? 0;
    const { maxStorageBufferBindingSize, maxBufferSize } = adapter.limits;
    if (Math.min(maxStorageBufferBindingSize, maxBufferSize) < required) {
        return { bufferMiB: required / (1024 * 1024) };
    }
    return { cached: await hasModelInCache(model) };
}

async function run({ command, modelId, messages }) {
    const model = models.get(modelId);
    if (!model) throw new Error("Unknown model");
    switch (command) {
        case "status":
            return status(model);
        case "download":
            await load(model);
            return { cached: true };
        case "delete":
            await engine?.unload();
            engine = undefined;
            await deleteModelAllInfoInCache(model);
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
    } catch {
        // Runtime errors may contain prompt text or URLs; keep them out of logs.
        self.postMessage({ failed: true, done: true });
    }
};
