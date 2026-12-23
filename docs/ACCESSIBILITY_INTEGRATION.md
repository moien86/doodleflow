# Drawing on another app's canvas

Android lets an app touch another app only through an `AccessibilityService` that the user switches on. DoodleFlow uses
the public `dispatchGesture` API: no root, no hidden APIs, no attempt to look like a human hand.

## What the service may do

Declared in `feature/overlay/src/main/res/xml/accessibility_service.xml`:

- perform gestures;
- receive "another window came to the front" events, used to pause;
- **not** read window content.

Overlay windows use `TYPE_ACCESSIBILITY_OVERLAY`, so "display over other apps" is not requested.

## Parts

| Class | Role |
|---|---|
| `OverlaySession` | State of one trip: waiting (bubble) ⇄ menu → placing → (capturing tools) → drawing. No Android types, unit-tested |
| `DoodleFlowAccessibilityService` | Connects the platform to the session |
| `PlacementFrame` | The drawing while fingers move, resize, turn and stretch it; keeps it on the screen |
| `DrawingPlacement` (`:core:model`) | Where the drawing goes: centre, width, height, rotation. Turns drawing space into screen pixels |
| `OverlayWindows` | Shows the window that belongs to the session's stage |
| `AccessibilityGestureDispatcher` | One stroke at a time through `dispatchGesture` |
| `GestureDrawingEngine` (`:engine:drawing`) | Order, timing, pause, resume, stop |

## Rules that are easy to break

- Injected touches land on the topmost window, including ours. The placement window must be gone before the first
  stroke, and the control bar must not cover the canvas or a tool (`ControlPlacement`).
- A finger on the screen cancels the gesture in flight. The engine pauses and redraws that stroke after resuming.
  Touching the pause button does this too, so a click right after such a pause must not resume.
- The run pauses when another app comes to the front. Resuming accepts the app that is in front.
- The preview and the run both get their positions from `DrawingPlacement.toScreen`. Never scale or turn either of them
  in another way, or the strokes will not land where the user saw them. `CanvasRunTest` compares the two.
- Coordinates are physical pixels of the full display. Any rotation or display change invalidates them.
- No position is hard-coded for a particular app. The user marks the canvas, colours and brush slider.

## Before publishing

- Google Play restricts the accessibility API. The app shows a disclosure before opening the settings
  (`AccessibilityDisclosure`); Play also needs a declaration, a video, and may still refuse this use.
- The target app's terms may forbid automated input. That is a product decision, not a technical one.
- On Android 13+ a sideloaded app must first be allowed "restricted settings" in its app info page before its
  accessibility service can be switched on.
