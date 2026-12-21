# DoodleFlow Architecture Contract

**Status:** authoritative, finalized 2026-12-20. Owner: Agent 01 (Architect). Package root: `com.doodleflow`.
Changing anything here, or in the files it embeds, requires a change request (see `INTEGRATION_GUIDE.md`).
Section 14 is generated from the source tree by `scripts/build_contract_appendix.py`; if the two ever disagree, the source files win and this document must be regenerated.
Agent handoff and the compatibility table for the code that already exists on `origin/main` live in `CONTRACT_CHECKPOINT.md`.

## 1. Coordinate conventions (never mix)

| Space | Type | Unit | Where it appears |
|---|---|---|---|
| **Drawing space** | `DrawingPoint(x, y)` | normalized `0.0..1.0`, origin top-left, y down | `DrawingPath`, `ProcessedDrawing` |
| **Screen space** | `ScreenPoint(xPx, yPx)`, `CanvasBounds` (Int) | physical pixels, origin top-left | `OverlayCalibration`, `BrushConfiguration`, `ColorPaletteConfiguration`, `CanvasConfiguration`, `GestureStroke` |

- The two spaces use **different types on purpose**; no function may accept one where the other is meant. Conversion happens in exactly one place: the drawing engine, immediately before dispatching gestures.
- Construction enforces it: `DrawingPoint` rejects anything outside `0f..1f` (so a stray `720f` cannot enter drawing space), and `ScreenPoint` rejects negatives.
- Mapping: the drawing is fitted inside the canvas preserving `ProcessedDrawing.aspectRatio`, centred (letterboxed). With `W = right - left`, `H = bottom - top`, scale `s = min(W, H * aspectRatio)` gives drawn width `s` and height `s / aspectRatio`; `screenX = left + (W - s)/2 + x * s`, `screenY = top + (H - s/aspectRatio)/2 + y * s/aspectRatio`.
- Never store dp. Everything persisted in a calibration is pixels for one specific `ScreenMetrics`.

## 2. Canonical vocabularies

These enumerations are the whole set. Adding, renaming or removing a constant is an architecture change; feature code must not define parallel vocabularies or map to strings ad hoc.

| Type | Values | Notes |
|---|---|---|
| `DrawingCategory` | `COUPLES, FAMILY, CUTE_DOODLES, PORTRAITS, ROMANTIC, MINIMAL, SEASONAL` | Library sections only. User artwork is a `DrawingProject` with `ProjectSource.Image`, never a category. |
| `DrawingStyle` | `SKETCH, LINE_ART, MONOCHROME, CARTOON` | Selects the extraction pipeline in `:engine:image`. |
| `DrawingSpeed` | `FAST, NATURAL, DETAILED` | User-facing tempo. Timings come from `SpeedProfiles`, never from this enum. |
| `DrawingComplexity` | `SIMPLE, MEDIUM, DETAILED, HIGH_DETAIL` | Detail tier **and** the only pricing key. Carries no cost. |
| `StrokeOrder` | `TEMPLATE, SHORTEST_FIRST, COLOR_GROUPED` | |
| `StrokeEasing` | `CONSTANT, EASE_IN_OUT, ACCELERATE, DECELERATE` | Acceleration / deceleration within a stroke. |
| `DrawingFailure` | `CALIBRATION_INVALID, DISPATCHER_UNAVAILABLE, DISPATCH_REJECTED, CANVAS_NOT_READY, INTERRUPTED` | Machine-readable cause of `State.FAILED`. |
| `ReservationState` | `PENDING, COMMITTED, RELEASED, EXPIRED` | See section 4. |
| `TokenTransactionType` | `GRANT, TOP_UP, RESERVE, RELEASE` | See section 4. There is deliberately no refund type. |
| `AccessibilityStatus` | `NOT_ENABLED, ENABLED_NOT_CONNECTED, CONNECTED` | See `ACCESSIBILITY_INTEGRATION.md`. |

## 3. Token pricing

Costs are **not** part of `DrawingComplexity` and not part of `ProcessedDrawing`. The only place they exist is `com.doodleflow.core.domain.pricing.TokenPricing`.

| Complexity | Token cost |
|---|---|
| `SIMPLE` | 3 |
| `MEDIUM` | 7 |
| `DETAILED` | 15 |
| `HIGH_DETAIL` | 25 |

- `TokenPricing.INITIAL_FREE_TOKENS = 50`, `RESERVATION_TTL_MILLIS = 30 min`.
- **One authoritative price source per run.** The amount reserved is always `TokenPricing.costFor(project.complexity)` where `project` is the `DrawingProject` being executed — never the template's complexity, never `ProcessingConfiguration.complexity`, never a value read back off a `ProcessedDrawing`. `ProcessingConfiguration.complexity` is a *processing* input (how many strokes to extract); it must be set equal to the project's complexity when the project is created, and is not consulted when charging.
- UI, ViewModels and engines must call `TokenPricing.costFor(...)`; a hard-coded cost anywhere else is a contract violation.
- Premium-ness (`DrawingTemplate.isPremium`) gates *access*, never price. A premium template costs what its complexity costs.

## 4. Token reservation lifecycle

Charging is two-phase so that a run which is interrupted cannot silently charge the user, and cannot silently strand their tokens either.

```
                    reserveTokens(amount, referenceId)
   available  ────────────────────────────────────────►  held (PENDING)
                                                              │
                     ┌────────────────────────────────────────┤
                     ▼                                        ▼
            commitReservation(id)                  releaseReservation(id)
             (PENDING → COMMITTED)                 (PENDING → RELEASED)
              final spend, no move                 tokens return to available
```

### 4.1 Interfaces

`com.doodleflow.core.domain.repository.TokenRepository` is the only token entry point. `consumeTokens(amount, referenceId)` **no longer exists**; reserve + commit replaces it. Implementations live in `:core:data` (Dev 4). Callers are `:core:domain` use cases (Dev 3) — ViewModels must not inject the repository.

Canonical results: `ReservationOutcome.Reserved`, `.Replayed`, `.Conflict`, `.Insufficient`; states are `ReservationState`; the ledger row is `TokenTransaction`; the hold is `TokenReservation`. Dev 3 and Dev 4 must consume these, not invent alternatives.

### 4.2 referenceId is the durable execution reference

- `referenceId` identifies **one execution attempt**, and must be reproducible after process death. Generate it once, persist it with the project *before* starting the run, and reuse it for that run's whole life.
- It must not be a fresh random uuid created after the reservation, and it must not be the bare project id: a project is legitimately drawn more than once. A project-scoped attempt id (for example `"<projectId>#<attempt>"`, or the id of a persisted run row) satisfies both.
- Whatever the scheme, the reference and the reservation id must survive in the database so a restarted process can find its own stranded hold.

### 4.3 Idempotency and replay

- `referenceId` is UNIQUE across reservations. Reserving twice with the same reference and the same amount returns `Replayed(existing)` and moves **no** tokens.
- Same reference, different amount returns `Conflict(existing, requested)`. The repository never tops up the difference and never silently adopts the new amount. The caller's price view is stale; it must stop and refresh.
- `Replayed` **permits engine start only when the returned reservation is PENDING.** If it is COMMITTED, that reference already ran and was charged, so starting again would draw for free; the coordinator must refuse and require a new reference. RELEASED/EXPIRED likewise require a new reference.

### 4.4 The commit point, and what is safely releasable

| Run outcome | Settlement | Notes |
|---|---|---|
| `State.COMPLETED` | `commitReservation(id)` | The **only** commit point. Commit the moment COMPLETED is observed, before updating UI. |
| `State.STOPPED` (graceful, partial art kept) | `releaseReservation(id)` | Partial output is the user's, but no charge: the run was not completed. |
| `State.CANCELLED` | `releaseReservation(id)` | Same rule, immediate abort. |
| `State.FAILED` | `releaseReservation(id)` | Any `DrawingFailure`, including `DISPATCH_REJECTED` mid-run. |
| `startDrawing` threw before running | `releaseReservation(id)` | The hold exists and the canvas is untouched. |
| Process died mid-run | `releasePendingReservations()` at next app start | See 4.5. |
| Run hung alive past TTL | `expireStaleReservations(now)` | Returns the same tokens, bounded by time. |
| `COMMITTED` | nothing | **Terminal. No refund path exists in this contract, by design.** |

- `commitReservation` returns true if the hold is COMMITTED afterwards, so calling it twice is safe. Committing a RELEASED or EXPIRED hold returns false; it must **not** charge again.
- `releaseReservation` returns true when the hold's tokens are not spent afterwards (PENDING released, or already RELEASED/EXPIRED), and false for an unknown or COMMITTED id. It can only return what that hold still has, capped at `amount`.
- A release is not a refund: no `TokenTransactionType` raises credit except GRANT and TOP_UP, and RELEASE only ever cancels an outstanding RESERVE. `available == sum(TokenTransaction.deltaAvailable)` must hold always.

### 4.5 Ambiguous settlement, and expiry ownership

