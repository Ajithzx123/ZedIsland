# ZedIsland — NX-001..008 feasibility report

Install: `adb install -r app/build/outputs/apk/debug/app-debug.apk`

| Check | Xiaomi 13 Pro | Samsung | Pixel |
|---|---|---|---|
| Pill shows over apps (NX-001) | | | |
| Overlay permission flow (NX-002) | | | |
| Aligned to cutout (NX-003) | | | |
| Survives screen off/on, lock/unlock (NX-004) | | | |
| Survives swipe from recents / reboot | | | |
| Tap expand/collapse smooth | | | |
| Touches outside island pass through | | | |
| Rotation, fullscreen video, split-screen | | | |
| Android version / OEM notes (NX-006/007) | | | |

Go/no-go (NX-008): _pending device results_

## Results — Realme RMX2170 (Android 12 / API 31, ColorOS, top-left punch-hole)

| Check | Result |
|---|---|
| Overlay permission flow (NX-002) | Works (user-granted via Settings) |
| Pill shows over apps (NX-001) | Works, foreground service stays up |
| Cutout alignment (NX-003) | Works after fix: cutout reported as Rect(-4,0,154,110); pill clamped on-screen at left |
| Screen off/on (NX-004) | Service survives, receiver fires, relayout runs |
| **Touch in status-bar region** | **FAILS: taps over the cutout never reach the overlay.** Taps 300px lower arrive and expand the pill. ColorOS's status bar window sits above TYPE_APPLICATION_OVERLAY and swallows touches |
| Expand animation | Works, but expanded pill is clipped at left edge (x offset not re-clamped) |
| Not yet tested | swipe from recents, reboot, rotation, fullscreen video, split-screen, Xiaomi, Samsung, Pixel |

Debug aid: `adb shell am startservice --ei yoff <px> -n com.zedisland.proto/.OverlayService` shifts the pill down.

Implication for NX-008: rendering over the cutout is feasible; **interaction over the status bar is the blocker.** Options: (a) test on Xiaomi 13 Pro/Pixel first, (b) accessibility-overlay window (TYPE_ACCESSIBILITY_OVERLAY) — conflicts with the no-AccessibilityService policy and needs Play justification, (c) make the pill tap-through-free and trigger expand via notification/media events plus a gesture just below the bar, (d) OEM-specific workarounds. Decide after the Xiaomi test.

## Round 2 — Realme RMX2170 after fixes (see RESEARCH_REPORT.md)

| Check | Result |
|---|---|
| Camera position | cx=75, cy=55, diameter 69px (cutout rect 158x110 padded; corrected by min-side heuristic). **Auto estimate was off.** User calibrated by eye to cx=105, cy=73, diameter 53px (offset +30,+18, hole -16px vs auto). Aligned after calibration ✔. The cutout rect centre is not the hole centre on Realme, so calibration UI is mandatory in onboarding |
| Idle size | Circle exactly over camera; status bar clock no longer covered |
| Tap on camera (standard mode) | Not delivered (status bar owns it) — expected, platform limit |
| Tap on touch strip (y=150) | Expands ✔ |
| Tap to collapse | Collapses ✔ |
| Expanded card | Window Rect(24,9–1056,459), fully on-screen, no clipping ✔. Status-bar icons draw on top of it (app overlay limit) |
| Force-stop | Service stops (expected for force-stop; restart on boot is M2/NX-041) |
| Rotation | Not tested: ColorOS blocks `settings put system user_rotation` from adb; rotate manually |
| Enhanced (accessibility) mode | Built; needs the user to enable "ZedIsland enhanced touch" in Accessibility settings |

## Round 3: Adaptive calibration engine (NX-Calibration spike)

Code: `app/src/main/java/com/zedisland/proto/calib/`. Catalog: `app/src/main/assets/calibration_profiles.json`. Tests: `app/src/test/.../CalibrationTest.kt` (20/20 pass).

