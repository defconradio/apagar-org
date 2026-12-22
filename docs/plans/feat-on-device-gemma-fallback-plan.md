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
  LiteRT-LM is the current, maintained path.
- **Artifact:** `com.google.ai.edge.litertlm:litertlm-android:0.21.0` on Google Maven. The AAR is
  9.4 MB and ships native libraries for **two** ABIs only (`arm64-v8a`, `x86_64`), ~21 MB total —
  far lighter than MediaPipe's four-ABI, ~106 MB payload. `minSdk 24`, which the project already
  exceeds (it is 26).
- **API surface:** `Engine(EngineConfig(modelPath, backend))` → `initialize()` →
  `createConversation()` → `conversation.sendMessageStream(prompt)` returns a
  `kotlinx.coroutines.flow.Flow<Message>`. That Flow API is a natural fit for the existing
  `LlmEngine.generateStream` port.
- **Token counts:** `Message.getExecutorStats()` exposes `metrics: Map<String, Double>` and
  `latenciesInMicroseconds: Map<String, Long>`, so authoritative token counts *may* be available
  without estimation. This needs confirming at runtime; until then the character heuristic applies
  and the figure is marked `≈`.
- **Model:** `litert-community/Gemma3-1B-IT` on Hugging Face. The 4-bit variants are
  **529 MB** (`.task`, `q4_ekv2048`) and **557 MB** (`.litertlm`, `q4_ekv4096`).
- **Model gating:** the Hugging Face repo is `gated: auto`, so downloads require an accepted Gemma
  licence and an authenticated request. Unauthenticated requests return **401**. The app therefore
  needs a download URL that the operator configures; it cannot hardcode a public one.
- **No hosting infrastructure exists** in this repo. `serverApp/` is a stub and there is no
  Supabase Storage bucket or object store wired up. Downloading from Hugging Face directly requires
  a token, which must not be committed.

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
  `generateStream` maps the `Flow<Message>` onto cumulative text snapshots.
- `ModelDownloader` — downloads the `.litertlm` file to `context.filesDir`, with resume support
  (HTTP `Range`), a progress callback, and a partial-file cleanup on failure.
- `DeviceCapabilityChecker` — reads `ActivityManager.MemoryInfo` and refuses to offer the Gemma
  path below a RAM threshold (the research note calls out OOM on mid-range phones).
- `AndroidModelHost` / context plumbing — `shared` has no `koin-android` on its classpath, so the
  `Context` is handed over with the same pattern `AndroidAuthBrowserBridge.initialize(context)`
  already uses, rather than by adding a DI framework dependency.

### UI

- The status card reports which runtime is active and, for Gemma, whether the model still has to be
  downloaded.
- The existing download button drives the Gemma download when Nano is unavailable. The download is
  a user action, so it must not start silently.

## Risks

- **APK size.** Adding `litertlm-android` adds ~9–21 MB to the APK. `abiFilters` may be needed to
  drop `x86_64` if the project does not ship emulators.
- **Download size.** 529–557 MB is a large user-facing download. It must be opt-in, resumable and
  cancellable.
- **Licensing.** The Gemma weights are gated. The download URL and any access token have to come
  from configuration, never from the repository.
- **Speed.** Gemma 3 1B on CPU is markedly slower than Nano on an NPU. The metrics UI already
  exists, so this is measurable rather than hidden.
- **OOM.** A 1B model at 4-bit still needs roughly 1.5–2 GB of working memory. The RAM gate is a
  hard requirement, not a nicety.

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
