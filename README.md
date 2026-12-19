# DoodleFlow

Android app that converts photos or built-in templates into simulated drawing gestures inside Instagram Direct's drawing canvas. Package: `com.doodleflow`. Min SDK 26.

## Architecture
Kotlin, Jetpack Compose, MVVM + Clean Architecture, Hilt, Room, Coroutines/Flow, Navigation Compose, OpenCV. All versions live in `gradle/libs.versions.toml`.

## Modules and ownership
| Module | Purpose | Owner |
|---|---|---|
| `:app` | Application, MainActivity, Hilt, global navigation, permissions | Architect |
| `:core:common` | Shared utilities | Architect |
| `:core:model` | Shared models (contracts) | Architect (frozen) |
| `:core:domain` | Repository + engine interfaces, UseCases | Dev 3 |
| `:core:database` | Room | Dev 4 |
| `:core:data` | Repository implementations | Dev 4 |
| `:core:designsystem` | Theme and shared Compose components | Dev 2 |
| `:feature:home/library/editor/settings` | UI + ViewModels | Dev 2 / Dev 3 |
| `:feature:overlay` | Floating overlay UI | Dev 2 / Dev 5 |
| `:engine:image` | OpenCV image-to-paths | Dev 5 |
| `:engine:drawing` | Gesture execution | Dev 5 |

## Documentation
- `docs/ARCHITECTURE_CONTRACT.md` authoritative contracts (models, interfaces, conventions)
- `docs/MODULE_OWNERSHIP.md`, `docs/INTEGRATION_GUIDE.md`, `docs/OPEN_SOURCE_EVALUATION.md`
- `agent-reports/architecture-report.md` audit and build status

## Dependency rules
- `:app` assembles everything.
- features -> `:core:domain`, `:core:model`, `:core:designsystem`; `:feature:overlay` also -> `:engine:drawing`.
- `:core:domain` -> `:core:model`, `:core:common`
- `:core:data` -> `:core:domain`, `:core:database`, `:core:model`
- `:core:database` -> `:core:model`, `:core:common`
- `:engine:image`, `:engine:drawing` -> `:core:domain`, `:core:model`, `:core:common`
- No cycles. Do not rename shared contracts in `core.model`, `core.domain.repository`, `core.domain.engine`.

## Build commands
```
python3 scripts/verify_module_dependencies.py
./gradlew assembleDebug        # Windows: gradlew.bat assembleDebug
```
Requires JDK 17+ and the Android SDK (platform 35). The Gradle wrapper (8.9) is committed.
