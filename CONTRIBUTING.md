# Contributing to apagar-org

Quick guide to the branch/PR flow and the **local checks to run before opening a PR**, so CI
runs (and your review) aren't wasted on an avoidable failure.

## Branching & PR rules

- Always work on a feature/fix branch (`feat/*`, `fix/*`). **Never push directly to `master`.**
- For architectural or multi-step work, write a plan first: `docs/plans/<feature>-plan.md`.
- Open PRs with `.github/pull_request_template.md` and fill in the **Validation Evidence** section
  with the exact commands you ran and their results.

## Pre-PR checklist (run these, in order)

```bash
# 1. Shared module builds and unit tests pass (required)
./gradlew :shared:assemble :shared:jvmTest

# 2. Quality gate: lint must pass (fails only on findings not in the baseline)
./gradlew :shared:detekt

# 3. Touched a UI or target? Validate that target too
./gradlew :androidApp:assembleDebug
./gradlew :composeApp:wasmJsBrowserDistribution

# 4. Touched workflows/config? Sanity-check the YAML/JSON parses
python3 -c "import yaml,glob; [yaml.safe_load(open(f)) for f in glob.glob('.github/workflows/*.yml')+['.github/actions/evaluate/action.yml','.github/dependabot.yml']]"
python3 -c "import json; json.load(open('docs/ruleset.json'))"
```

Modified Kotlin domain logic? Make sure tests cover it under `shared/src/commonTest/` and keep the
domain layer pure (no Android/Ktor/Compose/JVM-only imports under `domain/`).

## Required checks (CI must be green before merge)

| Check | Workflow |
|---|---|
| `build` | `ci.yml` |
| `build-and-test-wasm` | `deploy-vercel.yml` |
| `quality-gate / quality-gate` | `ci.yml` → `quality-gate.yml` |

The quality gate runs detekt with the recorded baseline: **existing findings are known and
suppressed; any new finding fails the check.** Never edit `config/detekt/detekt-baseline.xml` to
silence a real issue — fix the code. Baseline regeneration (`./gradlew :shared:detektBaseline`) is
only for deliberate cleanup PRs where the baseline gets *smaller*.

## Things that are not allowed in a PR

- Secrets, keystores, `local.properties`, `signing.properties`, `*.scp` files.
- Android-only (`android.*`) or JVM-only APIs in `shared/src/commonMain/` (use `expect`/`actual`).
- Growth of the detekt baseline without an explicit cleanup rationale in the PR description.