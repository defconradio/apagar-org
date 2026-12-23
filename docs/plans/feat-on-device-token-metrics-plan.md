# Plan: On-Device Generation Metrics (tokens/second)

## Goal
Measure how fast the on-device model actually generates text on the current device, and show it to
the user. Two figures matter:

- **Tokens per second** — generation throughput, the number a user feels as "fast".
- **Time to first token** — the latency before the first word appears.

The app already had an unused `tokensUsed` field on `LlmGenerationResult.Success`; this plan fills
it in with real numbers and surfaces them in the chat.

## Architecture
- **Models (pure):** `domain/model/LocalInferenceModels.kt`
  - `InferenceMetrics` — output/prompt token counts, the elapsed duration, the time to first token,
    and the derived `tokensPerSecond`. Every count is nullable because platforms report different
    subsets. Durations are `kotlin.time.Duration`, not whole milliseconds, so a generation that
    finishes in under a millisecond still reports a throughput instead of being rounded to zero.
  - `TokenHeuristic` — the ~4 characters/token estimate, extracted so the use case and the tests
    share one implementation.
- **Port (pure):** `domain/service/LlmEngine.kt`
  - `GenerationChunk` — `Text` (a cumulative snapshot) or `Usage` (the platform's final token
    accounting).
  - `generateStreamWithUsage(...)` — a new method whose default implementation delegates to
    `generateStream` and reports no counts, so engines that cannot measure keep working unchanged.
- **Use case (pure):** `domain/usecase/PrepareLocalInferenceUseCase.kt` — measures the generation
  window with `TimeSource.Monotonic`, attaches live metrics to every `Partial` event, and prefers the
  platform's authoritative counts over the heuristic when they arrive.
- **Implementations (platform source sets):**
  - `androidMain` → `MlKitLlmEngine` overrides `generateStreamWithUsage` and reads ML Kit's
    `UsageMetadata` (`candidatesTokenCount`, `promptTokenCount`). A count of zero is treated as
    "not reported" rather than as a real measurement.
  - `wasmJsMain` → `ChromePromptLlmEngine` keeps the default implementation: the browser Prompt API
    reports no token counts, so the browser falls back to the heuristic and marks the figure with
    `≈`.
  - `jvmMain` / `iosMain` → `StubLlmEngine` keeps the default implementation.
- **Presentation (MVVM):**
  - `LocalInferenceUiState.liveMetrics` — throughput of the generation in flight.
  - `ChatMessage.metrics` — the measurements attached to a completed bubble.
  - `LocalInferenceScreen` renders a `LiveMetricsStrip` while generating; the assistant bubble header
    shows the final figure.

## Why `TimeSource.Monotonic`
Wall-clock time can jump (NTP sync, user changing the clock), which would produce a nonsensical
throughput. The monotonic source cannot go backwards, so the measured rate is always sane.

## Why `Duration` rather than whole milliseconds
Truncating the elapsed time to whole milliseconds loses every generation that finishes faster than
1 ms, and the browser's clock resolution is coarse enough that this happens in practice. Keeping the
raw `Duration` and converting only at display time means the throughput figure is always derived from
the real measurement.

## Estimated vs reported
The character heuristic is an approximation. Figures derived from it are marked with `≈` in the UI so
they are never read as the platform's own accounting. On Android the final figure is exact.

## Build impact
None — no new dependencies. `com.google.mlkit:genai-prompt:1.0.0` already exposes `UsageMetadata`.

## Validation
- `./gradlew :shared:assemble :shared:jvmTest :shared:testDebugUnitTest`
- `./gradlew :androidApp:assembleDebug`
- `./gradlew :composeApp:wasmJsBrowserDistribution`
- `./gradlew :shared:detekt :androidApp:detekt`

## Out of scope
- Peak memory usage and model load time.
- Comparing throughput across devices (no persistence of historical runs yet).
- A bundled Gemma fallback for devices without AICore.