| Layer | Implementation |
|---|---|
| Geometry detector + device identifier | `DeviceReader` → `DisplayConfig`: manufacturer, model, device codename, API, resolution, densityDpi, rotation, status bar, top cutout rect. Fingerprint excludes rotation and never uses IMEI/serial/Android ID |
| Profile resolver | Priority: local override (same fingerprint) → exact display-config profile → manufacturer+model profile → Android geometry → fallback. API range respected; a profile that names a display field must match it |
| Calibration engine | Corrections are **cutout-centre-relative dp** (Δ = desired − detected), so they scale with density/resolution |
| Confidence evaluator | Lab-verified exact → start silently. Lab/community verified → start + optional check. Experimental, padded Android rect, no cutout → ask "Looks good / Adjust". "Looks good" approves one placement (config + profile/source); if the profile is killed and the island moves, it asks again |
| Overlay validator | After every layout, compares the actual window position/size with the requested one and records the result (`health` prefs) |
| Local override store | User calibration tied to fingerprint; a stale override (config changed) is ignored and flagged |
| Profile catalog | Bundled JSON, plus a cached remote catalog file: newer version replaces it, and `disabledProfileIds` is the kill switch (Firebase download comes in M4) |
| Community pipeline | Opt-in dialog after Save builds the anonymous payload (model, API, display, cutout, dp offsets) and logs it. **Nothing is sent** in the spike |

Realme profile `realme_rmx2170_v1`: status **experimental**, 1 sample. Correction +10.0 / +6.0 dp, hole 17.7 dp. Raw evidence kept in the catalog: hole (105,73) px, 53 px, portrait, 480 dpi, cutout [-4,0][154,110].

### On-device results (Realme RMX2170, API 31)
| Scenario | Result |
|---|---|
| First start, no local data | PROFILE_EXACT → ASK_CHECK; alignment screen opened automatically; hole (105,73) 53 px ✔ |
| Adjust → → , Width + → Save | Live preview moved (108,73, 54.6 px); saved; LOCAL → START ✔ |
| Opt-in share dialog | Payload shown/logged, no identifiers, not sent ✔ |
| Clear my calibration | Back to PROFILE_EXACT → ASK_CHECK ✔ |
| Kill switch (remote catalog disables profile) | ANDROID → ASK_CHECK ("looks padded") ✔ |
| Looks good, then kill switch | Acceptance does not carry over to the new placement → ASK_CHECK ✔ |
| Remote catalog removed | PROFILE_EXACT → START (previous acceptance restored) ✔ |
| Overlay validator | "ok" (actual 34,1 vs requested 33,0, within 1 px) ✔ |
| Tap strip expand/collapse | ✔ |
| **Bug found and fixed** | First layout was skipped on a fresh start (`isAttachedToWindow` is false until the first traversal), leaving the window 1×1 px. Now gated on addView having returned |

### Acceptance criteria status
1 auto geometry ✔ · 2 most-specific profile ✔ (unit tests) · 3 local wins ✔ · 4 unknown devices use Android geometry ✔ (unit test) · 5 manual correction persists ✔ · 6 known lab-verified devices skip the check ✔ (unit test; no lab-verified profile exists yet) · 7 remote disable ✔ (local catalog file standing in for Firebase) · 8 Realme profile testable alone ✔ · **9 Xiaomi 13 Pro baseline: pending** · 10 Samsung/Pixel unverified ✔ (left as assumptions)

## Round 4: Ring calibration method (Realme)

- **Finding:** a punch hole has no pixels, so a red circle the size of the hole (or smaller) is invisible: it "hides inside the camera". The precise, user-checkable target is **a thin, even red ring visible all the way around the camera**. In normal use the island is black, so that ring becomes a black margin that hides the camera edge.
- **Adjust screen:**
  - On-screen steps: centre, then Bigger until red shows on every side, then Smaller until the ring is thinnest but still complete.
  - Help lines for "no red" and "red on one side".
  - Uniform Bigger/Smaller, with width/height behind "Camera not round?".
  - 1 physical px steps, with a 3 px toggle.
- **UX bug fixed:** Save was at the very bottom, partly under the nav bar, so the user's first "save" never happened. It now sits directly under Size.
- **Realme result:** centre (105,73) px unchanged; diameter **94 px** (31.4 dp), up from 53 px. Profile `realme_rmx2170_v1` updated (still experimental, 1 sample); raw evidence for both rounds kept in the catalog.

## Round 5: Music island (Realme, YouTube)

