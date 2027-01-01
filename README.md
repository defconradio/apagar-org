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
why others are disabled. Each time you open chat, it starts on Gemma 3 270M
where supported, regardless of the last model used. Selection never starts a download.
If voice is missing, check **Incluir dictado por voz** to also download it after
the chat model succeeds. The box starts unchecked and does not request microphone
access. Tap the download arrow to start. To remove an app-managed download, tap
the red trash icon beside its name in the picker and confirm. You do not need
to switch to that model first.

**Voice dictation (Wasm and 64-bit Android):** tap the microphone to download
TinyASR, TinyLID and Silero VAD (~68.2 MiB of weights). Tap again to allow
microphone access and start dictating. Automatic mode buffers the opening words
while TinyLID checks for consistent Spanish or English speech. It can take up
to 4.5 seconds after initial silence. Finishing early processes the audio right
away. If a short, undecided recording produces no words, both platforms retry
the other language locally. After a successful dictation, this device remembers
the detected language so later recordings skip detection.
Hold the microphone to choose **Español**, **English**, or **Detectar y recordar**
to detect again. The same choices are available in **Ajustes del chat**.
Tap the send arrow to finish dictation and send the final text to the local
model, or the trash icon to cancel. Audio stays in memory on the device.
If no chat model is ready or the prompt is too long, the text stays in the draft.
Remove the speech models separately in chat settings. Web capture needs
HTTPS or localhost and browser storage.

