# AGP 9 Migration Plan

Status: **not started** — tracked here because the upgrade cannot land as an automated version bump.

## Why Dependabot cannot do this

Dependabot opens PR #23 (`dependabot/gradle/agp-9.5.3`), a one-line bump of `agp` in
`gradle/libs.versions.toml` from `8.10.1` to `9.5.3`. That PR fails to build:

```
* What went wrong:
An exception occurred applying plugin request [id: 'com.android.application', version: '9.5.3']
> Failed to apply plugin 'com.android.internal.version-check'.
   > Minimum supported Gradle version is 9.6.0. Current version is 8.14.2.
```

AGP 9.5.3 hard-fails below Gradle 9.6.0, so the bump is not reviewable in isolation. The
`ignore` rule in `.github/dependabot.yml` keeps Dependabot from re-raising it (and burning CI on
a permanently red PR) while this plan tracks the real work.

## Dependabot PR digest

As of 2026-12-15 the open Dependabot PRs are all gated by this same chain:

| PR | Bump | Required checks | Why it cannot land yet |
|---|---|---|---|
| #44 | `gradle-wrapper` 8.14.2 → 9.9.4 | ✅ all green | **Merged** — the Gradle link of the chain is already on `master`. |
| #47 | AGP 8.10.1-compatible subset | ✅ all green | **Merged** — `kotlinx-coroutines 1.11.0`, `kotlinx-serialization-json 1.11.0`, `compose-rules-detekt 0.7.0`. |
| #48 | 22 Dependabot `ignore` rules | ✅ all green | **Merged** — keeps Dependabot from re-raising the gated updates. |
| #51 | corrected Compose `ignore` floors | ⏳ running | Corrects the #48 floors, which were one release too high (see below). |
| #45 | `compose-bom` 2025.05.00 → 2026.12.00 | ❌ `build` | **Closed.** Resolves Material3 1.5.0, which requires **AGP >= 9.1 and compileSdk >= 37**. |
| #42 | `gradle-minor-patch` group (18 updates) | ❌ `build`, `build-and-test-wasm`, `analyze` | **Closed.** Pulls Compose 1.13.0 / navigation 2.10.0 / core-ktx 1.19.0 (AGP >= 9.1), plus the CMP 1.13 Wasm and `composeResources` breaks below. Archived as tag `archive/dependabot-ignore-agp9`. |
| #50 | `gradle-minor-patch` group (13 updates) | ❌ `build`, `build-and-test-wasm`, `analyze` | **Closed.** Bumps CMP to 1.12.2, which pulls Jetpack Compose 1.12.1 → `minCompileSdk 37` / `minAgp 9.1.0`. Fails at `:androidApp:checkDebugAarMetadata` with 25 issues. Archived as tag `archive/dependabot-gradle-minor-patch-cmp-1-12`. |
| #23 | `agp` 8.10.1 → 9.5.3 | ❌ all | **Closed.** Requires Gradle >= 9.6.0 — now satisfied by the merged Gradle 9.9.4 wrapper, but AGP 9.5.3 itself still needs the Kotlin/compileSdk links below. Archived as tag `archive/agp9-migration-wip`. |

The upstream Compose and AndroidX artifacts (Compose 1.13, Material3 1.5, navigation 2.10,
core-ktx 1.19, lifecycle 2.11) all now declare `androidGradlePluginVersion >= 9.1`, so
**AGP 9 is a prerequisite for the routine Compose/AndroidX bumps, not just for the AGP bump
itself.**

### The `ignore` floors must be the last *compatible* version

An `ignore` floor that is set one release too high lets the gated version through. The floors
merged in #48 had this bug for two artifacts, which is how PR #50 got raised:

| Dependency | Floor in #48 | Correct floor | First gated release |
|---|---|---|---|
| `org.jetbrains.compose` | `>= 1.13.0` | **`>= 1.12.0`** | CMP `1.12.0` → Jetpack Compose `1.12.0` (`minCompileSdk 37`, `minAgp 9.1.0`) |
| `androidx.compose:compose-bom` | `>= 2026.01.00` | **`>= 2026.08.00`** | BOM `2026.08.00` → Jetpack Compose `1.12.0` |

The boundary is Jetpack Compose `1.12.0`: its AAR metadata declares
`minAndroidGradlePluginVersion=9.1.0` and `minCompileSdk=37`, while `1.11.0` declares
`minCompileSdk 35` / `minAgp 8.6.0` and is safe. PR #51 corrects the floors.

### Why "ignore the AGP bump" also blocks the other bumps

Keeping AGP on 8.10.1 is a valid decision, but it has a cost that is easy to miss: the *routine*
Compose/AndroidX bumps are gated by the same AGP floor, so they cannot land either. Concretely,
`:androidApp:checkDebugAarMetadata` fails with 34 issues on PR #42:

```
Dependency 'androidx.navigation:navigation-compose-android:2.10.0' requires Android Gradle plugin 9.1.0 or higher.
This build currently uses Android Gradle plugin 8.10.1.
Dependency 'androidx.compose.foundation:foundation-android:1.13.0' requires libraries and applications that
depend on it to compile against version 37 or later of the Android APIs.
:androidApp is currently compiled against android-35.
```

