# DoodleFlow Architecture Contract

**Status:** authoritative. Owner: Agent 01 (Architect). Package root: `com.doodleflow`. Changing anything in this document or in the files it embeds requires a change request (see `INTEGRATION_GUIDE.md`). The code in the appendix is generated from the source tree by `scripts/build_contract_appendix.py`; if the two ever disagree, the source files win and this document must be regenerated.

## 1. Coordinate conventions (never mix)
| Space | Type | Unit | Where it appears |
|---|---|---|---|
| **Drawing space** | `DrawingPoint(x, y)` | normalized `0.0..1.0`, origin top-left, y down | `DrawingPath`, `ProcessedDrawing`, `DrawingTemplate` |
| **Screen space** | `ScreenPoint(xPx, yPx)`, `CanvasBounds` (Int) | physical pixels, origin top-left | `OverlayCalibration`, `BrushConfiguration`, `ColorPaletteConfiguration`, `CanvasConfiguration` |

- The two spaces use **different types on purpose**; no function may accept one where the other is meant. Conversion happens in exactly one place: the drawing engine, immediately before dispatching gestures.
- Mapping: the drawing is fitted inside the canvas, preserving `ProcessedDrawing.aspectRatio`, centred (letterboxed). With canvas width `W = right - left` and height `H = bottom - top`, scale `s = min(W, H * aspectRatio)` gives drawn width `s` and height `s / aspectRatio`; `screenX = left + (W - s)/2 + x * s`, `screenY = top + (H - s/aspectRatio)/2 + y * s/aspectRatio`.
- **Calibration validity:** `OverlayCalibration.screen` (`ScreenMetrics`: width px, height px, densityDpi) records the display at calibration time. A calibration is valid only if the current display matches (rotation changes width/height; a display-size setting changes density) and all stored points lie within the screen. `validateCalibration()` must return `false` otherwise; it must not throw for an invalid calibration. Never store dp values.

## 2. Token pricing
Costs are **not** part of `DrawingComplexity`. The only place they exist is `com.doodleflow.core.domain.pricing.TokenPricing`.

| Complexity | Token cost |
|---|---|
| `SIMPLE` | 3 |
| `MEDIUM` | 7 |
| `DETAILED` | 15 |
| `HIGH_DETAIL` | 25 |

`TokenPricing.INITIAL_FREE_TOKENS = 50`. UI, ViewModels and engines must call `TokenPricing.costFor(...)`; hard-coded costs elsewhere are a contract violation.

## 3. Coroutine and Flow conventions
- Every one-shot operation that may block or do I/O is `suspend`. Observation is `Flow`. `startDrawing` and friends are `suspend` but return quickly.
- **Main-safety:** callers may invoke any contract function from the main thread. Implementations switch dispatchers internally (`withContext`).
- `observeTemplates`, `observeProjects`, `observeBalance` emit the current value on collection and re-emit on change, never complete on their own, and do not emit duplicates.
- `observeProgress()` has `StateFlow` semantics: a new collector immediately receives the latest `DrawingProgress` (initially `State.IDLE`).
- `CancellationException` is never swallowed or converted.
- Flows do not signal expected conditions as exceptions; they encode them in data (e.g. `DrawingProgress.State.FAILED` plus `failureReason`).

## 4. Error handling
- Expected, domain-level failures are subclasses of `com.doodleflow.core.common.DoodleFlowException` (`ImageProcessing`, `DrawingExecution`, `Calibration`), thrown from `suspend` functions.
- "Not found" is `null` (`getTemplate`, `getCalibration`). Insufficient tokens is `false` (`consumeTokens`), not an exception. An invalid calibration is `false` (`validateCalibration`).
- `startDrawing` returns once the run has started. It throws `DoodleFlowException.DrawingExecution` if it cannot start (e.g. calibration invalid, overlay not ready). Failures during the run surface as `State.FAILED` with `failureReason`.
- `pauseDrawing`, `resumeDrawing`, `stopDrawing` are idempotent and are no-ops when they do not apply.
- Unexpected exceptions (database corruption, programmer errors) propagate; ViewModels catch them at the boundary.
- `consumeTokens(amount, referenceId)` must be **idempotent per `referenceId`** (the same reference never charges twice) and must be atomic with the balance check. The typical `referenceId` is the project or run id.

## 5. Dependency rules
```
:app                -> everything
:feature:*          -> :core:domain, :core:model, :core:designsystem
:feature:overlay    -> additionally :engine:drawing
:core:domain        -> :core:model, :core:common
:core:data          -> :core:domain, :core:database, :core:model
:core:database      -> :core:model, :core:common
:engine:image       -> :core:domain, :core:model, :core:common
:engine:drawing     -> :core:domain, :core:model, :core:common
:core:model, :core:common, :core:designsystem -> (no project dependencies)
```
Enforced by `python3 scripts/verify_module_dependencies.py` (also checks namespaces, `settings.gradle.kts` includes and cycles). Run it before every merge.

