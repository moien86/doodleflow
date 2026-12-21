# Contract Checkpoint — 2026-12-20 (FINAL)

**Status: finalized.** The artifacts below are the contract Agents 02–05 implement against. Agent 03 and
Agent 04 should not invent parallel interfaces, and should not wait for further clarification on the
items marked *decided*. Anything still open is listed in section 6 and is owned by the named party.

This checkpoint is authoritative only together with `ARCHITECTURE_CONTRACT.md` (section 14 embeds the
actual declarations, generated from source).

## 1. Exact artifacts to consume

| Artifact | Path | State |
|---|---|---|
| Token lifecycle interface | `core/domain/src/main/kotlin/com/doodleflow/core/domain/repository/TokenRepository.kt` | frozen |
| Canonical model package | `core/model/src/main/kotlin/com/doodleflow/core/model/` (31 files) | frozen |
| Hold + ledger + outcome models | `core/model/.../TokenReservation.kt`, `TokenTransaction.kt`, `TokenBalance.kt`, `ReservationOutcome.kt`, `ReservationState` (in `TokenReservation.kt`) | frozen |
| Execution interface | `core/domain/.../engine/DrawingExecutionEngine.kt` | frozen |
| Calibration interface | `core/domain/.../engine/OverlayCalibrationManager.kt`, `core/domain/.../repository/CalibrationRepository.kt` | frozen |
| Persistence interface | `core/domain/.../repository/DrawingRepository.kt` | frozen |
| Processing interface | `core/domain/.../engine/ImageProcessingEngine.kt` | frozen |
| Gesture dispatch abstraction | `core/domain/.../access/GestureDispatcher.kt`, `AccessibilityStatus.kt`, `DispatchOutcome.kt` | frozen |
| Canonical speed table | `core/domain/.../execution/SpeedProfiles.kt` | frozen |
| Pricing authority | `core/domain/.../pricing/TokenPricing.kt` | frozen |
| Shared errors | `core/common/.../DoodleFlowException.kt` | frozen |
| Permission helpers | `core/common/.../permission/PermissionEntryPoints.kt` | frozen |
| Route + arg names | `core/common/.../navigation/DoodleFlowRoutes.kt` | frozen |
| Accessibility integration | `docs/ACCESSIBILITY_INTEGRATION.md` | new |
| Executable invariant tests | `core/model/src/test/kotlin/com/doodleflow/core/model/{CalibrationContractTest,TokenContractTest,ExecutionContractTest}.kt`, `core/domain/src/test/kotlin/com/doodleflow/core/domain/execution/SpeedProfilesTest.kt` | new, 25 passing |
| Offline contract check | `scripts/verify_contracts.sh` | new |
| Structural check | `scripts/verify_module_dependencies.py` | updated, passing |

## 2. Token contract — direct answers

**Idempotent replay with the same reference and a conflicting amount.** `ReservationOutcome.Conflict(existing,
requested)`. No tokens move, the hold is not resized, the difference is never charged, and the caller must
not start the run. `Replayed` is reserved for the same reference *and* the same amount.

**Does a replay permit engine start?** Only if the replayed reservation is still `PENDING`. PENDING means
this caller holds a live entitlement for a run that has not completed — starting is correct, and that is
what makes a retry after `startDrawing` threw safe. `COMMITTED` means the reference already drew and paid,
so starting again would draw for free: refuse and demand a new reference. `RELEASED`/`EXPIRED` likewise.

**How double-start is prevented.** Two independent guards, and neither is the caller's job:
1. `DrawingExecutionEngine` hosts at most one run. `startDrawing` while RUNNING or PAUSED throws
   `DoodleFlowException.DrawingExecution`.
2. The reservation is UNIQUE on `referenceId`, so a second `reserveTokens` for a live reference cannot
   create a second charge.
Dev 3 must not add a third, UI-level "is the button already disabled" guard as the mechanism.

**Durable execution reference / run identity.** `referenceId` is the durable execution reference: generated
once per attempt, persisted with the project **before** the reservation, reused for the attempt's whole
life. Not a fresh random uuid made after reserving, and not the bare project id (a project legitimately
draws more than once). `"<projectId>#<attempt>"` or a persisted run-row id both satisfy it. Dev 3 owns
generating it; Dev 4 owns storing it so it survives process death.