- `media/MediaSource`: event-driven (active-session listener + a callback on **every** session; no polling). Requires notification access (`media/ZedNotificationListener`).
- **Bug found and fixed:** the first version only watched the session it had picked. YouTube's session existed as STOPPED, so it was never picked, and its switch to PLAYING went unnoticed. Now every session is watched and any change triggers a re-pick.
- **YouTube behaviour:** the YouTube app publishes STOPPED with no metadata until it is actually playing. It also stops when it leaves the foreground (free tier). While playing in-app it publishes title + channel, but **no artwork bitmap**, so the island falls back to the player app's icon (needs a `<queries>` launcher entry for Android 11+ package visibility).
- **Verified:** compact pill appears on play; tap expands the player (art/icon, title, artist, progress with elapsed/remaining); pause, play and next all work (next switched to a new song and the island updated).
- **Open issue:** in standard (app overlay) mode the status-bar clock and icons draw over the compact pill (status bar is above app overlays). Needs a design decision: enhanced (accessibility) mode, a pill below the status bar, or keeping the pill small.

### Enhanced mode (accessibility overlay), chosen for the music pill
- Enabled by the user. The standard host stepped aside automatically (one island window, type=a11y).
- The compact pill draws **above the status bar** and covers the clock, like an iPhone. App icon beside the camera, green equalizer on the right.
- **Tapping directly on the camera works** (no touch strip needed), and so does tapping the far end of the pill.
- Player card, pause/play, open-app and collapse all work.
- In standard mode the overlap remains. The product decision is to use enhanced mode for the music pill. Standard mode keeps the current behaviour until option 2 (pill below the status bar) is decided.

## Round 6: Gestures and spring animation (Realme, enhanced mode)

- **Animation:** all island motion uses `SpringInterpolator` (damped spring, no androidx). Open uses ζ=0.72, a ~3% soft overshoot. Close uses a critically damped spring. An aborted drag uses ζ=0.85. Calibration geometry is cached instead of being re-read every frame, so drags stay smooth.
- **Music pill shows only the equalizer** (no app icon) and is narrower: camera + 44dp.

| Gesture | Result |
|---|---|
| Tap camera / pill | Opens player ✔ |
| Tap anywhere outside the open card (`FLAG_WATCH_OUTSIDE_TOUCH`) | Closes ✔ |
| Swipe up on the open card | Card follows the finger, closes on release or fling; springs back if released early ✔ |
| No touch for 6 s while open | Auto-closes ✔ |
| Swipe pill left/right/up | Pill shrinks with the finger and hides; music keeps playing ✔ |
| Pause then play (or playback stops) | Hidden pill comes back ✔ |
| Pull down on island to open | **Removed.** A downward swipe from the top edge is the system notification-shade gesture; the system cancelled our touch stream |

Note: one adb test swipe landed on YouTube underneath and opened a Play Store page; it was closed with Back, and nothing was installed.

## Round 7: Playback time in the pill and ad detection (Realme, YouTube)

