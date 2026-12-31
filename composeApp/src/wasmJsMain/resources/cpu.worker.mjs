import { Wllama } from "@wllama/wllama";
import { models, variants } from "./cpu-models.mjs";
import { generate } from "./cpu-stream.mjs";
import { download, installed, remove } from "./cpu-weights.mjs";

const wasm = new URL("@wllama/wllama/esm/wasm/wllama.wasm", import.meta.url).href;
const compat = new URL("@wllama/wllama-compat/wasm/wllama.wasm", import.meta.url).href;
let loaded;

// Validate a tiny module returning i8x16.splat(0) before offering a large download.
function hasSimd() {
    return WebAssembly.validate(new Uint8Array([
        0, 97, 115, 109, 1, 0, 0, 0, 1, 5, 1, 96, 0, 1, 123,
        3, 2, 1, 0, 10, 8, 1, 6, 0, 65, 0, 253, 15, 11,
    ]));
}

async function load(model, threads, temporaryFile) {
    if (loaded?.model === model) return loaded;
    if (loaded) throw new Error("Model switch requires a fresh worker");
    const start = performance.now();
    const file = temporaryFile ?? await installed(model);
    if (!file) throw new Error("cache");
    const engine = new Wllama({ default: wasm }, { suppressNativeLog: true });
    engine.setCompat({ wasm: compat });
    try {
        // 4,000 prompt tokens, 512 output tokens and 96 for the chat template.
        await engine.loadModel([file], {
            n_threads: threads, n_gpu_layers: 0, n_ctx: 4608, n_parallel: 1,
            // Leave room for visible text within the same 512-token generation limit.
            ...(model.reasoningBudget ? { reasoning_budget_tokens: model.reasoningBudget } : {}),
        });
    } catch (error) {
        await engine.exit().catch(() => {});
        throw error;
    }
    loaded = { model, engine, loadMs: Math.round(performance.now() - start) };
    return loaded;
}

async function run({ command, modelId, messages, benchmark, variant, threads, thinking }) {
    const model = models.get(modelId);
    if (!model) throw new Error("Unknown CPU model");
    switch (command) {
        case "status": {
            if (!hasSimd()) return { unsupported: true };
            const cached = !!await installed(model);
            const legacy = !cached && !!model.legacy && !!self.caches && await caches.has(model.legacy);
            return { cached, legacy };
        }
        case "download":
            if (!await installed(model)) await download(model);
            return { cached: true };
        case "warmup":
            await load(model, threads);
            return { cached: true };
        case "benchmarkDownload": {
            const alternate = variants.get(`${modelId}:${variant}`);
            if (!alternate || loaded) throw new Error("Invalid comparison");
            await load(alternate, threads, await download(alternate, true));
            return {};
        }
        case "generate": {
            const { engine, loadMs } = await load(benchmark && loaded ? loaded.model : model, threads);
            const useThinking = !!model.reasoningBudget && !benchmark && thinking === true;
            const sampling = useThinking ? model.thinkingSampling : model.sampling;
            const usage = await generate(engine, messages, benchmark, useThinking, sampling);
            self.postMessage({ ...usage, loadMs, threads: engine.getNumThreads() });
            return {};
        }
        case "delete":
            if (loaded?.model === model) {
                await loaded.engine.exit();
                loaded = undefined;
            }
            await remove(model);
            return { cached: false };
        default:
            throw new Error("Unknown model command");
    }
}

self.onmessage = async ({ data }) => {
    try {
        const shared = self.crossOriginIsolated && typeof SharedArrayBuffer !== "undefined";
        const threads = shared && Number.isInteger(data.threads) ? Math.max(1, Math.min(data.threads, 4)) : 1;
        self.postMessage({ ...await run({ ...data, threads }), done: true });
    } catch (error) {
        // Never post native exceptions: they may contain user text or signed URLs.
        const message = error?.message ?? "";
        let failure = data.command === "generate" ? "inference" : "load";
        if (error.name === "QuotaExceededError") failure = "quota";
        else if (["empty", "cache", "integrity"].includes(message)) failure = message;
        else if (/out of memory|allocation failed|cannot enlarge memory/i.test(message)) failure = "memory";
        else if (data.command === "warmup" && data.threads > 1 && /worker|thread|sharedarraybuffer/i.test(message)) {
            failure = "threads";
        }
        self.postMessage({ done: true, failed: true, failure });
    }
};
