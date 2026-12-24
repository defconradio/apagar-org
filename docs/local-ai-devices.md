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
| Android without AICore | LiteRT-LM offers Gemma 4 E2B (10 GB total RAM) or Qwen3 0.6B (4 GB). Unknown RAM is not treated as zero. Look for the required RAM on disabled rows. |
| Firefox with WebGPU | Without a saved choice, Qwen is the default. Gemma 4 requires both `maxStorageBufferBindingSize` and `maxBufferSize` to reach 192 MiB. Gemma 3 uses the CPU. |
| Firefox without WebGPU | Look for **CPU (WASM)** on Qwen and both Gemma 3 models. Gemma 4 should explain why WebGPU is unavailable. |
| Chrome with Gemini Nano but no WebGPU | Nano remains the default unless you saved a different choice. Select Qwen to try the CPU runtime. |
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

### CPU performance

For local multithreading, restart the server on the **same port** (so the browser
keeps using the same model cache) and hard-refresh the page:

```bash
python3 scripts/serve_wasm.py --isolated --port 8188
```

Use HTTPS or localhost. Isolation sets COOP `same-origin` and COEP `require-corp`
as on Vercel. It can disconnect OAuth popups from their opener. The server
defaults to `same-origin-allow-popups` for sign-in testing, which means one
CPU inference thread. In the browser console, `crossOriginIsolated` should be
true and `typeof SharedArrayBuffer` should be `"function"` for multiple threads.

1. Select a CPU model, tap the gear in the chat header and expand **CPU**.
   **Automático** uses half the logical processors reported by the browser,
   rounded up and capped at four. Choose 1, 2 or 4 manually when supported.
   The browser remembers the selection for this origin. Changing it restarts
   the worker, not the chat or download. Other runtimes are unaffected.
2. Enable **Mostrar estadísticas (tok/s)** and tap **Guardar**.
   The reply reports the ONNX thread count. A missing shared-memory capability
   or recognized threaded startup failure falls back to one thread.
3. **Carga** measures the current worker's most recent cached model load, not
   time spent on every question. It is unavailable after a fresh download.
   **Primer token** starts when the worker receives the generation request
   and ends at the first generated token ID. **Total** measures the generation
   request, excluding prior warm-up. These timings can overlap; do not add them.
4. **Media** includes first-token latency; **Generación** measures subsequent
   token IDs per second between first and last token callbacks. A single
   callback has no measurable sustained rate. Compare warmed runs with the
   same question in a new chat at each setting. More threads can be slower.

### Check switching and context

1. Start a new chat. Tell Qwen “Mi mascota se llama Nube.” Wait for a complete reply.
2. Switch to Gemma 3. **Preparando modelo…** means the cached model is loading.
   You can type immediately; the first request waits for the same load.
3. Ask “¿Cómo se llama mi mascota?” Look for the model-change separator.
   Only your questions carry over. The app includes up to two previous user
   messages within 512 estimated tokens, then your current message. Browser
   workers receive a single user message with blank lines between questions.
   No assistant replies are replayed. **Ajustes del chat → Prompt global**
   optionally prefixes your own instructions. Leave it empty to disable it. WebLLM and LiteRT
   reset their internal chat before generation without reloading the weights.
4. Choose **Ajustes del chat → Nuevo chat** to clear the chat. To compare speed fairly, wait for preparation
   to finish, then use the same prompt in a new chat for each model. The browser
   may take time to reclaim memory after worker termination.

## Follow the WebGPU path

1. Open **AI local** and compare the disabled rows and download sizes in Firefox
   and Chrome. Each browser keeps a separate cache, even at the same URL.
2. The Wasm Koin module wires `ChromePromptLlmEngine` and `BrowserLlmEngine` into
   `HybridLlmEngine`. The GPU probe asks the dedicated worker for an adapter and cache
   status. It does not infer support from the user agent or download model weights.
3. Click the download arrow. WebLLM loads `Qwen3-0.6B-q4f32_1-MLC` (roughly 350 MB)
   or `gemma-4-E2B-it-q4f32_1-MLC` (roughly 2.8 GB) from Hugging Face and the compiled
   model library from MLC's GitHub repository. Both variants avoid requiring `shader-f16`.
   Budget about 2 GB of graphics memory for Qwen and 4 GB for Gemma.
   An adapter is not a guarantee of sufficient memory. Private browsing, storage quotas
   and site data eviction can prevent reuse.
4. Send a short prompt. Inspect the network panel: no inference request should leave
   the browser. Stop a response, start another and use **Ajustes del chat → Nuevo chat** to reset context.
   Close the screen to release the worker. Reopen it to check cache reuse.
5. Switch models, then switch back. Delete the selected model from the picker and
   confirm the download action returns without removing the other model. Browser
   caches are scoped to the origin; deleting a browser model does not affect the Android file.
