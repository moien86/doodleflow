# Module Ownership

Developer numbering follows the original brief: **Dev 2** Compose UI, **Dev 3** MVVM / domain / ViewModels / UseCases, **Dev 4** Room and data layer, **Dev 5** drawing engine and Android overlay execution. **Architect** is Agent 01.

| Module | Owner | Others may |
|---|---|---|
| `:app` | Architect | Nothing; request changes. Features are already wired. |
| `:core:common` | Architect | Add utilities via change request |
| `:core:model` | Architect (**frozen**) | Nothing without a contract change |
| `:core:domain` | Dev 3 | Dev 3 adds UseCases and `pricing` logic. Interfaces under `repository/` and `engine/` and the `TokenPricing` values are **frozen** (Architect). |
| `:core:database` | Dev 4 | n/a |
| `:core:data` | Dev 4 | n/a |
| `:core:designsystem` | Dev 2 | Others consume only |
| `:feature:home`, `:feature:library`, `:feature:editor`, `:feature:settings` | Dev 2 (UI), Dev 3 (ViewModels) | Coordinate on the `ui/` vs `viewmodel/` packages |
| `:feature:overlay` | Dev 2 (UI) with Dev 5 (overlay service and window management) | Dev 5 owns `service/` |
| `:engine:image` | Dev 5 | n/a |
| `:engine:drawing` | Dev 5 | n/a |

## Frozen shared infrastructure (Architect approval required)
`settings.gradle.kts`, root `build.gradle.kts`, `gradle/libs.versions.toml`, `gradle.properties`, wrapper files, `app/` module, `core/model/**`, `core/common/**`, `core/domain/.../repository/**`, `core/domain/.../engine/**`, `TokenPricing`, `scripts/**`, `docs/ARCHITECTURE_CONTRACT.md`.

## Free to edit inside your own module
Everything else in the module you own, including its `build.gradle.kts` for module-internal needs, provided no new project dependency violates the dependency rules and no new library is introduced (request it instead).
