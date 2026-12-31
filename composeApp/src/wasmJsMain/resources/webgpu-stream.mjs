// WebLLM 0.2.89 injects this Qwen-specific prefill into both the prompt and the stream.
const qwenPrefix = "<think>\n\n</think>\n\n";

export async function generate(engine, model, messages, emit) {
    const qwen = model.startsWith("Qwen3-");
    // Kotlin supplies the bounded history, so never reuse the previous turn's KV cache.
    await engine.resetChat();
    const stream = await engine.chat.completions.create({
        messages,
        stream: true,
        stream_options: { include_usage: true },
        ...(qwen ? { extra_body: { enable_thinking: false } } : {}),
        max_tokens: 512,
    });
    let answer = "";
    let checkingPrefix = qwen;
    for await (const chunk of stream) {
        const delta = chunk.choices?.[0]?.delta?.content;
        if (delta) {
            answer += delta;
            // Hold a possible split prefill, but never strip a literal tag later in the reply.
            if (checkingPrefix && !qwenPrefix.startsWith(answer)) {
                if (answer.startsWith(qwenPrefix)) answer = answer.slice(qwenPrefix.length);
                checkingPrefix = false;
            }
            if (!checkingPrefix) emit({ text: answer });
        }
        if (chunk.usage) {
            emit({
                output: chunk.usage.completion_tokens,
                input: chunk.usage.prompt_tokens,
                decodeRate: chunk.usage.extra?.decode_tokens_per_s ?? null,
            });
        }
    }
    if (checkingPrefix && answer && answer !== qwenPrefix) emit({ text: answer });
}
