# Plan: Gemma fallback for devices without AICore

## Goal

Make on-device inference actually work on phones that cannot run Gemini Nano — such as the
realme 13 Pro+ used for development, which has no `com.google.android.aicore` service and is not
on Google's supported device matrix.

The strategy is the hybrid pattern from the research note
(`shared/src/commonMain/kotlin/org/apagar/shared/domain/model/Yes, you can bundle both—using Gemini Na.scp`):

1. Try Gemini Nano (AICore via ML Kit) first — zero APK cost, system-managed, NPU-accelerated.
2. Fall back to **Gemma 3 1B** running in-process via **LiteRT-LM** when AICore is absent.

## Key research findings

These were verified against the actual artifacts, not assumed:

- **LiteRT-LM, not MediaPipe.** Google's MediaPipe `tasks-genai` LLM Inference API has been
  superseded by LiteRT-LM (the MediaPipe docs URL now redirects to `developers.google.com/edge/litert-lm`).
  LiteRT-LM is the current, maintained path, and it is far lighter: the AAR ships native libraries
  for **two** ABIs only (`arm64-v8a`, `x86_64`), ~21 MB total, versus MediaPipe's four ABIs and
  ~106 MB.
- **Artifact:** `com.google.ai.edge.litertlm:litertlm-android`. **Pinned to 0.19.1** because
  versions 0.20.0 and later are compiled against JDK 25 and ship class file major version 69, which
  AGP 8.10.1's D8 cannot dex (`Unsupported class file major version 69`). 0.19.1 is Google's newest
  release built for Java 21 (class file 65), which matches this project's `jvmToolchain(21)`.
  Upgrading to Java 25 would also require AGP 9, which is out of scope here — see
  `docs/plans/agp9-migration-plan.md`.
- **API surface (0.19.1):** `Engine(EngineConfig(modelPath, backend))` → `initialize()` →
  `createConversation()` → `conversation.sendMessageAsync(prompt)` returns a
  `kotlinx.coroutines.flow.Flow<Message>`. That Flow API is a natural fit for the existing
  `LlmEngine.generateStream` port.
- **Token counts:** 0.19.1 does **not** expose `ExecutorStats` (added in a later release), so the
  character heuristic applies to Gemma and the figure is shown with the `≈` marker. Gemini Nano on
  Android still reports exact counts through ML Kit's `UsageMetadata`.
- **Gemma 4 is supported by 0.19.1.** The native library contains `Gemma4DataProcessorConfig` and
  `litert.lm.proto.Gemma4`, so the runtime can load a Gemma 4 checkpoint.
- **Model:** Gemma 4 E2B, from `litert-community/gemma-4-E2B-it-litert-lm` — Google's own AI Edge
  organisation on Hugging Face, which publishes the LiteRT-LM conversions of Google's weights.
  The generic build is **2.37 GB**.
- **The Gemma 4 LiteRT-LM builds are ungated** (`gated: false`), so the download needs no licence
  click-through and no token. Verified by fetching the first bytes anonymously: HTTP 206 with the
  `LITERTLM` magic header. The `google/gemma-3-*` checkpoints *are* gated (`gated: manual` /
  `gated: auto`), which is why they are not used here.
- **No hosting infrastructure exists** in this repo. `serverApp/` is a stub and there is no
  Supabase Storage bucket or object store wired up. The download URL is therefore supplied through
  configuration (`GEMMA_MODEL_URL`) rather than hardcoded.

## Architecture

### New port (pure, `commonMain`)

The current `LlmEngine` port models a single engine. A fallback needs the *router* to be a
first-class concept:

```kotlin
/** Which on-device runtime answered a request. */
enum class InferenceBackend { GEMINI_NANO, GEMMA_LITERT, NONE }
```

- `LlmEngine` gains an optional `val backend: InferenceBackend` (default `NONE`) so the UI can
  report which runtime is in use.
