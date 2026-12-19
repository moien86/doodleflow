# Agent 03 Report — Domain Use Cases, ViewModels and Tests

Date: 2026-12-20. Scope: `:core:domain` use cases, ViewModel/state files in `:feature:home`, `:feature:library`,
`:feature:editor`, `:feature:settings`, plus one line in the frozen version catalog (section 9).

## 1. Summary

- Domain use cases for templates, projects, image processing, tokens, calibration, editor input and execution.
- ViewModels with StateFlow state, events and Channel-based one-shot effects for all four features.
- Token cost is read only from `TokenPricing.costFor`; no cost constant exists outside it.
- Tokens are charged only from `EditorEvent.ConfirmExecution`, with one stable reference id per preview.
- No UI composables, database, data, engine or `:app` files were touched.
- `python3 scripts/verify_module_dependencies.py` passes (14 modules).
- Unit tests were compiled and run **with a standalone kotlinc + JUnit 4 harness**, not with Gradle/AGP
  (see section 6). 25 domain tests and 17 ViewModel tests pass in that harness. The Android/Gradle build
  has **not** been run.

## 2. Use cases created (`core/domain/.../usecase/`)

| File | Classes |
|---|---|
| `templates/TemplateUseCases.kt` | `ObserveTemplatesUseCase`, `GetTemplateUseCase`, `FilterTemplatesUseCase` |
| `projects/ProjectUseCases.kt` | `CreateProjectUseCase`, `GetProjectUseCase`, `SaveDrawingResultUseCase`, `ObserveRecentProjectsUseCase` |
| `image/ImageProcessingUseCases.kt` | `ValidateImageInputUseCase`, `ProcessImageUseCase` |
| `tokens/TokenUseCases.kt` | `ObserveTokenBalanceUseCase`, `EstimateTokenCostUseCase`, `CanAffordUseCase`, `ConsumeTokensUseCase` |
| `calibration/CalibrationUseCases.kt` | `GetCalibrationUseCase`, `SaveCalibrationUseCase`, `ValidateCalibrationUseCase` |
| `editor/EditorUseCases.kt` | `ValidateEditorInputUseCase`, `PrepareEditorPreviewUseCase`, `EditorSource`, `EditorValidation` |
| `execution/DrawingExecutionUseCases.kt` | `ExecutionPreflightUseCase`, `ExecuteDrawingUseCase`, `ObserveDrawingProgressUseCase`, `PauseDrawingUseCase`, `ResumeDrawingUseCase`, `StopDrawingUseCase` |

Business rules:
- `ProcessImageUseCase`: validates first (engine not called on invalid input), wraps unexpected engine errors in
  `DoodleFlowException.ImageProcessing`, rejects an empty result, rethrows `CancellationException`.
- `FilterTemplatesUseCase`: the repository contract has no text search, so the query is filtered in memory.
- `ExecuteDrawingUseCase`: input check → preflight (calibration exists, valid, overlay ready) → one
  `consumeTokens(cost, referenceId)` → `startDrawing`. No charge on preflight failure or insufficient balance.
- `PrepareEditorPreviewUseCase`: image → `ProcessImageUseCase`; template → the template's own paths;
  estimated cost always `TokenPricing.costFor(complexity)`.

## 3. ViewModels

| Feature | State | Events / effects |
|---|---|---|
| home | `HomeUiState` (Loading / Content / Error), `BalanceUiModel` | `HomeEvent` (Retry, MessageShown), `HomeEffect` (OpenEditor, OpenLibrary) |
| library | `LibraryUiState` (query, category, templates, isLoading, error, isEmpty, isEmptySearch) | `LibraryEvent`, `LibraryEffect.OpenTemplate` |
| editor | `EditorUiState` (selection, complexity, speed, invert, `ExecutionPhase`, estimatedCost, availableTokens, validationIssue, message, canProcess/canConfirm/canCancel/canPause/canResume) | `EditorEvent` (SelectImage, SelectTemplate, ComplexityChanged, SpeedChanged, InvertChanged, Process, ConfirmExecution, Pause, Resume, Cancel, MessageShown, RetryPrerequisites), `EditorEffect` |
| settings | `SettingsUiState` (balance, calibration, calibrationValid, isLoading, error) | `SettingsEvent`, `SettingsEffect` (permission/calibration requests) |

Editor flow: select source → style/complexity/speed → `Process` → `PreviewReady` with estimated cost →
`ConfirmExecution` (the only charge point) → `Starting` → `Running` → `Paused` / `Completed` / `Stopped` /
`Failed` / `Cancelled`. The drawing result is saved as a project when execution starts. Nothing sends an
Instagram message.

Changes made during review:
- `LibraryViewModel` now has a single long-lived collection: `combine(category, retryTick).flatMapLatest { observeTemplates(it) }`
  combined with the query StateFlow, bound to `viewModelScope`. A category change cancels the previous
  repository subscription before starting the new one (test `categoryChangeReplacesTheSubscriptionInsteadOfAddingOne`
  asserts one active collector at most). The previous version launched a new job per category change.
