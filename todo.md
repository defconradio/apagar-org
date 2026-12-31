# TODO: Install custom ONNX chat models by URL

**Status: planned, not implemented.** Starting point: `feat/qwen-wasm-cpu`,
`1515be7` (shared conversation context), `736b421` (offline tokenizer lookup).
Keep the built-in catalogue working without network access to the model registry.

## First release

Let a user paste a **public Hugging Face repository URL** in **AI local →
Modelos locales → Añadir modelo**, check compatibility, choose a supported
quantization, explicitly download it, chat, switch away, reopen and delete it.
Target the browser CPU worker only. This is not an arbitrary file loader:
one `.onnx` URL usually omits configuration, tokenizer and external weights.
Do not change Android LiteRT-LM, Gemini Nano, WebLLM or native iOS routing.
Defer gated/private repos, credentials, conversion, GGUF, safetensors, WebGPU
imports, multimodal models, tools, adapters and arbitrary runtime code.

```text
Paste URL → validate repository → pin revision → inspect manifest
   → choose compatible variant → show download summary → confirm
   → download in worker → verify cache + initialize runtime → ready
   → select → local generation → release on switch → reuse or remove
```

## Existing implementation and constraints

- [BrowserModel](shared/src/wasmJsMain/kotlin/org/apagar/shared/data/service/BrowserModel.kt)
  defines built-in IDs, requirements and CPU/GPU probes. Its catalogue is static.
  [BrowserLlmEngine](shared/src/wasmJsMain/kotlin/org/apagar/shared/data/service/BrowserLlmEngine.kt)
  initializes once, restores a supported pin, owns a single worker and closes it on switch.
  Make catalogue changes observable without reloading or probing every custom entry with a new worker.
- [BrowserModelWorker](shared/src/wasmJsMain/kotlin/org/apagar/shared/data/service/BrowserModelWorker.kt)
  currently sends `command`, `modelId` and structured `messages`. It has one active
  reply channel and a 180-second idle timeout. Serialize operations; ignore stale
  replies after cancellation. Do not race discovery, warm-up, generation or deletion.
- [CPU worker](composeApp/src/wasmJsMain/resources/cpu.worker.mjs): Transformers.js
  4.3.2, ONNX Runtime Web, 1-4 CPU threads, 256 generated tokens. The worker
  has a hardcoded `Map`; adding only a Kotlin menu row will **not** work.
  Keep the CPU-only alias and same-origin runtime in [webpack](composeApp/webpack.config.d/local-ai.js).
- [HybridLlmEngine](shared/src/commonMain/kotlin/org/apagar/shared/domain/service/HybridLlmEngine.kt)
  checks saved IDs against the actual fallback menu, not Android's catalogue.
  Keep `apagar.web.model` for selection. Do not overwrite it during import.
  [ConversationContext](shared/src/commonMain/kotlin/org/apagar/shared/domain/service/ConversationContext.kt)
  supplies only user questions in a single user message. Never replay model
  replies, add a second history buffer or send conversation text to Hugging Face.
- [Picker](shared/src/commonMain/kotlin/org/apagar/shared/presentation/ui/LocalModelChooser.kt)
  is top-aligned, scrollable, with a fixed back action and statistics switch.
  Preserve unavailable-row explanations, accessibility labels and delete confirmation.
  Follow `LocalInferenceViewModel` → use case → domain repository → Wasm implementation
  with Koin bindings. Expose import only when the platform supports it.

## Implementation checklist

### 1. Resolve and validate metadata

- [ ] Accept `https://huggingface.co/<owner>/<repo>` only in v1. Parse as a URL,
  validate exact origin and two safe path segments, normalize trailing slash,
  reject credentials, query/fragment, traversal and file/branch links. Build
  metadata URLs from validated IDs, never proxy arbitrary URLs through the server.
- [ ] Request `https://huggingface.co/api/models/<owner>/<repo>?blobs=true`.
  Read `sha`, `siblings[].rfilename`, byte sizes, published file digests if present,
  license, gated/private flags. Pin the returned immutable commit. Read bounded
  JSON config from `/resolve/<sha>/config.json` and `tokenizer_config.json`.
  Omit credentials. Handle offline, timeout, cancelled request, 401/403/404,
  rate limits, CORS, malformed metadata and unsupported licenses explicitly.