**Recovery after process interruption.** Once at process startup, the coordinator completes
`TokenRepository.releasePendingReservations()` behind a barrier before any run can start. Every `PENDING`
hold then belongs to the dead process; returning it is a release, not a refund. Never repeat this broad
sweep before each reserve, during live execution, or on Activity/ViewModel recreation: it also releases
other live holds. Before each reserve, call only `expireStaleReservations(now)`, the time-bounded sweep
for stale holds. Ownership is split: *rule* = `TokenPricing.RESERVATION_TTL_MILLIS` (Architect),
*storage and transition* = Dev 4, *invocation and startup barrier* = Dev 3.

**Commit point.** Exactly one: the instant the engine emits `DrawingProgress.State.COMPLETED`. Commit before
touching UI, so a UI crash cannot strand the hold. Never commit on `STOPPED`, even at 99%.

**Safely releasable outcomes.** `STOPPED`, `CANCELLED`, `FAILED` (any `DrawingFailure`), a `startDrawing`
that threw, a hung run past TTL, and any hold found at app start. `commitReservation` and
`releaseReservation` are both idempotent and return a Boolean that tells the caller what the state became.

**Ambiguous settlement.** The unavoidable window is "last gesture landed, process died before commit".
The next launch releases the hold: the user keeps their tokens **and** got the artwork. This is the accepted
trade-off, chosen because the alternative charges for a canvas whose state we cannot know. Dev 4 must not
add an auto-commit heuristic; Dev 3 must not add a "probably finished" flag. No refund operation exists at
all — a `COMMITTED` hold is terminal.

### 2.1 Pre-reservation attempt storage — option 1 selected; signatures pending ratification

Architect selects Dev 4's dedicated `run_attempts` store, with no `DrawingProject` field change.
**The following signatures are proposed for Dev 3 ratification, not yet declared or frozen in
`DrawingRepository`. Dev 4 must wait for that agreement before implementing a schema or migration.**

```kotlin
suspend fun persistExecutionAttempt(
    projectId: String,
    referenceId: String,
    createdAtMillis: Long,
): Boolean

suspend fun activeExecutionAttempt(projectId: String): String?

suspend fun finishExecutionAttempt(projectId: String, referenceId: String): Boolean
```

- `persistExecutionAttempt` atomically records the intended reference before `reserveTokens`. It returns
  true for a new active attempt or a replay of the same active project/reference pair, retaining the
  original creation time. It returns false without changing rows if the project is unknown, another
  reference is active for that project, or the reference belongs to another project or a closed attempt.
  False permits no reservation or engine start. Unexpected storage failures propagate.
- References are globally unique, project associations immutable, and at most one attempt is active per
  project. A successful persistence call establishes identity only, not permission to start a run.
- `activeExecutionAttempt` returns the sole active reference, or null. Recovery may find an intended
  attempt with no reservation: the process may have died before reserving. Never infer token movement or
  resume a run from the attempt row alone.
- `finishExecutionAttempt` atomically marks only the matching project/reference pair inactive. It returns
  true if inactive afterwards (including replay), false for an unknown or mismatched pair. Retain closed
  identities so they cannot be resurrected; a new draw needs a new reference.
- Closing an attempt never commits or releases tokens. Dev 3 closes their own attempt after settlement or
  explicit abandonment; a concurrent duplicate-start rejection is not authority to close or release a
  different in-flight invocation. At startup, interrupted attempts may be closed only after the no-runs
  recovery barrier. On settlement/storage failure, preserve the identity for reconciliation.
- Dev 4 owns the table, its active/closed marker and an additive forward migration from the actual current
  schema. The marker is required for the active query; no outcome history, preferences snapshot or
  `listAttempts` API is requested. Dev 3 owns invocation and lifecycle coordination.

## 3. Compatibility with the code on `origin/main` (a06cb0c)

Verified by reading that commit; no file of yours has been touched, moved or overwritten. These are the
breakages Agent 03 will hit when the use cases and ViewModels are restored into the new contracts. All are
mechanical; none require a design change on your side.