The window that cannot be closed: the last gesture lands, and the process dies before `commitReservation` commits. The hold is still PENDING, the drawing is on the target canvas, and the next launch releases it. **The user keeps their tokens and got the artwork.** This is the accepted trade-off — the alternative (auto-committing an unknown state) risks charging for a half-drawn canvas. Dev 3 must not try to be cleverer than this; Dev 4 must not add an auto-commit heuristic.

Ownership of expiry:
- **Rule:** `TokenPricing.RESERVATION_TTL_MILLIS` (Architect).
- **Storage and state transition:** `:core:data` (Dev 4) — `expireStaleReservations(now)` and `releasePendingReservations()` are repository-internal transactions.
- **Invocation:** the token coordinator use case (Dev 3) calls `releasePendingReservations()` once at process startup, behind a barrier completed before any run can start. Before each reserve it calls only `expireStaleReservations(now)`. `DoodleFlowApplication.onCreate` must not call the repository directly; it triggers the use case.
- Never call the broad sweep before each reserve, during live execution, or on Activity/ViewModel recreation: it also releases other live PENDING holds.
- At process startup, before any run starts, every PENDING hold belongs to the dead process. Releasing it is a return, not a refund.

## 5. Calibration data contract

`OverlayCalibration` is the single captured artifact. All numbers are screen pixels tied to its `ScreenMetrics`.

| Requirement | Where it lives | Rule |
|---|---|---|
| Screen dimensions and density | `ScreenMetrics(widthPx, heightPx, densityDpi)` | All positive; captured at calibration time. |
| Canvas boundaries | `CanvasBounds(left, top, right, bottom)` | Non-negative origin, strictly positive area, enforced at construction. |
| Palette positions and ordering | `ColorPaletteConfiguration.colorLocations` | Non-empty. **List index is the contract**: `DrawingPath.colorIndex` selects `locationFor(colorIndex)`, so re-ordering silently re-maps every colour. Out-of-range index throws rather than tapping a neighbour. |
| Brush control location | `BrushTrack(start, end)` | Two distinct screen points on the track centreline. |
| Brush control track/bounds | `BrushConfiguration.track` | The touchable extent, not a single point. |
| Brush size ↔ screen position | `BrushConfiguration.pointFor(sizeIndex)` / `sizeIndexFor(point)` | Linear interpolation along the centreline, clamped to `minSizeIndex..maxSizeIndex`. This mapping is owned by the model; the engine must not re-implement it. |
| Invalidation on screen change | `OverlayCalibration.isValidFor(current)` | Exact `ScreenMetrics` equality: rotation changes width/height, a display-size setting changes density. |
| Invalidation on geometry | `OverlayCalibration.liesWithinScreen()` | Canvas, every swatch and both track ends must be inside the recorded screen. |

**No fixed coordinates for any target application may exist anywhere in the codebase.** Every screen position used at execution time comes from a stored `OverlayCalibration`. Hard-coded palette or brush positions are a contract violation; the model exposes no place to put them, and `:engine:drawing` has no access to them otherwise.

`OverlayCalibrationManager.validateCalibration()` returns false (never throws) when there is no calibration, when `isValidFor` fails, or when `liesWithinScreen` fails. `getValidCalibration()` combines the two for callers that need the value. The overlay flow must treat an invalidation as "recalibrate", and must clear rather than repair a stale calibration.

## 6. Drawing execution contract

Geometry and tempo are separate because they change for different reasons: `DrawingConfiguration` is device calibration, `DrawingExecutionConfiguration` is a user preference.

`DrawingExecutionEngine.startDrawing(drawing, configuration, execution)` takes all three.

| Concern | Contract |
|---|---|
| Speed | `DrawingSpeed` resolved through `SpeedProfiles.forSpeed(speed)`; the canonical numbers live only there. |
| Stroke timing | `StrokeTiming.strokeDurationMillis` is the base duration for a stroke spanning the full canvas diagonal. The engine scales it linearly by the stroke's own length, then clamps the per-point interval into `minPointIntervalMillis..maxPointIntervalMillis`. |
| Variable speed | `jitterFraction` (0..0.5) applies +/- noise to each interval. |
| Acceleration / deceleration | `StrokeEasing` within a stroke; `DECELERATE` is what the engine should use approaching a colour or brush change. |
| Pauses | `pauseAfterPathMillis`, `pauseAfterColorChangeMillis`, `pauseAfterBrushChangeMillis`, all non-negative. |
| Stroke ordering | `StrokeOrder`; resolved by the engine before dispatch, never by re-writing the stored drawing. |
| Progress | `observeProgress()` with StateFlow semantics: `DrawingProgress(completedPaths, totalPaths, state, failure?, detail?)`. |
| Pause / resume | `pauseDrawing()` RUNNING→PAUSED, `resumeDrawing()` PAUSED→RUNNING; no-ops in any other state. |
| Stop | `stopDrawing()` finishes the stroke in flight, ends `STOPPED`, partial output kept. |
| Cancel | `cancelDrawing()` stops dispatch at the next opportunity, ends `CANCELLED`; partial output is discarded but the target canvas is left dirty. |
| Double start | One engine instance hosts at most one run. `startDrawing` while RUNNING or PAUSED throws `DoodleFlowException.DrawingExecution`. Callers must not build their own serialization. |
| Failures | In-run failures become `State.FAILED` + a `DrawingFailure` (+ optional diagnostic `detail`), never a Flow error. |

**Target independence.** `:engine:drawing` receives normalized strokes plus calibrated pixel geometry. It must not take a package name, an activity name, a resource id, a hard-coded coordinate, or any notion of a specific social application. Target-specific behaviour is expressible only through `OverlayCalibration` data and `GestureDispatcher`. `:core:model` and `:core:domain` must stay free of target-application names in code and identifiers.

## 7. Accessibility and gesture dispatch

`com.doodleflow.core.domain.access.GestureDispatcher` is the only way anything puts a touch on screen. `:engine:drawing` injects the interface; the implementation is the `AccessibilityService` in `:feature:overlay` (`service/`, Dev 5), bound with Hilt so `:app` never changes. Outcomes mirror `GestureResultCallback`: `DispatchOutcome.Completed`, `.Cancelled(byUser)`, `.NotDispatched`.

Manifest contents, service metadata XML, the permission flow, lifecycle and failure handling, and the policy constraints are specified in `ACCESSIBILITY_INTEGRATION.md`. **No hidden APIs, no reflection into system internals, no root, no input-event injection, no security bypass** is permitted anywhere in this design; the user enabling the accessibility service is the only elevation path and it is revocable at any time.

## 8. Coroutine and Flow conventions

- Every one-shot operation that may block or do I/O is `suspend`. Observation is `Flow`. `startDrawing` and friends are `suspend` but return quickly.
- **Main-safety:** callers may invoke any contract function from the main thread. Implementations switch dispatchers internally (`withContext`).
- `observeTemplates`, `observeProjects`, `observeBalance`, `observeTransactions`, `observeCalibration` emit the current value on collection, re-emit on change, never complete, and do not emit duplicates.
- `observeProgress()` and `observeStatus()` have StateFlow semantics: a new collector immediately receives the latest value (initially `DrawingProgress.IDLE` / the real dispatcher status).
- `CancellationException` is never swallowed or converted.
- Flows do not signal expected conditions as exceptions; they encode them in data (`State.FAILED` plus `DrawingFailure`, or a sealed outcome).
- Model constructors validate their invariants and throw `IllegalArgumentException`. Validation runs at construction, which is once per persisted object, not per frame.

## 9. Error handling

- Expected, domain-level failures are subclasses of `com.doodleflow.core.common.DoodleFlowException` (`ImageProcessing`, `DrawingExecution`, `Calibration`), thrown from `suspend` functions.
- "Not found" is `null` (`getTemplate`, `getProject`, `loadDrawing`, `getCalibration`).
- Business refusals are sealed outcomes, not exceptions: `ReservationOutcome.Insufficient` / `.Conflict` (token shortage is not an error), and a `false` return from `validateCalibration()`.
- `startDrawing` returns once the run has started. It throws `DoodleFlowException.DrawingExecution` if it cannot start (calibration invalid, dispatcher not connected, a run is already active). Failures during the run surface as `State.FAILED` with a `DrawingFailure`.
- `pauseDrawing`, `resumeDrawing`, `stopDrawing`, `cancelDrawing` are idempotent no-ops when they do not apply.
- Unexpected exceptions (database corruption, programmer errors) propagate; ViewModels catch them at the boundary.

## 10. Dependency rules

```
:app                -> everything
:feature:*          -> :core:domain, :core:model, :core:designsystem   (all five identical)
:core:domain        -> :core:model, :core:common        (both api)
:core:data          -> :core:domain, :core:database, :core:model, :core:common
:core:database      -> :core:model, :core:common
:engine:image       -> :core:domain, :core:model, :core:common
:engine:drawing     -> :core:domain, :core:model, :core:common
:core:model, :core:common, :core:designsystem -> (no project dependencies)
```

- `:core:domain` exposes `:core:common` as `api`, so features and engines reach `DoodleFlowException`, `PermissionEntryPoints` and `DoodleFlowRoutes` transitively without depending on `:app`.
- **No feature depends on an `:engine:*` or on `:core:data`.** The previous `:feature:overlay -> :engine:drawing` edge is removed: with `GestureDispatcher` and `DrawingExecutionEngine` in `:core:domain`, the overlay needs only the interfaces, and Hilt wires the implementation in `:app`. Engines stay swappable and their internals stay out of UI.
- Cross-feature navigation goes through `com.doodleflow.core.common.navigation.DoodleFlowRoutes`; features never import each other.

