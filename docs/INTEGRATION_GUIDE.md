# Integration Guide

Read `docs/CONTRACT_CHECKPOINT.md` first: it lists the frozen artifacts, answers the token-lifecycle
questions, and maps every contract change onto the code that exists on `origin/main`.

## Build and verification

```
python3 scripts/verify_module_dependencies.py   # includes, dependency directions, namespaces, cycles
bash scripts/verify_contracts.sh                # offline kotlinc compile + contract tests (see env vars in the header)
./gradlew assembleDebug                         # full build (needs JDK 17+ and an Android SDK 35 install)
./gradlew :core:domain:compileDebugKotlin       # single module
python3 scripts/build_contract_appendix.py      # regenerate ARCHITECTURE_CONTRACT.md after a contract change
```

`verify_contracts.sh` covers `:core:model`, `:core:common` and `:core:domain` only, against a framework jar
standing in for `android.jar`. It proves the contract declarations type-check and their invariants hold; it
does **not** prove `:app`, Compose, Hilt/KSP generation, Room or OpenCV build. Say which command you actually
ran when you report a result.

## Adding an implementation (Hilt)

Each implementing module binds its own interfaces. Dev 4 in `:core:data`:

```kotlin
@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {
    @Binds abstract fun drawingRepository(impl: DrawingRepositoryImpl): DrawingRepository
    @Binds abstract fun tokenRepository(impl: TokenRepositoryImpl): TokenRepository
    @Binds abstract fun calibrationRepository(impl: CalibrationRepositoryImpl): CalibrationRepository
}
```

Dev 5 in `:engine:image` (`ImageProcessingEngine`), `:engine:drawing` (`DrawingExecutionEngine`,
`OverlayCalibrationManager`) and `:feature:overlay` (`GestureDispatcher` — implemented by the
`AccessibilityService`, see `ACCESSIBILITY_INTEGRATION.md`). `:app` aggregates all modules, so Hilt finds
every binding without edits to `:app`.

## Running a draw (Dev 3 — the only correct order)

Complete the broad recovery sweep once in the process-startup coordinator, before any run may start:

```kotlin
repository.releasePendingReservations()
```

Do not repeat it for a new draw or Activity/ViewModel recreation: it releases live holds too. Every draw
waits for that startup barrier; the per-attempt sequence uses only stale expiry:

```kotlin
repository.expireStaleReservations(nowMillis)

// 1. preflight, immediately before money moves — not before the preview
calibrationManager.validateCalibration() || return NotReady
dispatcher.currentStatus() == AccessibilityStatus.CONNECTED || return NotReady
PermissionEntryPoints.canDrawOverlays(context) || return NotReady

// 2. reserve against a durable, already-persisted reference
val reference = /* projectId + attempt, persisted before this call */
val cost = TokenPricing.costFor(project.complexity)
when (val out = repository.reserveTokens(cost, reference)) {
    is ReservationOutcome.Insufficient -> return NotEnoughTokens(out.requested, out.available)
    is ReservationOutcome.Conflict -> return AlreadyAttempted()   // start nothing, charge nothing
    is ReservationOutcome.Replayed -> if (out.reservation.state != ReservationState.PENDING)
                                          return AttemptAlreadySettled()
                                      else startWith(out.reservation)
    is ReservationOutcome.Reserved -> startWith(out.reservation)
}

// 3. engine holds at most one run; a second start while RUNNING/PAUSED throws
try {
    engine.startDrawing(drawing, configuration, SpeedProfiles.forSpeed(speed))
} catch (e: DoodleFlowException) {
    repository.releaseReservation(reservation.id)                 // never leave the hold stranded
    throw e
}

// 4. settle from the progress stream, exactly once
engine.observeProgress().collect { p ->
    when (p.state) {
        COMPLETED -> repository.commitReservation(reservation.id)  // commit before touching UI
        STOPPED, CANCELLED, FAILED -> repository.releaseReservation(reservation.id)
        IDLE, RUNNING, PAUSED -> publishProgress(p)
    }
}
```

ViewModels must not call `TokenRepository` directly; they go through the `:core:domain` coordinator. There is
no refund API and there must not be one — a `COMMITTED` hold is terminal.

## Routing between features (Dev 2 / Dev 3)

Features cannot import each other, so route strings and argument names live in
`com.doodleflow.core.common.navigation.DoodleFlowRoutes`.

```kotlin
// caller, in :feature:library or :feature:home
navController.navigate(DoodleFlowRoutes.editor(templateId = template.id))

// declaration, in :feature:editor/navigation/EditorNavigation.kt
fun NavGraphBuilder.editorScreen() = composable(
    route = DoodleFlowRoutes.EDITOR_PATTERN,
    arguments = listOf(
        navArgument(DoodleFlowRoutes.ARG_TEMPLATE_ID) { nullable = true },
        navArgument(DoodleFlowRoutes.ARG_PROJECT_ID) { nullable = true },
    ),
) { /* ... */ }
```

Read them in the ViewModel through `SavedStateHandle[ARG_TEMPLATE_ID]` with the frozen names. Existing
`<NAME>_ROUTE` constants now resolve through `DoodleFlowRoutes`; the strings are unchanged, so current
navigation calls keep compiling.

## Readiness tiers (what needs no permissions)

| Work | Needs calibration | Needs overlay permission | Needs accessibility service |
|---|---|---|---|
| browse library, pick an image, `processImage`, preview, `costFor(complexity)` | no | no | no |
| build a `DrawingConfiguration` | yes | no | no |
| dispatch a run | yes | yes | yes |

`ImageProcessingEngine` is pure: no screen, no `GestureDispatcher`, no token knowledge. Gate the *execute*
button on the full preflight, not the preview.

## Android components

Declare the overlay and accessibility services and their permissions in the **owning module's**
`AndroidManifest.xml` — library manifests merge into the APK, so `:app` needs no change. `:app` already
declares `SYSTEM_ALERT_WINDOW` and `POST_NOTIFICATIONS`. Permission helpers:
`com.doodleflow.core.common.permission.PermissionEntryPoints` (moved out of `:app` so features can reach it).

## Change request process

To change a frozen file or contract declaration: write the proposal (what, why, impact on each owner) in
`agent-reports/change-requests/<date>-<topic>.md`, get Architect approval, update the code, run
`build_contract_appendix.py`, and record the reason in the contract's change log. A measured hardware limit
that makes a canonical speed value unreachable is a change request, not a local override.

## Pull-request checklist

- [ ] `scripts/verify_module_dependencies.py` passes
- [ ] No renamed shared declarations; no duplicate classes
- [ ] No new library dependency (or an approved change request)
- [ ] Coordinates respect drawing (normalized) vs screen (pixels) types
- [ ] Token costs come only from `TokenPricing`; the token delta lives only on `TokenTransaction`
- [ ] Every non-completed run end releases its hold; no commit on `STOPPED`
- [ ] No hidden APIs, reflection into framework internals, root, or `INJECT_EVENTS`
- [ ] Build executed and result recorded honestly