**Transcribe a file (web and Android):** tap the paperclip to choose one audio
or video file. If prompted, download TinyASR first, then tap the clip again.
Each file gets its own Spanish/English detection, independent of the saved
microphone language. Only the audio track goes to local speech recognition. This needs neither
microphone permission nor a chat model. Review and edit the transcript in
the composer; only pressing Send passes the text to the chatbot. Cancelling
leaves the original draft intact. [Formats and limitations](docs/local-ai-devices.md#transcribe-a-file).

The web app serves `web/tinyasr.wasm` from its own origin on demand, verifies
its SHA-256, and reuses previously verified files if installation is interrupted.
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
│   └── Android → ML Kit GenAI Prompt API → AICore
│
├── Local speech · independent of the chat model
│   ├── Input → microphone or audio track from an audio/video file
│   ├── Silero VAD → speech detection · TinyLID → Spanish or English
│   └── TinyASR → text · Android (64-bit JNI) or browser (WebAssembly)
│
├── Android · LiteRT-LM
│   ├── CPU → Gemma 3 270M · default where supported
│   └── GPU → Qwen3 0.6B / 1.7B, Gemma 4 E2B, MedGemma 2 E4B
│
├── Browser GPU · WebLLM → WebGPU
│   ├── MedGemma 2 E4B · experimental community conversion
│   ├── Qwen3 0.6B
│   └── Gemma 4 E2B
│
└── GGUF Q4_K_M · Android CPU (llama.cpp JNI) or browser CPU (Wllama)
    ├── Gemma 3 270M · default where supported
    ├── Qwen3 1.7B
    ├── Qwen3 0.6B
    ├── Gemma 3 1B
    └── Gemma 4 E2B
```

**ML Kit is for Gemini Nano, not transcription.** TinyASR works without a
chat model. The microphone can remember a language, but files always use
automatic detection. A file adds text to the draft; only pressing Send passes
that text to the selected chat model. No audio or video goes to the chatbot.

On 64-bit Android, open **Modelos locales → Motor** to try **CPU · llama.cpp**
instead of LiteRT-LM. It runs inside the app, with no Ollama server. The
[Android CPU guide](docs/local-ai-devices.md#android-cpu) covers downloads and compatibility.

In the browser, for Gemma 4 E2B and Qwen3 0.6B, open **Modelos locales → Motor** and choose
**Automático**, **CPU** or **WebGPU**. Each model remembers its choice in this
browser. Changing just the runtime keeps your chat and draft. CPU and GPU
downloads are separate and always explicit. See [how Automatic chooses](docs/local-ai-devices.md#choose-a-browser-backend).
The two Gemma 3 models always use the browser CPU, even on devices with WebGPU.
Each worker runs on the device displaying the page, not the web server.

In **Ajustes del chat → Modelos locales**, **Descargar todos** shows the
remaining download size. Android checks space for the entire batch. Browsers
can download a smaller batch when the site quota is tight. The trash icon
previews what **Eliminar todos** would remove. Neither action includes voice
files or Gemini Nano.

Changing models starts a fresh conversation and releases the previous chat
runtime. This does not delete downloaded files. Chrome can keep shared Nano
weights in memory after the app releases its session.
[Check model switching and context](docs/local-ai-devices.md#check-switching-and-context).

### Which model can I use?

| Model | Android app | Chrome desktop | Firefox | Safari | Native iOS app |
|---|---|---|---|---|---|
| Gemini Nano | ML Kit + AICore | Prompt API (148+) | No | No | No |
| Gemma 3 270M | LiteRT-LM CPU or llama.cpp | CPU | CPU | CPU | No |
| Qwen3 0.6B | LiteRT-LM or llama.cpp | WebGPU or CPU | WebGPU or CPU | WebGPU or CPU | No |
| Qwen3 1.7B | LiteRT-LM or llama.cpp | CPU | CPU | CPU | No |
| Gemma 3 1B | llama.cpp | CPU | CPU | CPU | No |
| Gemma 4 E2B | LiteRT-LM or llama.cpp | WebGPU or CPU | WebGPU or CPU | WebGPU or CPU | No |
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
| Gemma 3 270M | ~290 MiB | 3 GB | ~253 MB | CPU only |
| Qwen3 0.6B | ~328 MiB | 4 GB | ~350 MB WebGPU / ~397 MB CPU | ~2 GB on WebGPU; none on CPU |
| Qwen3 1.7B | ~932 MiB | 6 GB | ~1.11 GB | Web CPU only |
| Gemma 3 1B | — | — | ~806 MB | CPU only |
| Gemma 4 E2B | ~2.4 GB | 10 GB | ~2.8 GB WebGPU / ~3.1 GB CPU | ~4 GB on WebGPU; none on CPU |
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
  Like Gemma 4 and Qwen, it currently runs on GPU without CPU fallback.
- Web: the [community WebLLM conversion by adrboaventura](https://huggingface.co/adrboaventura/medgemma-2-E4B-it-q4f16_1-MLC/tree/860afc12874d10a79bb8b6967c9f87668cbec0bc)
  uses the same WebGPU worker as Qwen and Gemma 4. It requires `shader-f16`
  and buffers of at least 320 MiB. There is no CPU fallback for MedGemma 2 E4B.
  The previous experimental `.litertlm` browser cache cannot be reused or
  automatically removed. Android does not need another download.
- TinyASR dictation supplies text to the selected model, just like typing.
- MedGemma 2 E4B has two simulated triage cases. Each sends its instructions and
  one case together. For independent trials, leave **Prompt global** empty and
  choose **0** prior pairs. Use **Nuevo chat** to return to the examples.
  The app formats the four requested fields and highlights the model's single
  stated severity, not a verified assessment. It never calculates a severity
  from symptoms or inserts missing text. Raw responses and history are unchanged.

Android Qwen3 1.7B uses a [pinned LiteRT Community INT4 export](https://huggingface.co/litert-community/Qwen3-1.7B/tree/3e71fdc616e563401dead2e0992fbf39c79390f6)
with size and SHA-256 verification. It is a separate, optional GPU download.
Thinking defaults to off for 1.7B and on for 0.6B.

Android Alpha 5 and Alpha 6 use the same Qwen3 0.6B INT4 file. If you still
have the older INT8 build, remove that model in the older app before upgrading
to reclaim its storage. The INT4 version requires a separate download.

### Why is a model unavailable?

- **Gemini Nano** is managed by Android's AICore or Chrome's built-in Prompt API.
  Installing Chrome or updating Android alone does not guarantee access.
- **Browser downloads** use HTTPS or `localhost`. An HTTP LAN address can load
  the calculator while AI is unavailable. Firefox and Safari do not need Chrome's
  Prompt API for Qwen or Gemma.
- **Browser CPU models** require WebAssembly SIMD, workers and origin-private storage (OPFS).
  Look for **CPU (WASM)** in the picker. The download size is not a RAM estimate.
  Qwen3 1.7B is a separate, CPU-only download. Qwen3 0.6B and Gemma 4 E2B
  also offer CPU when WebGPU is available.
  The app never starts a second download automatically.
  Old ONNX chat files cannot be reused as GGUF and are not deleted automatically.
  Use the download arrow once for the new file. See
  [how to measure performance locally](docs/local-ai-devices.md#benchmark-cached-cpu-models).
- **Gemma 4 on WebGPU** also requires a storage buffer of at least 192 MiB. The
  browser can check buffer limits but not free graphics memory. If Gemma fails to
  load, try Qwen even when both appear selectable.
- **WebGPU is not always faster.** On one Intel Iris Xe laptop, Gemma 4 E2B
  decoded at 6.93 tok/s on four CPU threads versus 2.53 tok/s on Vulkan
  WebGPU. Qwen3 0.6B was nearly tied. A separate
  [FP16 comparison](docs/local-ai-devices.md#webgpu-precision-comparison)
  improved short WebGPU speeds but exposed an Intel GPU reset on a longer Qwen prompt. See the
  [browser and Android measurements](docs/local-ai-devices.md#measured-local-performance)
  for first-word latency, test conditions and limitations.

### How the scaffold works

1. Koin binds the shared `LlmEngine` interface to platform implementations.
   Before loading a model, the shared chat selects Gemma 3 270M where supported.
   Manual choices last until you leave the chat.
2. Android uses `MlKitLlmEngine` and `LiteRtLlmEngine`. Wasm uses
   `ChromePromptLlmEngine` and `BrowserLlmEngine`. The latter selects the
   [WebGPU worker](composeApp/src/wasmJsMain/resources/webgpu.worker.mjs) or
   [CPU worker](composeApp/src/wasmJsMain/resources/cpu.worker.mjs) by model and
   device capabilities. The CPU worker batches preview updates, sends text
   deltas and reports native token counts. Markdown is rendered after streaming.
   Android, WebGPU and CPU weights use different formats and are not shared.
3. `PrepareLocalInferenceUseCase` checks an estimated 4,000-token prompt budget.
   **Mostrar estadísticas (tok/s)** shows the average output rate below each
   reply, including the wait for the first token. CPU models count generated
   token IDs, excluding the prompt. `≈` marks rates estimated from text when
   a runtime does not supply token counts. For CPU models open **Ajustes del chat → CPU**
   for thread controls. See [CPU timing and isolation](docs/local-ai-devices.md#cpu-performance).
4. [ConversationContext](shared/src/commonMain/kotlin/org/apagar/shared/domain/service/ConversationContext.kt)
   includes up to two recent question/answer pairs by default. Change this in
   **Ajustes del chat → Contexto del chat** (0–4 pairs). Saving a lower limit
   forgets older pairs without removing visible messages. Zero stops using and
   collecting history. Only the setting is saved to the device, not the messages.
   Switching models starts a fresh chat. History uses at most 1,024 estimated tokens within the
   4,000-token prompt budget. Your **Prompt global** and current question take priority;
   older exchanges are dropped first. Stopped and failed replies are not included.
   **Nuevo chat** clears the transcript and context without deleting model files.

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