- **Pill time:** music shows time played and counts up; ads show time left and count down; live streams show LIVE. Verified 1:19 → 1:23. (An earlier version showed the wall clock; replaced at the user's request.)
- **How YouTube reports ads** (captured 25+ videos and 3 ads):
  - During an ad the media session keeps the *upcoming video's title*.
  - It swaps in the ad's duration (37 s pre-roll, 172 s mid-roll).
  - It **drops `ACTION_SEEK_TO`** (actions 0x20a7/0x20b7 vs 0x21a7/0x21b7). Every normal video allowed seeking.
- **AdDetector rules:** text markers ("Advertisement", "Sponsored", "Ad"), Spotify `:ad:` media ids, and YouTube "seeking disabled + known duration" (live streams have no duration). The first YouTube rule also required ≤ 90 s and missed the 172 s ad; the limit was removed. 15 unit tests, including the captured cases.
- **UI during an ad:** pill shows a yellow AD badge and the countdown (2:38 verified); the player shows "AD Advertisement" with "Up next: <video title>".
- **Unverified:** Spotify / YouTube Music / other players' ad signals (rules are from public patterns, not captured here).

## Round 8: Charging notice (Realme, enhanced mode)

- `power/BatterySource`: sticky `ACTION_BATTERY_CHANGED` only (no polling). It emits **plugged in** (unplugged → plugged) and **fully charged** (reached full while plugged, once per plug). Starting the island does not trigger a notice.
- Notice pill: grows from the camera for 3.5 s, then springs back to the circle or the music pill. Content: a level ring around the camera that fills with a spring (~0.9 s, then drawing stops), a bolt with "Charging" / "Fully charged", and the percentage. Green normally, red below 20%. Tap or swipe dismisses it early. It is not shown while the player card is open.
- Tested with `adb shell dumpsys battery` simulation (then `dumpsys battery reset`): plug-in at 43% ✔, fully charged at 100% ✔, plug-in at 12% shows red ✔, tap dismiss ✔, auto-hide after 3.5 s ✔.
- **To check by eye with a real cable:** whether the ring sits in the visible margin around the camera or partly under the lens (screenshots cannot show the physical hole).

### Persistent charging ring
- While plugged in, the level ring stays around the camera (also inside the music pill). It hides while the player is open, and redraws only when the level changes (deduplicated `ACTION_BATTERY_CHANGED`).
- **Long-press** the island toggles the ring (haptic tick); a hidden ring returns on the next plug-in. Long-press never opens the player.
- **Setting "Charging ring":** Always while charging (default) / Only when plugging in (3.5 s notice only) / Off (no charging UI).
- Verified on Realme over USB at 44%: ring shown, long-press hide/show, "Only when plugging in" removes it, back to Always restores it.

### Charging ring animation
- Every show/hide animates: sweep in from empty to the level with a spring and fade (900 ms), wind out to empty and fade (450 ms). Triggers verified on device: long-press hide/show, unplug, plug-in. Level changes glide between values (600 ms spring) instead of jumping (60% → 85% verified).
- Animations run only during transitions; nothing is drawn per frame in between. Screen recording is unavailable over adb on ColorOS, so verified with burst screenshots (second row showed the spring overshoot past the level and settle).

## Round 9: Message previews (Realme, enhanced mode)

- **Decision:** user chose message previews over the recommended ongoing-activities-first plan. Caveat recorded: the system still shows its own heads-up banner, so previews duplicate it; the island cannot suppress system banners.
- **Source:** `NotificationListener.onNotificationPosted` → `MessageSource` → island. Text is held in memory only while shown; it is never logged (logs carry the package name only), stored or uploaded. Verified: the island's log tag contains no message text.
- **Filter (`MessageFilter`, 17 unit tests):** skips own app, blocked apps, secret-visibility, ongoing/foreground-service, group summaries, media style, categories handled elsewhere (call, alarm, progress, transport, navigation, …), silent importance (min/low), and empty content. Chats use the newest message; groups show "Sender: text". Identical re-posts are ignored.
- **UI:** card grows from the camera (away from it): sender photo with a small app badge (or the app icon), bold title, one-line preview with ellipsis. 5 s, then it shrinks back. A newer message replaces it; it never interrupts the open player; charging events don't replace a message.
- **Interactions (verified):** tap opens the notification's app via its PendingIntent (background-launch allowed on Android 14+); swipe dismisses; auto-hide after 5 s.
- **Controls (verified):** global On/Off, per-app block list (apps appear after they first post). A blocked app or Off shows nothing.
- **Not built:** reply/action buttons, grouping several messages, lock-screen handling, an allow-list-only mode.
- **Tested with** `cmd notification post` (package "Shell"); real WhatsApp/Telegram sender photos are untested.

### Layering and banner control (message previews)
- **Verified on a real WhatsApp message (enhanced mode):** the island draws *above* the system heads-up banner (accessibility overlay layer). It covers the top of the banner; the banner's body and Reply / Mark as read / Mute buttons remain visible below. In standard mode the banner is above the island.
- **Cannot be done by an app:** hide the other app's banner, or change its notification settings. Dismissing the notification would delete the message from the shade.
- **Added:** a "Banner" button per app in the message-previews list. It opens that app's system notification settings (`ACTION_APP_NOTIFICATION_SETTINGS`; on Realme: `com.oplus.notificationmanager`, with Lock screen / Banner / Bubble checkboxes) so the user can turn the banner off themselves. Verified for WhatsApp; nothing was changed.
- **Accessibility service dropping:** it was switched off by `am force-stop` during testing, not by reinstalling (`install -r` kept it enabled). A normal user force-stopping the app will see the same, so onboarding should detect and re-prompt.

### Message card position
- Message previews now open **below the status bar**, like the player card (full-width card, 68 dp tall, same placement rule: below the lower of the status bar and the camera island). The status-bar clock and icons stay visible. Music and charging pills still sit around the camera. Tap (open app) and swipe (dismiss) verified at the new position.
