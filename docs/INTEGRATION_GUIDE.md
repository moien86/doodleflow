# Integration Guide

## Build and verification
```
gradle wrapper files are committed: use ./gradlew (Windows: gradlew.bat)
python3 scripts/verify_module_dependencies.py   # dependency directions, namespaces, cycles
./gradlew assembleDebug                         # full build (needs JDK 17+ and Android SDK 35)
./gradlew :core:domain:compileDebugKotlin       # single module
python3 scripts/build_contract_appendix.py      # regenerate docs/ARCHITECTURE_CONTRACT.md after a contract change
```

## Adding an implementation (Hilt)
Each implementing module binds its own interfaces. Example for Dev 4 in `:core:data`:
```kotlin
@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {
    @Binds abstract fun drawingRepository(impl: DrawingRepositoryImpl): DrawingRepository
    @Binds abstract fun tokenRepository(impl: TokenRepositoryImpl): TokenRepository
    @Binds abstract fun calibrationRepository(impl: CalibrationRepositoryImpl): CalibrationRepository
}
```
The same pattern applies to `ImageProcessingEngine` in `:engine:image` and `DrawingExecutionEngine` / `OverlayCalibrationManager` in `:engine:drawing`. `:app` aggregates all modules, so Hilt finds every binding without edits to `:app`.

## Adding a screen (Dev 2 / Dev 3)
1. Keep `<NAME>_ROUTE` and `NavGraphBuilder.<name>Screen()` in `<feature>.navigation`; replace only the placeholder body.
2. ViewModels use `@HiltViewModel` and inject domain interfaces and UseCases, never data or engine classes.
3. Charge tokens through `TokenPricing.costFor(complexity)` and `TokenRepository.consumeTokens(...)`.

## Android components
Declare services (overlay, accessibility) and their permissions in the owning module's `AndroidManifest.xml`. `:app` already declares `SYSTEM_ALERT_WINDOW` and `POST_NOTIFICATIONS`. Permission helpers: `com.doodleflow.permissions.PermissionEntryPoints`.

## Change request process
To change a frozen file or contract declaration: write the proposal (what, why, impact on each owner) in `agent-reports/change-requests/<date>-<topic>.md`, get Architect approval, update the code, run `build_contract_appendix.py`, and record the reason in section 8 of the contract.

## Pull-request checklist
- [ ] `scripts/verify_module_dependencies.py` passes
- [ ] No renamed shared declarations; no duplicate classes
- [ ] No new library dependency (or an approved change request)
- [ ] Coordinates respect drawing (normalized) vs screen (pixels) types
- [ ] Token costs come only from `TokenPricing`
- [ ] Build executed and result recorded honestly