Enforced by `python scripts/verify_module_dependencies.py` (also checks namespaces, `settings.gradle.kts` includes, module directories, version-catalog references and cycles). Run it before every merge.

## 11. Module ownership

See `MODULE_OWNERSHIP.md`. Agent numbering used in the current brief maps as Agent 01 = Architect, Agent 02 = Dev 2 (UI), Agent 03 = Dev 3 (MVVM/domain), Agent 04 = Dev 4 (Room/data), Agent 05 = Dev 5 (engines/overlay).

## 12. Integration rules

1. Implementations of domain interfaces live in the owning module and are bound with Hilt `@Binds` in that module's own `@Module @InstallIn(SingletonComponent::class)`: repositories in `:core:data`, engines in `:engine:*`, `GestureDispatcher` in `:feature:overlay`. `:app` is never edited to add a binding.
2. Features expose `fun NavGraphBuilder.<name>Screen()` and `const val <NAME>_ROUTE` in `<feature>.navigation`. Keep the names; `<NAME>_ROUTE` is assigned from `DoodleFlowRoutes`.
3. Android components (services, receivers) are declared in the owning module's own `AndroidManifest.xml`; manifest merging assembles them.
4. No speculative duplicate classes; no renaming of shared declarations; no new library dependencies without a change request.

## 13. Changes versus the previous baseline (2026-12-20)

Every entry is a deliberate architecture decision, not drift. Compatibility impact on the code already on `origin/main` is itemised in `CONTRACT_CHECKPOINT.md`.

| Change | Reason |
|---|---|
| `DrawingCategory` is now the seven required values; `ANIMALS, NATURE, SYMBOLS, CUSTOM` removed | Brief specifies the canonical catalogue. `CUSTOM` was never a catalogue entry: custom artwork is `ProjectSource.Image`. |
| New `DrawingStyle`, `DrawingSpeed` | The brief requires both vocabularies; neither existed. |
| `DrawingTemplate` gains `style`, `thumbnailUri`, `isPremium`; loses `paths` | Templates must reference a thumbnail and be premium-gateable. Listing a library grid must not deserialise every path blob; `loadTemplateDrawing(id)` does that on demand. |
| `DrawingProject` gains `source`, `style`, `complexity`, `updatedAtMillis`; loses `templateId`, `drawing` | `ProjectSource` makes "from a template" and "from an image" mutually exclusive by construction. Embedding a `ProcessedDrawing` in the project row blocked reload-without-load; strokes now go through `saveDrawing`/`loadDrawing`. |
| `ProcessedDrawing` loses `complexity` | Pricing had two potential sources. `project.complexity` is now the single authority (section 3). |
| `consumeTokens` replaced by `reserveTokens` / `commitReservation` / `releaseReservation` | Immediate consumption cannot express an interrupted run. Section 4. |
| New `TokenReservation`, `ReservationState`, `ReservationOutcome`; `TokenBalance` gains `reserved`; `TokenTransaction` gains `type` and a signed `deltaAvailable` | The lifecycle needs a hold entity and a ledger that can reconstruct the balance. |
| No refund operation exists | The brief forbids fake refunds. A committed spend is final. |
| Broad recovery is startup-only behind a no-runs barrier; pre-reserve cleanup uses stale expiry only | A broad pre-reserve sweep could release another live run's hold. |
| Execution-attempt storage option 1 selected; signatures await Dev 3 ratification | Pre-reservation identity needs durable storage without adding device geometry to a project. See checkpoint section 2.1. |
| `BrushConfiguration` replaces `sizeControlLocation` with `BrushTrack` + size range + `pointFor`/`sizeIndexFor`; loses `strokeDelayMs` | The brief requires track bounds and the size↔position mapping. Timing is execution config, not brush geometry. |
| `ColorPaletteConfiguration` gains ordering contract and `locationFor` | Positions *and* ordering were required. |
| `OverlayCalibration` gains `isValidFor` / `liesWithinScreen` | Invalidation on screen change was required. |
| `DrawingPoint`, `ScreenPoint`, `CanvasBounds`, `ScreenMetrics`, `DrawingPath`, `ImageInput`, `ProcessingConfiguration` now validate at construction | The coordinate-space rule was documentation-only and easy to break. |
| `DrawingProgress.failureReason: String?` replaced by `failure: DrawingFailure?` plus optional `detail: String?`; `State.CANCELLED` added | Machine-readable causes for localisation and telemetry; `detail` keeps the diagnostic string. Cancel and graceful stop are different outcomes. |
| New `DrawingExecutionConfiguration`, `StrokeTiming`, `StrokeEasing`, `StrokeOrder`, `GestureStroke`; `SpeedProfiles` | The execution contract had no tempo, ordering, easing or pause model at all. |
| New `GestureDispatcher`, `AccessibilityStatus`, `DispatchOutcome` | Gesture dispatch was unabstracted, which would have pushed accessibility code into the engine. |
| `DrawingExecutionEngine.startDrawing` takes the execution config | Section 6. |
| `DrawingRepository` gains `loadTemplateDrawing`, `getProject`, `deleteProject`, `loadDrawing`, `saveDrawing`; `observeTemplates` gains a default | Persistence and reloading of drawing data was required and unrepresentable before. |
| `CalibrationRepository` gains `clearCalibration` and `observeCalibration`; `OverlayCalibrationManager` gains `clearCalibration` and `getValidCalibration` | Stale calibrations must be clearable, and validation-plus-value is the common caller need. |
| `:core:domain` now declares `:core:common` as `api` | Features could not import `DoodleFlowException` at all, so they could not catch it. Independently reached by Agent 03 on `origin/main`. |
| `PermissionEntryPoints` moved `com.doodleflow.permissions` (`:app`) → `com.doodleflow.core.common.permission` | Feature modules cannot depend on `:app`, so the helpers were unreachable from the screens that need them. Behaviour unchanged; accessibility and notification checks added. |
| `DoodleFlowRoutes` added to `:core:common`, feature `<NAME>_ROUTE` assigned from it; editor query uses one `?` followed by `&` | Features cannot import each other. Base route strings are unchanged; repeated `?` separators broke single-ID argument matching in Navigation 2.8.4. |
| `:feature:overlay` no longer depends on `:engine:drawing` | Section 10. |
| Version catalog gains `junit`, `truth`, `kotlin-test`, `kotlinx-coroutines-test`, `room-testing`; test source sets wired into `:core:model`, `:core:domain`, `:core:data`, `:core:database`, both engines and the four feature modules with ViewModels | No test dependency existed anywhere, so none of the invariants above were checkable. `kotlin-test` is what Agent 03's committed tests already import. |
| `gradle.properties` heap 2 GB → 4 GB | 14 modules with KSP and Compose under one daemon. |

## 14. Authoritative declarations (generated)



### Models: `com.doodleflow.core.model`

`BrushConfiguration.kt`
```kotlin
import kotlin.math.roundToInt

/**
 * Screen-pixel geometry of the brush-size slider.
 * [start] and [end] lie on the track centreline; a touch at either extreme selects
 * [BrushConfiguration.minSizeIndex] or [BrushConfiguration.maxSizeIndex].
 */
data class BrushTrack(val start: ScreenPoint, val end: ScreenPoint) {
    init {
        require(start != end) { "a brush track needs two distinct endpoints" }
    }
}

/**
 * Calibrated brush control. Holds geometry only: stroke timing lives in [DrawingExecutionConfiguration].
 * The app must never assume a fixed position for this control; it is captured per device and per target layout.
 */
data class BrushConfiguration(
    val track: BrushTrack,
    val minSizeIndex: Int,
    val maxSizeIndex: Int,
) {
    init {
        require(minSizeIndex >= 0) { "minSizeIndex must be non-negative, got $minSizeIndex" }
        require(maxSizeIndex > minSizeIndex) {
            "brush size range must ascend, got $minSizeIndex..$maxSizeIndex"
        }
    }

    /**
     * Screen position that selects [sizeIndex] on the calibrated track.
     * Linear along the centreline and clamped to the calibrated range, so out-of-range indices
     * degrade to the nearest end instead of dispatching an off-track gesture.
     */
    fun pointFor(sizeIndex: Int): ScreenPoint {
        val clamped = sizeIndex.coerceIn(minSizeIndex, maxSizeIndex)
        val fraction = (clamped - minSizeIndex).toFloat() / (maxSizeIndex - minSizeIndex)
        val s = track.start
        val e = track.end
        return ScreenPoint(
            s.xPx + (e.xPx - s.xPx) * fraction,
            s.yPx + (e.yPx - s.yPx) * fraction,
        )
    }

    /** Index a touch at [point] corresponds to, for round-tripping a captured calibration. */
    fun sizeIndexFor(point: ScreenPoint): Int {
        val dx = track.end.xPx - track.start.xPx
        val dy = track.end.yPx - track.start.yPx
        val squared = dx * dx + dy * dy
        val t = ((point.xPx - track.start.xPx) * dx + (point.yPx - track.start.yPx) * dy) / squared
        val fraction = t.coerceIn(0f, 1f)
        return minSizeIndex + fraction.times((maxSizeIndex - minSizeIndex)).roundToInt()
    }
}
```

