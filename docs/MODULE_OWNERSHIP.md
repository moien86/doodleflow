# Module Ownership

Developer numbering follows the original brief. Agent and Dev numbers refer to the same person throughout:

| Session | Role | Owns |
|---|---|---|
| Agent 01 | Architect | build infrastructure, `:core:model`, `:core:common`, contract interfaces, `:app` |
| Agent 02 / Dev 2 | Compose UI | `:core:designsystem`, feature `ui/` + `navigation/`, overlay controls UI |
| Agent 03 / Dev 3 | MVVM / domain | feature `viewmodel/`, `:core:domain` use cases, token coordinator |
| Agent 04 / Dev 4 | Room and data | `:core:database`, `:core:data` |
| Agent 05 / Dev 5 | Engines and platform | `:engine:image`, `:engine:drawing`, `:feature:overlay/service` |

| Module | Owner | Others may |
|---|---|---|
| `:app` | Architect | Nothing; request changes. Features are wired through per-module `navigation/` entry points. |
| `:core:common` | Architect (**frozen**) | Consume `DoodleFlowException`, `PermissionEntryPoints`, `DoodleFlowRoutes`. Add utilities via change request. |
| `:core:model` | Architect (**frozen**) | Nothing without a contract change. 31 files; invariants enforced by constructors and covered by `core/model/src/test`. |
| `:core:domain` | Dev 3 | Dev 3 adds `usecase/**` and coordinators. **Frozen:** `repository/**`, `engine/**`, `access/**`, `execution/SpeedProfiles.kt`, `pricing/TokenPricing.kt`. |
| `:core:database` | Dev 4 | n/a |
| `:core:data` | Dev 4 | Implements the frozen `repository/**` interfaces; may not widen them. |
| `:core:designsystem` | Dev 2 | Others consume only |
| `:feature:home`, `:feature:library`, `:feature:editor`, `:feature:settings` | Dev 2 (UI/navigation), Dev 3 (ViewModels) | Coordinate on the `ui/` vs `viewmodel/` package split. |
| `:feature:overlay` | Dev 2 (UI) with Dev 5 (service) | Dev 5 owns `service/` — the `AccessibilityService`, its manifest entry, `res/xml` metadata, and the `GestureDispatcher` binding. This module does **not** depend on `:engine:drawing`. |
| `:engine:image` | Dev 5 | Pure image work: no Android screen, no `GestureDispatcher`, no token knowledge. |
| `:engine:drawing` | Dev 5 | Implements `DrawingExecutionEngine` + `OverlayCalibrationManager`; consumes `GestureDispatcher`, never an `AccessibilityService` class. |

## Frozen shared infrastructure (Architect approval required)

`settings.gradle.kts`, root `build.gradle.kts`, `gradle/libs.versions.toml`, `gradle.properties`, wrapper
files, the `app/` module, `core/model/**`, `core/common/**`,
`core/domain/**/{repository,engine,access,pricing}/**`, `core/domain/**/execution/SpeedProfiles.kt`,
`scripts/**`, `docs/ARCHITECTURE_CONTRACT.md`, `docs/CONTRACT_CHECKPOINT.md`,
`docs/ACCESSIBILITY_INTEGRATION.md`.

## Free to edit inside your own module

Everything else in the module you own, including its `build.gradle.kts` for module-internal needs, provided
no new project dependency violates the dependency rules and no new library is introduced (request it
instead). Test dependencies (`kotlin-test`, `junit`, `kotlinx-coroutines-test`, `truth`) are already declared
where a module has a test source set — use the version catalog aliases rather than raw coordinates.