## 6. Module ownership
See `MODULE_OWNERSHIP.md`.

## 7. Integration rules
1. Implementations of domain interfaces live in the owning module and are bound with Hilt `@Binds` in that module's own `@Module @InstallIn(SingletonComponent::class)`: repositories in `:core:data`, engines in `:engine:*`. `:app` is never edited to add a binding.
2. Features expose `fun NavGraphBuilder.<name>Screen()` and `const val <NAME>_ROUTE` in `<feature>.navigation`. `:app` already calls each one; keep the names.
3. Android components (services, receivers) are declared in the owning module's own `AndroidManifest.xml`; manifest merging assembles them.
4. No speculative duplicate classes; no renaming of shared declarations; no new library dependencies without a change request.

## 8. Naming changes versus the original baseline (documented per brief)
| Change | Reason |
|---|---|
| `DrawingComplexity` values `LOW/MEDIUM/HIGH` are now `SIMPLE/MEDIUM/DETAILED/HIGH_DETAIL`, and `tokenCost` was removed | Canonical four-tier pricing; pricing must live in the domain layer |
| Added `ScreenPoint` | `DrawingPoint` was documented as dual-use (normalized and pixels); the two spaces must be distinct types |
| Added `ScreenMetrics`; `OverlayCalibration.screen` | Calibration must account for screen dimensions and density |
| `DrawingProgress.failureReason` | Lets `State.FAILED` carry a reason without a Flow error |
| Added `DoodleFlowException` in `:core:common`, `TokenPricing` in `:core:domain` | Needed to make the error and pricing conventions enforceable |

## 9. Authoritative declarations (generated)


### Models: `com.doodleflow.core.model`

`BrushConfiguration.kt`
```kotlin
/** Screen-pixel location of the brush-size control, plus per-stroke timing. */
data class BrushConfiguration(
    val sizeControlLocation: ScreenPoint,
    val strokeDelayMs: Long = 16L,
)
```

`CanvasBounds.kt`
```kotlin
/** Screen-pixel rectangle of the target app's drawing canvas (left < right, top < bottom). */
data class CanvasBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
)
```

`CanvasConfiguration.kt`
```kotlin
data class CanvasConfiguration(val bounds: CanvasBounds)
```

`ColorPaletteConfiguration.kt`
```kotlin
/** Screen-pixel locations of the target app's palette swatches, indexed by [DrawingPath.colorIndex]. */
data class ColorPaletteConfiguration(val colorLocations: List<ScreenPoint>)
```

`DrawingCategory.kt`
```kotlin
enum class DrawingCategory { COUPLES, FAMILY, ANIMALS, NATURE, SYMBOLS, CUSTOM }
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
data class DrawingConfiguration(
    val canvas: CanvasConfiguration,
    val palette: ColorPaletteConfiguration,
    val brush: BrushConfiguration,
)
```

`DrawingPath.kt`
```kotlin
/** One continuous stroke. Points are normalized (0..1) relative to the drawing area. */
data class DrawingPath(
    val points: List<DrawingPoint>,
    val colorIndex: Int = 0,
    val brushSizeIndex: Int = 0,
)
```

`DrawingPoint.kt`
```kotlin
/**
 * Point in DRAWING space: normalized to 0.0..1.0 relative to the drawing area
 * (origin top-left, x right, y down). Never holds screen pixels; see [ScreenPoint].
 */
data class DrawingPoint(val x: Float, val y: Float)
```

`DrawingProgress.kt`
```kotlin
data class DrawingProgress(
    val completedPaths: Int,
    val totalPaths: Int,
    val state: State,
    val failureReason: String? = null,
) {
    enum class State { IDLE, RUNNING, PAUSED, COMPLETED, STOPPED, FAILED }
}
```

`DrawingProject.kt`
```kotlin
data class DrawingProject(
    val id: String,
    val name: String,
    val createdAtMillis: Long,
    val templateId: String? = null,
    val drawing: ProcessedDrawing? = null,
)
```

`DrawingTemplate.kt`
```kotlin
data class DrawingTemplate(
    val id: String,
    val name: String,
    val category: DrawingCategory,
    val complexity: DrawingComplexity,
    val paths: List<DrawingPath>,
)
```

`ImageInput.kt`
```kotlin
/** Platform-neutral image reference; [uri] is a content/file URI string. */
data class ImageInput(
    val uri: String,
    val widthPx: Int,
    val heightPx: Int,
)
```

`OverlayCalibration.kt`
```kotlin
/** Everything captured in the overlay calibration flow. All coordinates are screen pixels. */
data class OverlayCalibration(
    val screen: ScreenMetrics,
    val canvas: CanvasConfiguration,
    val palette: ColorPaletteConfiguration,
    val brush: BrushConfiguration,
    val calibratedAtMillis: Long,
)
```

`ProcessedDrawing.kt`
```kotlin
data class ProcessedDrawing(
    val paths: List<DrawingPath>,
    val aspectRatio: Float,
    val complexity: DrawingComplexity,
)
```

