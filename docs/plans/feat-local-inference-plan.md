# Plan: Local-Only On-Device Gemini Nano Test Environment

## Goal
Add a multiplatform, **local-only** on-device inference path to exercise Gemini Nano:
- **Android:** ML Kit GenAI Prompt API (`com.google.mlkit:genai-prompt`) backed by AICore.
- **Wasm/Chrome:** the built-in Prompt API (`LanguageModel` global) backed by Gemini Nano.

There is **no cloud fallback**. When the on-device model is absent, or a prompt exceeds the token
budget, the app returns a deterministic value object instead of routing anywhere else — an oversized
prompt surfaces a "reduce your problem" outcome.

## Architecture
- **Port (pure):** `domain/service/LlmEngine.kt` — interface with `checkAvailability()` / `generate()`.
- **Models (pure):** `domain/model/LocalInferenceModels.kt` — `EngineAvailability`,
  `LlmGenerationResult` (`Success` / `ModelUnavailable` / `PromptTooLong` / `Failed`).
- **Use case (pure):** `domain/usecase/PrepareLocalInferenceUseCase.kt` — trims, estimates tokens,
  enforces the budget, then delegates to the engine. Unit-tested.
- **Implementations (platform source sets):** `data/service/`
  - `androidMain` → `MlKitLlmEngine` (AICore availability via `checkStatus()`).
  - `wasmJsMain` → `ChromePromptLlmEngine` (`LanguageModel.availability()`, `create()`, `prompt()`).
  - `jvmMain` / `iosMain` → `StubLlmEngine` (deterministic; Android/iOS parity in CI).
- **DI:** each `platformModule` binds `LlmEngine`; `appModule` registers the use case and ViewModel.
- **Presentation (MVVM):** `LocalInferenceViewModel` (`StateFlow<LocalInferenceUiState>`) +
  `LocalInferenceScreen`, reachable from the navigation drawer.

## Build impact
- `com.google.mlkit:genai-prompt` requires **minSdk 26**; raise `shared` and `androidApp` from 24 → 26.
- Add the dependency to the version catalog and `androidMain`.

## Validation
- `./gradlew :shared:assemble :shared:jvmTest`
- `./gradlew :composeApp:wasmJsBrowserDistribution` (Wasm interop compiles)
- `./gradlew :androidApp:assembleDebug` (ML Kit dependency resolves against minSdk 26)

## Out of scope
- Cloud/Vertex/Firebase fallback, structured-output schemas, streaming, iOS on-device model.
- (Model download UX was later added: user-gesture download button + progress bar.)