`CanvasBounds.kt`
```kotlin
/** Screen-pixel rectangle of the calibrated drawing area. Invariants: on-screen origin and positive area. */
data class CanvasBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    init {
        require(left >= 0 && top >= 0) { "canvas origin must be on-screen, got (left=$left, top=$top)" }
        require(right > left && bottom > top) { "canvas must have positive area, got ${right - left}x${bottom - top}" }
    }

    val widthPx: Int get() = right - left
    val heightPx: Int get() = bottom - top

    fun contains(point: ScreenPoint): Boolean =
        point.xPx >= left && point.xPx <= right && point.yPx >= top && point.yPx <= bottom
}
```

`CanvasConfiguration.kt`
```kotlin
/** Calibrated drawing area of the target app. */
data class CanvasConfiguration(val bounds: CanvasBounds)
```

`ColorPaletteConfiguration.kt`
```kotlin
/**
 * Screen-pixel tap targets of the palette, listed in the order they appear on screen.
 * The list position IS the contract: [DrawingPath.colorIndex] selects `colorLocations[colorIndex]`,
 * so re-ordering a calibration silently re-maps every colour. Capture order must follow the target
 * app's own swatch order, and the count must cover the largest colorIndex the drawing can produce.
 */
data class ColorPaletteConfiguration(val colorLocations: List<ScreenPoint>) {
    init {
        require(colorLocations.isNotEmpty()) { "a calibrated palette needs at least one swatch" }
    }

    val size: Int get() = colorLocations.size

    fun locationFor(colorIndex: Int): ScreenPoint {
        require(colorIndex in colorLocations.indices) {
            "colorIndex $colorIndex is outside the calibrated palette 0..${colorLocations.lastIndex}"
        }
        return colorLocations[colorIndex]
    }

    fun allInside(screen: ScreenMetrics): Boolean = colorLocations.all { it.inside(screen) }
}
```

`DrawingCategory.kt`
```kotlin
/**
 * Catalogue sections of the template library.
 * User-supplied artwork is not a category: it is a [DrawingProject] sourced from [ProjectSource.Image].
 */
enum class DrawingCategory { COUPLES, FAMILY, CUTE_DOODLES, PORTRAITS, ROMANTIC, MINIMAL, SEASONAL }
```

`DrawingComplexity.kt`
```kotlin
/**
 * Detail tier of a drawing. Carries NO pricing: token costs live in
 * `com.doodleflow.core.domain.pricing.TokenPricing`.
 */
enum class DrawingComplexity { SIMPLE, MEDIUM, DETAILED, HIGH_DETAIL }
```

`DrawingConfiguration.kt`
```kotlin
/**
 * Everything the drawing engine needs from calibration: the calibrated geometry of one target canvas.
 * Contains no target-application identity — the engine is driven by pixels and timings only.
 */
data class DrawingConfiguration(
    val canvas: CanvasConfiguration,
    val palette: ColorPaletteConfiguration,
    val brush: BrushConfiguration,
)
```

`DrawingExecutionConfiguration.kt`
```kotlin
/**
 * Complete execution settings for one run: tempo, dynamics, ordering and pauses.
 * Kept separate from [DrawingConfiguration] because this is a user preference, while that is
 * device calibration — the two change for different reasons and are persisted differently.
 * Obtain the canonical values for a [DrawingSpeed] from
 * `com.doodleflow.core.domain.execution.SpeedProfiles.forSpeed`.
 */
data class DrawingExecutionConfiguration(
    val speed: DrawingSpeed,
    val timing: StrokeTiming,
    val order: StrokeOrder = StrokeOrder.TEMPLATE,
    /** Hold-off after finishing a stroke, before selecting the next colour or size. */
    val pauseAfterPathMillis: Long = 0L,
    /** Extra hold-off after a palette tap, letting the target app commit the colour. */
    val pauseAfterColorChangeMillis: Long = 0L,
    /** Extra hold-off after a brush-size drag, letting the target app commit the size. */
    val pauseAfterBrushChangeMillis: Long = 0L,
) {
    init {
        require(pauseAfterPathMillis >= 0) { "pauseAfterPathMillis cannot be negative" }
        require(pauseAfterColorChangeMillis >= 0) { "pauseAfterColorChangeMillis cannot be negative" }
        require(pauseAfterBrushChangeMillis >= 0) { "pauseAfterBrushChangeMillis cannot be negative" }
    }
}
```

`DrawingFailure.kt`
```kotlin
/** Why a run stopped early. Machine-readable so UI can localise and telemetry can group. */
enum class DrawingFailure {
    /** Calibration is missing, off-screen, or was captured on a different display configuration. */
    CALIBRATION_INVALID,

    /** The gesture dispatcher (accessibility service) is not connected. */
    DISPATCHER_UNAVAILABLE,

    /** The platform refused the gesture (duration/stroke limits, or the user cancelled it). */
    DISPATCH_REJECTED,

    /** The calibrated canvas stopped accepting input, e.g. the target app navigated away. */
    CANVAS_NOT_READY,

    /** The run was interrupted by process death or the app was killed mid-stroke. */
    INTERRUPTED,
}
```

`DrawingPath.kt`
```kotlin
/**
 * One continuous stroke, in DRAWING space.
 * [colorIndex] indexes [ColorPaletteConfiguration.colorLocations] and [brushSizeIndex] is a brush
 * size within [BrushConfiguration.minSizeIndex]..[BrushConfiguration.maxSizeIndex]; both are resolved
 * to pixels by the drawing engine, never stored as pixels here.
 */
data class DrawingPath(
    val points: List<DrawingPoint>,
    val colorIndex: Int = 0,
    val brushSizeIndex: Int = 0,
) {
    init {
        require(points.size >= 2) { "a stroke needs at least two points to be dispatched, got ${points.size}" }
        require(colorIndex >= 0) { "colorIndex must be non-negative, got $colorIndex" }
        require(brushSizeIndex >= 0) { "brushSizeIndex must be non-negative, got $brushSizeIndex" }
    }

    val pointCount: Int get() = points.size
}
```

`DrawingPoint.kt`
```kotlin
/**
 * Point in DRAWING space: normalized to 0.0..1.0 relative to the drawing area
 * (origin top-left, x right, y down). Never holds screen pixels; see [ScreenPoint].
 */
data class DrawingPoint(val x: Float, val y: Float) {
    init {
        require(x in 0f..1f && y in 0f..1f) { "drawing point must be normalized 0..1, got ($x, $y)" }
    }
}
```

`DrawingProgress.kt`
```kotlin
/**
 * Execution state of one drawing run. Terminal states are [State.COMPLETED], [State.STOPPED],
 * [State.CANCELLED] and [State.FAILED]; failures carry a [DrawingFailure] instead of raising through the Flow.
 */
data class DrawingProgress(
    val completedPaths: Int,
    val totalPaths: Int,
    val state: State,
    val failure: DrawingFailure? = null,
    /** Optional non-localised diagnostic shown alongside [failure]; never a substitute for it. */
    val detail: String? = null,
) {
    init {
        require(totalPaths >= 0) { "totalPaths cannot be negative, got $totalPaths" }
        require(completedPaths in 0..totalPaths) { "completedPaths $completedPaths outside 0..$totalPaths" }
        require((state == State.FAILED) == (failure != null)) {
            "only State.FAILED carries a failure, and State.FAILED requires one"
        }
        require(detail == null || failure != null) { "detail is only meaningful with a failure" }
    }

    enum class State { IDLE, RUNNING, PAUSED, COMPLETED, STOPPED, CANCELLED, FAILED }

    companion object {
        val IDLE = DrawingProgress(0, 0, State.IDLE)
    }
}
```

`DrawingProject.kt`
```kotlin
/**
 * A user-owned drawing that can be saved, listed and reloaded.
 * [complexity] is the single authority for what the run costs: charge `TokenPricing.costFor(project.complexity)`
 * and never re-derive a price from the strokes. The strokes themselves are persisted through
 * `DrawingRepository.saveDrawing(projectId, ...)` and reloaded with `loadDrawing(projectId)`; this model
 * carries no storage path, so Dev 4 owns the on-disk format.
 */
data class DrawingProject(
    val id: String,
    val name: String,
    val source: ProjectSource,
    val style: DrawingStyle,
    val complexity: DrawingComplexity,
    val createdAtMillis: Long,
    val updatedAtMillis: Long = createdAtMillis,
) {
    init {
        require(id.isNotBlank()) { "project id must not be blank" }
        require(name.isNotBlank()) { "project name must not be blank" }
        require(updatedAtMillis >= createdAtMillis) {
            "updatedAtMillis ($updatedAtMillis) cannot precede createdAtMillis ($createdAtMillis)"
        }
    }
}
```

`DrawingSpeed.kt`
```kotlin
/**
 * Named execution tempo chosen by the user.
 * Concrete timings come from `com.doodleflow.core.domain.execution.SpeedProfiles`; never invent numbers here.
 */
enum class DrawingSpeed { FAST, NATURAL, DETAILED }
```