The artifacts declaring `androidGradlePluginVersion >= 9.1` are exactly the ones listed in the
`ignore` block of `.github/dependabot.yml`: Compose Multiplatform 1.13, compose-bom 2026.x,
navigation 2.10, lifecycle 2.11, core-ktx 1.19, activity 1.13, datastore 1.3, and Kotlin 2.5.
Those rules keep Dependabot from re-raising permanently-red PRs while leaving every bump that
*is* compatible with AGP 8.10.1 enabled.

### A separate, non-AGP ceiling: the Kotlin compiler version

Independently of AGP, the **Kotlin compiler version bounds which library versions are usable.**
A library published by a newer Kotlin compiler carries metadata/ABI the current compiler cannot
read:

| Library | Publishes with | Requires stdlib | Usable on Kotlin 2.3.21 |
|---|---|---|---|
| `kotlinx-serialization-json` 1.11.0 | Kotlin 2.3.x | 2.3.20 | ✅ |
| `kotlinx-serialization-json` 1.12.0 / 1.13.0 | Kotlin 2.4.10 | 2.4.10 | ❌ |
| `kotlinx-coroutines-core` 1.11.0 | Kotlin 2.2.x | 2.2.20 | ✅ |
| `koin-core` 4.2.2 | Kotlin 2.3.x | 2.3.20 | ✅ |
| `compose-rules-detekt` 0.7.0 | Kotlin 2.4.x | 2.4.0 | ❌ |

`kotlinx-serialization-json` 1.13.0 fails both non-JVM targets, with different errors:

```
# Wasm — :shared:compileKotlinWasmJs
Cannot access class 'kotlin.Unit'. Check your module classpath for missing or conflicting dependencies.
Missing stdlib class.

# iOS — :shared:compileKotlinIosArm64
KLIB resolver: Skipping '.../kotlinx-serialization-json-iosarm64-1.13.0.klib' having incompatible ABI
version '2.4.0'. The library was produced by '2.4.10' compiler.
The current Kotlin compiler can consume libraries having ABI version <= '2.3.0'.
```

This is why PR #47 pins `kotlinx-serialization-json` to **1.11.0** rather than 1.13.0.


## The dependency chain

AGP 9 is a coordinated toolchain migration, not a version string:

```
AGP 9.5.3
  → Gradle >= 9.6.0          (gradle/wrapper/gradle-wrapper.properties)
  → Kotlin 2.5.x             (hard floor for AGP 9 / Gradle 9.6)
  → Compose Multiplatform 1.13.x
  → compileSdk / targetSdk >= 37   (CMP 1.13 pulls Jetpack Compose 1.13)
  → :shared uses the Android-KMP library plugin instead of androidTarget + AGP application
```

Each link is required by the one before it; none can be skipped independently.

## Current baseline on `master`

| Item | Current value | Target |
|---|---|---|
| `agp` | `8.10.1` | `9.5.3` |
| Gradle wrapper | `9.9.4` (merged via #44) | `9.6.0`+ — **satisfied** |
| `kotlin` | `2.3.21` | `2.5.0` |
| `composeMultiplatform` | `1.8.0` | `1.13.0` |
| `compileSdk` / `targetSdk` | `35` | `37` |

## Known knock-on effects

1. **`compileSdk` 37** — the SDK 37 platform must be installed in CI and on developer machines.
   Until then the build cannot resolve the platform.
2. **`ktor-client-okhttp` stays on CIO** — `shared/build.gradle.kts` documents that
   `ktor-client-okhttp:3.6.2` pulls `okhttp-android:5.5.1`, which requires `compileSdk 37+`,
   unsupported by AGP 8.10.1. This constraint lifts as part of this migration.
3. **`iosX64` target** — Compose Multiplatform 1.13 no longer publishes `iosX64` artifacts, so
   the `iosX64()` entry in `shared/build.gradle.kts` must be dropped. This is a **CMP 1.13**
   requirement, not an AGP 9 one. `iosArm64` (devices) and `iosSimulatorArm64` (Apple Silicon
   simulator) still cover the supported Apple platforms.
4. **Nested `composeResources/drawable/logos/`** — CMP 1.13 rejects subdirectories under
   `composeResources/drawable/`. Evidence from PR #42:
   `Execution failed for task ':shared:generateResourceAccessorsForCommonMain' > java.io.FileNotFoundException: .../composeResources/drawable/logos (Is a directory)`.
   The current folder is **unreferenced dead assets** (nothing in `*.kt`, `*.xml`, `*.kts`, or
   `*.swift` matches `logos/`, `avocado`, or `hot_pepper`; its own README just records an
   emoji-to-PNG conversion source). The correct fix is to delete it, not to relocate it.
5. **Wasm test target needs an executable** — CMP 1.13 fails
   `:shared:checkComposeUiTestConfigurationForWasmJs` from PR #42:
   `Compose UI tests for the 'wasmJs' target are not bundled with webpack: no executable binary is
   declared ... Add binaries.executable() to the 'wasmJs' target (CMP-4906)`. The `wasmJs { }`
   block in `shared/build.gradle.kts` must declare an executable binary.

## Scope

Build configuration and toolchain only. No `commonMain` domain or presentation code changes —
the KMP business logic is unaffected by the migration.

## Exit criteria

- `./gradlew :shared:assemble :shared:jvmTest` green.
- `./gradlew :androidApp:assembleDebug` green.
- `./gradlew :composeApp:wasmJsBrowserDistribution` green.
- `:shared:compileKotlinIosSimulatorArm64` green on macOS CI.
- The `ignore` rule in `.github/dependabot.yml` is removed once AGP 9 is on `master`.
