# ZedIsland: how other Android island apps solve placement and touch

Date: 2026-12-13. Sources: six open-source repos (cloned and read) plus Play policy and Android docs.

## 1. Repos studied

| Repo | Window type | Touch over the camera | Cutout sizing |
|---|---|---|---|
| abh80/smart-edge (237★, Java) | `TYPE_ACCESSIBILITY_OVERLAY` | Yes (above status bar) | From cutout rect |
| ajitpal/dynamic-island-android (Kotlin, MIT) | `TYPE_ACCESSIBILITY_OVERLAY`, separate draw + touch windows | Yes | `min(w,h)` of the cutout rect, capped at 60% of the status bar; "hole adjust" slider; red calibration mode |
| Arnav-Dugad/dynamic-island-android (Kotlin, Galaxy S23+) | `TYPE_APPLICATION_OVERLAY` via `createWindowContext` | **No**: adds "a touchable strip just below the pill" | Manual camera centre/radius calibration screen |
| ths04mdat/dynamic-island-android (OPPO/ColorOS) | **Both**: "Banking-safe" app overlay, or "Full" accessibility overlay | Full mode only | Auto offset for off-centre punch-holes |
| phi8ai/dynamic-island-android | `TYPE_APPLICATION_OVERLAY` | Not handled | — |
| dynamicSpot (closed, Play Store, largest app) | AccessibilityService overlay | Yes | — |

## 2. Findings

1. **The status bar is above app overlays and owns touches in its height.** This is intentional since Android 8, when `TYPE_SYSTEM_OVERLAY` was replaced by `TYPE_APPLICATION_OVERLAY`. Confirmed on our Realme RMX2170: taps on the camera never reach the window. No flag combination fixes it.
2. **Only `TYPE_ACCESSIBILITY_OVERLAY` draws and receives touches above the status bar.** That is why dynamicSpot, smart-edge and ajitpal use an AccessibilityService. They read no screen content (`canRetrieveWindowContent=false`).
3. **Without accessibility, the accepted fallback is a touch strip just below the status bar** (Arnav-Dugad). That is the same pill, with a transparent touchable area extending ~24dp under the bar.
4. **OEM cutout rects are padded.** Realme reports `Rect(-4,0,154,110)` (158×110). That is the full status bar height, not the hole. HyperOS does the same (ajitpal notes). Correct approach: diameter = smaller side, capped at 60% of the status bar, centred on the rect, plus user calibration.
5. **Banking apps.** Some banking apps refuse to run while an accessibility service is on. The OPPO repo keeps an app-overlay mode for this reason.
6. **Play policy for AccessibilityService** (non-accessibility-tool apps): allowed, but requires:
   - a separate, prominent in-app disclosure plus consent
   - a Play Console permissions declaration
   - a demo video of the disclosure

   No autonomous actions are allowed. Sideloaded apps on Android 13+ also need "Allow restricted settings".

## 3. What ZedIsland now does (spike)

- **Idle island:** a black circle exactly over the camera hole, invisible on AMOLED. There is no oversized pill.
- **Two hosts, one `IslandController`:**
  - **Standard (default):** `TYPE_APPLICATION_OVERLAY` in a foreground service, plus a transparent touch strip of 48dp width extending 24dp below the status bar. No accessibility permission needed.
  - **Enhanced touch (opt-in):** `ZedAccessibilityService` with `TYPE_ACCESSIBILITY_OVERLAY`. The camera itself is tappable. When it is on, standard mode steps aside automatically.
- **Expanded card:** centred on the camera and clamped inside 8dp screen margins. Absolute positioning with `TOP|START` replaces the old centre-offset maths that clipped it.
- **Calibration:** red circle plus green touch area; hole ± and ←→↑↓ in 2px steps.

## 3b. Realme result
The auto heuristic put the circle at (75,55) d=69. The real hole is at (105,73) d=53, found by manual calibration. OEM rects can be off-centre as well as padded, so **calibration must be part of onboarding** (as in ajitpal's and Arnav-Dugad's apps). Store per-device offsets, and consider a crowd-sourced per-model table later.

## 4. Recommendation (changes spec decision "no AccessibilityService")

Ship **standard mode by default** and **enhanced touch as an opt-in**, with the Play prominent disclosure and declaration. Keep the accessibility service minimal: overlay only, no content reading, no actions. This matches dynamicSpot (on Play) and the ColorOS repo's banking-safe split.

## 5. Sources
- https://medium.com/@osamaalek/making-dynamic-island-app-for-android-f544d81db386
- https://androidauthority.com/android-o-draw-over-system-763178
- https://www.phonearena.com/news/Android-O-breaks-apps-like-Twilight-and-Status-that-draw-over-the-system-UI_id92983
- https://medium.com/androiddevelopers/untrusted-touch-events-2c0e0b9c374c
- https://androidauthority.com/get-dynamic-island-on-android-phone-3211656
- https://www.popsci.com/diy/dynamic-island-for-android/
- https://support.google.com/googleplay/android-developer/answer/10964491
- https://dev.to/lui61140/why-i-removed-accessibilityservice-from-my-android-app-and-finally-got-into-play-store-4i52
- https://developer.android.com/reference/android/accessibilityservice/AccessibilityService
- GitHub: abh80/smart-edge, ajitpal/dynamic-island-android, Arnav-Dugad/dynamic-island-android, ths04mdat/dynamic-island-android, phi8ai/dynamic-island-android
