# MVVM (Model–View–ViewModel)

MVVM separates UI layout from presentation state so the screen renders state
reactively instead of being mutated step by step.

## Core pieces

| Layer | Holds | Does not hold |
|---|---|---|
| **Model** | Domain data, business rules, repositories | UI widgets, screen state |
| **View** | Layout, bindings, forwarding user events | Business logic, network calls |
| **ViewModel** | UI state, commands/actions, formatting | Direct references to View instances |

## How data flows

1. The View renders the current state exposed by the ViewModel.
2. A user action triggers a method/command on the ViewModel.
3. The ViewModel calls the Model (services, repositories, use cases).
4. The Model returns data or an error.
5. The ViewModel publishes new state; the View updates via state observation.

## Quick facts

- **Origin:** John Gossman (Microsoft, 2005, WPF/Silverlight), building on Martin Fowler's Presentation Model.
- **Not a full architecture:** MVVM only organizes the presentation layer — persistence, networking, and domain logic need their own boundaries.
- **ViewModel ≠ data class:** DTOs/API response structs are Model; a ViewModel owns screen state and actions.
- **Binding:** Classic XAML leans on two-way binding; modern declarative UIs (SwiftUI, Compose, React-style) pair MVVM with unidirectional state + event callbacks.
- **Common failure:** A "god ViewModel" — split by feature, push domain rules down.
- **Skip when:** The screen is static or trivial; state wrappers add indirection.

## Where KMP boundaries sit

- **commonMain holds MVVM:** Model, ViewModel, and shared Compose views together so platforms don't duplicate state logic.
- **`androidx.lifecycle.ViewModel` is multiplatform:** no custom base class needed; still wire DI/Gradle (`lifecycle-viewmodel-compose`, `kotlinx-coroutines-core`).
- **androidMain / iosMain stay thin:** platform implementations (storage, permissions, biometrics) behind interfaces in `model/`, never inside the ViewModel.
- **iosApp/ is a shell:** hosts the shared UI; with native SwiftUI, drop `view/` from commonMain and bridge `StateFlow` (SKIE or KMP-NativeCoroutines).
- **commonTest is the payoff:** test ViewModels with `kotlinx-coroutines-test`, no emulator/simulator.
- **webMain cuts duplication:** shared jsMain + wasmJsMain browser code lives in `webMain`.
- **jvmMain ≠ commonMain:** keep `java.io.File`, reflection, blocking calls behind a `model/` interface — they break JS/Wasm/iOS.
- **Concurrency is not uniform:** Android/Desktop have multithreaded dispatchers; JS/Wasm are single-threaded — don't assume `Dispatchers.IO` in commonMain.
- **Persistence diverges fast:** Room covers Android/iOS/Desktop but not JS/Wasm — put storage behind a repository interface (e.g., browser storage on web).
- **Windowing lives outside ViewModel:** desktop resize/multi-window, Android rotation, browser URLs belong to the host — pass IDs/route params in.
- **JS vs Wasm:** `wasmJs` is the default for Compose Multiplatform web; `js` still earns its keep with npm-heavy JS interop.

## Source sets

| Source set | Owns | Keep out |
|---|---|---|
| `commonMain` | `model/`, `viewmodel/`, shared `view/` (Compose) | `java.io`, DOM globals, Android `Context` |
| `commonTest` | ViewModel and domain unit tests | Platform UI harnesses |
| `androidMain` | Activity host, Android storage/permissions | Business rules, StateFlow duplication |
| `iosMain` | Compose `UIViewController` bridge, Apple adapters | Screen state, network orchestration |
| `jvmMain` (Desktop) | `application { Window { ... } }`, file paths | Separate desktop ViewModels |
| `webMain` (shared JS + Wasm) | Shared browser adapters and web UI glue | JVM-only libraries |
| `wasmJsMain` | Wasm browser entrypoint (`ComposeViewport`) | Heavy JS interop if avoidable |
| `jsMain` | JS browser entrypoint, npm/DOM interop | Forked state logic |
