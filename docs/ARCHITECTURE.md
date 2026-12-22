# Architecture

Kotlin, Jetpack Compose, Hilt, Room, coroutines. One activity. Every module is an Android library except `:app`.

## Modules

| Module | Contains |
|---|---|
| `:app` | Application, activity, navigation host, bottom bar, splash |
| `:core:model` | Plain data types. No Android, no logic beyond validation |
| `:core:common` | Routes, permission helpers, exchange files (camera and share), user-facing exceptions |
| `:core:domain` | Repository and engine interfaces, use cases, token prices, drawing speeds |
| `:core:database` | Room: projects, tokens, calibration |
| `:core:data` | Repository implementations, stroke files, the bundled template catalogue |
| `:core:designsystem` | Theme, icons, shared Compose components |
| `:engine:image` | Photo and template to strokes |
| `:engine:drawing` | Strokes to timed gestures |
| `:feature:*` | Screens and view models: home, library (Explore), editor (import, editor, progress), creations, settings, overlay |

Features and engines depend only on `:core:*` abstractions, never on each other or on `:core:data`.
`scripts/verify_module_dependencies.py` enforces this. Features navigate with the routes in `DoodleFlowRoutes`.

## From picture to strokes

`DrawingSource` (photo or template) + `ProcessingConfiguration` (style, complexity, invert, size)
→ `RenderDrawingUseCase` → `ImageProcessingEngine` → `ProcessedDrawing`.

A `ProcessedDrawing` is a list of polylines in **drawing space** (0..1 on both axes) plus an aspect ratio. Colour
is an index into `InkColor`; brush size is an index from 0 to `BrushConfiguration.MAX_SIZE_INDEX`. Pixels exist only
in `OverlayCalibration` and in what `StrokeMapper` derives from it.

Photos: decode → smooth → Canny edges with thresholds taken from the picture → follow edges into chains → simplify
→ keep the most significant chains for the chosen complexity → add hatching for the shaded styles. It is plain
Kotlin, so it is unit-tested without a device and adds no native libraries.

Templates live in `core/data/src/main/assets/templates.txt`; the format is described at the top of the file.

## Tokens

- `TokenPricing` is the only place with amounts.
- Previews are free. *Generate Drawing* costs tokens; saving, sharing and drawing a creation on a canvas are free.
- Spending has two phases: hold → save the drawing → commit. Failure or cancellation returns the hold. Holds left by a
  killed process are returned by `AppStartup` on the next launch, before anything can be spent.
- The balance is the sum of an append-only ledger. It is stored on the device and is not tamper-proof: selling tokens
  needs Play Billing and a server that owns the balance.

## Drawing on another app's canvas

See [ACCESSIBILITY_INTEGRATION.md](ACCESSIBILITY_INTEGRATION.md).

## Data on the device

- Room database: project metadata, token ledger and holds, last canvas placement.
- One stroke file per creation, written atomically.
- Shared preferences: theme, name, drawing speed.
- Nothing is uploaded. The app does not request the internet permission.

The database is version 1 and has never shipped. From the first release on, every schema change needs a migration.
