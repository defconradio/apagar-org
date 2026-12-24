// Opt-in console tool. Not imported by the chat. No user messages, telemetry or cloud inference.
import { alternatives } from "./cpu-variants.mjs";

const defaults = new Map([
    ["gemma-3-270m", "q4"],
    ["qwen3-0.6b", "int8"],
    ["gemma-3-1b", "q4"],
]);
const cores = navigator.hardwareConcurrency || 1;
const maxThreads = globalThis.crossOriginIsolated && typeof SharedArrayBuffer !== "undefined"
    ? Math.min(4, cores) : 1;
const messages = [{ role: "user", content: "Explica la inflación en cinco frases con un ejemplo sencillo." }];
let running = false;

function request(worker, payload, signal) {
    return new Promise((resolve, reject) => {
        let timer, metrics;
        function finish(error, value) {
            clearTimeout(timer);
            signal?.removeEventListener("abort", abort);
            worker.onmessage = worker.onerror = worker.onmessageerror = null;
            if (error) reject(error);
            else resolve(value);
        }
        const abort = () => finish(new DOMException("Cancelled", "AbortError"));
        const resetTimer = () => {
            clearTimeout(timer);
            timer = setTimeout(() => finish(new Error("timeout")), 180000);
        };
        if (signal?.aborted) return abort();
        signal?.addEventListener("abort", abort);
        worker.onerror = worker.onmessageerror = () => finish(new Error("worker"));
        worker.onmessage = ({ data }) => {
            resetTimer();
            if (data.failed) return finish(new Error(data.failure || "generation"));
            if (data.threads) metrics = data;
            if (data.done) finish(null, metrics ?? data);
        };
        resetTimer();
        worker.postMessage(payload);
    });
}

function median(values) {
    const sorted = values.slice().sort((a, b) => a - b);
    const mid = Math.floor(sorted.length / 2);
    return (sorted[mid] + sorted[sorted.length - 1 - mid]) / 2;
}

function summarize(modelId, dtype, mode, runs) {
    const middle = fn => Math.round(median(runs.map(fn)) * 100) / 100;
    return {
        modelId, dtype, mode, threads: runs[0].threads, runs: runs.length,
        loadMs: runs[0].loadMs,
        promptTokens: runs[0].input,
        encodeMs: middle(r => r.encodeMs),
        prefillMs: middle(r => r.prefillMs),
        firstForwardMs: middle(r => r.firstForwardMs),
        firstMs: middle(r => r.firstMs),
        outputTokens: middle(r => r.output),
        forwardMsPerToken: middle(r => r.forwardMsPerToken),
        otherMsPerToken: middle(r => Math.max(0, 1000 / r.decodeRate - r.forwardMsPerToken)),
        decodeTokSec: middle(r => r.decodeRate),
        totalTokSec: middle(r => 1000 * r.output / r.elapsedMs),
        charsSec: middle(r => 1000 * r.characters / r.elapsedMs),
    };
}

async function measure(modelId, threads, modes, signal, variant) {
    const worker = new Worker(new URL("composeApp-cpu.js", import.meta.url));
    const send = (command, benchmark) => request(worker, {
        modelId, threads, command, benchmark, variant, messages,
    }, signal);
    try {
        if (variant) {
            await send("benchmarkDownload");
        } else if (!(await send("status")).cached) {
            return [];
        }
        await send("generate", "warmup");
        const rows = [];
        for (const mode of modes) {
            const runs = [];
            for (let n = 0; n < 3; n++) {
                const result = await send("generate", mode);
                if (result.threads !== threads) throw new Error("thread fallback");
                if (result.output >= 8 && result.decodeRate > 0 && Number.isFinite(result.forwardMsPerToken)) {
                    runs.push(result);
                }
            }
            if (runs.length >= 2) rows.push(summarize(modelId, variant ?? defaults.get(modelId), mode, runs));
        }
        return rows;
    } finally {
        worker.terminate();
    }
}

async function exclusive(run) {
    if (running) throw new Error("A CPU benchmark is already running");
    running = true;
    try {
        const rows = await run();
        console.table(rows);
        return rows;
    } finally {
        running = false;
    }
}

// Run from the home screen after leaving AI local, so only one model is resident.
export function tune({ model, signal, save = true } = {}) {
    if (model && !defaults.has(model)) throw new Error("Unknown CPU model");
    return exclusive(async () => {
        const rows = [];
        for (const id of model ? [model] : defaults.keys()) {
            const results = [];
            for (let threads = 1; threads <= maxThreads; threads++) {
                console.info(`${id}: ${threads}/${maxThreads}`);
                try {
                    const samples = await measure(id, threads, ["default"], signal);
                    if (!samples.length) break;
                    results.push(...samples);
                } catch (error) {
                    if (signal?.aborted) throw error;
                    console.warn(id, threads, error.message);
                    if (error.message === "memory") break;
                }
            }
            rows.push(...results);
            if (save && results.length >= 2) {
                // Prefer fewer threads when their median is within 5% of the fastest.
                const best = Math.max(...results.map(r => r.decodeTokSec));
                const winner = results.find(r => r.decodeTokSec >= best * 0.95);
                localStorage.setItem(`apagar.cpu.v1.${id}.${cores}`, String(winner.threads));
                console.info(`${id}: Automático → ${winner.threads}`);
            }
        }
        return rows;
    });
}

// No extra downloads unless the caller names an alternative AND confirms its size.
export function compare(model, { threads = maxThreads, variant, signal } = {}) {
    if (!defaults.has(model) || !Number.isInteger(threads) || threads < 1 || threads > maxThreads) {
        throw new Error("Unsupported model or thread count");
    }
    const alt = alternatives.get(`${model}:${variant}`);
    if (variant && !alt) throw new Error("Unsupported variant");
    return exclusive(async () => {
        const modes = ["default", "greedy"];
        if (model !== "qwen3-0.6b") modes.push("top20");
        const rows = await measure(model, threads, modes, signal);
        if (!rows.length) throw new Error("No usable cached baseline");
        if (alt && confirm(`¿Descargar ${model} ${variant} solo para comparar? ` +
            `${Math.ceil(alt.weightBytes / 1e6)} MB de pesos más el tokenizador. No se instalará.`)) {
            rows.push(...await measure(model, threads, modes, signal, variant));
        }
        return rows;
    });
}
