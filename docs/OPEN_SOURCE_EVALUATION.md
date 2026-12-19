# Open-Source Evaluation

Evaluated 2026-12-19 by Agent 01 using the GitHub connector (file listings, README, build files, commits, releases) and a direct download of Pathway's LICENSE. Nothing was cloned or built, and **no source code from any repository was copied into DoodleFlow.**

Method limits: licenses were verified by looking for a LICENSE file in each repository's root listing and reading it; GitHub's license-detection API was rate-limited. Dependency licenses marked *(from memory)* were not checked against the artifacts and must be confirmed before release.

## Summary

| Repository | License verified | Decision |
|---|---|---|
| JakubSdf/AutoDoodle | **None found** (no LICENSE file) | Reject code; reference ideas only |
| RodrigoMenendezTrejo/InstaDrawBot | **None found** (no LICENSE file) | Reject code; reference ideas only |
| PortableDiag/GhostUser | **Repository not found (404)** | Further investigation: correct URL needed |
| romainguy/pathway | **Apache-2.0 verified** | Reject for the foundation; revisit only if a need appears |

A repository with no license is "all rights reserved" by default, so these are technical references only.

---

## 1. AutoDoodle
- **URL:** https://github.com/JakubSdf/AutoDoodle
- **Relevant features:** Python desktop bot that draws an image inside Instagram DMs, running on a PC against an Android emulator. Auto-tuned Canny edge detection (thresholds from the image median, sigma 0.33), `findContours` to get strokes, a two-click canvas calibration (top-left, then bottom-right), pause/resume/stop hotkeys, and a manual pause so the user can change colour.
- **License verification:** No LICENSE file in the root listing (files: README, main.py, image_processor.py, config.json, images, requirements.txt). **Unlicensed.**
- **Technical compatibility:** Poor as code. It uses PyAutoGUI to move a real mouse on a desktop, which cannot run on an Android phone. Its dependencies are `keyboard`, `mouse`, `numpy`, `opencv-python`, `PyAutoGUI`, `colorama`, `ttkbootstrap`; none are usable in our Kotlin app.
- **Reusable ideas:** (a) median-based automatic Canny thresholds, a classical approach Developer 5 can reimplement independently with OpenCV Android; (b) rectangle canvas calibration, which matches our `CanvasBounds` design; (c) pausing for colour changes, which supports our palette calibration plus pause/resume.
- **Risks and limitations:** Maintenance is low (last commit 2025-11-10: "Added GUI"), with no tests or releases. The `keyboard`/`mouse` packages install global input hooks, a security-sensitive capability. Hotkeys and mouse takeover are PC concepts. No colour handling beyond manual selection.
- **Decision: REJECT (code). Reference ideas only.**

## 2. InstaDrawBot
- **URL:** https://github.com/RodrigoMenendezTrejo/InstaDrawBot
- **Relevant features:** Python + OpenCV + ADB. Pipeline: grayscale, Gaussian blur, adaptive threshold, morphological close/open, skeletonization (scikit-image), `findContours`, mapping to phone resolution, then one `adb shell input swipe` per segment.
- **License verification:** No LICENSE file (files: README.md, main.py, Description.pdf, .gitignore). **Unlicensed.**
- **Technical compatibility:** Pipeline ideas are portable; the executor is not. It needs a PC, ADB and scrcpy, and spawns one process per swipe, which is slow. `scikit-image` has no Android equivalent, so skeletonization/thinning would have to be implemented in Kotlin or via OpenCV.
- **Reusable ideas:** (a) thin single-pixel strokes via skeletonization give cleaner line art than raw Canny outlines; (b) subsample contour points to reduce gesture count; (c) a clear separation of preprocessing, path extraction and screen mapping, which our `engine:image` / `engine:drawing` split already follows. The lesson for execution: on-device we must not shell out per segment; Developer 5 should evaluate `AccessibilityService.dispatchGesture` with multi-point strokes (platform stroke-count and duration limits apply and must be verified).
- **Risks and limitations:** Hard-coded Windows paths and device IP in `main.py`; very small project (last commit 2025-11-04, README edit); black-and-white only.
- **Decision: REJECT (code). Reference ideas only.**

## 3. GhostUser
- **URL given:** https://github.com/PortableDiag/GhostUser
- **Result:** The GitHub API returns **404 Not Found** for `PortableDiag/GhostUser`. I listed all 22 public repositories under the `PortableDiag` account (LANAgent, Permafrost, Loopr, AppManager, KeyX, QRScanner, etc.): none is named GhostUser. A global search for "GhostUser" returned only unrelated projects by other authors (a Discord plugin, a QA tool, etc.), which I did **not** treat as substitutes.
- **Possible causes:** private repository, renamed, deleted, or a typo in the URL.
- **License / compatibility / risks:** Not assessable.
- **Decision: FURTHER INVESTIGATION.** Please supply the correct URL or access. Nothing from this item has been adopted, and no architectural decision depends on it.

## 4. Pathway
- **URL:** https://github.com/romainguy/pathway
- **Relevant features:** Android library (Kotlin + native C++) for `android.graphics.Path`: `Bitmap.toPath()/toPaths()` (vector contours extracted from a bitmap's **alpha channel**), `Path.divide()`, `Path.toSvg()`, `Path` segment iteration.
- **License verification:** **Apache-2.0 confirmed.** The LICENSE downloaded at commit `e855ff3` is the Apache License 2.0 text (11,357 bytes, git blob `261eeb9e…`, matching the listing). No NOTICE file in the root listing.
- **Technical compatibility:** Published on Maven Central as `dev.romainguy:pathway` (latest `0.19.1`, released 2025-12-07, per README/releases; resolution not tested here). minSdk 21 (ours: 26), so compatible. Concerns found in its `build.gradle`: native code with `abiFilters 'arm64-v8a'` only, so x86/x86_64 emulators and 32-bit ARM devices would fail to load the library; it is built against compileSdk 36 (we use 35; AAR metadata impact not verified). Its own README recommends the official `androidx.graphics:graphics-path` for path iteration on current Android.
- **Reusable ideas:** Path flattening/iteration for converting curve data into polylines for gesture dispatch. Alpha-based contour tracing does not apply to photographs, which have no alpha edges; our edge extraction needs OpenCV.
- **Risks and limitations:** arm64-only native binary (audience of families and couples includes older phones); no dependency on it is currently needed; last commit and release both 2025-12-07 (stable, lightly maintained, about 12 months idle).
- **Decision: REJECT for the foundation.** No dependency added. If Developer 5 needs Path-to-polyline flattening, evaluate `androidx.graphics:graphics-path` first (license and ABI coverage to be verified at that time). Reopen only through a contract change request.

---

## Cross-cutting risks (not specific to a repository)
- **Instagram terms of service:** automating input in another app may violate Instagram's terms. Needs a product/legal decision.
- **Google Play policy:** gesture automation requires an `AccessibilityService`; Play's Accessibility API policy restricts use for non-accessibility purposes. Verify the current policy before any store plan. Sideloading avoids this but changes distribution.
- **OpenCV:** our only third-party engine dependency (`org.opencv:opencv:4.9.0`, in `:engine:image`). OpenCV 4.5+ is Apache-2.0 *(from memory)*; confirm against the artifact's POM, and check ABI coverage and APK size impact on first build.