| Your file (at a06cb0c) | Line | Old dependency | Required change |
|---|---|---|---|
| `core/domain/.../usecase/tokens/TokenUseCases.kt` | 37–41 | `ConsumeTokensUseCase` → `repository.consumeTokens` | Replace with `ReserveTokensUseCase` returning `ReservationOutcome`; add `CommitReservationUseCase`, `ReleaseReservationUseCase`, `AbandonInterruptedReservationsUseCase`. |
| `core/domain/.../usecase/execution/DrawingExecutionUseCases.kt` | 76–127 | charge-then-start policy and its comment block | Rewrite as reserve → `startDrawing(drawing, configuration, execution)` → observe → commit on COMPLETED / release otherwise. The comment's known defect ("`startDrawing` throws after charging, no refund API") is exactly what this fixes. |
| `core/domain/.../usecase/execution/DrawingExecutionUseCases.kt` | — | `DrawingProgress.State.isTerminal()` | Add `CANCELLED`; the `when` becomes non-exhaustive otherwise (compile error). |
| `core/domain/.../usecase/editor/EditorUseCases.kt` | 109 | `ProcessedDrawing(paths, aspectRatio, complexity)` and `template.paths` | Use `repository.loadTemplateDrawing(templateId)` and build `ProcessedDrawing(paths, TEMPLATE_ASPECT_RATIO)`. |
| `core/domain/.../usecase/projects/ProjectUseCases.kt` | `CreateProjectUseCase`, `SaveDrawingResultUseCase` | `DrawingProject(templateId=, drawing=)` | Construct with `source = ProjectSource.Template(id)` or `.Image(uri)`, plus `style` and `complexity`; persist strokes via `repository.saveDrawing(projectId, drawing)`. Your `EditorSource` sealed type already has the right shape — map `EditorSource.Image → ProjectSource.Image`, `EditorSource.Template → ProjectSource.Template`. |
| `core/domain/src/test/.../Fakes.kt` | 44–49, 72, 96, 102 | `FakeTokenRepository.consumeTokens`, 2-arg `startDrawing`, `ProcessedDrawing(complexity=)`, `DrawingCategory.ANIMALS`, `sampleTemplate` | Update the fakes; `sampleTemplate` needs `style`, `thumbnailUri`, no `paths`, and a category from the new seven. |
| `feature/*/src/test/.../HomeViewModelTest.kt`, `EditorViewModelTest.kt` | 49–52, 77–82, 110–121, 183, 277 | same APIs duplicated in the private fakes | Same edits. Two more `TokenRepository` fakes exist, so three fakes total must be updated. |
| `feature/editor/.../EditorViewModel.kt` | 412–413 | `progress.failureReason` | `progress.detail ?: progress.failure?.name`. `detail` keeps your user-visible string; `failure` is the typed cause. |
| `feature/editor/.../EditorViewModel.kt` | 148–149, 331 | `estimateTokenCost(complexity)` | Unchanged — still `TokenPricing.costFor`. Read it from the project, not the preview drawing. |

**No breakage** in `CalibrationUseCases.kt` — `GetCalibrationUseCase`, `SaveCalibrationUseCase` and
`ValidateCalibrationUseCase` compile against the new interfaces as written.

**Two build problems found in a06cb0c, now fixed on my side:**
1. `core/domain/build.gradle.kts` in that commit declares `testImplementation(kotlin("test"))`, but that
   file will not be restored over mine. Mine now carries the equivalent `testImplementation(libs.kotlin.test)`
   plus junit, coroutines-test and truth — your four domain test files compile unchanged.
2. That commit adds four `feature/*/src/test/...` ViewModel test files but **does not modify any
   `feature/*/build.gradle.kts`**, so no test framework was on those modules' test classpath. Those tests
   could not have been compiled by Gradle at that commit; the "standalone pass" reports are consistent with
   a hand-rolled compile. I have added `kotlin-test`, `junit`, `kotlinx-coroutines-test` and `truth` as
   `testImplementation` to `:feature:home`, `:feature:library`, `:feature:editor`, `:feature:settings`.
   Please re-run your ViewModel tests against that.

## 4. Your other questions

**Project / template id transfer, and `:app` routing.** There was **no** id-transfer contract before this
checkpoint: the five `<NAME>_ROUTE` constants were bare strings and `:app`'s `DoodleFlowNavHost` passed no
arguments. `DoodleFlowRoutes` in `:core:common` now fixes it, because features cannot import each other.
- `DoodleFlowRoutes.ARG_TEMPLATE_ID` / `ARG_PROJECT_ID` are the frozen argument names.
- `DoodleFlowRoutes.EDITOR_PATTERN` is what `NavGraphBuilder.editorScreen()` must register; both arguments
  are optional so the bare `editor` route still matches.
- `DoodleFlowRoutes.editor(templateId, projectId)` builds the destination for callers in `:feature:library`
  and `:feature:home`. The pattern uses `&` between arguments; the builder uses `?` for the first supplied
  argument and `&` for the next. A2 demonstrated failures with the previous repeated-`?` pattern in the
  actual Navigation 2.8.4 matcher. A2 reports a fresh corrected-source retest: **PASS 10/10**, covering
  bare, template-only, project-only and both IDs with plain, reserved-character and UTF-8 values, all
  round-tripping through `NavDeepLink.getMatchingArguments`. This is framework-backed matcher evidence,
  not a native Android build, emulator/device test or exercised Compose UI. A2 also verified the app
  callback wiring against the implemented signatures; native validation remains unverified.
