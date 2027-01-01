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
| Android without AICore | Reopen chat after using MedGemma. Expect Gemma 3 270M (3 GB RAM) without an automatic download. |
| Firefox with WebGPU | Each chat opens on Gemma 3 270M where supported. Gemma 4 requires both `maxStorageBufferBindingSize` and `maxBufferSize` to reach 192 MiB. |
| Firefox without WebGPU | Look for **CPU (WASM)** on Qwen, Gemma 4 E2B and both Gemma 3 models. MedGemma remains GPU-only. |
| Chrome with Gemini Nano but no WebGPU | Expect Gemma 3 270M where supported. Ready Nano is still selectable. |
| Chrome with both APIs | Choose Qwen, reload and check that chat starts on Gemma 3 270M. |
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
configuration and your phone, then choose **Run**. After downloading Qwen,
reopen chat. Gemma 3 270M should be selected where supported. Select Qwen
again and check that the existing download loads without another transfer.

For Google Play, follow [Native release symbols](#native-release-symbols).
Gradle produces unsigned artifacts. Sign them outside the repository before
distribution. Install updates through the original channel:
debug, GitHub and Google Play builds can use different signing certificates.

## Native release symbols

On Linux, set `ANDROID_NDK_HOME` to NDK r27d (27.3.13750724). Use GNU binutils,
Python 3.9+, CMake, Ninja and Rust 1.101 with both Android targets. Ordinary
debug builds use the checked-in stripped libraries and need no native tools.

```bash
rustup target add aarch64-linux-android x86_64-linux-android
scripts/build_voice_android.sh
scripts/build_llama_android.sh
./gradlew -PnativeSymbols :androidApp:bundleRelease :androidApp:mergeReleaseNativeDebugMetadata
python3 scripts/verify_android_symbols.py \
  androidApp/build/outputs/bundle/release/androidApp-release.aab \
  androidApp/build/outputs/native-debug-symbols/release/native-debug-symbols.zip
```

The two rebuild scripts update `jniLibs` and preserve unstripped copies under
`build/{voice,llama}-tools/symbols/`. Skip rebuilding if the matching copies
already exist. Do not run `clean` in between. `-PnativeSymbols` rejects stale
or missing copies. Without the flag the regular build **omits** these symbols.
Add `:androidApp:assembleRelease` to the Gradle command for a universal APK.

The AAB includes Play metadata, not additional installed libraries. Archive
the ZIP with the exact signed bundle and R8 mapping off Git. Re-run verification
with the signed AAB before upload. Use the ZIP only for the matching release;
it cannot repair Alpha 6. See [Google Play's symbol instructions](https://developer.android.com/build/include-native-symbols).

Only TinyASR and llama.cpp have source lines for both 64-bit ABIs. The
LiteRT-LM 0.21.0 AAR, LiteRT 2.5.0 and AndroidX libraries are already stripped.
No matching symbol package was found on Google Maven or in the upstream
LiteRT-LM release. Play may still report incomplete vendor coverage. Recheck
the 32-bit exclusions if LiteRT-LM adds a 32-bit JNI bridge or another
dependency starts using LiteRT directly.

## Android CPU

On ARM64 and x86-64, choose **Modelos locales → Motor → CPU · llama.cpp**.
Gemma 3 1B is GGUF-only; MedGemma stays on LiteRT-LM. **Automático** uses
the installed standard file, preferring LiteRT-LM if both or neither are
installed. Gemma 3 270M also runs on CPU under LiteRT-LM. Other LiteRT-LM
exports use the GPU. A failed load never downloads a different file.

Android and browser CPU use the same nine URL, size and SHA-256 pins in
`shared/gguf/gguf-models.json`, but keep separate app-private caches. Each
download requires confirmation. Changing runtimes for one standard model
keeps the conversation; changing editions starts a new one. Use **Ajustes
del chat** to set CPU threads. Android GGUF uses direct answers without a
Thinking toggle. The native limit is 4,096 input tokens including the chat
template and 512 generated tokens. Actual tokenization can exceed the UI
estimate. Shorten the input if it does.

In **Ajustes del chat → Modelos locales → Descargar todos**, check the
remaining size before confirming. This includes compatible GGUF files plus
LiteRT-LM on Android or WebGPU in the browser, including experimental editions
and MedGemma where supported. It excludes Gemini Nano and voice files. The picker uses
decimal MB and GB for both **Por descargar** and **Descargado**.
Keep the chat open. **Pausar** retains completed files. Android can resume
partial transfers; the browser may restart the interrupted file. The browser
checks estimated site quota, not total disk space. If the files exceed that
estimate, confirming **Descargar todos** requests persistent storage. Firefox
may offer a higher limit if you allow it. Even if you decline, the browser
downloads the smallest files first and rechecks space before each transfer.
If the next file cannot fit, completed files stay installed. Retry after the
quota increases to fetch the rest. **Descargar todos** stays
visible but disabled when all compatible versions are downloaded.
The adjacent trash icon previews the installed file count and estimated size.
Confirm **Eliminar todos** to remove downloaded chat models for both runtimes,
including community editions, without deleting voice files, Nano, the chat or preferences.

To rebuild the bundled JNI binaries on Linux, set `ANDROID_NDK_HOME` to
NDK r27d and run `scripts/build_llama_android.sh` with CMake and Ninja.
It verifies the pinned source archive and keeps unstripped libraries in
`build/llama-tools/symbols/<abi>/`. Only the stripped, 16 KiB-aligned
libraries ship. The CPU runtime has no HTTP service or bundled weights.

With the debug app, test APK and standard Gemma 3 270M GGUF already installed,
exercise cancellation, a fresh follow-up and switching back to LiteRT-LM:

```bash
adb shell am instrument -w -e class org.apagar.androidApp.LlamaDeviceTest \
  -e gguf gemma-3-270m org.apagar.androidApp.test/androidx.test.runner.AndroidJUnitRunner
```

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

## Transcribe a file

The paperclip in **AI local** opens the system picker for one audio or video
file. TinyASR must be installed, but a chat model is not required. TinyLID
detects Spanish or English separately for each file. TinyASR transcribes the
buffered opening in that language, then continues with the rest of the track.
The language applies to the entire file, not to the next file or microphone
dictation. There is no need to reset a saved microphone language.

- The app does not upload the file, request microphone permission or analyze
  video frames. Only audio is decoded to mono 16 kHz samples. A cloud-backed
  file picker may need to retrieve the original; use a local file for offline work.
- Supported containers and codecs depend on the OS and browser. Test with a
  WAV, an Ogg/Opus voice note or an MP4 with AAC audio. A silent video or a
  file with no readable audio should not replace the draft.
- Android reads the first audio track using MediaExtractor and MediaCodec.
  Browsers decode short files with Web Audio. Files over 48 MiB or longer
  than ten minutes use silent, real-time playback through an AudioWorklet
  instead of decoding the whole recording into memory. Keep the app visible.
- Seconds show audio processed, not remaining time. Cancel with the trash
  icon. Finished text is appended to the editable draft, never submitted
  automatically. Review names and numbers, and shorten over-budget text
  before sending. Only text enters the chat history.

## Choose a browser backend

Open **Modelos locales** and tap **Motor** under Gemma 4 E2B or Qwen3 0.6B.
Choose a backend before loading the model, even if another model is active.
Unsupported options show the reason. Models with a single runtime and a
community edition use **Versión** instead. Gemini Nano has neither control.

- **CPU** uses Wllama and the existing thread and Thinking settings.
  **WebGPU** uses WebLLM. Switching releases the previous worker and keeps
  the draft and history for the same model. A different model starts a new chat.
- **Automático** first rules out incompatible runtimes, then prefers an
  installed copy over another download. Otherwise it compares measured decode
  rates if both are known, preferring WebGPU on ties or missing data.
  The decision applies at selection, never in the middle of a response.
- To compare, install both variants explicitly and generate a representative
  reply on each. Return to **Motor** to see the rates and choose **Automático**.
  Completed replies with at least eight output tokens and a valid decode rate
  update the local estimate (half previous estimate, half new sample). CPU
  rates are separate per thread count. No extra prompts, background benchmarks
  or transcript storage are involved. Decode rates do not measure first-token
  latency, reasoning time or accuracy.
- The trash icon names the installed variant. If both are present, select
  which file to remove before confirming. The other download is not removed.

## Experimental community editions

In **Modelos locales**, expand **Motor** or **Versión** and look for
**Abliterated · Experimental**. These are third-party modifications with
fewer safeguards. They can produce unsafe or inaccurate replies. They are
never chosen by **Automático**. Select a specific edition, then use the
download button. Changing editions starts a new chat. Expand the same menu
to return to **Estándar** or delete an edition independently.

| Model | Browser + Android CPU (GGUF) | Browser WebGPU | Android (LiteRT-LM) |
|---|---|---|---|
| Gemma 3 270M | Huihui, 253 MB | — | — |
| Gemma 4 E2B | Huihui, 3.43 GB | — | csabag76, 2.59 GB |
| Qwen3 0.6B | mlabonne, 397 MB | Jay0628, ~350 MB, FP16 | — |
| Qwen3 1.7B | mlabonne, 1.11 GB | — | — |

Sizes are approximate, in decimal units. CPU conversions come from
mradermacher (Gemma) and bartowski (Qwen). Editions from different publishers
are not interchangeable. The Qwen WebGPU edition requires `shader-f16`;
use CPU instead on systems affected by the Intel FP16 driver reset described
below. Standard Qwen WebGPU still uses FP32. No extra model is bundled.

## Compare CPU models

Open **AI local → Modelos locales** over HTTPS or localhost. Opening the menu
checks SIMD and storage support without downloading weights. Both Gemma 3 models
and Qwen3 1.7B use **CPU (WASM)**. For Qwen3 0.6B and Gemma 4 E2B choose **Motor → CPU**.

| Model | Wllama CPU file | Download |
|---|---|---:|
| Gemma 3 270M | [GGUF Q4_K_M](https://huggingface.co/unsloth/gemma-3-270m-it-GGUF) | ~253 MB |
| Qwen3 0.6B | [GGUF Q4_K_M](https://huggingface.co/unsloth/Qwen3-0.6B-GGUF) | ~397 MB |
| Qwen3 1.7B | [GGUF Q4_K_M](https://huggingface.co/unsloth/Qwen3-1.7B-GGUF/tree/d7f544eead698dbd1f15126ef60b45a1e1933222) | ~1.11 GB |
| Gemma 3 1B | [GGUF Q4_K_M](https://huggingface.co/unsloth/gemma-3-1b-it-GGUF) | ~806 MB |
| Gemma 4 E2B | [Text GGUF Q4_K_M](https://huggingface.co/unsloth/gemma-4-E2B-it-GGUF/tree/0314792d7f1f7e229411f620751375812bb9faf2) | ~3.11 GB |

The **Thinking** switch appears beside the model selector on browser CPU for
Qwen3 0.6B (default on), Qwen3 1.7B and Gemma 4 E2B (default off). It can
spend up to 256 of the 512 generation tokens for Qwen or 64 for Gemma 4
before the visible reply. This can delay the first word and does not guarantee
accuracy. Each model remembers its own setting in this browser. Changes apply
to the next message without reloading the model or clearing the chat.
CPU benchmarks use direct replies regardless of this setting.

1. Choose Gemma 3 270M and tap the download arrow. The worker streams one
   [pinned file](../composeApp/src/wasmJsMain/resources/cpu-models.mjs) to OPFS,
   checking length and SHA-256 before committing. Wllama loads the file locally;
   both standard and compatibility Wasm builds are served from this origin.
2. Enable **Mostrar estadísticas (tok/s)**. Ask each model the same short question,
   such as “¿Qué es la deuda pública? Explícalo en dos frases.” Start a new
   chat between models. Compare response quality and the rate below each
   reply. CPU rates use generated token IDs, not character estimates. The first
   reply can include model loading, so compare a second reply as well.
3. Stop a longer reply, ask another question, then reload. Chat opens on
   Gemma 3 270M where supported. Responses are capped at 512 new tokens.
4. Reopen the picker and tap the red trash icon beside any downloaded model.
   Confirm deletion and verify the other models remain cached. Switching
   releases the previous worker, not its files. Qwen3 0.6B and Gemma 4 E2B have
   separate WebGPU and CPU downloads.

Existing ONNX chat downloads cannot be used by Wllama. The picker asks for a
fresh download; neither opening chat nor selecting the model will fetch it.
The trash icon removes the selected GGUF, not the old ONNX cache. To reclaim
old storage without removing other models, delete only the old per-model Cache
Storage entry named `legacy` in the CPU catalogue. This is separate from
Silero voice detection and does not affect the browser's Gemini Nano.

## Measured local performance

### Chrome CPU versus Vulkan WebGPU

On this Intel Core i5-1235U laptop (Iris Xe, 24 GB RAM, Linux, Chrome
158.0.8127.107), Gemma 4 E2B decoded about **2.7 times faster on CPU**.
Qwen3 0.6B decoded at about the same rate on both paths, but WebGPU
started showing text sooner. These results do not change model routing.

| Model | Runtime | Load | First visible text | Decode (tok/s) | Output tokens |
|---|---|---:|---:|---:|---:|
| Gemma 4 E2B | Wllama CPU | 4.59 s | 686 ms | 6.93 | 32 |
| Gemma 4 E2B | WebLLM Vulkan | 7.55 s | 813 ms | 2.53 | 24 |
| Qwen3 0.6B | Wllama CPU | 1.81 s | 524 ms | 25.60 | 32 |
| Qwen3 0.6B | WebLLM Vulkan | 1.42 s | 294 ms | 25.55 | 28 |
| MedGemma 2 E4B | WebLLM Vulkan | 10.67 s | 790 ms | 2.08 | 24 |

Test conditions for comparison:

- Use cached models, one worker at a time, with builds idle and other model
  tabs closed. CPU used four threads in headless Chrome. Windowed Chrome
  with `--enable-features=Vulkan` reported `intel`, `gen-12lp`, non-fallback.
- Start a fresh conversation for each request, with Thinking off and no
  history. Prompt: *Explica la inflación en cinco frases con un ejemplo sencillo.*
- Time model load once, discard one warm-up reply, then take the median of
  three replies. MedGemma had **one** measured reply after warm-up, not three.
  The CPU worker used its benchmark mode. The isolated WebGPU worker used
  a 32-token cap and reported `usage.extra.decode_tokens_per_s`.
- These baseline and precision runs predate the Gemma template fix. WebLLM
  0.2.89 added an empty `<think>...</think>` prefix on every GPU model.
  It used part of the test limit even though it was filtered before display and history.
  The output column shows runtime-reported tokens, not the configured cap.
  Normal chat still uses 512 tokens. Decode rate excludes prompt processing;
  the chat's overall rate includes it.

These are short throughput samples, not quality tests or a comparison of
identical weights. CPU uses GGUF and WebGPU uses MLC. MedGemma generated
English planning-style text in this Spanish test; its speed does not establish
that it answered the question correctly.

### WebGPU precision comparison

On the same Iris Xe, FP16 improved short WebGPU replies, but Gemma 4 still
decoded faster on CPU. A repeated Qwen FP16 long prompt lost the GPU device:
the Linux `i915` driver logged a GPU hang and reset Chrome's context. The
next FP32 worker completed. This does not establish the cause of the hang.
These test packages did not replace the app's Qwen or Gemma 4 downloads.

| Model | Backend | Short first text | Short tok/s | Long first text | Sustained tok/s (output tokens) |
|---|---|---:|---:|---:|---:|
| Gemma 4 E2B | CPU, 4 threads | 677 ms | 7.06 | 14.00 s | 6.84 (128) |
| Gemma 4 E2B | WebGPU Q4F32 | 922 ms | 2.44 | 14.95 s | 2.50 (120) |
| Gemma 4 E2B | WebGPU Q4F16 | 491 ms | 3.94 | 14.46 s | 3.76 (120) |
| Qwen3 0.6B | CPU, 4 threads | 371 ms | 29.12 | 11.71 s | 23.20 (73) |
| Qwen3 0.6B | WebGPU Q4F32 | 294 ms | 26.32 | 4.09 s | 25.74 (124) |
| Qwen3 0.6B | WebGPU Q4F16 | 197 ms | 33.66 | 6.10 s | 33.80 (78) |

This separate run used headless Chrome 158, greedy decoding, Thinking off,
cached weights and fresh conversations. The GPU runs used `--enable-features=Vulkan`
and `--use-angle=vulkan`; the adapter reported Intel `gen-12lp`, hardware,
with `shader-f16`. Both MLC variants use 4-bit weights, not full-precision
weights. The CPU used the GGUF worker. After warm-up:

- Short: median of three runs of the inflation question above, 32-token cap.
- Long: one run with 20 repetitions of a Spanish grocery price example
  before that question (546–663 input tokens depending on template). The
  table shows the first run, not the GPU reset on the Qwen FP16 repeat.
  Three further Qwen FP32 repeats took 5.69–7.89 s to first text.
- Sustained: one request for 30 grocery savings tips, capped at 128 tokens.
  Qwen sometimes stopped early. Compare decode rates, not just total times.
  Chrome's GPU process accumulated render-engine time for about 94% (FP16)
  and 96% (FP32) of the sampled Gemma 4 sustained intervals, measured via
  Linux DRM `fdinfo`. The GPU reported throttling during parts of both runs.
  Busy time alone does not distinguish memory bandwidth from compute limits.

For Gemma 4 E2B on this laptop, FP16 started short replies 186 ms sooner
than CPU, but the four-thread CPU decoded sustained output about 1.8 times
as fast. At roughly 550 prompt tokens there was no measured WebGPU latency
advantage. One prompt length does not establish a crossover point.

### Gemma 4 WebGPU prompt comparison

Only Qwen3 now requests WebLLM's empty reasoning prefix. Gemma 4 E2B and
MedGemma use their native defaults. Run `node --test scripts/webgpu-stream.test.mjs`
to check request options, split prefixes and streamed answer snapshots.

On Gemma 4 E2B Q4F32, the same three-prompt protocol as the MedGemma test
below produced these results. All six replies ran under GPU throttling,
so compare formats within this run, not against the earlier speed tests.

| Format | First visible text | Decode (tok/s) | Output tokens by prompt |
|---|---:|---:|---|
| WebLLM empty Qwen prefix | 2,010 ms | 1.62 | 24 / 24 / 24 |
| Native Gemma 4 template | 1,239 ms | 1.61 | 32 / 8 / 8 |

The native template saved eight input tokens per request. It used all 32
available output tokens for inflation and finished early on both shorter
questions. The change did not materially improve decoding speed.

### MedGemma WebGPU prompt comparison

MedGemma 2 E4B uses the pinned **Q4F16** WebLLM package. No matching
Q4F32 weights and WebGPU library were found in the publisher's repository
or the WebLLM catalogue. **There is no MedGemma FP32 result.** Standard
Gemma 4 E2B is a different model.

On the same headless Intel Vulkan setup, three paired Spanish prompts
(inflation, discount and capital of France) compared the previous
`enable_thinking: false` setting with the model's own default chat template.
Each prompt ran once per format, with temperature zero, a 32-token cap and
no history. Results are medians across prompts, not a quality assessment.

| Q4F16 format | First visible text | Decode (tok/s) | Output tokens by prompt |
|---|---:|---:|---|
| WebLLM empty Qwen prefix | 1,257 ms | 2.07 | 24 / 24 / 24 |
| Native MedGemma template | 856 ms | 2.16 | 32 / 18 / 8 |

The worker now omits the Qwen-specific flag for MedGemma. This saves eight
prompt tokens and restores the full response budget without changing the
download. The small rate difference alone is not evidence of a sustained
speedup. This is a text-only research model, not a source of medical advice.

### Android Thinking comparison

On an RMX3921 using the debug APK, LiteRT-LM 0.21.0 and the GPU, each model
answered one fixed Spanish discount question per mode after loading. Times
are from sending the question to the first nonblank text, not to completion.

| Model | Thinking off | Thinking on | Answer contained 60 (off / on) |
|---|---:|---:|---|
| Qwen3 0.6B | 1.45 s | 11.85 s | No / Yes |
| MedGemma 2 E4B | 2.84 s | 19.81 s | Yes / Yes |

The test checks for the expected number, not the correctness of the whole
answer. Do not generalize from one turn per mode. Gemma 4 E2B was not
installed on this phone.

### Android LiteRT device benchmark

In the Android chat header, **Thinking** defaults to on for Qwen3 0.6B
and off for Qwen3 1.7B, Gemma 4 E2B and MedGemma 2 E4B. The choice is saved separately
per model and applies to the next turn. When on, LiteRT-LM receives a
thinking budget of 256 tokens for Qwen or 64 for the Gemma models within
a 512-token total limit. Only visible text enters chat history. Gemma 3
270M and system-managed Nano do not expose this switch.

On an idle debug device, use the matching debug app and instrumentation APK.
The test runs fixed Spanish prompts in fresh conversations without opening the
chat UI or downloading models. It uses LiteRT native counters, reports time to
first visible text, and samples process PSS after each answer (not peak RAM or
GPU allocation). The 32-token case runs three times after a warm-up.

```sh
./gradlew :androidApp:assembleDebugAndroidTest
adb install -r -t androidApp/build/outputs/apk/androidTest/debug/androidApp-debug-androidTest.apk
adb shell am instrument -w -r -e class org.apagar.androidApp.LocalInferenceBenchmarkTest \
  -e benchmark cpu org.apagar.androidApp.test/androidx.test.runner.AndroidJUnitRunner
```

`cpu` uses the installed Gemma 3 270M and `med-gpu` uses installed MedGemma.
For a same-file comparison use `qwen-cpu` then `qwen-gpu` with the pinned
Qwen3 0.6B file from `LocalModelCatalogue` in the debug app's private cache as
`qwen-benchmark-8d42ab5f.litertlm`. Verify its SHA-256 before use:
`bf1aba9ce8d963124407353c6aa4cbf72eba78db21ae133de983eac672ce83e0`.
The test backend choice is independent of the app's GPU-only Qwen policy.

To compare direct and thinking replies through the app's GPU engine, run
the following with an installed model. The test uses isolated preferences
and a fixed arithmetic question, not the current chat.

```sh
adb shell am instrument -w -r -e class org.apagar.androidApp.ThinkingDeviceTest \
  -e thinkingModel qwen3-0.6b org.apagar.androidApp.test/androidx.test.runner.AndroidJUnitRunner
```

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
   The reply reports the Wllama thread count. A missing shared-memory capability
   or recognized threaded startup failure falls back to one thread.
3. **Carga** measures loading the local model, including worker initialization.
   **Primer token** is the time to first visible text in the generation call.
   **Prefill** is llama.cpp prompt processing time. These timings overlap.
4. **Media** includes first-token latency; **Generación** reports llama.cpp's
   decode rate. Compare warmed runs with the same question in a new chat at
   each setting. More threads can be slower.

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
await cpu.compare("qwen3-1.7b", { threads: 1 });
await cpu.compare("gemma-3-1b", { threads: 1 });
```

| Result | How to interpret it |
|---|---|
| `loadMs`, `prefillMs`, `firstMs` | Local model loading, native prompt processing and time to first visible text. |
| `decodeTokSec`, `totalTokSec`, `charsSec` | Sustained generation, overall generation including the prompt phase, and trimmed text length per second in JS string units. A higher token rate need not mean more readable text per second. |

**Optional quantization comparison:** only request a variant if you want an
additional download. The helper asks for confirmation after measuring the
installed baseline. The only optional variant is Gemma 3 270M Q8_0 (~292 MB).
It loads in a disposable worker without installing another OPFS file:

```js
await cpu.compare("gemma-3-270m", { threads: 1, variant: "q8" });
```

### Check switching and context

1. Start a new chat. Tell Qwen “La palabra clave es AVELLANA.” Wait for a complete
   reply. The message stays visible in the transcript.
2. Switch to Gemma 3. **Cargando en memoria…** means the cached model is loading.
   Wait until preparation finishes before typing or dictating.
3. Confirm the transcript and context are empty on an accepted switch. No
   keyword should be passed to the new model. **Ajustes del chat → Contexto del chat**
   sets the maximum number of complete question/answer pairs (0–4, default 2)
   within a 1,024-token estimated history budget. Set it to 0 and save: earlier
   messages stay visible but are not used. Increasing the limit allows new
   pairs to accumulate; it does not restore discarded history.
   **Ajustes del chat → Prompt global** optionally prefixes your own instructions
   to the current question. Leave it empty to disable it. Gemini Nano (Chrome
   Prompt API and Android ML Kit), Wllama, WebLLM, llama.cpp and LiteRT-LM
   receive previous questions and answers as separate chat turns, not as a
   transcript pasted into the latest question. Stopped and failed replies are
   excluded. WebLLM and LiteRT reset their internal chat before generation
   without reloading the weights.
4. Tap the **Nuevo chat** button in the header to clear the chat. To compare speed
   fairly, wait for preparation to finish, then use the same prompt in a new chat
   for each model. The browser may take time to reclaim memory after worker
   termination.
5. In Chrome, switch from Nano to a downloaded CPU model once before sending
   anything, then again after stopping a reply. The new model should open with
   no Nano text. Reselect Nano and check that it can answer a fresh question.
   Switching releases the app's session, not Chrome's shared model service.
   A visible service process alone does not mean a chat session is still open.

Nano availability and local session creation each have a 90-second timeout.
This limit does not apply to the explicit model download. Run
`./gradlew :shared:wasmJsBrowserTest` to check delayed creation and active
stream cancellation with a simulated Prompt API. Those tests do not measure
Chrome's physical RAM or GPU usage.

## Follow the WebGPU path

MedGemma uses the same WebLLM worker as Qwen and Gemma 4. Its text-only Q4F16
conversion requires `shader-f16` and both GPU buffer limits to reach 320 MiB.
Without a WebGPU adapter, MedGemma should explain the limitation, Qwen and Gemma 4 should probe their CPU exports,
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
3. Choose **Motor → WebGPU** for a dual-runtime model and click the download arrow.
   WebLLM loads `Qwen3-0.6B-q4f32_1-MLC` (roughly 350 MB)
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
