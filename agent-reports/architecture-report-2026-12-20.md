# Agent 01 — Architecture & Project Infrastructure Report (2026-12-20)

Supersedes `agent-reports/architecture-report.md` (2026-12-19) for everything in sections 3–5 below; that
report's Gradle/wrapper work stands. The consumable handoff is **`docs/CONTRACT_CHECKPOINT.md`** — this file
records what was audited and verified, and why each change was made.

Repo: `C:/Users/new/Documents/GitHub/doodleflow`. **Nothing committed, pushed or published.** Every change is
in the working tree.

## 1. Audit results

Structural verdict: the 14-module decomposition, its namespaces, and its dependency *directions* were already
correct and were kept. Three real defects were found and fixed; two working configurations were changed for a
stated technical reason.

| Finding | Evidence | Action |
|---|---|---|
| `:core:domain` used `implementation(project(":core:common"))`, so `DoodleFlowException` was invisible to every feature | features throw it from use cases; the type is not on their compile classpath | → `api(...)`. Independently found and fixed the same way by Agent 03, which corroborates it. |
| `PermissionEntryPoints` lived in `:app` (`com.doodleflow.permissions`) | no feature can depend on `:app`; the helpers were unreachable from the screens that need them | moved to `:core:common/permission`, extended with notification + accessibility checks; deleted the `:app` copy (referenced nowhere in the tree) |
| No cross-feature id-transfer contract existed | the five `<NAME>_ROUTE` constants were independent bare strings; `:app`'s `DoodleFlowNavHost` passed no arguments | `DoodleFlowRoutes` in `:core:common` is now the single source for routes, argument names and the editor pattern; the constants delegate to it, strings byte-identical |
| `:feature:overlay` depended on `:engine:drawing` | the overlay needs `GestureDispatcher` (`:core:domain`), not an engine implementation; the edge inverted the layering and would have made the service untestable without the engine | edge removed |
| `gradle.properties` heap of 2 GB with KSP + Compose + 14 modules | below the practical floor for this configuration on a 64-bit host | `-Xmx4096m -XX:MaxMetaspaceSize=1024m` |
| Nine modules had test source sets with no test framework declared | Agent 03 added four `feature/*/src/test` files without touching any `feature/*/build.gradle.kts`; those tests cannot be compiled by Gradle as committed | `kotlin-test`, `junit`, `kotlinx-coroutines-test`, `truth` added as catalog aliases to `:feature:{home,library,editor,settings}`, `:core:{model,domain,data,database}`, `:engine:drawing` |

Nothing else in the build files was touched: versions, plugins, SDK levels, `namespace`s and the existing
dependency graph were verified and left alone.

## 2. Canonical models and interfaces finalized

`core/model` — 31 files, all invariants enforced in constructors (no validation deferred to callers):

- Vocabularies exactly as briefed: `DrawingCategory` {COUPLES, FAMILY, CUTE_DOODLES, PORTRAITS, ROMANTIC,
  MINIMAL, SEASONAL}; `DrawingStyle` {SKETCH, LINE_ART, MONOCHROME, CARTOON}; `DrawingSpeed`
  {FAST, NATURAL, DETAILED}.
- Coordinate spaces are separate types: `DrawingPoint` (normalized 0..1, rejects NaN) vs `ScreenPoint` +
  `ScreenMetrics` + `CanvasBounds` (physical px, requires on-screen origin and positive area). A value cannot
  be passed from one space to the other by accident.
- Calibration: `BrushConfiguration` now models the **track** (`BrushTrack(start, end)`, min/max size index)
  with the bidirectional mapping `pointFor(sizeIndex)` / `sizeIndexFor(point)`; `ColorPaletteConfiguration`
  makes list index the positional contract with `locationFor(colorIndex)`; `OverlayCalibration.isValidFor(screen)`
  invalidates on any geometry change. No Instagram coordinate exists anywhere in `:core:model`.
- Pricing has one authority: `ProcessedDrawing.complexity` **removed**, `DrawingTemplate.paths` **removed**
  (loaded on demand via `DrawingRepository.loadTemplateDrawing`), costs only in `TokenPricing`. A processed
  drawing can no longer disagree with the project that produced it.
- Provenance and identity: new `ProjectSource` (Template | Image); `DrawingProject` carries `style` and the
  pricing `complexity`; new `TokenReservation` + `ReservationState` + `ReservationOutcome` + `DrawingFailure`
  + `GestureStroke` + the execution-tempo types.