- `EditorViewModel`: `onNotReady` was passed `preview.drawing` where a `PreviewReady` was expected — compile
  error, fixed. `refreshTokenIssue` returned early when the base issue was null, so the insufficient-token
  check could be lost — fixed. The token check is re-applied after a preview is prepared.
- `EditorUiState.canConfirm` allows confirmation while the balance is still unknown (`availableTokens == null`);
  the charge itself is still guarded atomically by `consumeTokens`.
- `HomeViewModel`: constructor parameters are `private val` (Kotlin 2.0 does not allow capturing a non-property
  constructor parameter in a `viewModelScope.launch` inside `init` without a backing field); the `combine`
  call is typed explicitly.
- `EditorViewModelTest`: `Fixture(tokens = 2)` clashed with the `tokens` property — renamed to `initialTokens`.

## 4. Tests created

- `core/domain/src/test/.../TokenPricingTest.kt` (6): exact costs 3/7/15/25, `INITIAL_FREE_TOKENS = 50`,
  insufficient balance returns false and charges nothing, same reference never charges twice, blank reference
  and non-positive amount rejected.
- `core/domain/src/test/.../ExecutionUseCasesTest.kt` (9): charge once and start, insufficient balance does not
  start the engine, preflight failure charges nothing, repeated reference charges once, engine start failure
  propagates as `DrawingExecution` and a retry with the same reference is not charged again, unexpected error
  wrapped, empty drawing rejected before charge, overlay not ready, missing/invalid calibration.
- `core/domain/src/test/.../EditorAndImageUseCasesTest.kt` (10): invalid image inputs, validation before engine
  call, engine result returned, error wrapping and preservation, empty result rejected, cancellation never
  swallowed, editor validation cases, preview cost from `TokenPricing` and template paths used directly,
  recent projects order/limit, template filter.
- `feature/home/.../HomeViewModelTest.kt` (2), `feature/library/.../LibraryViewModelTest.kt` (3),
  `feature/settings/.../SettingsViewModelTest.kt` (2), `feature/editor/.../EditorViewModelTest.kt` (10).

## 5. Tests actually executed

Harness: Kotlin compiler 2.0.21 (`kotlinc` jar from Maven Central) on IntelliJ's bundled JBR 21, kotlinx-coroutines
1.9.0, kotlin-test-junit, JUnit 4.13.2. `androidx.lifecycle.ViewModel` and `dagger.hilt` annotations were replaced
by local stubs (`viewModelScope` = `CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)`) because the
Android libraries cannot be resolved on this machine. **This is a JVM harness, not the Gradle/Android build.**

| Run | Command (abbreviated) | Result |
|---|---|---|
| main compile | `K2JVMCompiler` over `core:common`, `core:model`, `core:domain` main sources | exit 0 |
| domain tests compile | `K2JVMCompiler` over `core:domain` test sources | exit 0 |
| ViewModel compile | `K2JVMCompiler` over the four features' `viewmodel/` sources | exit 0 |
| ViewModel tests compile | `K2JVMCompiler` over the four features' test sources | exit 0 |
| domain tests | `java org.junit.runner.JUnitCore TokenPricingTest ExecutionUseCasesTest EditorAndImageUseCasesTest` | `OK (25 tests)` |
| ViewModel tests | `java org.junit.runner.JUnitCore EditorViewModelTest HomeViewModelTest LibraryViewModelTest SettingsViewModelTest` | `OK (17 tests)` |
| dependency check | `python scripts/verify_module_dependencies.py` | `OK: dependency directions, namespaces, includes and acyclicity verified` |

First ViewModel test run had 2 failures (`insufficientBalanceBlocksConfirmation`, `invalidCalibrationBlocksProcessing`)
caused by the two `EditorViewModel` defects above; after the fix one more failure showed `canConfirm` false
because `refreshTokenIssue` skipped the update when the base issue was null; fixed. Final run: 17/17.

Not verified: Gradle/AGP build, Hilt/KSP processing, Compose UI, Android resource/manifest merging,
instrumented behaviour on a device.

## 6. Build status and environment limitations

- Only JDK 8 on PATH (`java -version` → 1.8.0_421); no `ANDROID_HOME`/`ANDROID_SDK_ROOT`, no Android SDK.
- The Gradle wrapper (8.9) needs the Android SDK and AGP; neither is installed. `./gradlew` was not run.
- IntelliJ's bundled JBR 21 and a downloaded Kotlin 2.0.21 compiler were used for the standalone harness above.
- `gradle/libs.versions.toml`, `settings.gradle.kts` and the wrapper were not changed.

## 7. Exact files

Modified:
- `core/domain/build.gradle.kts` — `api(project(":core:common"))` (use cases throw `DoodleFlowException`),
  `testImplementation(kotlin("test"))`, `testImplementation(libs.kotlinx.coroutines.test)`.
- `gradle/libs.versions.toml` — one alias added (section 9).

