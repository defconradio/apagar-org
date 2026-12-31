import catalogue from "./gguf-models.json" with { type: "json" };

const qwenThinking = { temperature: 0.6, top_p: 0.95, top_k: 20, min_p: 0 };

// Only the explicit download command may fetch these immutable, text-only weights.
const legacy = {
    "gemma-3-270m": "apagar-gemma3-270m-q4-v1",
    "gemma-3-1b": "apagar-gemma3-1b-q4-v1",
    "qwen3-0.6b": "apagar-qwen3-int8-v1",
};
export const models = new Map(Object.entries(catalogue).map(([id, file]) => {
    const model = { ...file, legacy: legacy[id] };
    if (id.startsWith("gemma-4-")) model.reasoningBudget = 64;
    if (id.startsWith("qwen3-")) {
        model.reasoningBudget = 256;
        model.thinkingSampling = qwenThinking;
        if (id.startsWith("qwen3-1.7b")) model.sampling = { temperature: 0.7, top_p: 0.8, top_k: 20, min_p: 0 };
    }
    return [id, model];
}));

export const variants = new Map([
    ["gemma-3-270m:q8", {
        ...models.get("gemma-3-270m"),
        url: models.get("gemma-3-270m").url.replace("Q4_K_M.gguf", "Q8_0.gguf"),
        bytes: 291546144,
        sha256: "d156a5159f2f79c1b1d53c7c1cc20f1ff28ab8d00f17a292620aad13399b9698",
    }],
]);

export const modelUrl = model => model.url;
