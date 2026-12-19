# Accessibility Integration Contract

**Owner:** Agent 01 (Architect) defines this contract. **Implementation owner:** Agent 05 / Dev 5, in
`:feature:overlay`, package `com.doodleflow.feature.overlay.service`, directory already reserved by a
`.gitkeep`. Nobody else implements a gesture path; everything dispatches through `GestureDispatcher`.

DoodleFlow draws into another application's canvas by replaying touch gestures. The only supported,
non-root, non-privileged mechanism for that on Android is an `AccessibilityService` using the public
`GestureDescription` API. Nothing in this design uses hidden APIs, reflection into framework internals,
root, `INJECT_EVENTS`, shell input, or an emulator bridge. The user enabling our service in system
settings is the only elevation involved, it is visible, and it is revocable at any time.

## 1. Ownership

| Concern | Module | Owner |
|---|---|---|
| `GestureDispatcher` interface, `AccessibilityStatus`, `DispatchOutcome` | `:core:domain` (`access/`) | Architect — frozen |
| `AccessibilityService` subclass, its binding, and the gesture math that turns a `GestureStroke` into a `Path` | `:feature:overlay/service/` | Dev 5 |
| Overlay window hosting (`TYPE_ACCESSIBILITY_OVERLAY` or `TYPE_APPLICATION_OVERLAY`) | `:feature:overlay/service/` | Dev 5 |
| Permission status checks and settings intents | `:core:common/permission/PermissionEntryPoints` | Architect — frozen |
| Permission UI and the explanatory screen | `:feature:overlay/ui/`, `:feature:settings/` | Dev 2 |
| Reading `GestureDispatcher` to decide whether a run can start | `:core:domain` use cases | Dev 3 |
| `:app` manifest | `:app` | Architect — **do not add the service here**; it belongs to the overlay module |

## 2. Manifest requirements

Add to **`feature/overlay/src/main/AndroidManifest.xml`** (create it; `:app`'s manifest must not carry
these). Library manifests merge into the APK, so `:app` needs no change.

```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <!-- Not a runtime permission and not granted by the system: the user turns the service on in
         Settings > Accessibility. Declaring it is required for the entry to appear there. -->
    <uses-permission android:name="android.permission.BIND_ACCESSIBILITY_SERVICE"
        tools:ignore="ProtectedPermissions"
        xmlns:tools="http://schemas.android.com/tools" />

    <application>
        <service
            android:name="com.doodleflow.feature.overlay.service.DoodleFlowAccessibilityService"
            android:exported="true"
            android:label="@string/overlay_accessibility_label"
            android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE">
            <intent-filter>
                <action android:name="android.accessibilityservice.AccessibilityService" />
            </intent-filter>
            <meta-data
                android:name="android.accessibilityservice"
                android:resource="@xml/doodleflow_accessibility_service" />
        </service>
    </application>
</manifest>
```

Rules that are not negotiable:

- `android:permission` **must** be `BIND_ACCESSIBILITY_SERVICE`. Without it the system refuses to bind,
  and a service that accepts bindings from arbitrary callers is a security defect.
- `android:exported="true"` is required for the system to bind the service. It is safe only because of
  the permission above; a third party cannot start it.
- `android:name` in the meta-data must be exactly `android.accessibilityservice`.
- `android:label` must be a user-facing string resource. Two strings are needed in
  `feature/overlay/src/main/res/values/strings.xml`: `overlay_accessibility_label` and the
  `android:description` below. Wording must say plainly that the service draws gestures on screen for
  the user; a misleading label is a Play rejection and a user-trust failure.

## 3. Service metadata

Create **`feature/overlay/src/main/res/xml/doodleflow_accessibility_service.xml`**:

```xml
<?xml version="1.0" encoding="utf-8"?>
<accessibility-service xmlns:android="http://schemas.android.com/apk/res/android"
    android:accessibilityEventTypes="typeWindowStateChanged"
    android:accessibilityFeedbackType="feedbackGeneric"
    android:accessibilityFlags="flagRequestFilterKeyEvents"
    android:canPerformGestures="true"
    android:canRetrieveWindowContent="false"
    android:description="@string/overlay_accessibility_description"
    android:notificationTimeout="200" />
```

- `android:canPerformGestures="true"` is the single capability DoodleFlow needs. Omitting it means
  `dispatchGesture` throws `SecurityException` at runtime — it is not detectable at compile time.
- `android:canRetrieveWindowContent="false"`. We do not read the other app's window tree. Reading it
  would widen the permission story for no functional gain and is the main thing that turns this from a
  "draws for me" tool into a data-collection tool. Keep it false unless a concrete, documented need
  appears and a change request is approved.
- `accessibilityEventTypes` stays narrow. Request only what the overlay needs to notice that the target
  canvas appeared or disappeared.
- Do not add `android:isAccessibilityTool="true"` to claim an accessibility purpose we do not serve;
  see section 7.

## 4. Permission flow

`PermissionEntryPoints` (`:core:common`) provides every check; nobody writes their own.

```
Settings screen / overlay entry
  │
  ├─ PermissionEntryPoints.canDrawOverlays(ctx) ── false ─► startActivity(overlayPermissionIntent(ctx))
  │                                                        (Settings.canDrawOverlays is re-checked on resume)
  ├─ requiresNotificationPermission() && !areNotificationsEnabled(ctx)
  │        ── true ─► request POST_NOTIFICATIONS (runtime) ─► or notificationSettingsIntent(ctx)
  │
  └─ isAccessibilityServiceEnabled(ctx, ComponentName(ctx, DoodleFlowAccessibilityService::class.java))
         ├─ false ─► show a plain-language explanation, then startActivity(accessibilitySettingsIntent())
         └─ true  ─► GestureDispatcher.currentStatus()
                      ├─ CONNECTED             ─► ready
                      └─ ENABLED_NOT_CONNECTED ─► the system has not bound yet; wait on observeStatus()
```