Created:
- `core/domain/src/main/kotlin/com/doodleflow/core/domain/usecase/{templates,projects,image,tokens,calibration,editor,execution}/*.kt`
- `core/domain/src/test/kotlin/com/doodleflow/core/domain/usecase/{Fakes,TokenPricingTest,ExecutionUseCasesTest,EditorAndImageUseCasesTest}.kt`
- `feature/home/src/main/kotlin/com/doodleflow/feature/home/viewmodel/{HomeUiState,HomeViewModel}.kt` and `feature/home/src/test/.../HomeViewModelTest.kt`
- `feature/library/src/main/kotlin/com/doodleflow/feature/library/viewmodel/{LibraryUiState,LibraryViewModel}.kt` and `feature/library/src/test/.../LibraryViewModelTest.kt`
- `feature/editor/src/main/kotlin/com/doodleflow/feature/editor/viewmodel/{EditorUiState,EditorViewModel}.kt` and `feature/editor/src/test/.../EditorViewModelTest.kt`
- `feature/settings/src/main/kotlin/com/doodleflow/feature/settings/viewmodel/{SettingsUiState,SettingsViewModel}.kt` and `feature/settings/src/test/.../SettingsViewModelTest.kt`
- `agent-reports/agent-03-report.md`

Feature `build.gradle.kts` files were left unchanged: the tests use `kotlin("test")` (JUnit 4 flavour via
`kotlin-test-junit`) and `libs.kotlinx.coroutines.test`; the feature modules do not yet declare those test
dependencies, so a Gradle test run in a feature module needs them added (section 9).

## 8. Token reservation / refund limitation (blocked on Agent 01)

`TokenRepository` (frozen) offers only `consumeTokens(amount, referenceId)`: charge immediately, atomic with the
balance check, idempotent per `referenceId`. There is no reserve / commit / release.

Consequences, stated explicitly:
- There is no reservation. The charge happens at confirm time, before `startDrawing`.
- If `startDrawing` throws, the tokens stay charged: the contract has no refund call. The reference id stays
  used, so a retry with the same reference is not charged again (the repository returns `true` without
  charging, and the use case starts the engine again).
- A process killed after the charge and before the start leaves the charge in place.
- Real reserve → commit/release (refund on failure or cancellation) needs a contract change:
  `reserveTokens(amount, referenceId)`, `commitReservation(referenceId)`, `releaseReservation(referenceId)`.
  Until then no refund is implemented and none is simulated.

## 9. Version catalog change requiring Agent 01 approval

`gradle/libs.versions.toml` (frozen) gained one line:
`kotlinx-coroutines-test = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-test", version.ref = "coroutines" }`.
It reuses the existing `coroutines` version (1.9.0) and is needed only for `runTest` in the ViewModel tests.
Test dependencies are also required in the feature `build.gradle.kts` files if the tests are to run under Gradle
(`testImplementation(kotlin("test"))`, `testImplementation(libs.kotlinx.coroutines.test)`).

## 10. Integration instructions

Agent 02 (UI):
- Home: collect `HomeViewModel.uiState`; send `HomeEvent.Retry` / `MessageShown`; collect `effects` for
  navigation (`OpenEditor`, `OpenLibrary`).
- Library: `LibraryEvent.QueryChanged` / `CategorySelected` / `Retry`; `effects` → editor with template id.
- Editor: send `SelectImage(uri, widthPx, heightPx)` or `SelectTemplate(id)`, `ComplexityChanged`, `SpeedChanged`,
  `InvertChanged`, `Process`, then show `PreviewReady` with `estimatedCost` and enable confirm only when
  `canConfirm`; the confirm button sends `ConfirmExecution` — do not send it automatically. Show
  `validationIssue`, `message`, progress from `ExecutionPhase`. `EditorEffect.OpenCalibration` → calibration flow;
  overlay/accessibility permission requests are UI-side (`PermissionEntryPoints`).
- Settings: `SettingsEffect` requests map to `PermissionEntryPoints` and the calibration flow.
- Editor route should accept an optional project/template id (`EditorEffect.OpenEditor(projectId, templateId)`);
  the ViewModel currently does not load a project by id — it needs a `SelectTemplate(id)` event at minimum.

Agent 04 (data):
- `observeTemplates(category)` must emit the current list on collection and re-emit on change.
- `consumeTokens` must be atomic and idempotent per `referenceId` (a repeat returns `true` without charging).
- `observeProjects()` should emit newest first; the use case sorts and limits anyway.

Agent 05 (engines):
- `ImageProcessingEngine.processImage` must switch dispatchers internally and must not swallow cancellation.
- `DrawingExecutionEngine.startDrawing` returns once the run started; failures during the run surface as
  `DrawingProgress.State.FAILED` with `failureReason`; `observeProgress()` has StateFlow semantics.

## 11. Known issues / open decisions

- No Gradle/AGP build or Hilt verification has been done.
- `EditorViewModel` does not load an existing project or pre-select a template from navigation arguments.
- `EditorEffect.OpenCalibration` is emitted when preflight fails; the calibration flow itself is owned elsewhere.
- The execution reference id is a random UUID created per prepared preview (process-local); it is not the project id.
- `LibraryViewModel` re-subscribes on `Retry` via a `retryTick` counter.
- Android-only checks (Hilt `@HiltViewModel` + `@Inject` constructor resolution, Compose state collection) are untested.