`DrawingStyle.kt`
```kotlin
/** Artistic rendering of a drawing; selects the extraction pipeline in [com.doodleflow.core.domain.engine.ImageProcessingEngine]. */
enum class DrawingStyle { SKETCH, LINE_ART, MONOCHROME, CARTOON }
```

`DrawingTemplate.kt`
```kotlin
/**
 * A curated, library-shipped artwork entry.
 * This is metadata for grid rendering only: the strokes themselves are addressed by [id] and loaded
 * through `DrawingRepository.loadTemplateDrawing`, so listing a category never deserialises path blobs.
 * [thumbnailUri] is a display reference (`android.resource://`, `file://` or `content://`).
 * Premium templates are gated by [isPremium]; the token cost still comes only from
 * `TokenPricing.costFor(complexity)` and premium status never changes a price.
 */
data class DrawingTemplate(
    val id: String,
    val name: String,
    val category: DrawingCategory,
    val style: DrawingStyle,
    val complexity: DrawingComplexity,
    val thumbnailUri: String,
    val isPremium: Boolean = false,
) {
    init {
        require(id.isNotBlank()) { "template id must not be blank" }
        require(name.isNotBlank()) { "template name must not be blank" }
        require(thumbnailUri.isNotBlank()) { "template must reference a thumbnail" }
    }
}
```

`GestureStroke.kt`
```kotlin
/**
 * A single screen-space polyline to replay as one touch gesture, produced by the drawing engine
 * from a [DrawingPath] plus calibration. This is the only type the accessibility layer consumes,
 * which keeps the target application out of the execution engine.
 */
data class GestureStroke(
    val points: List<ScreenPoint>,
    val durationMillis: Long,
) {
    init {
        require(points.size >= 2) { "a gesture needs at least two points, got ${points.size}" }
        require(durationMillis > 0) { "gesture duration must be positive, got $durationMillis" }
    }
}
```

`ImageInput.kt`
```kotlin
/** Platform-neutral image reference; [uri] is a content/file URI string. */
data class ImageInput(
    val uri: String,
    val widthPx: Int,
    val heightPx: Int,
) {
    init {
        require(uri.isNotBlank()) { "image input needs a uri" }
        require(widthPx > 0 && heightPx > 0) { "image size must be positive, got ${widthPx}x$heightPx" }
    }

    val aspectRatio: Float get() = widthPx.toFloat() / heightPx.toFloat()
}
```

`OverlayCalibration.kt`
```kotlin
/**
 * Everything captured in the overlay calibration flow. All coordinates are screen pixels tied to [screen].
 * A calibration is only ever usable while [isValidFor] holds and [liesWithinScreen] holds; both are
 * re-checked by `OverlayCalibrationManager.validateCalibration()` before every run.
 */
data class OverlayCalibration(
    val screen: ScreenMetrics,
    val canvas: CanvasConfiguration,
    val palette: ColorPaletteConfiguration,
    val brush: BrushConfiguration,
    val calibratedAtMillis: Long,
) {
    /**
     * False as soon as the display configuration changes: rotation swaps width/height,
     * a display-size setting changes densityDpi, and another screen changes both.
     */
    fun isValidFor(current: ScreenMetrics): Boolean = screen == current

    /** Guards against stored coordinates that no longer address the recorded screen. */
    fun liesWithinScreen(): Boolean {
        val b = canvas.bounds
        if (b.right > screen.widthPx || b.bottom > screen.heightPx) return false
        if (!palette.allInside(screen)) return false
        return brush.track.start.inside(screen) && brush.track.end.inside(screen)
    }
}
```

`ProcessedDrawing.kt`
```kotlin
/**
 * Engine-agnostic result of image processing: the strokes that reproduce a source, in drawing space.
 * Deliberately carries no complexity and no token price. [com.doodleflow.core.domain.pricing.TokenPricing]
 * is the only pricing authority and it is keyed by `DrawingProject.complexity`, so a processed drawing
 * can never disagree with what was charged for it.
 */
data class ProcessedDrawing(
    val paths: List<DrawingPath>,
    val aspectRatio: Float,
) {
    init {
        require(paths.isNotEmpty()) { "a processed drawing must contain at least one stroke" }
        require(aspectRatio > 0f && aspectRatio.isFinite()) { "aspectRatio must be positive and finite, got $aspectRatio" }
    }

    val pathCount: Int get() = paths.size
    val pointCount: Int get() = paths.sumOf { it.pointCount }
}
```

`ProcessingConfiguration.kt`
```kotlin
/**
 * How [com.doodleflow.core.domain.engine.ImageProcessingEngine] should turn an image into strokes.
 * [complexity] here is a processing input only; the price of a run is read from the project it belongs to.
 */
data class ProcessingConfiguration(
    val style: DrawingStyle = DrawingStyle.LINE_ART,
    val complexity: DrawingComplexity = DrawingComplexity.MEDIUM,
    val targetWidth: Int = 1080,
    val targetHeight: Int = 1080,
    val invert: Boolean = false,
) {
    init {
        require(targetWidth > 0 && targetHeight > 0) {
            "processing target must be positive, got ${targetWidth}x$targetHeight"
        }
    }
}
```

`ProjectSource.kt`
```kotlin
/** Where a project's artwork came from. Exactly one origin is representable by construction. */
sealed interface ProjectSource {
    /** Derived from a library template; [templateId] is a [DrawingTemplate.id]. */
    data class Template(val templateId: String) : ProjectSource {
        init { require(templateId.isNotBlank()) { "template source needs a template id" } }
    }

    /** Derived from a user-picked image; [imageUri] is a `content://` or `file://` URI. */
    data class Image(val imageUri: String) : ProjectSource {
        init { require(imageUri.isNotBlank()) { "image source needs a uri" } }
    }
}
```

`ReservationOutcome.kt`
```kotlin
/**
 * Result of [com.doodleflow.core.domain.repository.TokenRepository.reserveTokens].
 * Modelled as a sealed type so a caller cannot forget the insufficient-balance case the way a bare
 * `Boolean` allowed, and so "already paid" is distinguishable from "cannot pay".
 */
sealed interface ReservationOutcome {
    /** A new hold was created; [TokenReservation.amount] was debited from the available balance. */
    data class Reserved(val reservation: TokenReservation) : ReservationOutcome

    /**
     * [reserveTokens] was called again with a `referenceId` that already exists AND the same amount, so
     * nothing was debited. The returned reservation is the original one, in whatever state it reached:
     * - PENDING: still held. The caller owns a valid entitlement and may start the run.
     * - COMMITTED: an earlier run of this reference already finished and was charged. Re-running it under
     *   the same reference is a fresh execution with no payment behind it, so it must be refused.
     * - RELEASED or EXPIRED: the hold was returned; the caller must reserve under a NEW reference.
     */
    data class Replayed(val reservation: TokenReservation) : ReservationOutcome

    /**
     * The `referenceId` already exists but was reserved for a different amount, which means the caller's
     * view of the price is stale (complexity changed between attempts). No tokens moved and the caller
     * must not start the run. The repository never adjusts a hold, and never charges the difference.
     */
    data class Conflict(
        val reservation: TokenReservation,
        val requested: Int,
    ) : ReservationOutcome

    /** Not enough available balance. No row was written and no tokens moved. */
    data class Insufficient(val requested: Int, val available: Int) : ReservationOutcome
}
```

`ScreenMetrics.kt`
```kotlin
/** Display characteristics captured with a calibration; [widthPx]/[heightPx] are pixels in the current rotation. */
data class ScreenMetrics(
    val widthPx: Int,
    val heightPx: Int,
    val densityDpi: Int,
) {
    init {
        require(widthPx > 0 && heightPx > 0) { "screen size must be positive, got ${widthPx}x$heightPx" }
        require(densityDpi > 0) { "densityDpi must be positive, got $densityDpi" }
    }
}
```

`ScreenPoint.kt`
```kotlin
/**
 * Point in SCREEN space, in physical pixels (origin top-left). Used only by calibration data.
 * Never store dp: the accessibility gesture API consumes pixels.
 */
data class ScreenPoint(val xPx: Float, val yPx: Float) {
    init {
        require(xPx >= 0f && yPx >= 0f) { "screen point must be non-negative pixels, got ($xPx, $yPx)" }
    }

    fun inside(screen: ScreenMetrics): Boolean = xPx < screen.widthPx && yPx < screen.heightPx
}
```

`StrokeEasing.kt`
```kotlin
/** How a stroke's per-point interval changes across the stroke, i.e. its acceleration profile. */
enum class StrokeEasing {
    /** Constant interval. */
    CONSTANT,

    /** Slow at both ends, fastest in the middle — reads like a natural pen stroke. */
    EASE_IN_OUT,

    /** Starts slowly then accelerates. */
    ACCELERATE,

    /** Decelerates into the end of the stroke, useful before a colour or brush change. */
    DECELERATE,
}
```

`StrokeOrder.kt`
```kotlin
/** The order in which strokes of a [ProcessedDrawing] are replayed. */
enum class StrokeOrder {
    /** Exactly the stored order — preserves how the artwork was drawn. */
    TEMPLATE,