- A new `HybridLlmEngine` (pure `commonMain`) wraps the primary and fallback engines. It probes the
  primary once, and on `UNAVAILABLE` with a `DEVICE_UNSUPPORTED` / `RUNTIME_MISSING` reason, delegates
  to the fallback. It never falls back for a *generation* failure — only for a *capability* gap — so
  a transient error in Nano is not silently masked by a slower model.

### Platform pieces (`androidMain`)

- `LiteRtLlmEngine : LlmEngine` — wraps LiteRT-LM. Owns the `Engine` and `Conversation` lifecycle.
  `generateStream` maps the `Flow<Message>` onto cumulative text snapshots. Inference prefers the
  GPU backend and falls back to the CPU when the GPU cannot run the model, because some devices
  advertise a GPU the runtime cannot use for this model.
- `ModelDownloader` — downloads the `.litertlm` file to `context.filesDir`, with resume support
  (HTTP `Range`), a progress callback, and a partial-file cleanup on failure. The bytes land in a
  `.part` file that is renamed only once the transfer completes, so a half-written file can never be
  mistaken for a usable model.
- `DeviceCapabilityChecker` — reads `ActivityManager.MemoryInfo` and refuses to offer the Gemma
  path below a RAM threshold. Gemma 4 E2B is a 2.4 GB model, so the gate is 12 GB of total RAM;
  below that the process is killed mid-generation.
- `AndroidModelHost` / context plumbing — `shared` has no `koin-android` on its classpath, so the
  `Context` is handed over with the same pattern `AndroidAuthBrowserBridge.initialize(context)`
  already uses, rather than by adding a DI framework dependency. The engine is registered with
  `getOrNull()` so JVM unit tests, which have no Android host, resolve a stub instead of failing
  the whole DI graph.

### UI

- The status card reports which runtime is active and, for Gemma, whether the model still has to be
  downloaded.
- The existing download button drives the Gemma download when Nano is unavailable. The download is
  a user action, so it must not start silently.

## Risks

- **APK size.** Adding `litertlm-android` adds ~22–26 MB of native code to the APK (the debug APK
  grows from ~22 MB to ~70 MB). `abiFilters` may be needed to drop `x86_64` if the project does not
  ship emulators.
- **Download size.** Gemma 4 E2B is **2.4 GB** — a large user-facing download. It must be opt-in,
  resumable and cancellable, and the UI has to state the size before the user commits.
- **Licensing.** The Gemma 4 LiteRT-LM build is ungated, but the upstream `google/gemma-*`
  checkpoints are gated. Pointing the app at a gated URL would need an authenticated request, and a
  token must never be committed.
- **Speed.** Gemma 4 E2B on CPU is markedly slower than Nano on an NPU. The metrics UI already
  exists, so this is measurable rather than hidden.
- **OOM.** A 2.4 GB model needs roughly 2–3 GB of resident memory plus the KV cache. The 12 GB RAM
  gate is a hard requirement, not a nicety.

## Build impact

- `gradle/libs.versions.toml` gains `litertlm-android`.
- `androidApp/build.gradle.kts` may gain `abiFilters`.
- `androidApp/src/main/AndroidManifest.xml` needs the `uses-native-library` declarations for the
  GPU backend (`libvndksupport.so`, `libOpenCL.so`), marked `required="false"`.

## Validation

- `./gradlew :shared:assemble :shared:jvmTest :shared:testDebugUnitTest`
- `./gradlew :androidApp:assembleDebug`
- `./gradlew :shared:detekt :androidApp:detekt :composeApp:detekt`
- On-device: download the model on a device without AICore and confirm the chat runs.

## Out of scope

- A cloud fallback (Firebase AI Logic Hybrid API) — that would break the local-only promise the
  `LlmEngine` port encodes.
- Vision or audio models (Gemma 3n).
- Bundling the model in the APK — it is 500 MB+ and must be downloaded on demand.