- `<NAME>_ROUTE` constants now resolve from `DoodleFlowRoutes`; the strings are byte-identical, so your
  imports keep working.
- **Implemented by A2/A1:** `editorScreen()` registers `EDITOR_PATTERN` with both frozen nullable
  `StringType` arguments and null defaults. A1 wired all five app navigation callbacks, plus Editor/Overlay
  back callbacks, with single-top navigation and saved-state restoration for top-level destinations.
- **Open, Dev 3:** initialize `EditorViewModel` from `SavedStateHandle` using the frozen names, choosing
  `LoadProject` for a project argument or otherwise `SelectTemplate` for a template argument, once per
  ViewModel/route initialization. A2 currently forwards those existing events at the screen boundary;
  remove `EditorScreen`'s route-event `LaunchedEffect` when ViewModel-owned initialization is implemented.
  Argument matching is tested; process restoration and native navigation behavior remain unverified.

**Template / processing / style / complexity semantics.** `DrawingTemplate.style` is how the artwork was
authored and is a template property; `ProcessingConfiguration.style` is how a *photo* should be rendered.
For a template-derived project, `ProjectSource.Template` wins and the style is copied to the project —
the image pipeline is not run. `complexity` means "how many strokes" in `ProcessingConfiguration` (a
processing input) and "what it costs" in `DrawingProject` (the pricing key). They must be equal at creation
time and only the project's value is ever consulted for charging.

**Project configuration persistence — decided with Dev 4.** Option (b): the per-project configuration
is `DrawingProject.style` plus `DrawingProject.complexity`. Persist the existing project metadata and the
processed-drawing blob reference; do not add a nullable `DrawingConfiguration` field or a migration for it.
`DrawingConfiguration` contains calibrated screen geometry, not project-owned processing settings.
Persist the single active `OverlayCalibration` separately through `CalibrationRepository`; after restart,
`OverlayCalibrationManager.getValidCalibration()` must revalidate the screen metrics and bounds before
building a fresh execution configuration. A saved project never makes stale calibration usable and does
not authorize automatic run resumption. No project-model or repository-interface change is required.

**Preprocessing and preview before permissions/calibration.** Split readiness deliberately:
- **No overlay permission, no accessibility service, no calibration needed** to: list the library, pick an
  image, run `ImageProcessingEngine.processImage`, show a preview, and compute
  `TokenPricing.costFor(complexity)`. `:engine:image` is pure — no screen, no `GestureDispatcher`.
- **Calibration required** to: build a `DrawingConfiguration`, and therefore to *execute*. Your existing
  `ValidateEditorInputUseCase` gating a preview on a configuration is stricter than the contract needs;
  you may relax it to let preview run without calibration, since nothing is charged or dispatched there.
- **Both permissions required** at execution preflight only:
  `validateCalibration()` → `dispatcher.currentStatus() == CONNECTED` → `canDrawOverlays` → then reserve,
  then start. Full readiness checks must stay in the preflight, immediately before the reservation, so a
  permission revoked during preview cannot cause a charge for a run that then cannot dispatch.

**Stop / cancel / progress semantics.** In `ARCHITECTURE_CONTRACT.md` section 6: `stopDrawing` finishes the
in-flight stroke and ends `STOPPED` keeping partial output; `cancelDrawing` aborts at the next opportunity,
ends `CANCELLED`, discards partial output and leaves the target canvas dirty. Both are idempotent no-ops
outside their states. Progress is `DrawingProgress(completedPaths, totalPaths, state, failure?, detail?)`
with StateFlow semantics and an initial `DrawingProgress.IDLE`.

**Calibration and readiness abstractions available now.** `OverlayCalibrationManager` (`getCalibration`,
`saveCalibration`, `clearCalibration`, `validateCalibration`, `getValidCalibration`),
`CalibrationRepository` (same, plus `observeCalibration`), `GestureDispatcher` (`observeStatus`,
`currentStatus`, `isReady`, `dispatch`, `cancelActiveStroke`), `PermissionEntryPoints`,
`OverlayCalibration.isValidFor` / `liesWithinScreen`.

## 5. Verification actually executed for this checkpoint