- `DrawingProgress`: typed `failure: DrawingFailure?` plus `detail: String?` (kept so Agent 03's user-visible
  diagnostic path survives) and `State.CANCELLED`, with the `FAILED ⇔ failure != null` invariant.

`core/domain` — frozen interfaces: `TokenRepository` (12 members, two-phase lifecycle),
`DrawingExecutionEngine` (3-arg `startDrawing`, `cancelDrawing`, single-run guard),
`OverlayCalibrationManager`, `ImageProcessingEngine`, `DrawingRepository`, `CalibrationRepository`, and new
`access/` (`GestureDispatcher`, `AccessibilityStatus`, `DispatchOutcome`) and `execution/SpeedProfiles`
(canonical FAST/NATURAL/DETAILED numbers).

`core/common` — `DoodleFlowException`, `PermissionEntryPoints`, `DoodleFlowRoutes`.

## 3. Token lifecycle contract

Replaced `consumeTokens(amount, referenceId)` with reserve → commit / release. Decisions, with the reasoning,
in `docs/CONTRACT_CHECKPOINT.md` section 2 — notably: same-reference/different-amount is
`ReservationOutcome.Conflict` (never a top-up of the difference); `Replayed` permits a start only while
`PENDING`; double-start is prevented by the engine's single-run throw plus a UNIQUE index on `referenceId`,
not by UI state; `releasePendingReservations()` at application start is the process-death recovery sweep;
commit happens exactly once, on `State.COMPLETED`, before UI; and **no refund operation exists** — the
crash-between-last-gesture-and-commit window is an explicitly accepted trade-off (user keeps tokens and gets
the artwork), with auto-commit heuristics forbidden on both sides.

**Integration status:** Agent 04's `TokenRepositoryImpl` (untracked, written into this tree during my
session) overrides all 12 members with no drift, and neither `core/data` nor `core/database` references any
removed API. The contract is being consumed as intended, not re-invented.

## 4. Verification actually executed

| Command | Result |
|---|---|
| `python scripts/verify_module_dependencies.py` | **PASS** — 14 modules: includes exist and are included, module directories present, every project dependency allowed, no cycles, namespaces match paths, every `libs.*` reference resolves to a catalog entry |
| `bash scripts/verify_contracts.sh` | **PASS** — 45 contract sources compiled, 4 test sources compiled (kotlinc 2.0.21, `-jvm-target 17`, real `kotlinx-coroutines-core-jvm:1.9.0`, JDK Temurin 17.0.21) |
| JUnit 4.13.2 run of the contract tests | **PASS — `OK (25 tests)`** across `CalibrationContractTest`, `TokenContractTest`, `ExecutionContractTest`, `SpeedProfilesTest` |
| `./gradlew assembleDebug` (or any Gradle task) | **NOT RUN — impossible in this environment.** `dl.google.com` returns 404 for every artifact path (AGP, AndroidX), `services.gradle.org` is unreachable, and there is no Android SDK or `android.jar` installed. |

Read that last row as the bound on everything above. The framework jar used by `verify_contracts.sh` is a
compiler stand-in; it proves the contract declarations type-check and their invariants hold. It does **not**
prove that `:app`, the Compose modules, Hilt/KSP generation, Room schemas or OpenCV compile, and it is not a
substitute for a real Android build. Anyone reporting a build result should name the command they ran.

## 5. Blockers and compatibility concerns

1. **No real build is possible here.** First successful `./gradlew assembleDebug` on a machine with SDK 35 is
   the actual verification of the Gradle layer; version pins are compatibility knowledge, not resolved facts.
2. **`a06cb0c` is not source-compatible with the new contract.** Nine sites, all mechanical, itemized with
   file/line in `CONTRACT_CHECKPOINT.md` section 3. `CalibrationUseCases.kt` needs nothing.
3. **Shared tree, concurrent work.** Agent 03 restores use cases/ViewModels/tests and Agent 04 is actively
   writing `core/data` + `core/database`; both sets are untracked. A careless `git checkout`/`clean` by any
   agent destroys their work. No merge, reset, stash or clean was performed by me.
4. **Open owner decisions** (`CONTRACT_CHECKPOINT.md` section 6): Play's Accessibility-API policy and the
   target app's terms of service (product owner — blocks distribution, not implementation); the
   `editorScreen()` argument declaration (Dev 2 — blocks template→editor deep links); the persisted
   `ProcessedDrawing` blob format and `referenceId` column layout (Dev 4); the overlay window type and the
   measured per-device `GestureDescription` limits (Dev 5); the GhostUser reference URL, which returns 404.

