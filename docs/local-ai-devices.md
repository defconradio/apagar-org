# Testing local AI by device

Open **AI local** and tap the model name. A selected model may still need a
download. Disabled rows explain the missing requirement. Prompts stay local; downloading
the runtime, tokenizer, and weights needs network access.

Hover over an unavailable model for a short tooltip. Click or tap the row for
the reported reason and the platform requirements. This never selects or
downloads the model. Gemini Nano eligibility comes from the
[Chrome Prompt API](https://developer.chrome.com/docs/ai/prompt-api) or
[ML Kit device support](https://developers.google.com/ml-kit/genai#device_support)
in the Android app, not an app-maintained device allowlist.

| Test environment | What to check |
| --- | --- |
| Android with AICore | Gemini Nano appears first; availability comes from ML Kit, not the Android version alone. |
| Android without AICore | A fresh install defaults to Gemma 3 270M (3 GB RAM). Look for the required RAM on disabled rows. No download should start on opening chat. |
| Firefox with WebGPU | Without a saved or installed model, Gemma 3 270M is the CPU default. Gemma 4 requires both `maxStorageBufferBindingSize` and `maxBufferSize` to reach 192 MiB. |
| Firefox without WebGPU | Look for **CPU (WASM)** on Qwen and both Gemma 3 models. Gemma 4 should explain why WebGPU is unavailable. |
| Chrome with Gemini Nano but no WebGPU | Ready Nano remains the default unless you saved a different choice. If Nano needs a download, expect Gemma 3 270M instead. |
| Chrome with both APIs | Choose Qwen, reload and check the selection. Switching to Nano restores the default route. |
| HTTP on a LAN IP | The app can render but the AI APIs require a secure context. Use HTTPS or forward the server port and open localhost. |
| iOS native / desktop JVM | The stub lists the missing runtimes. Safari in a browser is the Wasm target, not the native iOS target. |

## Install the Android debug app

Use a computer with JDK 21, Android SDK Platform 36 and Platform Tools installed.
Connect an Android 8.0+ phone over USB, enable USB debugging and approve the
computer on the phone. From the repository root, with one authorized device:

```bash
adb devices
./gradlew :androidApp:installDebug --max-workers=1
adb shell am start -n org.apagar.androidApp/.MainActivity
```

Alternatively, open the project in Android Studio, select the `androidApp`
configuration and your phone, then choose **Run**. Try Qwen first. Reopen the
app after downloading it and check that it stays selected without another download.

## Serve the Wasm build

For quick local iterations, build the development bundle from the repository root:

```bash
./gradlew :composeApp:wasmJsBrowserDevelopmentDistribution --max-workers=1
python3 scripts/serve_wasm.py --port 8188
```

For a deployment-like build, stop the development server and use `--prod` instead:

```bash
# Skip this build if the production bundle is already up to date.
./gradlew :composeApp:wasmJsBrowserDistribution --max-workers=1
python3 scripts/serve_wasm.py --prod --port 8188
```

Leave the server running. On another computer, run
`ssh -N -L 8188:127.0.0.1:8188 blackbox` (replace `blackbox` with the SSH host
and add `-p PORT` before the hostname for a nonstandard SSH port).
Open `http://localhost:8188` in Firefox or Chrome. The browser uses the CPU or GPU
of the computer displaying the page, not the server. No LAN firewall
change is needed. To use the same tunnel from a USB-connected Android phone,
run `adb reverse tcp:8188 tcp:8188` on the computer and open the same URL on
the phone. This checks the mobile browser, not the installed Android app.

## Compare CPU models

Open **AI local → Modelos locales** over HTTPS or localhost. Opening the menu
checks SIMD and storage support without downloading weights. Both Gemma 3 models
use **CPU (WASM)**. Qwen uses it only when the GPU probe fails.

| Model | Transformers.js export | Download with tokenizer |
|---|---|---:|
| Gemma 3 270M | [Q4](https://huggingface.co/onnx-community/gemma-3-270m-it-ONNX) | ~345 MB |
| Qwen3 0.6B | [INT8](https://huggingface.co/onnx-community/Qwen3-0.6B-ONNX) | ~630 MB |
| Gemma 3 1B | [Q4](https://huggingface.co/onnx-community/gemma-3-1b-it-ONNX) | ~880 MB |

1. Choose Gemma 3 270M and tap the download arrow. Each Gemma export includes a
   small ONNX graph and a separate `.onnx_data` file. Both must be cached.
2. Enable **Mostrar estadísticas (tok/s)**. Ask each model the same short question,
   such as “¿Qué es la deuda pública? Explícalo en dos frases.” Start a new
   chat between models. Compare response quality and the rate below each
   reply. CPU rates use generated token IDs, not character estimates. The first
   reply can include model loading, so compare a second reply as well.
3. Stop a longer reply, ask another question, then reload. Confirm the selected
   model stays selected, even in Chrome with Gemini Nano available. ONNX Runtime
   Web limits each CPU response to 256 new tokens.
4. Reopen the picker and tap the red trash icon beside the selected model.
   Confirm deletion and verify the other models remain cached. Switching
   releases the previous worker, not its files. Qwen's WebGPU
   weights and CPU weights are separate downloads.

### Why Gemma can be slower than Qwen on CPU

**Measured on one 24 GB laptop in Firefox, not a universal ranking.** The
browser runs the model, not the machine serving the page. The CPU model and
browser version were not recorded. Each cell below is median sustained tok/s
over three warmed 32-token replies to the same Spanish question. Loading and
first-token latency are excluded.

| CPU export | 1 thread | 2 threads | 3 threads | 4 threads | Automatic choice |
|---|---:|---:|---:|---:|---:|
| Gemma 3 270M Q4 | 1.16 | 1.56 | 1.71 | 1.86 | 4 |
| Qwen3 0.6B INT8 | 4.34 | 4.01 | 3.78 | 3.31 | 1 |
| Gemma 3 1B Q4 | 0.32 | 0.39 | 0.41 | 0.43 | 3 |

Qwen was 1.78 times as fast as Gemma 270M at four threads and 2.33 times
as fast at each model's best setting. More threads helped Qwen deliver the
first token (930 to 718 ms) but slowed subsequent tokens. Gemma 1B's three
threads were within 5% of four, so automatic tuning preferred three.

**Follow-up: same Gemma 270M, four threads, different exports.** Each
configuration again had three measured runs. Q4 ran first, then Q8.

| Sampling | Q4 tok/s | Q8 tok/s | Q4 first token | Q8 first token |
|---|---:|---:|---:|---:|
| Default | 1.85 | 1.32 | 694 ms | 942 ms |
| Greedy | 1.83 | 1.38 | 711 ms | 939 ms |
| Top-k 20 | 1.89 | 1.38 | 741 ms | 938 ms |

Keep Q4 for this model. The larger Q8 export was 29% slower with default
sampling. The model's `forward()` call took 536 ms/token for Q4 versus
755 ms/token for Q8, while other worker work took about 3 ms/token for both.
Changing sampling did not close the gap. This rules out a simple switch to
this Q8 file as a speed fix on this laptop; it does **not** establish that
Qwen's INT8 format alone explains its lead. The exports use different operators
and architectures, and the test did not measure answer quality.

These are the [pinned CPU exports](../composeApp/src/wasmJsMain/resources/cpu.worker.mjs),
not estimates based on model names. File sizes below exclude the tokenizer
and other metadata. The output projection is the matrix used to score possible
next tokens, calculated from the hidden width and vocabulary in each config.

| Model and pinned config | ONNX weights | Layers | Output projection | Scores per token | Default top-k |
|---|---:|---:|---:|---:|---:|
| [Gemma 3 270M](https://huggingface.co/onnx-community/gemma-3-270m-it-ONNX/blob/2dbbfdb1b59bd034eb959428c6a7da9dd7ea27f0/config.json) | Q4, 323 MB | 18 | 640 × 262,144 = 167.8M entries | 262,144 | 64 |
| [Qwen3 0.6B](https://huggingface.co/onnx-community/Qwen3-0.6B-ONNX/blob/79346d370dfae34801d26993fda9ae2372900fd0/config.json) | INT8, 618 MB | 28 | 1,024 × 151,936 = 155.6M entries | 151,936 | 20 |
| [Gemma 3 1B](https://huggingface.co/onnx-community/gemma-3-1b-it-ONNX/blob/a58439f40017d3b99c7d378ff525e54e0ba08ebf/config.json) | Q4, 859 MB | 26 | 1,152 × 262,144 = 302.0M entries | 262,144 | 64 |

**What happens for each token:**

1. **Run the model.** Both Gemma Q4 graphs use `MatMulNBits` for their linear
   layers, including the output projection. We found 127 such nodes in 270M
   and 183 in 1B, with 4-bit weights in blocks of 32 at the output. Smaller
   files reduce download size, but the CPU still has to process those packed
   weights. A 4-bit file is not a promise of faster arithmetic.
2. **Score possible continuations.** Gemma scores about 73% more vocabulary
   entries than Qwen. Even the 270M model's output matrix has about 8% more
   entries than Qwen's, though it has fewer parameters overall. Gemma 1B's
   wider layers and larger projection add work of their own. These numbers
   describe one stage, not a predicted speed ratio for the whole model.
3. **Choose a token.** Transformers.js 4.3.2 selects the top candidates before
   sampling. Gemma's pinned generation settings retain 64 candidates versus
   Qwen's 20. The cost depends on the implementation; changing the sampling
   strategy can also change the response. We don't silently change it for speed.
4. **Decode and display the text.** Tokenizers can split the same Spanish
   sentence differently. Compare characters/second as well as tokens/second.
   The worker now decodes short overlapping previews, posts changes at most
   once per 80 ms plus the final correction, and the app parses Markdown once
   the reply finishes. This reduces display work, not the cost of running the model.

**Why the Wasm runtime matters.** In the installed ONNX Runtime Web
`1.31.0-dev.20260914-8d85527a0`, the [kernel selection code](https://github.com/microsoft/onnxruntime/blob/8d85527a0/onnxruntime/core/mlas/lib/platform.cpp)
registers optimized low-bit operations for native CPUs such as AVX2 and NEON.
We did not find an equivalent Wasm registration for that path. If a suitable
packed kernel is unavailable, the [unpacked float path](https://github.com/microsoft/onnxruntime/blob/8d85527a0/onnxruntime/contrib_ops/cpu/quantization/matmul_nbits.cc#L1192-L1244)
can expand quantized weights into a temporary float matrix before multiplication.
For Gemma 270M's output matrix alone that would mean
`640 × 262,144 × 4 bytes = 640 MiB`. This is a **conditional calculation**,
not a measured allocation, proof that this kernel ran, or a new 640 MiB of
retained RAM for every token. The alternative 270M `model_quantized.onnx`
also uses `MatMulNBits`, with 8-bit weights; it is not necessarily faster.

**Capacity is not bandwidth.** Enough RAM to keep a model resident does not
guarantee fast access to its weights. Repeated reads, unpacking, temporary
writes, and contention between CPU threads can dominate. If the browser is
swapping, close other tabs first. Otherwise adding RAM alone may not help.
The graph inspection identifies plausible costs, not the exact cause of the
speed gap. The benchmark below separates model work from other generation
work; identifying a specific slow operator still requires an operator-level trace.

### CPU performance

For local multithreading, restart the server on the **same port** (so the browser
keeps using the same model cache) and hard-refresh the page:

```bash
python3 scripts/serve_wasm.py --port 8188
```

Use HTTPS or localhost. Isolation sets COOP `same-origin` and COEP `require-corp`
as on Vercel. It can disconnect OAuth popups from their opener. For sign-in
testing only, `--oauth-popups` sets `same-origin-allow-popups`, which means one
CPU inference thread. In the browser console, `crossOriginIsolated` should be
true and `typeof SharedArrayBuffer` should be `"function"` for multiple threads.

1. Select a CPU model, tap the gear in the chat header and expand **CPU**.
   **Automático** uses a local benchmark result for that model if available.
   Otherwise it uses half the logical processors reported by the browser,
   rounded up and capped at four (two if the browser reports 4 GB of memory
   or less). Choose 1, 2, 3 or 4 manually when supported.
   The browser remembers the selection for this origin. Changing it restarts
   the worker, not the chat or download. Other runtimes are unaffected.
2. Enable **Mostrar estadísticas (tok/s)** and tap **Guardar**.
   The reply reports the ONNX thread count. A missing shared-memory capability
   or recognized threaded startup failure falls back to one thread.
3. **Carga** measures the current worker's most recent cached model load, not
   time spent on every question. It is unavailable after a fresh download.
   **Primer token** starts when the worker receives the generation request
   and ends at the first generated token ID. **Total** measures the generation
   request, excluding prior warm-up. **Entrada** covers template processing,
   tokenization and setup through the prompt callback. **Prefill** covers the
   interval from there to the first generated ID, including first-token sampling.
   These timings overlap with first-token latency; do not add them all together.
4. **Media** includes first-token latency; **Generación** measures subsequent
   token IDs per second between first and last token callbacks. A single
   callback has no measurable sustained rate. Compare warmed runs with the
   same question in a new chat at each setting. More threads can be slower.

### Benchmark cached CPU models

Use the same browser profile and origin where you downloaded the models.
Leave **AI local** and return to the app's home screen to release the chat
worker first. Close other inference tabs, plug in the laptop and keep the
benchmark tab in front. This is an optional local measurement, **not** a
background task. It may take several minutes. Reload the tab to stop.

In the browser console, run:

```js
const cpu = await import("/cpu-benchmark.mjs");
await cpu.tune();
```

The [benchmark helper](../composeApp/src/wasmJsMain/resources/cpu-benchmark.mjs)
skips uncached exports. It loads one model and one thread configuration at
a time, runs a warm-up, then makes three requests of up to 32 generated tokens
with the same fixed Spanish question. It never uses the user's chat or global
prompt. It tries 1 through 4 threads where available. Samples shorter than
8 tokens or missing timing data are excluded; a row needs at least two samples.
With at least two valid configurations, **Automático** remembers the lowest
thread count within 5% of the fastest median sustained rate for each model and
reported core count. Manual thread settings take precedence. Reopen the chat
after tuning. Re-run after a major browser/runtime change.

To measure just one model without saving a preference:

```js
await cpu.tune({ model: "gemma-3-270m", save: false });
```

For a fair Qwen/Gemma comparison use the **same number of threads**. The
following uses cached weights only. Compare the `default` rows first; the
other rows test greedy decoding and, for Gemma, a smaller top-k of 20.
These sampling experiments never change normal chat settings.

```js
await cpu.compare("gemma-3-270m", { threads: 1 });
await cpu.compare("qwen3-0.6b", { threads: 1 });
await cpu.compare("gemma-3-1b", { threads: 1 });
```

| Result | How to interpret it |
|---|---|
| `loadMs`, `encodeMs`, `prefillMs`, `firstMs` | Separate loading, input preparation and waiting for the first token. A long first wait is not necessarily slow decoding. |
| `firstForwardMs`, `forwardMsPerToken` | Time inside the model's first and subsequent `forward()` calls, including tensor handling and ONNX execution. High values point to the model/runtime, not Markdown. |
| `otherMsPerToken` | Estimated time between generated IDs outside the forward pass, including sampling, streaming and scheduling. It is not a direct UI measurement. |
| `decodeTokSec`, `totalTokSec`, `charsSec` | Sustained generation, overall generation including the prompt phase, and trimmed text length per second in JS string units. A higher token rate need not mean more readable text per second. |

**Optional quantization comparison:** only request a variant if you want an
additional download. The helper asks for confirmation after measuring the
installed baseline. It uses a disposable worker with model Cache Storage
disabled; no variant is installed or selected. The browser's HTTP cache is
separate. To compare Q4 and Q8 for the same model:

```js
await cpu.compare("gemma-3-270m", { threads: 1, variant: "q8" });
```

| CPU ID | Installed baseline | Optional exports (approximate weight bytes in decimal MB) |
|---|---|---|
| `gemma-3-270m` | Q4 | `q8` 545 MB |
| `gemma-3-1b` | Q4 | `int8` 1,001 MB, `q8` 1,526 MB |
| `qwen3-0.6b` | INT8 | `q4` 919 MB, `q8` 618 MB |

These files exist at the pinned revisions; successful execution and speed on
your device are not guaranteed. `q8` means `model_quantized.onnx`, not
`model_int8.onnx`. Use only the cached baseline on constrained devices.

### Check switching and context

1. Start a new chat. Tell Qwen “La palabra clave es AVELLANA.” Wait for a complete
   reply. The message stays visible in the transcript.
2. Switch to Gemma 3. **Cargando modelo en memoria…** means the cached model is loading.
   You can type immediately; the first request waits for the same load.
3. Ask “¿Cuál es el planeta más grande?” Look for the model-change separator.
   The reply must not mention AVELLANA: only the current question is sent — no
   previous questions or answers are replayed, even when switching models.
   **Ajustes del chat → Prompt global** optionally prefixes your own instructions
   to every question. Leave it empty to disable it. WebLLM and LiteRT reset their
   internal chat before generation without reloading the weights.
4. Tap the **Nuevo chat** button in the header to clear the chat. To compare speed
   fairly, wait for preparation to finish, then use the same prompt in a new chat
   for each model. The browser may take time to reclaim memory after worker
   termination.

## Follow the WebGPU path

MedGemma uses the same WebLLM worker as Qwen and Gemma 4. Its text-only Q4F16
conversion requires `shader-f16` and both GPU buffer limits to reach 320 MiB.
Without a WebGPU adapter, MedGemma should explain the limitation, Qwen should probe its CPU export,
and the Gemma 3 models should remain available where Wasm SIMD and storage work.
Support for Chrome's built-in Nano model does not imply WebGPU availability.

On Linux, `chrome://gpu` can report WebGPU enabled while `requestAdapter()`
returns no adapter. The menu checks the same `high-performance` preference
as WebLLM. If both Gemma 4 and MedGemma report no GPU and Vulkan is disabled,
try an isolated Chrome profile on Vulkan-capable hardware. This leaves your
normal profile unchanged:

```sh
google-chrome --user-data-dir="$HOME/.config/apagar-chrome-vulkan" --enable-features=Vulkan http://localhost:8188/
```

Reuse the same profile, host and port to keep using downloaded models. Browser
storage is not shared between profiles or between localhost and 127.0.0.1.
If you used the experimental browser LiteRT build, its separate `litertlm-models`
storage bucket is not a WebLLM installation. The new build leaves it untouched.
Use the previous build's model delete action before switching if you need that space.

1. Open **AI local** and compare the disabled rows and download sizes in Firefox
   and Chrome. Each browser keeps a separate cache, even at the same URL.
2. The Wasm Koin module wires `ChromePromptLlmEngine` and `BrowserLlmEngine` into
   `HybridLlmEngine`. The GPU probe asks the dedicated worker for an adapter and cache
   status. It does not infer support from the user agent or download model weights.
3. Click the download arrow. WebLLM loads `Qwen3-0.6B-q4f32_1-MLC` (roughly 350 MB)
   or `gemma-4-E2B-it-q4f32_1-MLC` (roughly 2.8 GB) from Hugging Face and the compiled
   model library from MLC's GitHub repository. Both variants avoid requiring `shader-f16`.
   MedGemma (~4.46 GB) uses a pinned community package on Hugging Face for both weights and library.
   Budget about 2 GB of graphics memory for Qwen and 4 GB for Gemma.
   An adapter is not a guarantee of sufficient memory. Private browsing, storage quotas
   and site data eviction can prevent reuse.
4. Send a short prompt. Inspect the network panel: no inference request should leave
   the browser. Stop a response, start another and use **Nuevo chat** in the header to reset context.
   Close the screen to release the worker. Reopen it to check cache reuse.
5. Switch models, then switch back. Delete the selected model from the picker and
   confirm the download action returns without removing the other model. Browser
   caches are scoped to the origin; deleting a browser model does not affect the Android file.
