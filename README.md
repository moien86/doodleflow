# DoodleFlow

Turn anything into art. DoodleFlow is an Android app that turns a photo or a template into a line drawing made of real
strokes. You can save it, share it, or let the app draw it stroke by stroke on the canvas of another app.

## What works

- **Create from image** – gallery or camera, four styles, four levels of detail, live preview. Everything runs on the phone.
- **Templates** – 15 bundled drawings in five categories, with search.
- **My Creations** – rename, favorite, sort, search, delete, export as PNG, share.
- **Draw on a canvas** – place the drawing over any app, optionally show it the colours and brush slider, then start,
  pause or stop. Needs the accessibility service.
- **Tokens** – 250 to start with; a drawing costs 30 to 60.
- Light, dark and system theme.

Not there yet: buying tokens (needs Play Billing and a server) and online accounts.

## Build

Needs JDK 17 or newer and the Android SDK with platform 35.

```
./gradlew assembleDebug
./gradlew testDebugUnitTest
python3 scripts/verify_module_dependencies.py
```

## Documentation

- [Architecture](docs/ARCHITECTURE.md)
- [Drawing on another app's canvas](docs/ACCESSIBILITY_INTEGRATION.md), including what to settle before publishing

Third-party assets: [Lucide icons](docs/licenses/Lucide-ISC.txt) (ISC), [Inter](docs/licenses/Inter-OFL.txt) (SIL OFL).