## 6. Exact instructions per agent

**Agent 02 (UI).** Consume `:core:designsystem` and the feature `ui/`+`navigation/` packages. Register
`DoodleFlowRoutes.EDITOR_PATTERN` with two nullable `navArgument`s in `editorScreen()` and read them via
`SavedStateHandle` — this is the one open item gating deep links. Gate *execute* (not preview) on
calibration + `dispatcher.currentStatus() == CONNECTED` + `canDrawOverlays`; the readiness tiers are in
`INTEGRATION_GUIDE.md`. Do not add a UI-level double-start guard as the token-safety mechanism.

**Agent 03 (MVVM/domain).** Work from `CONTRACT_CHECKPOINT.md` sections 2, 3 and 4: the nine migration rows,
the reserve→start→observe→settle order in `INTEGRATION_GUIDE.md`, and the preflight placement. Three
`TokenRepository` fakes need updating (one in `core/domain/src/test`, two in feature ViewModel tests). Re-run
the ViewModel tests now that the feature modules have a test framework on the classpath. Relax
`ValidateEditorInputUseCase` if you want previews without calibration — permitted, nothing is charged or
dispatched there. Do not modify `:app`, `core/model`, the engines or the UI to invent a route.

**Agent 04 (data/database).** `TokenRepository` is frozen at 12 members and your impl already matches.
Requirements with teeth: the reserve write (balance debit + ledger row + reservation row) is one transaction;
UNIQUE index on `referenceId`; `available == sum(deltaAvailable)` at all times; `commit`/`release` idempotent
and returning the *resulting* state; expiry is a transition you own, driven by
`TokenPricing.RESERVATION_TTL_MILLIS`, not a scheduler in `:core:domain`. Open item: `ProcessedDrawing` blob
format and the `referenceId` column layout are yours to decide.

**Agent 05 (engines/platform).** `:engine:drawing` consumes `GestureDispatcher` and never an
`AccessibilityService` class; `:engine:image` stays pure (no screen, no dispatcher, no tokens). Implement the
canonical speeds from `SpeedProfiles` rather than local numbers — if a value is unhittable on real hardware,
file a change request instead of overriding it. For the accessibility service, follow
`ACCESSIBILITY_INTEGRATION.md`: manifest + `res/xml` in `:feature:overlay` (nothing in `:app`),
`android:canPerformGestures="true"`, `canRetrieveWindowContent="false"`, a `@Singleton` dispatcher that
serializes dispatch and splits oversized strokes while preserving continuity, and no hidden APIs, reflection,
root, `INJECT_EVENTS`, shell input, or detection evasion.

## 7. Files this session

Created: `docs/CONTRACT_CHECKPOINT.md`, `docs/ACCESSIBILITY_INTEGRATION.md`, `scripts/verify_contracts.sh`,
`core/model/src/test/...{Calibration,Token,Execution}ContractTest.kt`,
`core/domain/src/test/.../SpeedProfilesTest.kt`, `core/common/.../navigation/DoodleFlowRoutes.kt`,
`core/common/.../permission/PermissionEntryPoints.kt`, `core/domain/.../access/` (3 files),
`core/domain/.../execution/SpeedProfiles.kt`, and 11 new `core/model` types (`DrawingStyle`, `DrawingSpeed`,
`TokenReservation`, `ReservationOutcome`, `DrawingFailure`, `ProjectSource`, `GestureStroke`, `StrokeEasing`,
`StrokeOrder`, `StrokeTiming`, `DrawingExecutionConfiguration`).

Modified: 19 `core/model` files, 7 `core/domain` sources, `core/common` (relocated permission helpers),
5 `feature/*/navigation/*Navigation.kt`, 10 `build.gradle.kts` files, `gradle/libs.versions.toml`,
`gradle.properties`, `scripts/verify_module_dependencies.py`, `scripts/build_contract_appendix.py`,
`docs/ARCHITECTURE_CONTRACT.md` (1504 lines, regenerated), `docs/MODULE_OWNERSHIP.md`,
`docs/INTEGRATION_GUIDE.md`, `docs/.contract_head.md`.

Deleted: `app/src/main/kotlin/com/doodleflow/permissions/PermissionEntryPoints.kt` (relocated to
`:core:common`; unreferenced everywhere in the tree). No implementation file belonging to another agent was
deleted, moved or overwritten.
