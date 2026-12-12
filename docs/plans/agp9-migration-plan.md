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
| Gradle wrapper | `8.14.2` | `9.6.0` |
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
   `composeResources/drawable/`. The current folder is **unreferenced dead assets** (nothing in
   `*.kt`, `*.xml`, `*.kts`, or `*.swift` matches `logos/`, `avocado`, or `hot_pepper`; its own
   README just records an emoji-to-PNG conversion source). The correct fix is to delete it, not
   to relocate it.

## Scope

Build configuration and toolchain only. No `commonMain` domain or presentation code changes —
the KMP business logic is unaffected by the migration.

## Exit criteria

- `./gradlew :shared:assemble :shared:jvmTest` green.
- `./gradlew :androidApp:assembleDebug` green.
- `./gradlew :composeApp:wasmJsBrowserDistribution` green.
- `:shared:compileKotlinIosSimulatorArm64` green on macOS CI.
- The `ignore` rule in `.github/dependabot.yml` is removed once AGP 9 is on `master`.
