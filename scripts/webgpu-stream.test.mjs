import assert from "node:assert/strict";
import test from "node:test";
import { generate } from "../composeApp/src/wasmJsMain/resources/webgpu-stream.mjs";

const qwen = "Qwen3-0.6B-q4f32_1-MLC";
const prefix = "<think>\n\n</think>\n\n";

async function run(model, deltas) {
    const messages = [{ role: "user", content: "Hello" }];
    const events = [];
    let request;
    const engine = {
        resetChat() {},
        chat: { completions: { async *create(options) {
            request = options;
            for (const content of deltas) yield { choices: [{ delta: { content } }] };
            yield { choices: [], usage: {
                prompt_tokens: 12, completion_tokens: 7, extra: { decode_tokens_per_s: 6.5 },
            } };
        } } },
    };
    await generate(engine, model, messages, event => events.push(event));
    assert.deepEqual(request.messages, messages);
    assert.equal(request.max_tokens, 512);
    assert.deepEqual(events.pop(), { input: 12, output: 7, decodeRate: 6.5 });
    return { request, snapshots: events.map(event => event.text) };
}

test("Gemma and MedGemma keep their native template and display literal text unchanged", async () => {
    for (const model of ["gemma-4-E2B-it-q4f32_1-MLC", "medgemma-2-E4B-it-q4f16_1-MLC"]) {
        const { request, snapshots } = await run(model, [prefix, "example"]);
        assert.equal("extra_body" in request, false);
        assert.deepEqual(snapshots, [prefix, prefix + "example"]);
    }
});

test("Qwen's artificial prefill never enters a visible snapshot or the final answer", async () => {
    for (let i = 0; i <= prefix.length; i++) {
        const { request, snapshots } = await run(qwen, [prefix.slice(0, i), prefix.slice(i) + "Hi", "!"]);
        assert.equal(request.extra_body.enable_thinking, false);
        assert.deepEqual(snapshots, ["Hi", "Hi!"]);
    }
    assert.deepEqual((await run(qwen, [prefix])).snapshots, []);
});

test("Qwen without the prefill keeps markup and any later literal tags", async () => {
    const { snapshots } = await run(qwen, ["<", "b>", prefix]);
    assert.deepEqual(snapshots, ["<b>", "<b>" + prefix]);
});