- [ ] Start with known text-generation families `qwen3` and `gemma3_text`
  (`Qwen3ForCausalLM`, `Gemma3ForCausalLM`). Require a supported tokenizer,
  chat template, role handling and ONNX layout. Treat metadata as untrusted data:
  no custom code, scripts, HTML rendering, remote runtime or repository-defined
  fetch destinations. Use audited template behavior per supported family.
- [ ] Verify `config.json`, `tokenizer.json`, `tokenizer_config.json`, selected
  graph, required external data and any required generation settings. Match
  exact filenames for the selected dtype, not substring matches. For v1 reject
  unknown layouts or missing shards rather than guessing. Download **no weights**
  during inspection. Sum the selected files only; label unknown sizes honestly.
- [ ] Require HTTPS or localhost, Worker, Wasm SIMD and usable Cache Storage.
  Check `navigator.storage.estimate()` when available. Quota is not free RAM;
  metadata compatibility does not guarantee successful model initialization.

### 2. Model descriptor and catalogue

- [ ] Define a versioned serializable descriptor: `id`, `repo`, `revision`,
  `displayName`, `family`, `dtype`, `files[{path,bytes,digest?}]`,
  `externalData`, `license`, `cacheName`, `schemaVersion`. Derive a stable,
  namespaced ID from repo + revision + variant. Prevent collisions with built-ins,
  cache names or other models. Detect the same artifact already installed.
- [ ] Store descriptors in a separate origin-local registry (IndexedDB or a
  small versioned JSON record); model bytes belong in Cache Storage. Validate
  descriptors on restore and again at the worker boundary. Persist neither
  credentials nor prompts. Handle corrupt entries without losing the catalogue.
- [ ] Keep built-in cache names unchanged. Pass validated descriptors to the
  worker on first use or via a registration command after every worker restart.
  Don't rely on a previous worker's memory. Restrict the worker to supported
  architectures, paths, sizes and variants; cap metadata and download sizes.

### 3. Install, use and remove

- [ ] Spanish dialog: `Añadir modelo` → `Comprobar compatibilidad` → show
  repository/author, license link, commit, variant, size, CPU requirements,
  warnings and `Descargar` / `Cancelar`. Show progress, retry, and actionable
  errors. Never silently download on paste, selection, reload or generation.
- [ ] Download only the pinned files. Check expected sizes/digests where available,
  include external data in progress, and mark ready only after the cache is
  complete and the runtime loads. Clean incomplete imports on cancel/failure.
  Don't evict other models automatically or unload an active chat just to inspect metadata.
- [ ] **Known reload pitfall:** Transformers.js probes tokenizer metadata at
  `main` even when `pipeline()` receives a revision. Set `env.cacheKey` and
  `env.remotePathTemplate` to the model's pinned cache and revision before
  initialization. Keep cache-only warm-up/generation. No hidden re-download.
- [ ] Preserve cumulative streaming, real generated token counts, stop/new chat,
  and model-switch cleanup. Distinguish cache, tokenizer, template, inference,
  memory, timeout and empty-response failures. Never log raw prompts or URLs
  that might contain private data.
- [ ] Delete after confirmation: terminate the owning worker, remove only its
  cache and descriptor, clear a matching pin, select a usable fallback, refresh
  the menu. If the browser evicts files, show repair/remove instead of “ready”.
  A newer upstream revision must require a separate explicit update.

## Reference fixtures and acceptance checks

These public examples already exist in the app. Use them as metadata fixtures
and duplicate-detection cases, not as proof a new import works.

