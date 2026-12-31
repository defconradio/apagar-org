// Kotlin supplies the complete bounded context. Never retain an earlier chat in the KV cache.
export async function generate(engine, messages, benchmark, thinking = false, sampling = {}) {
    const started = performance.now();
    const stream = await engine.createChatCompletion({
        messages, stream: true, stream_options: { include_usage: true },
        cache_prompt: false, chat_template_kwargs: { enable_thinking: thinking },
        ...sampling,
        max_tokens: benchmark === "warmup" ? 4 : benchmark ? 32 : 512,
        ...(benchmark === "greedy" ? { temperature: 0 } : {}),
        ...(benchmark === "top20" ? { top_k: 20 } : {}),
    });
    let first, timing, usage;
    let pending = "", answer = "", next = 0;
    for await (const chunk of stream) {
        usage = chunk.usage ?? usage;
        timing = chunk.timings ?? timing;
        // Only the final answer belongs in the chat or the next turn's history.
        const delta = chunk.choices?.[0]?.delta?.content;
        if (!delta) continue;
        const now = performance.now();
        first ??= now;
        answer += delta;
        pending += delta;
        if (now >= next) {
            self.postMessage({ delta: pending });
            pending = "";
            next = now + 80;
        }
    }
    if (pending) self.postMessage({ delta: pending });
    if (!answer.trim() && benchmark !== "warmup") throw new Error("empty");
    const output = usage?.completion_tokens ?? timing?.predicted_n;
    const rate = timing?.predicted_per_second;
    return {
        input: usage?.prompt_tokens ?? timing?.prompt_n, output,
        characters: answer.trim().length, elapsedMs: Math.round(performance.now() - started),
        firstMs: first == null ? null : Math.round(first - started),
        prefillMs: timing ? Math.round(timing.prompt_ms) : null,
        decodeRate: output > 1 && Number.isFinite(rate) ? rate : null,
    };
}