Requirements for Dev 2 and Dev 5:

1. **Never auto-toggle.** `Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES` is not writable by a
   third-party app on any supported API level, and no workaround is permitted. The user always lands in
   system settings and chooses.
2. **Explain before sending the user away.** One screen, in plain language, covering: what the service
   does, that it only performs gestures, that it does not read the other app's content
   (`canRetrieveWindowContent=false`), and that it can be turned off at any time.
3. **Re-check on resume.** Enabling in settings does not notify us; observe via
   `GestureDispatcher.observeStatus()`, and re-poll on `ON_RESUME`. Do not poll in a loop.
4. **`isAccessibilityServiceEnabled` is not "ready".** It reads the settings list only. Execution
   readiness is `currentStatus() == CONNECTED`.
5. **Overlay permission is separate and mandatory.** The floating controls need `SYSTEM_ALERT_WINDOW`
   (already declared in `:app`). The accessibility service does **not** grant overlay rights, and
   overlay rights do **not** grant gesture dispatch. Both must be checked.
6. On Android 13+ the overlay service should post an ongoing notification while drawing; that is why
   `POST_NOTIFICATIONS` is in the flow.

## 5. Service lifecycle and failure handling

| Event | Required behaviour |
|---|---|
| `onServiceConnected()` | Set the static/companion "bound" flag, publish `CONNECTED`, keep the `CoroutineScope` alive. |
| `onUnbind()` / process kill by the system | Publish `NOT_ENABLED` or `ENABLED_NOT_CONNECTED` (whichever the settings list supports), complete any in-flight `dispatch` with `DispatchOutcome.NotDispatched`. |
| User disables the toggle while running | `onUnbind` fires; the engine's current run must end `FAILED` with `DISPATCHER_UNAVAILABLE`, and Dev 3's coordinator must then `releaseReservation`. |
| `dispatchGesture` returns false | The gesture never queued → `NotDispatched` → engine ends `FAILED` + `DISPATCH_REJECTED`. |
| `onCancelled(isCancelledByUser)` | `DispatchOutcome.Cancelled(byUser)`. A user-cancelled gesture must **not** be retried automatically; treat it as the user taking the screen back. |
| App in background while a run executes | Pause the run at the next stroke boundary. Do not dispatch into a screen we cannot see. |
| Rotation / `ScreenMetrics` change mid-run | Stop the run, invalidate the calibration (`isValidFor`), and require recalibration. Never keep dispatching coordinates captured for another geometry. |
| Multiple DoodleFlow instances | One service instance is bound by the system; `GestureDispatcher` must be a `@Singleton` and serialize dispatch with a mutex. Two concurrent `dispatch` calls are a defect. |

`observeStatus()` must reflect reality immediately after these transitions, since the engine and the
settings screen both branch on it.

## 6. Gesture dispatch mechanics (Dev 5)

- Convert drawing space → screen space using section 1 of `ARCHITECTURE_CONTRACT.md`, then build
  `GestureStroke`s and hand them to `GestureDispatcher`. The dispatcher must not know about palettes,
  brushes or calibrations; it takes pixels and a duration.
- `dispatchGesture` limits must be respected: `GestureDescription.MAX_SIMULTANEOUS_GESTURE_COUNT`,
  per-stroke `GestureDescription.StrokeDescription` duration limits, and the maximum path length per
  stroke. Any `GestureStroke` exceeding them must be split inside the dispatcher, and the split must
  preserve continuity (same finger down across segments). Failing to split means silent `NotDispatched`.
- Points must be resampled so the interval stays inside `StrokeTiming.min/maxPointIntervalMillis`;
  under-sampling makes strokes look robotic, over-sampling wastes platform limits.
- Never hard-code a duration below the platform minimum for a multi-point stroke, and never assume a
  gesture completed because the call returned true — only `onCompleted` means that.

## 7. Policy and product constraints (must survive review)

- **Google Play.** Gesture automation through the Accessibility API is restricted to genuine
  accessibility purposes. A store-published build that uses it to drive another app is at material risk
  of removal, and `android:isAccessibilityTool` mislabels the app. The architecture does not try to hide
  this: no obfuscation of the service's purpose, no silent enabling, no `canRetrieveWindowContent`.
  Whether to ship on Play, distribute by sideload, or both is a **product decision the Architect has not
  made and will not make silently.**
- **Target application terms.** Automating input inside another app may violate its terms of service.
  Same status: unresolved, owned by the product owner, flagged in `OPEN_SOURCE_EVALUATION.md`.
- **No detection-evasion work.** If a future request asks to defeat a target app's automation
  detection, that is out of scope for this architecture and must be refused.
- **Rate of dispatch.** The pauses in `DrawingExecutionConfiguration` exist for output quality. They must
  not be removed to make dispatch "look human"; there is no human-likeness requirement in this contract.

## 8. Definition of done for Dev 5

1. Service class + manifest + `res/xml` metadata in `:feature:overlay`, nothing added to `:app`.
2. `@Module @InstallIn(SingletonComponent::class)` with `@Binds` for `GestureDispatcher` in
   `:feature:overlay`.
3. `observeStatus()` transitions verified by hand for: enable, disable-while-running, force-stop,
   rotation.
4. A long stroke that exceeds the platform path limit splits and still lands continuous.
5. `./gradlew lintDebug` clean for the new manifest entries.