    /** Fewest points first; front-loads visible progress. */
    SHORTEST_FIRST,

    /** Groups strokes by colour, minimising palette taps. */
    COLOR_GROUPED,
}
```

`StrokeTiming.kt`
```kotlin
/**
 * Per-stroke gesture dynamics. All durations are wall-clock milliseconds; the engine converts them into
 * `Path` + `GestureDescription` timings and must never exceed the platform's gesture duration or
 * simultaneous-stroke limits.
 */
data class StrokeTiming(
    val strokeDurationMillis: Long,
    val minPointIntervalMillis: Long,
    val maxPointIntervalMillis: Long,
    val easing: StrokeEasing,
    /** Fractional +/- timing noise applied to each interval, 0..0.5; makes replay look hand-drawn. */
    val jitterFraction: Float,
) {
    init {
        require(strokeDurationMillis > 0) { "strokeDurationMillis must be positive, got $strokeDurationMillis" }
        require(minPointIntervalMillis > 0) { "minPointIntervalMillis must be positive, got $minPointIntervalMillis" }
        require(maxPointIntervalMillis >= minPointIntervalMillis) {
            "maxPointIntervalMillis ($maxPointIntervalMillis) must be >= min ($minPointIntervalMillis)"
        }
        require(jitterFraction in 0f..0.5f) { "jitterFraction must be within 0..0.5, got $jitterFraction" }
    }
}
```

`TokenBalance.kt`
```kotlin
/**
 * Token position at a point in time.
 * [available] is spendable now; [reserved] is held by in-flight runs and is neither available nor spent.
 * A run's tokens leave [available] at reservation time, so an interrupted run can never oversell the balance.
 */
data class TokenBalance(
    val available: Int,
    val reserved: Int = 0,
) {
    init {
        require(available >= 0) { "available balance cannot be negative, got $available" }
        require(reserved >= 0) { "reserved balance cannot be negative, got $reserved" }
    }

    /** Everything the account has ever been credited with and not yet spent. */
    val gross: Int get() = available + reserved
}
```

`TokenReservation.kt`
```kotlin
/**
 * Lifecycle of a token hold.
 * [PENDING] holds tokens out of [TokenBalance.available]; [COMMITTED] is a final spend;
 * [RELEASED] returned them; [EXPIRED] is a sweep of a PENDING hold whose run died without finishing.
 * COMMITTED, RELEASED and EXPIRED are terminal.
 */
enum class ReservationState { PENDING, COMMITTED, RELEASED, EXPIRED }

/**
 * A hold against the balance, created by `TokenRepository.reserveTokens`.
 * [referenceId] is unique across all reservations (the execution-attempt id, never the bare project id) and is what
 * makes reserving idempotent: a replay with the same reference returns the existing reservation
 * instead of debiting twice.
 * [expiresAtMillis] bounds how long a crashed run can strand tokens; the sweep only ever RELEASEs,
 * it never invents credit.
 */
data class TokenReservation(
    val id: String,
    val referenceId: String,
    val amount: Int,
    val state: ReservationState,
    val createdAtMillis: Long,
    val expiresAtMillis: Long,
) {
    init {
        require(id.isNotBlank()) { "reservation id must not be blank" }
        require(referenceId.isNotBlank()) { "reservation referenceId must not be blank" }
        require(amount > 0) { "a reservation must hold a positive amount, got $amount" }
        require(expiresAtMillis > createdAtMillis) {
            "expiresAtMillis ($expiresAtMillis) must be after createdAtMillis ($createdAtMillis)"
        }
    }

    fun isStale(nowMillis: Long): Boolean = state == ReservationState.PENDING && nowMillis >= expiresAtMillis
}
```

`TokenTransaction.kt`
```kotlin
/**
 * Ledger entries that can move the available balance. There is deliberately no refund type:
 * a committed spend is final, and only an uncommitted hold is ever returned via [RELEASE].
 */
enum class TokenTransactionType { GRANT, TOP_UP, RESERVE, RELEASE }

/**
 * Append-only ledger row. [deltaAvailable] is the signed effect on [TokenBalance.available]:
 * GRANT/TOP_UP/RELEASE are positive, RESERVE is negative.
 * `available == sum(deltaAvailable)`, so the balance is always reconstructable from the ledger.
 * A RESERVE row and its [TokenReservation] are written in the same database transaction.
 */
data class TokenTransaction(
    val id: String,
    val referenceId: String,
    val type: TokenTransactionType,
    val deltaAvailable: Int,
    val timestampMillis: Long,
) {
    init {
        require(referenceId.isNotBlank()) { "a ledger row must carry a referenceId" }
        when (type) {
            TokenTransactionType.GRANT, TokenTransactionType.TOP_UP, TokenTransactionType.RELEASE ->
                require(deltaAvailable > 0) { "${type.name} must credit tokens, got $deltaAvailable" }
            TokenTransactionType.RESERVE ->
                require(deltaAvailable < 0) { "RESERVE must debit tokens, got $deltaAvailable" }
        }
    }
}
```


### Repository interfaces: `com.doodleflow.core.domain.repository`

`CalibrationRepository.kt`
```kotlin
import com.doodleflow.core.model.OverlayCalibration
import kotlinx.coroutines.flow.Flow

/** Storage for the single active overlay calibration. Implementation lives in `:core:data`. */
interface CalibrationRepository {
    suspend fun saveCalibration(calibration: OverlayCalibration)

    suspend fun getCalibration(): OverlayCalibration?

    suspend fun clearCalibration()

    /** Emits the stored calibration, and null after it is cleared. Never completes. */
    fun observeCalibration(): Flow<OverlayCalibration?>
}
```

`DrawingRepository.kt`
```kotlin
import com.doodleflow.core.model.DrawingCategory
import com.doodleflow.core.model.DrawingProject
import com.doodleflow.core.model.DrawingTemplate
import com.doodleflow.core.model.ProcessedDrawing
import kotlinx.coroutines.flow.Flow

/**
 * Catalogue of bundled artwork and the user's saved projects.
 * Metadata and stroke data are deliberately loaded separately: browsing a library must not deserialise
 * every path blob, so listing returns [DrawingTemplate]/[DrawingProject] rows and the strokes come from
 * the `load*` calls.
 *
 * Implementations live in `:core:data`. Dev 4 owns the storage format for stroke data.
 */
interface DrawingRepository {
    /** Templates, optionally filtered by [category]; null means all categories. Never completes. */
    fun observeTemplates(category: DrawingCategory? = null): Flow<List<DrawingTemplate>>

    suspend fun getTemplate(templateId: String): DrawingTemplate?

    /** Strokes referenced by a template, or null when the template is unknown or its data is missing. */
    suspend fun loadTemplateDrawing(templateId: String): ProcessedDrawing?

    /** Project rows newest-first, enough for a library grid. Never completes. */
    fun observeProjects(): Flow<List<DrawingProject>>

    suspend fun getProject(projectId: String): DrawingProject?

    /** Insert or replace by [DrawingProject.id], bumping `updatedAtMillis`. */
    suspend fun saveProject(project: DrawingProject)

    suspend fun deleteProject(projectId: String)

    /** Strokes saved for a project, or null when nothing was saved yet. */
    suspend fun loadDrawing(projectId: String): ProcessedDrawing?

    /**
     * Replaces a project's strokes. Keep this in one transaction with any metadata write so a project
     * never lists without reloadable drawing data.
     */
    suspend fun saveDrawing(projectId: String, drawing: ProcessedDrawing)
}
```

`TokenRepository.kt`
```kotlin
import com.doodleflow.core.domain.pricing.TokenPricing
import com.doodleflow.core.model.ReservationOutcome
import com.doodleflow.core.model.TokenBalance
import com.doodleflow.core.model.TokenReservation
import com.doodleflow.core.model.ReservationState
import com.doodleflow.core.model.TokenTransaction
import kotlinx.coroutines.flow.Flow

/**
 * Token accounting behind a two-phase reservation lifecycle, so a run that dies mid-way can neither
 * silently charge nor silently strand tokens.
 *
 * Reserve debits the available balance into a hold. [commitReservation] makes it a final spend.
 * [releaseReservation] hands an uncommitted hold back. There is no refund path: a committed spend is
 * final, and the only credit-raising operations are GRANT, TOP_UP and releasing an outstanding hold.
 *
 * Implementation lives in `:core:data` (Dev 4). Callers are `:core:domain` use cases (Dev 3); ViewModels
 * must not call this repository directly. All functions are safe to call from the main thread.
 *
 * ## Guarantees Dev 4 must provide
 * - **Atomic.** A reserve debits the balance and writes its ledger row plus reservation row in one
 *   database transaction. Never "read balance, check, write balance" across suspension points.
 * - **Idempotent per referenceId.** `referenceId` is unique across reservations (enforced by a UNIQUE
 *   index). Replaying a reserve moves no tokens; a differing amount is a [ReservationOutcome.Conflict],
 *   never a top-up of the difference.
 * - **No double charging.** Commit only transitions PENDING. Committing an already-COMMITTED id returns
 *   true; committing a RELEASED or EXPIRED id returns false rather than charging again.
 * - **No fake refunds.** Release can only return what a PENDING hold still has, capped at that amount.
 * - **Derivable balance.** `available == sum(TokenTransaction.deltaAvailable)` at all times.
 */
