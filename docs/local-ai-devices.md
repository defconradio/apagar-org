# Testing local AI by device

Open **AI local** and tap the model name. A selected model may still need a
download. Disabled rows explain the missing requirement. Prompts stay local; downloading
the runtime, tokenizer, and weights needs network access.

| Test environment | What to check |
| --- | --- |
| Android with AICore | Gemini Nano appears first; availability comes from ML Kit, not the Android version alone. |
| Android without AICore | LiteRT-LM offers Gemma 4 E2B (10 GB total RAM) or Qwen3 0.6B (4 GB). Unknown RAM is not treated as zero. Look for the required RAM on disabled rows. |
| Firefox with WebGPU | Without the Chrome Prompt API, Qwen is the default. Gemma additionally requires both `maxStorageBufferBindingSize` and `maxBufferSize` to reach 192 MiB. |
| Firefox without WebGPU | Look for **CPU (WASM)** on Qwen. Gemma should still explain why WebGPU is unavailable. |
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

From the repository root on the build machine:

```bash
# Skip this build if the production bundle is already up to date.
./gradlew :composeApp:wasmJsBrowserDistribution --max-workers=1
python3 scripts/serve_wasm.py --prod --port 8188
```

Leave the server running. On another computer, run
`ssh -N -L 8188:127.0.0.1:8188 blackbox` (replace `blackbox` with the SSH host).
Open `http://localhost:8188` in Firefox or Chrome. The browser uses the CPU or GPU
of the computer displaying the page, not the server. No LAN firewall
change is needed. To use the same tunnel from a USB-connected Android phone,
run `adb reverse tcp:8188 tcp:8188` on the computer and open the same URL on
the phone. This checks the mobile browser, not the installed Android app.

## Try Qwen without WebGPU

1. Use HTTPS or localhost in a browser without a usable WebGPU adapter. Open
   **AI local → Modelos locales**. The Qwen row should show **CPU (WASM)** and
   explain why it is not using WebGPU. Opening the menu checks storage and SIMD
   support without downloading weights.
2. Select Qwen, then **Descargar modelo**. Transformers.js loads the INT8
   `onnx-community/Qwen3-0.6B-ONNX` weights and tokenizer (~630 MB). ONNX Runtime
   Web uses a single CPU thread in a dedicated worker. Expect a slower first reply
   and higher memory use than the download size suggests.
3. Ask a short question, stop a longer reply, and choose **Nuevo chat**. Reload
   the page and check that Qwen is still selected and does not fetch weights again.
   The CPU worker limits responses to 256 new tokens.
4. Delete Qwen in the picker. Confirm the download action returns. The CPU cache
   is separate from WebLLM's GPU cache. If adapter availability changes between
   visits, the same model name may now require a different download.

## Follow the WebGPU path

1. Open **AI local** and compare the disabled rows and download sizes in Firefox
   and Chrome. Each browser keeps a separate cache, even at the same URL.
2. The Wasm Koin module wires `ChromePromptLlmEngine` and `BrowserLlmEngine` into
   `HybridLlmEngine`. The GPU probe asks the dedicated worker for an adapter and cache
   status. It does not infer support from the user agent or download model weights.
3. Click **Descargar modelo**. WebLLM loads `Qwen3-0.6B-q4f32_1-MLC` (roughly 350 MB)
   or `gemma-4-E2B-it-q4f32_1-MLC` (roughly 2.8 GB) from Hugging Face and the compiled
   model library from MLC's GitHub repository. Both variants avoid requiring `shader-f16`.
   Budget about 2 GB of graphics memory for Qwen and 4 GB for Gemma.
   An adapter is not a guarantee of sufficient memory. Private browsing, storage quotas
   and site data eviction can prevent reuse.
4. Send a short prompt. Inspect the network panel: no inference request should leave
   the browser. Stop a response, start another and choose **Nuevo chat** to reset context.
   Close the screen to release the worker. Reopen it to check cache reuse.
5. Switch models, then switch back. Delete the selected model from the picker and
   confirm the download action returns without removing the other model. Browser
   caches are scoped to the origin; deleting a browser model does not affect the Android file.