| Repository | Variant | Weight layout | Approx. total |
|---|---|---|---:|
| [Qwen3 0.6B](https://huggingface.co/onnx-community/Qwen3-0.6B-ONNX) | INT8 | `onnx/model_int8.onnx` | 630 MB |
| [Gemma 3 270M](https://huggingface.co/onnx-community/gemma-3-270m-it-ONNX) | Q4 | `onnx/model_q4.onnx` + `.onnx_data` | 345 MB |
| [Gemma 3 1B](https://huggingface.co/onnx-community/gemma-3-1b-it-ONNX) | Q4 | same split graph/data | 880 MB |

- [ ] Fixture tests: supported/unsupported configs, rejected URLs, incomplete
  shards, duplicates, quota failure, cancelled installs, stale selection, cache
  eviction and isolated deletion. Mock metadata and worker replies; no large
  downloads in CI. Add a distinct compatible non-built-in fixture.
- [ ] Build locally with `./gradlew :composeApp:wasmJsBrowserDevelopmentDistribution --max-workers=1`.
  Use [device instructions](docs/local-ai-devices.md) for user-run Firefox and
  Chrome checks on the same origin. Keep model downloads, inference and server
  startup on the user's side unless explicitly authorized.
- [ ] Verify import, reload with registry access blocked, generate, stop, switch,
  new chat, delete and fallback. Confirm no inference prompt leaves the device.
  Update the README runtime map and distinguish implemented from device-verified support.

# Android release diagnostics

## Alpha 7 - native symbols and download size

- [x] Preserve TinyASR and llama.cpp symbols before stripping ARM64 and x86-64.
- [x] Embed and export matching `native-debug-symbols.zip` with `-PnativeSymbols`.
  [Release steps and JNI verification](docs/local-ai-devices.md#native-release-symbols).
- [x] Check LiteRT-LM 0.21.0 vendor symbols. No matching debug package found.
- [x] Remove three unused ARMv7 LiteRT libraries, retaining AndroidX on all ABIs.
  `bundletool` 1.18.3 estimates versus Alpha 6: RMX3921 16.84 -> 19.04 MB
  including llama.cpp; ARMv7 minimum 10.63 -> 5.78 MB.
- [ ] Verify the signed Alpha 7 AAB against its ZIP and confirm symbol coverage in Play Console.

## Earlier releases

- [ ] Follow up on Google Play's missing native debug symbols warning for Alpha 4 (version code 3).
  Check LiteRT-LM, AndroidX Graphics Path and DataStore for vendor symbols matching
  each shipped ABI and ELF build ID. The supplied libraries are already stripped;
  Gradle cannot recover their symbols. Verify Play accepts matching symbols for
  the release, or document which libraries remain unsupported.

# AI local - chat regression

- [ ] Investigate reported Markdown decoding/rendering regression in assistant replies on
  Android and Wasm. Compare streamed and completed replies with the original text in
  **Copiar conversación**, including headings, lists, emphasis and fenced code. Check
  typed and dictated prompts and the LiteRT-LM upgrade before identifying the cause.

# Temporary backlog: AI local - MedGemma 2 E4B

- [x] Add [MedGemma 2 E4B](https://developers.google.com/edge/litert-lm/models/medgemma-2)
  as an optional, non-default text model with Android GPU/CPU and WebLLM WebGPU routes.
  Google estimates 4-5 GB active memory and recommends 12 GB+ shared-memory devices.
- [x] Remove camera, photo and video input after slow CPU analysis and an Adreno 710 GPU
  rendering ANR on RMX3921. Keep TinyASR dictation independent of the text model.
- [x] Use the shared WebLLM worker instead of a dedicated LiteRT-LM browser runtime.
- [x] Check laptop eligibility: Chrome on Linux exposes Intel Iris Xe with Vulkan enabled.
  A CPU-only LiteRT Web experiment aborted while loading weights; keep the WebGPU requirement.
- [ ] Verify end-to-end generation after the in-app download of the
  [4.69 GB mixed-precision bundle](https://huggingface.co/litert-community/medgemma-2-e4b-it-litert-lm)
  and test offline loading, switching, removal and GPU performance on real hardware.
- [ ] Verify WebLLM text generation on physical WebGPU hardware with the community conversion.
- [ ] Test English and Spanish with non-sensitive examples. Explain the model's limitations:
  it is not validated for diagnosis or treatment.