interface TokenRepository {
    /** Emits the current balance on collection and on every change. Never completes. */
    fun observeBalance(): Flow<TokenBalance>

    suspend fun getBalance(): TokenBalance

    /**
     * Debits [amount] from the available balance into a hold identified by [referenceId].
     *
     * [referenceId] is the durable execution reference: it must be reproducible after process death, so
     * the caller generates it once, persists its project association before reserving, and reuses it
     * for that run's whole life. See the settlement matrix in `docs/CONTRACT_CHECKPOINT.md`.
     *
     * Returns [ReservationOutcome.Insufficient] without writing anything when the available balance is
     * too low, and [ReservationOutcome.Conflict] when the reference exists with a different amount.
     */
    suspend fun reserveTokens(
        amount: Int,
        referenceId: String,
        ttlMillis: Long = TokenPricing.RESERVATION_TTL_MILLIS,
    ): ReservationOutcome

    /**
     * Makes a PENDING hold final. True when the hold is COMMITTED afterwards; false for an unknown,
     * RELEASED or EXPIRED id.
     * The only correct call site is after the engine reports
     * [com.doodleflow.core.model.DrawingProgress.State.COMPLETED].
     */
    suspend fun commitReservation(reservationId: String): Boolean

    /**
     * Returns a hold's tokens to the available balance.
     * True when the hold's tokens are not spent afterwards (PENDING released, or already RELEASED/EXPIRED);
     * false for an unknown or COMMITTED id. Call on every non-completed end: STOPPED, CANCELLED, FAILED.
     */
    suspend fun releaseReservation(reservationId: String): Boolean

    suspend fun findReservationByReference(referenceId: String): TokenReservation?

    suspend fun getReservation(reservationId: String): TokenReservation?

    /** Every hold currently in [ReservationState.PENDING]. */
    suspend fun getPendingReservations(): List<TokenReservation>

    /**
     * Releases every PENDING hold and returns how many were released.
     * Dev 3 invokes this once at process startup, behind a barrier before any run may start.
     * Never invoke during live execution or before each reserve: it also releases active holds.
     */
    suspend fun releasePendingReservations(): Int

    /**
     * Releases PENDING holds whose `expiresAtMillis` has passed, for a run that hung without ever
     * finishing in a live process. Returns the number released. [releasePendingReservations] is the
     * broader startup-only sweep; Dev 3 invokes this time-bounded sweep before each reserve.
     */
    suspend fun expireStaleReservations(nowMillis: Long): Int

    /** Credits [TokenPricing.INITIAL_FREE_TOKENS] exactly once, idempotent by reference. */
    suspend fun grantInitialBalance(): Boolean

    /** Ledger rows, newest first. */
    fun observeTransactions(limit: Int): Flow<List<TokenTransaction>>
}
```


### Engine interfaces: `com.doodleflow.core.domain.engine`

`DrawingExecutionEngine.kt`
```kotlin
import com.doodleflow.core.model.DrawingConfiguration
import com.doodleflow.core.model.DrawingExecutionConfiguration
import com.doodleflow.core.model.DrawingProgress
import com.doodleflow.core.model.ProcessedDrawing
import kotlinx.coroutines.flow.Flow

/**
 * Replays a [ProcessedDrawing] as touch gestures on the current screen.
 *
 * Target-application agnostic by contract: it receives normalised strokes plus already-calibrated
 * pixel geometry, and never takes a package name, a screen-coordinate constant, or any
 * Instagram-specific notion. Everything device- and target-specific lives behind
 * [OverlayCalibrationManager] and `com.doodleflow.core.domain.access.GestureDispatcher`.
 *
 * Implementations live in `:engine:drawing`.
 */
interface DrawingExecutionEngine {
    /**
     * Starts a run and returns once it is running; progress arrives through [observeProgress].
     * [configuration] supplies calibrated pixel geometry, [execution] supplies tempo, ordering and pauses
     * (normally from `SpeedProfiles.forSpeed`).
     * Throws `DoodleFlowException.DrawingExecution` when the run cannot start (invalid calibration,
     * dispatcher not connected). Failures during the run surface as
     * [DrawingProgress.State.FAILED] with a [com.doodleflow.core.model.DrawingFailure], never as a Flow error.
     * Calling this while a run is RUNNING or PAUSED throws
     * `DoodleFlowException.DrawingExecution`: one engine instance hosts at most one run, and that is the
     * contract-level double-start guard. Callers must not attempt to serialize it themselves.
     */
    suspend fun startDrawing(
        drawing: ProcessedDrawing,
        configuration: DrawingConfiguration,
        execution: DrawingExecutionConfiguration,
    )

    /** RUNNING to PAUSED. No-op in any other state. */
    suspend fun pauseDrawing()

    /** PAUSED to RUNNING. No-op in any other state. */
    suspend fun resumeDrawing()

    /**
     * Graceful halt: finishes the stroke in flight, then ends in
     * [DrawingProgress.State.STOPPED] with partial output kept.
     */
    suspend fun stopDrawing()

    /**
     * Immediate abort: stops dispatching at the next opportunity and ends in
     * [DrawingProgress.State.CANCELLED]. Partial output is discarded, but the canvas is left where the
     * finger stopped, so callers should treat the target canvas as dirty.
     */
    suspend fun cancelDrawing()

    /** Latest run state; a new collector immediately receives it, initially IDLE. Never completes. */
    fun observeProgress(): Flow<DrawingProgress>
}
```

`ImageProcessingEngine.kt`
```kotlin
import com.doodleflow.core.model.ImageInput
import com.doodleflow.core.model.ProcessedDrawing
import com.doodleflow.core.model.ProcessingConfiguration

/**
 * Turns a source image into normalised strokes, with no knowledge of screens, calibration or gestures.
 * Implementations live in `:engine:image`.
 */
interface ImageProcessingEngine {
    /**
     * @throws com.doodleflow.core.common.DoodleFlowException.ImageProcessing when the uri cannot be read,
     * the decode fails, or the source yields no usable strokes.
     */
    suspend fun processImage(input: ImageInput, configuration: ProcessingConfiguration): ProcessedDrawing
}
```

`OverlayCalibrationManager.kt`
```kotlin
import com.doodleflow.core.model.OverlayCalibration

/**
 * Captures, stores, and re-validates the on-screen calibration, and invalidates it when the display
 * configuration changes. Implementations live in `:engine:drawing`; persistence goes through
 * [com.doodleflow.core.domain.repository.CalibrationRepository].
 */
interface OverlayCalibrationManager {
    /** Persists a calibration captured on the current display. */
    suspend fun saveCalibration(calibration: OverlayCalibration)

    /** The stored calibration, or null when nothing has been captured. */
    suspend fun getCalibration(): OverlayCalibration?

    suspend fun clearCalibration()

    /**
     * False when there is no calibration, when the current display no longer matches
     * `calibration.screen`, or when a stored point lies outside the recorded screen.
     * Must return false rather than throw, so a caller can branch on it before charging tokens.
     */
    suspend fun validateCalibration(): Boolean

    /**
     * [validateCalibration] plus the stored value in one step, for a caller that needs both.
     * Null means "not usable", with the reason left to [validateCalibration] or the logs.
     */
    suspend fun getValidCalibration(): OverlayCalibration?
}
```


### Gesture dispatch: `com.doodleflow.core.domain.access`

`AccessibilityStatus.kt`
```kotlin
/** Whether the gesture-dispatch back end is usable right now. See `docs/ACCESSIBILITY_INTEGRATION.md`. */
enum class AccessibilityStatus {
    /** The service is not in the user's enabled-accessibility-services list. */
    NOT_ENABLED,

    /** Enabled in system settings but not bound yet (after enabling, or after a system kill). */
    ENABLED_NOT_CONNECTED,

    /** Bound and accepting gestures. */
    CONNECTED,
}
```

`DispatchOutcome.kt`
```kotlin
/** Result of one [GestureDispatcher.dispatch], mirroring `GestureResultCallback`. */
sealed interface DispatchOutcome {
    /** The gesture ran to completion. */
    data object Completed : DispatchOutcome

    /**
     * The platform cancelled the gesture. [byUser] mirrors `onCancelled(isCancelledByUser)`:
     * true when the user interrupted it (e.g. the accessibility shortcut), false when the system did
     * (event-stream timeout, another window taking over).
     */
    data class Cancelled(val byUser: Boolean) : DispatchOutcome

    /** The gesture never entered the queue: service disconnected, or the stroke exceeded platform limits. */
    data object NotDispatched : DispatchOutcome
}
```

`GestureDispatcher.kt`
```kotlin
import com.doodleflow.core.model.GestureStroke
import kotlinx.coroutines.flow.Flow

/**
 * The only way anything in DoodleFlow puts a touch on screen, so that `:engine:drawing` never touches
 * `AccessibilityService`, `GestureDescription`, or any target-app detail.
 *
 * The implementation is the `AccessibilityService` subclass in `:feature:overlay` (`service/`, owned by
 * Dev 5) and is bound with Hilt there; `:engine:drawing` injects only this interface.
 * See `docs/ACCESSIBILITY_INTEGRATION.md` for the manifest, metadata and permission flow.
 */
