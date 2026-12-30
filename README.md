# MVVM KMP & GH-600 Scaffold

[![CI](https://github.com/defconradio/apagar-org/actions/workflows/ci.yml/badge.svg)](https://github.com/defconradio/apagar-org/actions/workflows/ci.yml) [![build](https://github.com/defconradio/apagar-org/actions/workflows/ci.yml/badge.svg?job=build)](https://github.com/defconradio/apagar-org/actions/workflows/ci.yml?query=branch%3Amaster) [![ios-compile](https://github.com/defconradio/apagar-org/actions/workflows/ci.yml/badge.svg?job=ios-compile)](https://github.com/defconradio/apagar-org/actions/workflows/ci.yml?query=branch%3Amaster) [![quality-gate](https://github.com/defconradio/apagar-org/actions/workflows/ci.yml/badge.svg?job=quality-gate)](https://github.com/defconradio/apagar-org/actions/workflows/ci.yml?query=branch%3Amaster) [![CodeQL](https://github.com/defconradio/apagar-org/actions/workflows/codeql.yml/badge.svg)](https://github.com/defconradio/apagar-org/actions/workflows/codeql.yml)

**[Download the latest Android APK](https://github.com/defconradio/apagar-org/releases/latest)** · Android 8.0+ · [Release notes](CHANGELOG.md)

[Información](https://apagar.org/about.html) · [Privacidad](https://apagar.org/privacy.html) · [Términos](https://apagar.org/terms.html)

A Kotlin Multiplatform MVVM scaffold implementing **apagar.org** (including its Vercel-deployed Wasm web app) and all six domains of the **GH-600 Agentic AI Systems** study guide. Reference study guide: [GH-600 Public Study Guide gist](https://gist.github.com/defconradio/e4941d7577cbd1e2a1b0ccf346515f74).

## CI triggers

Android, JVM, Wasm, Agent Orchestration and Durable State Handoff run on
pull requests. To compile the iOS device and simulator targets, select the
branch under **Actions → CI → Run workflow** and check `run_ios`. This is
a Linux cross-compile, not a simulator test or a signed iOS build.

## GH-600 Domain Status

| Domain | Status | Repository evidence |
|---|---|---|
| **Domain 1: Prepare Agent Architecture and SDLC Processes** | Implemented | [Copilot instructions](.github/copilot-instructions.md), [KMP instructions](.github/instructions/kmp-architecture.instructions.md), [PR template](.github/pull_request_template.md), [CI workflow](.github/workflows/ci.yml), [Domain 1 guide](docs/GH-600-Domain-1-SDLC-Guide.md) |
| **Domain 2: Implement Tool Use and Environment Interaction** | Implemented | [Implementer agent](.github/agents/kmp-implementer.agent.md), [Reviewer agent](.github/agents/kmp-reviewer.agent.md), [Use-case skill](.github/skills/new-usecase/SKILL.md), [KMP debugging skill](.github/skills/kmp-gradle-debugging/SKILL.md), [Cloud setup](.github/workflows/copilot-setup-steps.yml), [Domain 2 guide](docs/GH-600-Domain-2-Tools-Environment-Guide.md), [Domain 2 plan](docs/plans/gh-600-domain-2-plan.md) |
| **Domain 3: Manage Memory, State, and Execution** | Implemented | [State instructions](.github/instructions/state-persistence.instructions.md), [Session recovery skill](.github/skills/session-state-recovery/SKILL.md), [Durable handoff workflow](.github/workflows/durable-state.yml), [Session state slice](shared/src/commonMain/kotlin/org/apagar/shared/domain/model/SessionState.kt), [SDK examples](docs/examples/sdk-session-persistence.md), [Domain 3 guide](docs/GH-600-Domain-3-Memory-State-Guide.md), [Domain 3 plan](docs/plans/gh-600-domain-3-plan.md) |
| **Domain 4: Evaluation, Error Analysis, and Tuning** | Implemented | [Reusable quality gate](.github/workflows/quality-gate.yml), [evaluate action](.github/actions/evaluate/action.yml), [CodeQL](.github/workflows/codeql.yml), [Dependabot](.github/dependabot.yml), [Triage instructions](.github/instructions/evaluation-tuning.instructions.md), [Root-cause skill](.github/skills/root-cause-triage/SKILL.md), [Evaluation slice](shared/src/commonMain/kotlin/org/apagar/shared/domain/model/EvaluationModels.kt), [Domain 4 guide](docs/GH-600-Domain-4-Evaluation-Guide.md), [Domain 4 plan](docs/plans/gh-600-domain-4-plan.md) |
| **Domain 5: Orchestrate Multi-Agent Coordination** | Implemented | [Orchestration workflow](.github/workflows/orchestration.yml), [Orchestrator agent](.github/agents/coordination-orchestrator.agent.md), [Coordination instructions](.github/instructions/multi-agent-coordination.instructions.md), [Handoff skill](.github/skills/multi-agent-handoff/SKILL.md), [Coordination slice](shared/src/commonMain/kotlin/org/apagar/shared/domain/model/CoordinationModels.kt), [Consolidation seam](scripts/consolidate_handoffs.py), [Domain 5 guide](docs/GH-600-Domain-5-Multi-Agent-Guide.md), [Domain 5 plan](docs/plans/gh-600-domain-5-plan.md) |
| **Domain 6: Implement Guardrails and Accountability** | Implemented | [Hook policy](.github/hooks/pre-tool-policy.json), [Push guardrail](.github/hooks/scripts/pre-tool-policy.sh), [Activity observer](.github/hooks/scripts/post-tool-observe.sh), [Auditor agent](.github/agents/kmp-auditor.agent.md), [Guardrails instructions](.github/instructions/guardrails-accountability.instructions.md), [Recovery skill](.github/skills/stalled-agent-recovery/SKILL.md), [Guardrail slice](shared/src/commonMain/kotlin/org/apagar/shared/domain/model/GuardrailModels.kt), [Ruleset](docs/ruleset.json), [Control inventory](docs/ruleset.md), [Domain 6 guide](docs/GH-600-Domain-6-Guardrails-Accountability-Guide.md), [Domain 6 plan](docs/plans/gh-600-domain-6-plan.md) |

### Domain 1–6 Todo / Roadmap

- [x] Repository-wide Copilot instructions
- [x] Path-specific KMP architecture instructions
- [x] Pull request template with risk and validation evidence
- [x] CI with concurrency controls and target builds
- [x] Custom implementer and reviewer agents
- [x] Reusable use-case prompt template
- [x] KMP Gradle debugging skill
- [x] Copilot cloud environment setup workflow
- [x] Memory/session handoff conventions, durable-state workflow, and resume/drift domain slice (Domain 3)
- [x] Add evaluation artifacts and root-cause run reports (Domain 4)
- [x] Multi-agent orchestration: disjoint-ownership matrix, `needs` consolidation, durable handoff artifacts, and the coordination Kotlin slice (Domain 5)
- [x] Repository hooks (`preToolUse` push guardrail + `postToolUse` observer), guardrail Kotlin slice, recovery skill, control inventory, and a CI hook self-test (Domain 6)

## KMP MVVM Features

*   **Architecture:** Clean Architecture + MVVM (Model-View-ViewModel)
*   **Dependency Injection:** [Koin](https://insert-koin.io/) (v4.0.0)
*   **Networking:** [Ktor](https://ktor.io/) (v3.0.1) with ContentNegotiation & Serialization
*   **Logging:** [Napier](https://github.com/AAkira/Napier) (v2.7.1)
*   **Resources:** [JetBrains Compose Multiplatform Resources](https://www.jetbrains.com/help/kotlin-multiplatform-dev/compose-multiplatform-resources.html) (Shared Strings, Images, Fonts)
*   **Persistence:** [AndroidX DataStore](https://developer.android.com/topic/libraries/architecture/datastore) (Preferences)
*   **Navigation:** [JetBrains Compose Navigation](https://www.jetbrains.com/help/kotlin-multiplatform-dev/compose-navigation.html)
*   **Targets:** Android, iOS, JVM (Desktop), Wasm (Web)

## AI local

Tap the floating chat bubble on the home screen or open **AI local** in the
drawer. Both shortcuts open the same shared chat. Tap the model name to see **Modelos locales**.
The picker explains in Spanish which models are ready, which need a download, and
why others are disabled. On a fresh installation without a ready model, the
picker defaults to Gemma 3 270M where supported. Selection never starts a download.
If voice is missing, check **Incluir dictado por voz** to also download it after
the chat model succeeds. The box starts unchecked and does not request microphone
access. Tap the download arrow to start. To remove a downloaded model, select it, reopen the
picker, tap the red trash icon beside its name and confirm.

**Voice dictation (Wasm and 64-bit Android):** tap the microphone to download
TinyASR, TinyLID and Silero VAD (~68.2 MiB of weights). Tap again to allow
microphone access and start dictating. The first successful dictation remembers
Spanish or English on this device. Later recordings skip language detection.
Hold the microphone to choose **Español**, **English**, or **Detectar y recordar**
to detect again. The same choices are available in **Ajustes del chat**.
Tap the send arrow to finish dictation and send the final text to the local
model, or the trash icon to cancel. Audio stays in memory on the device.
If no chat model is ready or the prompt is too long, the text stays in the draft.
Remove the speech models separately in chat settings. Web capture needs
HTTPS or localhost and browser storage.

The bundled Android JNI libraries are built from the same
[TinyASR revision](https://github.com/defconradio/tinyasr/tree/c2e03f26442ab2e4b9e14c3919a85eede2f86d84)
as the browser runtime (Apache-2.0; Silero VAD is MIT). To rebuild on Linux
with Rust 1.101 and Android NDK r27d, set `ANDROID_NDK_HOME`, run
`rustup target add aarch64-linux-android x86_64-linux-android` and then
`scripts/build_voice_android.sh`. Normal debug builds need neither toolchain.

**Prompts stay on the device**: the app downloads
runtime files and weights, but never falls back to a cloud inference service.

Assistant replies render common Markdown formatting such as headings, lists,
emphasis and code. Your own messages stay plain text. The chat does not fetch
remote images or run HTML from model output.

The gear in the chat header opens **Ajustes del chat**. Type your own
**Prompt global** and choose **Guardar**. It starts empty. Clear the field
and save to disable it. The prompt is stored locally for this browser profile
or app installation, not per account. It applies to the next question across
models and survives **Nuevo chat**. Do not put secrets in it.

The copy icon beside the gear opens a selectable snapshot of the entire
conversation with model names and original Markdown. Select a passage to copy
just that text, or choose **Copiar todo** to copy the full transcript.

### Local AI runtime map

```text
AI local
├── Gemini Nano · managed by the platform
│   ├── Chrome desktop → Prompt API
│   └── Android → ML Kit → AICore
│
├── Android · LiteRT-LM
│   ├── Gemma 3 270M · CPU
│   ├── MedGemma 2 E4B
│   ├── Qwen3 0.6B
│   └── Gemma 4 E2B
│
├── Browser GPU · WebLLM → WebGPU
│   ├── MedGemma 2 E4B · experimental community conversion
│   ├── Qwen3 0.6B
│   └── Gemma 4 E2B
│
└── Browser CPU · Transformers.js → ONNX Runtime Web → WebAssembly
    ├── Gemma 3 270M · Q4
    ├── Qwen3 0.6B   · INT8, when WebGPU is unavailable
    └── Gemma 3 1B   · Q4
```

The two Gemma 3 models always use the browser CPU, even on devices with WebGPU.
This lets you compare CPU and GPU inference on the same machine without changing
browser settings. Each worker runs on the device displaying the page, not the web server.

### Which model can I use?

| Model | Android app | Chrome desktop | Firefox | Safari | Native iOS app |
|---|---|---|---|---|---|
| Gemini Nano | ML Kit + AICore | Prompt API (148+) | No | No | No |
| Gemma 3 270M | CPU | CPU | CPU | CPU | No |
| Qwen3 0.6B | LiteRT-LM | WebGPU or CPU | WebGPU or CPU | WebGPU or CPU | No |
| Gemma 3 1B | No | CPU | CPU | CPU | No |
| Gemma 4 E2B | LiteRT-LM | WebGPU | WebGPU | WebGPU | No |
| MedGemma 2 E4B | LiteRT-LM | WebGPU | WebGPU | WebGPU | No |

Each cell names the runtime the app can use, **not a guarantee that a particular
device can run the model**. **No** means this scaffold has no implementation for
that combination. Opening the website in Safari on an iPhone uses the browser
column. The native iOS and desktop JVM builds show the picker but cannot run inference.

**Which one should I try first?** Use Gemini Nano if your device already offers it.
Otherwise, try Gemma 3 270M for the smallest CPU download or Qwen3 for a model
you can compare across Android and the browser.

| Downloadable model | Android download | Android total RAM | Web download | Estimated GPU memory |
|---|---:|---:|---:|---:|
| Gemma 3 270M | ~290 MiB | 3 GB | ~345 MB | CPU only |
| Qwen3 0.6B | ~328 MiB | 4 GB | ~350 MB WebGPU / ~630 MB CPU | ~2 GB on WebGPU; none on CPU |
| Gemma 3 1B | — | — | ~880 MB | CPU only |
| Gemma 4 E2B | ~2.4 GB | 10 GB | ~2.8 GB | ~4 GB |
| MedGemma 2 E4B | ~4.69 GB | 12 GB | ~4.46 GB | 8 GB recommended |

**MedGemma 2 E4B** is an optional text-only research model in this app, not a medical
device or a substitute for professional advice. It is subject to the
[HAI-DEF terms and section 3.2 restrictions](https://developers.google.com/health-ai-developer-foundations/terms).
No model weights or Hugging Face credentials ship in the app.

- Select the model and tap the same download arrow as for other models.
  Android downloads directly into private storage from a
  [pinned public mirror](https://huggingface.co/fidele007/medgemma-2-e4b-it-litert-lm/tree/6cd80e31f8208cdd13d04706355911b1a3f15553).
  It checks the entire file against the [LiteRT Community bundle](https://huggingface.co/litert-community/medgemma-2-e4b-it-litert-lm)'s
  size and SHA-256 before installation, including after a resumed download.
  Like Gemma 4 and Qwen, it tries GPU first and falls back to CPU if initialization fails.
- Web: the [community WebLLM conversion by adrboaventura](https://huggingface.co/adrboaventura/medgemma-2-E4B-it-q4f16_1-MLC/tree/860afc12874d10a79bb8b6967c9f87668cbec0bc)
  uses the same WebGPU worker as Qwen and Gemma 4. It requires `shader-f16`
  and buffers of at least 320 MiB. There is no CPU fallback for browser MedGemma.
  The previous experimental `.litertlm` browser cache cannot be reused or
  automatically removed. Android does not need another download.
- TinyASR dictation supplies text to the selected model, just like typing.

Qwen3 was upgraded on Android from the old INT8 build: the new file is a fresh
download, it does not reuse the previous cache. To reclaim the space taken by the
old file, delete the model in the previous version of the app before upgrading.

### Why is a model unavailable?

- **Gemini Nano** is managed by Android's AICore or Chrome's built-in Prompt API.
  Installing Chrome or updating Android alone does not guarantee access.
- **Browser downloads** use HTTPS or `localhost`. An HTTP LAN address can load
  the calculator while AI is unavailable. Firefox and Safari do not need Chrome's
  Prompt API for Qwen or Gemma.
- **Browser CPU models** require WebAssembly SIMD, workers and Cache Storage.
  Look for **CPU (WASM)** in the picker. The download size is not a RAM estimate.
  Qwen uses this route when its WebGPU probe fails, not after a failed generation.
  The app never starts a second download automatically.
  **Smaller does not always mean faster.** On one laptop at four threads,
  Qwen3 0.6B generated 3.31 tok/s versus Gemma 3 270M's 1.86 tok/s. Gemma's larger
  vocabulary and the cost of processing its 4-bit weights in Wasm are plausible
  contributors. See [why Gemma can be slower than Qwen](docs/local-ai-devices.md#why-gemma-can-be-slower-than-qwen-on-cpu)
  and [how to measure it locally](docs/local-ai-devices.md#benchmark-cached-cpu-models).
- **Gemma 4 on WebGPU** also requires a storage buffer of at least 192 MiB. The
  browser can check buffer limits but not free graphics memory. If Gemma fails to
  load, try Qwen even when both appear selectable.

### How the scaffold works

1. Koin binds the shared `LlmEngine` interface to platform implementations.
   `HybridLlmEngine` honors a supported saved file selection, otherwise prefers
   ready Gemini Nano, installed general-purpose models and then Gemma 3 270M.
   A saved Qwen selection without weights still resets to a compatible Google model.
2. Android uses `MlKitLlmEngine` and `LiteRtLlmEngine`. Wasm uses
   `ChromePromptLlmEngine` and `BrowserLlmEngine`. The latter selects the
   [WebGPU worker](composeApp/src/wasmJsMain/resources/webgpu.worker.mjs) or
   [CPU worker](composeApp/src/wasmJsMain/resources/cpu.worker.mjs) by model and
   device capabilities. The CPU worker batches preview updates, sends text
   deltas and reconciles the final answer. Markdown is rendered after streaming.
   Android, WebGPU and CPU weights use different formats and are not shared.
3. `PrepareLocalInferenceUseCase` checks an estimated 4,000-token prompt budget.
   **Mostrar estadísticas (tok/s)** shows the average output rate below each
   reply, including the wait for the first token. CPU models count generated
   token IDs, excluding the prompt. `≈` marks rates estimated from text when
   a runtime does not supply token counts. For CPU models open **Ajustes del chat → CPU**
   for thread controls. See [CPU timing and isolation](docs/local-ai-devices.md#cpu-performance).
4. [ConversationContext](shared/src/commonMain/kotlin/org/apagar/shared/domain/service/ConversationContext.kt)
   sends only the current question, optionally prefixed by your **Prompt global**.
   Previous questions and answers stay in the transcript — they are never replayed to
   the engine, even when switching models. Replies remain visible and copyable. If you
   want a model to use earlier context, paste the relevant passage into your question.
   **Nuevo chat** in the header clears the transcript without deleting model files.

See the [device guide](docs/local-ai-devices.md) for local setup, compatibility
checks, and model cache behavior.

## Project Structure

The `shared` module is organized following Clean Architecture principles:

```text
shared/src/commonMain/kotlin/org/apagar/shared/
├── di/                 # Dependency Injection (Koin Modules)
├── domain/             # Business Logic (Entities, Use Cases, Repository Interfaces)
├── data/               # Data Layer (API Implementations, DTOs, Repository Impls)
└── presentation/       # UI State Holders (ViewModels, StateFlow)

shared/src/commonMain/composeResources/
├── drawable/           # Shared Images (SVG/XML)
├── values/             # Shared Strings & Colors
```

## Tech Stack & Configuration

*   **Kotlin:** 2.1.20
*   **Java:** JDK 21 (Toolchain enforced)
*   **Build System:** Gradle + Version Catalog (`libs.versions.toml`) + Default KMP Hierarchy Template

### Libraries Included:
1.  **Koin:** Pre-configured `initKoin`, `platformModule`, and `networkModule` for cross-platform DI.
2.  **Ktor Client:** Configured with JSON serialization (`kotlinx.serialization`) and Timeouts.
3.  **Napier:** Initialized via `initLogger()` on Android, iOS, and Wasm for cross-platform logging.
4.  **Compose Resources:** Type-safe access to resources via `org.apagar.shared.resources.Res`.

### Brand Assets
*   **Palette:** the app canvas is `#38A2D1` (`HeroBlue` / `PaperBackground` in the shared Compose theme), the light artwork is `#F2ECCE` (`HeroCream`) and the dark artwork is `#121417` (`HeroInk`).
*   **Source of truth:** the master artwork lives in [`raw_assets/`](../raw_assets) — `apagar_icon_HEX38A2D1.png` (blue field, cream lightbulb), `apagar_logo_HEXF2ECCE.png` (cream logo) and `apagar_logo_HEX121417.png` (ink logo). The web/Wasm header uses the cream logo (`Res.drawable.apagar_logo`).
*   **Android launcher:** `androidApp/src/main/res/mipmap-*/ic_launcher.png` (legacy), `drawable/ic_launcher_foreground.png` (adaptive foreground, artwork inside the 66dp safe zone) and `drawable*/in_launcher_padded.png` (splash). The adaptive background and the splash background both reference `@color/ic_launcher_background` (`#38A2D1`).
*   **Regenerating:** resize from the `raw_assets` master rather than editing the PNGs in place, so the launcher, the splash and the web header stay in sync.

## How to Build

### 1. Build Shared Module
```bash
./gradlew :shared:build
```

### 2. Setup (Linux / Local Workstation)
- **Android Studio JDK:** `.idea/gradle.xml` and `.idea/misc.xml` are preconfigured to use `jbr-21` (JDK 21).
- **Local Network / Tor-routed Shells:** If `torsocks` is active in your shell, prefix local Gradle/server commands with `LD_PRELOAD=` or run `source torsocks off` for direct local IP access.
- **Chromium for Wasm Karma Tests:** Set `CHROME_BIN` so `wasmJsBrowserTest` can launch headless Chromium/Chrome:
```bash
export CHROME_BIN=$(which chromium || which chromium-browser || which google-chrome)
./gradlew kotlinUpgradeYarnLock --no-daemon && ./gradlew clean build --no-daemon
```
Or run only Wasm tests:
```bash
export CHROME_BIN=$(which chromium || which chromium-browser || which google-chrome)
./gradlew :shared:wasmJsBrowserTest
```
Or build without Wasm browser tasks:
```bash
./gradlew build -x wasmJsBrowserTest -x wasmJsBrowserDistribution
```

## Running the Apps

### 1. Run Android App
```bash
./gradlew :androidApp:installDebug
```
Tip: To connect an Android device/emulator to a local backend, forward ports with `adb reverse tcp:8081 tcp:8081`.

### 2. Generate Resources
If you add new images or strings, run this to regenerate the `Res` class:
```bash
./gradlew :shared:generateComposeResClass
```

### 3. Run Web App (Wasm)
Dev server with live reload & source debugging:
```bash
./gradlew :composeApp:wasmJsBrowserDevelopmentRun
```
Or serve a distribution via `scripts/serve_wasm.py`. Wasm threads are enabled
by default. Use `--oauth-popups` only when testing popup-based sign-in.
```bash
# Development bundle
./gradlew :composeApp:wasmJsBrowserDevelopmentDistribution
python3 scripts/serve_wasm.py

# Production bundle
./gradlew :composeApp:wasmJsBrowserDistribution
python3 scripts/serve_wasm.py --prod
```

## Building and Running the iOS App

To build the iOS XCFramework and prepare all required files for Xcode (requires macOS):

1. Open a terminal at the project root.
2. Make the iOS build script executable (only needed once):
   ```bash
   chmod +x iosApp/kmp-ios-build.sh
   ```
3. Run the script to build the shared KMP XCFramework (`:shared:assembleSharedReleaseXCFramework`):
   ```bash
   ./iosApp/kmp-ios-build.sh
   ```
   This builds `Shared.xcframework` into `shared/build/XCFrameworks/release` and copies it to `iosApp/Frameworks/Shared.xcframework`.

4. Open your Xcode project in `iosApp/`, link `iosApp/Frameworks/Shared.xcframework`, and build/run.

## Usage Examples

### Dependency Injection (Koin)
```kotlin
// In your Repository
class MyRepository(private val client: HttpClient) { ... }

// In Koin Module
val appModule = module {
    single { MyRepository(get()) }
}
```

### Shared Resources
```kotlin
// In Compose UI
Image(painter = painterResource(Res.drawable.my_icon), contentDescription = null)
Text(text = stringResource(Res.string.welcome_message))
```

### Logging (Napier)
```kotlin
Napier.d("Network request started", tag = "NetworkLayer")
Napier.e("Error parsing JSON", throwable = error)
```

## License

This project is licensed under the MIT License - see the [LICENSE](LICENSE) file for details.
