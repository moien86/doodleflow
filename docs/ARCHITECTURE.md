# Architecture

The app: Kotlin, Jetpack Compose, Hilt, Room, coroutines. One activity. Every module is an Android library except `:app`.
The optional server and dashboard in `server/` and `admin/` are described in [SERVER.md](SERVER.md).

## Modules

| Module | Contains |
|---|---|
| `:app` | Application, activity, navigation host, bottom bar, splash |
| `:core:model` | Plain data types. No Android, no logic beyond validation |
| `:core:common` | Routes, permission helpers, exchange files (camera and share), user-facing exceptions |
| `:core:domain` | Repository and engine interfaces, use cases, token prices, drawing speeds |
| `:core:database` | Room: projects, tokens, calibration, usage events that wait to be sent |
| `:core:data` | Repository implementations, stroke files, the template catalogue, the server client |
| `:core:designsystem` | Theme, icons, shared Compose components |
| `:engine:image` | Photo and template to strokes |
| `:engine:drawing` | Strokes to timed gestures |
| `:engine:billing` | Payments in Myket |
| `:feature:*` | Screens and view models: home, library (Explore), editor (import, editor, progress), creations, settings, overlay |

Features and engines depend only on `:core:*` abstractions, never on each other or on `:core:data`.
`scripts/verify_module_dependencies.py` enforces this. Features navigate with the routes in `DoodleFlowRoutes`.

## From picture to strokes

`DrawingSource` (photo or template) + `ProcessingConfiguration` (style, complexity, quality, invert, size)
→ `RenderDrawingUseCase` → `ImageProcessingEngine` → `ProcessedDrawing`.

A `ProcessedDrawing` is a list of polylines in **drawing space** (0..1 on both axes) plus an aspect ratio. Colour
is an index into `InkColor`; brush size is an index from 0 to `BrushConfiguration.MAX_SIZE_INDEX`. Pixels exist only
in `OverlayCalibration` and in what `DrawingPlacement` makes of a drawing: it moves, sizes, stretches and turns the points.

Photos go through `PhotoTracer`, which has a pipeline for each `DrawingQuality`:

| Quality | Working size | How |
|---|---|---|
| Max | 768 px | Smooth, Canny edges with thresholds taken from the picture, follow edges into lines, diagonal hatching |
| Ultra | 1152 px | Edge-preserving smoothing and local contrast, edges found at two scales, tone in several layers of hatching |
| Ultra Max | 1600 px | Lines from a flow-based difference of Gaussians, which stay connected along contours; shading that follows the form; finer lines around faces. Black ink on white only |

All of them keep the most significant lines for the chosen complexity. Previews use a smaller size of the same
pipeline. On phones that give an app less than 256 MB, Ultra Max works at the size of Ultra. It is plain Kotlin, so it is
unit-tested without a device and adds no native libraries.

Ultra Max drawings are marked `isBlackAndWhite`: they are stored without colour and exported without anti-aliasing, so
the picture file has exactly two colours. On the screen the edges of lines are smoothed.

`GenerateDrawingUseCase` reports the stages of the engine as they begin, with the lines found so far. The progress
screen animates those; nothing on it is timed or invented. It draws everything at once when animations are off.

Templates live in `core/data/src/main/assets/templates.txt`; the format is described at the top of the file. With a
server, the app downloads the published list in the same format and keeps it for offline use.

## Tokens

- `TokenPricing` is the only place with amounts.
- Previews are free. *Generate Drawing* costs tokens; saving, sharing and drawing a creation on a canvas are free.
- Spending has two phases: hold → save the drawing → commit. Failure or cancellation returns the hold. Holds left by a
  killed process are returned by `AppStartup` on the next launch, before anything can be spent.
- The balance is the sum of an append-only ledger. It is stored on the device and is not tamper-proof, so
  tokens are not sold.

## Premium

- `Premium` in `:core:domain` is the only place that decides what is locked. Nothing is locked in builds that do not sell it.
- `PremiumPlan` has the products. A plan is a single payment with an end, because Myket has no subscriptions.
- `MyketStore` speaks the in-app billing protocol (version 3) over AIDL and accepts only what Myket signed.
  `PaymentActivity` is invisible and receives the answer of the payment page.
- The end is the time of purchase plus the days of the plan. The purchase stays in Myket unconsumed until the same plan
  is bought again; this is what brings Premium back on another phone.
- `PremiumRepositoryImpl` asks Myket whenever the app comes to the front, then the server if there is one. Only a clear
  "no" from the server ends Premium; without an answer the last known end counts.
- `scripts/test_premium.sh` runs the release app against a stand-in for Myket: locked, bought, open.

## Drawing on another app's canvas

See [ACCESSIBILITY_INTEGRATION.md](ACCESSIBILITY_INTEGRATION.md).

## Data on the device

- Room database: project metadata, token ledger and holds, last canvas placement.
- One stroke file per creation, written atomically.
- Shared preferences: theme, name, drawing speed, consent to statistics.
- Photos, drawings and names never leave the phone. Without a server address the app makes no requests at all; with
  one, it downloads templates and, only after consent, reports statistics ([SERVER.md](SERVER.md)).

The database is version 2. Every schema change needs a migration in `Migrations.kt`; the schemas are in
`core/database/schemas`.