interface GestureDispatcher {
    /** Current usability. Emits the current value on collection and on every connect or disconnect. */
    fun observeStatus(): Flow<AccessibilityStatus>

    fun currentStatus(): AccessibilityStatus

    /** Cheap pre-flight check; equivalent to `currentStatus() == CONNECTED`. */
    fun isReady(): Boolean

    /**
     * Replays [stroke] as one continuous touch and suspends until it finishes.
     * Implementations must split any stroke that exceeds the platform's per-gesture path-length or
     * duration limits, and must never report [DispatchOutcome.Completed] for a gesture that was not run.
     */
    suspend fun dispatch(stroke: GestureStroke): DispatchOutcome

    /** Best-effort release of the finger if the platform allows it; safe to call when idle. */
    fun cancelActiveStroke()
}
```


### Execution profiles: `com.doodleflow.core.domain.execution`

`SpeedProfiles.kt`
```kotlin
import com.doodleflow.core.model.DrawingExecutionConfiguration
import com.doodleflow.core.model.DrawingSpeed
import com.doodleflow.core.model.StrokeEasing
import com.doodleflow.core.model.StrokeOrder
import com.doodleflow.core.model.StrokeTiming

/**
 * Canonical timings for the three user-facing speeds. Owner: Architect. Dev 3 and Dev 5 read these
 * instead of inventing numbers; changing a value is an architecture change request.
 *
 * [StrokeTiming.strokeDurationMillis] is the base duration for a stroke spanning the full canvas
 * diagonal. The drawing engine scales it linearly by the stroke's own length, then clamps the resulting
 * per-point interval into the min/max range, so long strokes stay slow and short ones stay legible.
 */
object SpeedProfiles {
    fun forSpeed(speed: DrawingSpeed): DrawingExecutionConfiguration = when (speed) {
        DrawingSpeed.FAST -> DrawingExecutionConfiguration(
            speed = DrawingSpeed.FAST,
            timing = StrokeTiming(
                strokeDurationMillis = 180L,
                minPointIntervalMillis = 8L,
                maxPointIntervalMillis = 20L,
                easing = StrokeEasing.CONSTANT,
                jitterFraction = 0.15f,
            ),
            order = StrokeOrder.COLOR_GROUPED,
            pauseAfterPathMillis = 0L,
            pauseAfterColorChangeMillis = 40L,
            pauseAfterBrushChangeMillis = 40L,
        )

        DrawingSpeed.NATURAL -> DrawingExecutionConfiguration(
            speed = DrawingSpeed.NATURAL,
            timing = StrokeTiming(
                strokeDurationMillis = 420L,
                minPointIntervalMillis = 16L,
                maxPointIntervalMillis = 45L,
                easing = StrokeEasing.EASE_IN_OUT,
                jitterFraction = 0.25f,
            ),
            order = StrokeOrder.TEMPLATE,
            pauseAfterPathMillis = 60L,
            pauseAfterColorChangeMillis = 120L,
            pauseAfterBrushChangeMillis = 120L,
        )

        DrawingSpeed.DETAILED -> DrawingExecutionConfiguration(
            speed = DrawingSpeed.DETAILED,
            timing = StrokeTiming(
                strokeDurationMillis = 900L,
                minPointIntervalMillis = 28L,
                maxPointIntervalMillis = 80L,
                easing = StrokeEasing.EASE_IN_OUT,
                jitterFraction = 0.10f,
            ),
            order = StrokeOrder.TEMPLATE,
            pauseAfterPathMillis = 140L,
            pauseAfterColorChangeMillis = 260L,
            pauseAfterBrushChangeMillis = 260L,
        )
    }
}
```


### Pricing: `com.doodleflow.core.domain.pricing`

`TokenPricing.kt`
```kotlin
import com.doodleflow.core.model.DrawingComplexity

/**
 * Single source of truth for token economics. UI, ViewModels and engines must call this, never hard-code
 * costs, and no model may carry a price of its own.
 *
 * The amount to reserve for a run is always `TokenPricing.costFor(project.complexity)`, read from the
 * [com.doodleflow.core.model.DrawingProject] that owns the run — not from the processed strokes, which
 * deliberately carry no complexity or cost.
 */
object TokenPricing {
    const val INITIAL_FREE_TOKENS: Int = 50

    /** Initial-balance ledger reference; reuse it so the grant is idempotent across launches. */
    const val INITIAL_GRANT_REFERENCE: String = "initial-grant"

    /**
     * How long a PENDING hold may strand tokens before [com.doodleflow.core.domain.repository.TokenRepository.expireStaleReservations]
     * releases it. Must comfortably exceed the longest plausible run ([DrawingSpeed.DETAILED]).
     */
    const val RESERVATION_TTL_MILLIS: Long = 30L * 60L * 1000L

    fun costFor(complexity: DrawingComplexity): Int = when (complexity) {
        DrawingComplexity.SIMPLE -> 3
        DrawingComplexity.MEDIUM -> 7
        DrawingComplexity.DETAILED -> 15
        DrawingComplexity.HIGH_DETAIL -> 25
    }
}
```


### Shared infrastructure: `com.doodleflow.core.common`

`DoodleFlowException.kt`
```kotlin
/** Root of all expected, domain-level failures thrown by suspend contracts. */
sealed class DoodleFlowException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class ImageProcessing(message: String, cause: Throwable? = null) : DoodleFlowException(message, cause)
    class DrawingExecution(message: String, cause: Throwable? = null) : DoodleFlowException(message, cause)
    class Calibration(message: String, cause: Throwable? = null) : DoodleFlowException(message, cause)
}
```

`navigation/DoodleFlowRoutes.kt`
```kotlin
/**
 * The cross-feature address book. Features cannot depend on each other, so a screen that wants to open
 * another feature's screen with an id needs these names to live below the features.
 *
 * Base route strings are defined here once; each feature's `<NAME>_ROUTE` constant must be assigned from
 * this object rather than repeating the literal. The optional query arguments let a blank new-project
 * entry and a template- or project-scoped entry share one destination, so the existing no-argument
 * `EDITOR_ROUTE` string keeps working as a navigation target.
 */
object DoodleFlowRoutes {
    const val HOME = "home"
    const val LIBRARY = "library"
    const val EDITOR = "editor"
    const val OVERLAY = "overlay"
    const val SETTINGS = "settings"

    const val ARG_TEMPLATE_ID = "templateId"
    const val ARG_PROJECT_ID = "projectId"

    /**
     * Pattern to register in `NavGraphBuilder.editorScreen()`, with both arguments nullable so the
     * bare `editor` route still matches.
     */
    const val EDITOR_PATTERN = "editor?templateId={templateId}&projectId={projectId}"

    /** Builds an editor destination; omitting both ids yields the plain new-project route. */
    fun editor(templateId: String? = null, projectId: String? = null): String = buildString {
        append(EDITOR)
        templateId?.let { append("?templateId=").append(encode(it)) }
        projectId?.let {
            append(if (templateId == null) "?projectId=" else "&projectId=").append(encode(it))
        }
    }

    private const val UNRESERVED =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"

    /** Percent-encodes the characters that would otherwise break a route query. */
    private fun encode(value: String): String = buildString {
        for (byte in value.toByteArray()) {
            val ch = byte.toInt().toChar()
            if (ch in UNRESERVED) append(ch) else {
                val v = byte.toInt() and 0xFF
                append('%').append(v.toString(16).padStart(2, '0').uppercase())
            }
        }
    }
}
```

`permission/PermissionEntryPoints.kt`
```kotlin
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * Entry points for the runtime and special-access permissions this app needs.
 * Lives in `:core:common` rather than `:app` so every feature module can reach it through
 * `:core:domain`, which exposes `:core:common` as an `api` dependency.
 * These helpers only build intents and read state; the permission *flows* are UI and owned by Dev 2.
 */
object PermissionEntryPoints {
    const val NOTIFICATION_PERMISSION = "android.permission.POST_NOTIFICATIONS"

    fun canDrawOverlays(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun overlayPermissionIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName))

    /** System accessibility screen; the user must toggle our service on there. Cannot be automated. */
    fun accessibilitySettingsIntent(): Intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)

    fun requiresNotificationPermission(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun areNotificationsEnabled(context: Context): Boolean =
        if (!requiresNotificationPermission()) {
            true
        } else {
            context.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() ?: false
        }

    fun notificationSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

    /**
     * Whether [service] appears in the user's enabled-accessibility-services list.
     * Enabled in settings is not the same as bound: still check
     * `GestureDispatcher.currentStatus() == CONNECTED` before dispatching.
     */
    fun isAccessibilityServiceEnabled(context: Context, service: ComponentName): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false

        val shortForm = service.flattenToShortString()
        val qualifiedForm = service.flattenToString()
        return enabled.split(':').any { raw ->
            val entry = Uri.decode(raw)
            entry.equals(shortForm, ignoreCase = true) || entry.equals(qualifiedForm, ignoreCase = true)
        }
    }
}
```
