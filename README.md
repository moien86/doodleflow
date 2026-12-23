# DoodleFlow

Turn anything into art. DoodleFlow is an Android app that turns a photo or a template into a line drawing made of real
strokes. You can save it, share it, or let the app draw it stroke by stroke on the canvas of another app.

## What works

- **Create from image** – gallery or camera, four styles, four levels of detail, live preview. Three
  quality levels: Max, Ultra, and Ultra Max, which is strictly black and white. Everything runs on the phone.
- **Watch it being drawn** – the progress screen shows the real steps of the work and draws the lines as they are found.
- **Templates** – 66 bundled drawings in six categories, most of them for couples, including love notes in Persian and English, with search.
- **My Creations** – rename, favorite, sort, search, delete, export as PNG, share.
- **Draw on a canvas** – place the drawing over any app, move, resize, rotate or stretch it with your
  fingers, optionally show it the colours and brush slider, then start, pause or stop. Needs the accessibility service.
- **Tokens** – 250 to start with; a drawing costs 30 to 60.
- **Premium** – unlimited drawings, the two higher quality levels and all templates for 30 or 365 days, sold in Myket.
  Only in release builds that were given a Myket key; otherwise nothing is locked.
- Light, dark and system theme.
- **Dashboard** – usage statistics of people who agreed to share them, and template management, on your own server.

Not there yet: online accounts, and selling in other stores.

## Build

Needs JDK 17 or newer and the Android SDK with platform 35.

```
./gradlew assembleDebug
./gradlew testDebugUnitTest lintDebug
scripts/test_premium.sh
python3 scripts/verify_module_dependencies.py
```

The app never goes online unless it is built with the address of a server: `-Pdoodleflow.serverUrl=https://admin.example.com`.

## Documentation

- [Architecture](docs/ARCHITECTURE.md)
- [Server and dashboard](docs/SERVER.md): what is collected, the protocol, security
- [Putting the dashboard on a VPS](docs/DEPLOYMENT.md)
- [Selling Premium in Myket](docs/SELLING.md), step by step
- [Drawing on another app's canvas](docs/ACCESSIBILITY_INTEGRATION.md), including what to settle before publishing

Third-party assets: [Lucide icons](docs/licenses/Lucide-ISC.txt) (ISC), [Inter](docs/licenses/Inter-OFL.txt) (SIL OFL),
[OpenMoji](docs/licenses/OpenMoji-CC-BY-SA-4.0.txt) (CC BY-SA 4.0), and lettering traced from
[Vazirmatn](docs/licenses/Vazirmatn-OFL.txt) and [Dancing Script](docs/licenses/DancingScript-OFL.txt) (SIL OFL).

Templates adapted from OpenMoji (all by the OpenMoji project, openmoji.org) were converted to pen strokes, recolored and
combined into scenes. Those adapted drawings in `core/data/src/main/assets/templates.txt` stay under CC BY-SA 4.0.
