// Transformers.js calls put once with the prompt, then once per generated token.
// Keep the exact IDs for final reconciliation, but decode only a short overlapping
// window for previews. Token boundaries need not be UTF-8 character boundaries.
export function createCpuStream(tokenizer, started) {
    const prepared = performance.now();
    const ids = [];
    const decode = tokens => tokenizer.decode(tokens, { skip_special_tokens: true });
    let input, encoded, first, firstCount, last;
    let preview = "";
    let nextUpdate = 0;
    let windowStart = 0;
    let windowText = "";

    function publish(text) {
        if (text === preview) return;
        const change = text.startsWith(preview) ? { delta: text.slice(preview.length) } : { text };
        self.postMessage({ ...change, output: ids.length || null });
        preview = text;
    }

    return {
        put([tokens]) {
            if (input === undefined) {
                input = tokens.length;
                encoded = performance.now();
                return;
            }
            if (!tokens.length) return;
            last = performance.now();
            first ??= last;
            firstCount ??= tokens.length;
            ids.push(...tokens);
            if (last < nextUpdate) return;
            nextUpdate = last + 80;

            const text = decode(ids.slice(windowStart));
            if (text.endsWith("\uFFFD")) return;
            if (!text.startsWith(windowText)) return; // Wait for the authoritative final decode.
            publish(preview + text.slice(windowText.length));
            windowText = text;
            if (ids.length - windowStart >= 32) {
                windowStart = ids.length - 8;
                windowText = decode(ids.slice(windowStart));
            }
        },
        end() {
            // The pipeline decodes the final sequence immediately after this callback.
        },
        finish(final) {
            const answer = final.trim() && final.startsWith(preview) ? final : ids.length ? decode(ids) : final;
            if (answer.trim()) publish(answer);
            const elapsed = performance.now() - prepared;
            return {
                input, output: ids.length || null, characters: answer.trim().length,
                firstMs: first == null ? null : Math.round(first - started),
                encodeMs: Math.round(encoded - prepared),
                prefillMs: first == null ? null : Math.round(first - encoded),
                decodeRate: last > first ? (ids.length - firstCount) * 1000 / (last - first) : null,
                elapsedMs: Math.round(elapsed),
            };
        },
    };
}