`ProcessingConfiguration.kt`
```kotlin
data class ProcessingConfiguration(
    val complexity: DrawingComplexity = DrawingComplexity.MEDIUM,
    val targetWidth: Int = 1080,
    val targetHeight: Int = 1080,
    val invert: Boolean = false,
)
```

`ScreenMetrics.kt`
```kotlin
/** Display characteristics at calibration time; a calibration is only valid for matching metrics. */
data class ScreenMetrics(
    val widthPx: Int,
    val heightPx: Int,
    val densityDpi: Int,
)
```

`ScreenPoint.kt`
```kotlin
/** Point in SCREEN space, in physical pixels (origin top-left). Used only by calibration data. */
data class ScreenPoint(val xPx: Float, val yPx: Float)
```

`TokenBalance.kt`
```kotlin
data class TokenBalance(val available: Int)
```

`TokenTransaction.kt`
```kotlin
data class TokenTransaction(
    val id: String,
    val amount: Int,
    val referenceId: String,
    val timestampMillis: Long,
)
```


### Repository interfaces: `com.doodleflow.core.domain.repository`

`CalibrationRepository.kt`
```kotlin
import com.doodleflow.core.model.OverlayCalibration

/** Persistence for overlay calibration. Method set was not specified in the brief; kept minimal. */
interface CalibrationRepository {
    suspend fun saveCalibration(calibration: OverlayCalibration)
    suspend fun getCalibration(): OverlayCalibration?
}
```

`DrawingRepository.kt`
```kotlin
import com.doodleflow.core.model.DrawingCategory
import com.doodleflow.core.model.DrawingProject
import com.doodleflow.core.model.DrawingTemplate
import kotlinx.coroutines.flow.Flow

interface DrawingRepository {
    fun observeTemplates(category: DrawingCategory?): Flow<List<DrawingTemplate>>
    suspend fun getTemplate(templateId: String): DrawingTemplate?
    suspend fun saveProject(project: DrawingProject)
    fun observeProjects(): Flow<List<DrawingProject>>
}
```

`TokenRepository.kt`
```kotlin
import com.doodleflow.core.model.TokenBalance
import kotlinx.coroutines.flow.Flow

interface TokenRepository {
    fun observeBalance(): Flow<TokenBalance>

    /** Returns true if the tokens were consumed, false if the balance was insufficient. */
    suspend fun consumeTokens(amount: Int, referenceId: String): Boolean
}
```


### Engine interfaces: `com.doodleflow.core.domain.engine`

`DrawingExecutionEngine.kt`
```kotlin
import com.doodleflow.core.model.DrawingConfiguration
import com.doodleflow.core.model.DrawingProgress
import com.doodleflow.core.model.ProcessedDrawing
import kotlinx.coroutines.flow.Flow

interface DrawingExecutionEngine {
    suspend fun startDrawing(drawing: ProcessedDrawing, configuration: DrawingConfiguration)
    suspend fun pauseDrawing()
    suspend fun resumeDrawing()
    suspend fun stopDrawing()
    fun observeProgress(): Flow<DrawingProgress>
}
```

`ImageProcessingEngine.kt`
```kotlin
import com.doodleflow.core.model.ImageInput
import com.doodleflow.core.model.ProcessedDrawing
import com.doodleflow.core.model.ProcessingConfiguration

interface ImageProcessingEngine {
    suspend fun processImage(input: ImageInput, configuration: ProcessingConfiguration): ProcessedDrawing
}
```

`OverlayCalibrationManager.kt`
```kotlin
import com.doodleflow.core.model.OverlayCalibration

interface OverlayCalibrationManager {
    suspend fun saveCalibration(calibration: OverlayCalibration)
    suspend fun getCalibration(): OverlayCalibration?
    suspend fun validateCalibration(): Boolean
}
```


### Pricing: `com.doodleflow.core.domain.pricing`

`TokenPricing.kt`
```kotlin
import com.doodleflow.core.model.DrawingComplexity

/** Single source of truth for token economics. UI and engines must call this, never hard-code costs. */
object TokenPricing {
    const val INITIAL_FREE_TOKENS: Int = 50

    fun costFor(complexity: DrawingComplexity): Int = when (complexity) {
        DrawingComplexity.SIMPLE -> 3
        DrawingComplexity.MEDIUM -> 7
        DrawingComplexity.DETAILED -> 15
        DrawingComplexity.HIGH_DETAIL -> 25
    }
}
```


### Errors: `com.doodleflow.core.common`

`DoodleFlowException.kt`
```kotlin
/** Root of all expected, domain-level failures thrown by suspend contracts. */
sealed class DoodleFlowException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class ImageProcessing(message: String, cause: Throwable? = null) : DoodleFlowException(message, cause)
    class DrawingExecution(message: String, cause: Throwable? = null) : DoodleFlowException(message, cause)
    class Calibration(message: String, cause: Throwable? = null) : DoodleFlowException(message, cause)
}
```
