# Agent 01 Architecture Report (2026-12-19)

## Corrections to the previous report
- It said 15 modules; the project has **14** (`:app` plus 13 library modules).
- It put token costs inside `DrawingComplexity` (LOW 5 / MEDIUM 10 / HIGH 20), which contradicted the required pricing. Fixed below.
- It let `DrawingPoint` mean both normalized and pixel coordinates. Fixed below.

## 1. Changes actually implemented
**Gradle foundation**
- Added `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar` (from the official `gradle/gradle` repository, tag `v8.9.0`; 43,504 bytes, SHA-256 `498495120a03…4f17`).
- Wrapper properties now pin `distributionSha256Sum=d725d707…cecab`. The Gradle 8.9 distribution I downloaded (from GitHub releases) hashes to exactly this value, and it matches the official published checksum as I remember it (not re-verified against gradle.org, which is unreachable here).
- Added Hilt, KSP and Navigation Compose to the five feature modules, and Hilt and KSP to both engine modules, so Developers 2-5 can add ViewModels and bindings without touching shared build files.

**Contracts**
- `DrawingComplexity` is now `SIMPLE / MEDIUM / DETAILED / HIGH_DETAIL` with no pricing.
- New `core.domain.pricing.TokenPricing` (3 / 7 / 15 / 25, `INITIAL_FREE_TOKENS = 50`).
- Split coordinate spaces: `DrawingPoint` (normalized only) and new `ScreenPoint` (pixels). Calibration types now use `ScreenPoint`.
- New `ScreenMetrics` (width, height, densityDpi); `OverlayCalibration.screen` added.
- `DrawingProgress.failureReason` added; `DoodleFlowException` added in `:core:common`.

**Navigation / app**
- Each feature exposes `<name>Screen()` and `<NAME>_ROUTE`; `DoodleFlowNavHost` in `:app` calls all five. The old `DoodleFlowDestination` was removed.

**Tooling and docs**
- `scripts/verify_module_dependencies.py` (dependency directions, namespaces, includes, cycles).
- `scripts/build_contract_appendix.py` (generates the code appendix of the contract from the sources).
- `docs/ARCHITECTURE_CONTRACT.md`, `docs/OPEN_SOURCE_EVALUATION.md`, `docs/MODULE_OWNERSHIP.md`, `docs/INTEGRATION_GUIDE.md`, updated `README.md`, this report.

**Audit result:** the module list, namespaces and dependency directions were already correct and were kept; no structural change was needed.

## 2. Changes not implemented
- No Hilt `@Module`s for repositories or engines (owners: Developers 4 and 5; pattern in the Integration Guide).
- No feature screens, image processing, drawing gestures, Room entities or DAOs.
- Dispatcher provider, logging and test dependencies were not added (not needed yet).
- GhostUser could not be evaluated (see below).
- Dependency license checks beyond Pathway's LICENSE were not done on actual artifacts.

## 3. Build tests actually executed
| Test | Result |
|---|---|
| `python3 scripts/verify_module_dependencies.py` | **Passed**: 14 modules, directions, namespaces, includes, no cycles |
| `kotlinc 2.0.21` over `:core:model`, `:core:common`, `:core:domain` | **Passed**, using a stub `Flow` interface because `kotlinx-coroutines` is not reachable. This type-checks the contracts only. |
| Gradle 8.9 `gradle help` (distribution loaded from GitHub) | **Failed at plugin resolution.** `settings.gradle.kts` and the version catalog parsed and the module includes resolved; `com.android.application:8.7.3` could not be downloaded. |
| `./gradlew help` | **Failed**: the wrapper cannot download its distribution from `services.gradle.org` |
| `./gradlew assembleDebug` | **Not run** (cannot pass without the above) |

**There is no successful Gradle sync or build.** `:app`, `:core:designsystem`, the feature modules, Hilt/KSP processing and the OpenCV dependency have never been compiled.

## 4. Build blockers
1. This sandbox has no network route to `services.gradle.org`, `dl.google.com`/`maven.google.com` or `repo.maven.apache.org`, so the wrapper distribution, the Android Gradle Plugin and all AndroidX/Hilt/Room/OpenCV artifacts cannot be fetched.
2. No Android SDK is installed here (`ANDROID_HOME` unset).
3. Versions (AGP 8.7.3, Gradle 8.9, Kotlin 2.0.21, KSP 2.0.21-1.0.28, Hilt 2.52, Compose BOM 2024.10.01, Room 2.6.1, OpenCV 4.9.0) were chosen from published compatibility knowledge and have **not** been resolved. The first real sync is the actual test.

## 5. Decisions requiring approval
1. **Rename of `DrawingComplexity` values and removal of `tokenCost`** (documented in contract section 8).
2. **New shared types** `ScreenPoint`, `ScreenMetrics`, `DoodleFlowException`, `TokenPricing`.
3. **Hilt, KSP and Navigation Compose added to feature and engine modules**, beyond the original "no unnecessary dependencies" guidance. Reason: independence.
4. **`consumeTokens` idempotent per `referenceId`**, a behavioural requirement for Developer 4.
5. **GhostUser:** the URL returns 404. Please provide the correct one.
6. **Product risks:** Instagram terms of service for automation, and Google Play's Accessibility API policy for gesture dispatch.
7. **Pathway rejected** for the foundation (arm64-only native library, no current need).

## 6. Exact files
Created or changed this session: all files under `docs/`, `agent-reports/`, `scripts/`, `gradlew`, `gradlew.bat`, `gradle/wrapper/*`, `README.md`; in `core/model`: `DrawingComplexity`, `DrawingPoint`, `ScreenPoint` (new), `ScreenMetrics` (new), `ColorPaletteConfiguration`, `BrushConfiguration`, `OverlayCalibration`, `DrawingProgress`, `CanvasBounds`; `core/domain/.../pricing/TokenPricing.kt` (new); `core/common/.../DoodleFlowException.kt` (new); `feature/*/build.gradle.kts` and `feature/*/.../navigation/*Navigation.kt` (new); `engine/*/build.gradle.kts`; `app/.../navigation/DoodleFlowNavHost.kt` (changed), `DoodleFlowDestination.kt` (deleted). The full tree is in `DoodleFlow.zip`.