The compilation and JUnit entries are the initial checkpoint run, before later peer-source changes.
They are not a fresh verification of the current shared tree; no Android build is claimed.

| Command | Result |
|---|---|
| `python scripts/verify_module_dependencies.py` | **PASS** — 14 modules; includes, directories, dependency directions, namespaces, version-catalog references, acyclicity |
| `bash scripts/verify_contracts.sh` (kotlinc 2.0.21, `-jvm-target 17`, real `kotlinx-coroutines-core-jvm:1.9.0`, `JAVA_HOME`=Temurin 17.0.21) | **PASS** — 45 contract sources compiled, 4 test sources compiled |
| JUnit 4.13.2 run of the contract tests | **PASS — OK (25 tests)** |
| Initial checkpoint `./gradlew assembleDebug` | **NOT RUN at that checkpoint** — dependency access and Android SDK were unavailable then. Later attempts below supersede that environment diagnosis; the framework jar remains a compiler stand-in, not proof of an Android build. |

### 5.1 Later integration verification — provenance and limits

- **A1, fresh:** 14-module structural verifier passes; scoped whitespace checks pass. App callbacks and
  the shared query-separator correction are implemented. These checks do not exercise Android navigation.
- **A2, reported fresh:** actual Navigation 2.8.4 matcher passes all 10 corrected-source cases; permanent
  `EditorRouteContractTest` passes **OK (6 tests)** using standalone Kotlin/JUnit. A1 inspected the test
  source, including single-ID, combined, reserved-character and UTF-8 cases.
- **A2, reported fresh:** standalone Kotlin 2.0.21 with matching Compose compiler plugin compiles the
  current design-system, feature UI/navigation and core/ViewModel sources, exit 0. A1 inspected the final
  compilation log; it contains only three deprecated `LocalLifecycleOwner` warnings. This is not Gradle,
  APK assembly, Hilt/KSP generation or native runtime evidence.
- **A2, native attempt failed:** with Temurin 17, the local SDK, offline Gradle and the existing mirror
  init, requested `:core:designsystem:assembleDebug` and four feature `testDebugUnitTest` tasks. Failure
  during dependency determination for `:core:designsystem:extractDebugAnnotations`: **Build Tools 34.0.0
  missing** (35.0.0 present). None of the requested native compile/test tasks ran. No adb/emulator/AVD
  was found in the checked locations; no picker, permission-resume, visual, device or gesture test claimed.
- **A1/A4, earlier native attempts failed:** the default 32-bit Java 8 runtime rejects the configured
  4 GB heap; A4's heap-overridden offline attempt also fails AGP resolution. A4's four test suites remain
  unexecuted. These are attempt-specific results, not proof that JDK 17 or an SDK can never be available.

A2's Home/Library/Editor/Settings/Overlay-entry UI handoff is implemented; the execution action remains
unavailable. Interactive calibration capture, floating windows/services and gestures are not part of
that UI handoff. Native behavior and Hilt/data/platform integration remain unverified.

## 6. Still open — named owner decisions, not ambiguities in the contract

1. **Product/legal, unowned:** Play's Accessibility API policy for non-accessibility gesture automation,
   and the target application's terms of service. `ACCESSIBILITY_INTEGRATION.md` section 7. Blocks
   distribution, not implementation.
2. **Dev 3:** ViewModel-owned `SavedStateHandle` initialization and removal of A2's temporary screen-boundary
   route forwarding (section 4). A2's argument declarations and A1's app wiring are implemented and the
   matcher passes; durable restoration and native behavior are still unverified.
3. **Dev 4:** storage format for persisted `ProcessedDrawing` blobs and the attempt-table schema.
   **Dev 3:** ratify the three proposed signatures and lifecycle semantics in section 2.1. Architect has
   selected the dedicated store (option 1), but `DrawingRepository` is unchanged until ratification.
   Section 4's project-configuration decision (b) does not resolve or withdraw this requirement.
   Dev 4 must not add an API, project field or migration before the interface agreement.
4. **Dev 5:** whether `TYPE_ACCESSIBILITY_OVERLAY` or `TYPE_APPLICATION_OVERLAY` hosts the controls, and
   the real measured `GestureDescription` limits per device, which may force `StrokeTiming` revisions. If a
   canonical speed value turns out to be unhittable on real hardware, that is a change request to me, not a
   local override in `:engine:drawing`.
5. **Architect, deferred deliberately:** no `token` refresh/purchase flow beyond `TOP_UP`, no multi-account
   support, and no `DrawingCategory` localisation table. None were specified; none were invented.
