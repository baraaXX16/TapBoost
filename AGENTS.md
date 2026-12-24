# Tap Boost - context for an AI agent

Read this before you change anything. It tells you who the user is, what they
want, what is done and what is still open.

## The user and the situation

- The user plays PvP mobile games (Blockman GO was used for testing) on Android.
- Devices: Samsung Galaxy Tab A11+ (tablet) and Samsung Galaxy A14 (phone).
- The user does not root the device. The solution must stay non-root and permanent.
- The user tests on the real device and reports back.
- The user writes in simple English. Reply in short, simple sentences.

## What the user wants

1. **Double every tap with the lowest delay.** A tap in a box must become 2 fast taps
   at the exact finger point. The user cares about the delay a lot: keep it as low
   as possible. The tap count (default 2) and gap (default 4 ms) are adjustable.
2. **Do not block other touches.** Moving and jumping with other fingers must keep
   working. Touches outside the boxes go straight to the game, without delay.
3. **Taps follow the finger.** It must work on moving targets (tap point = finger point).
4. **Drags and holds in a box must work.** Camera look / scroll / hold buttons.
   Drags and holds are replayed to the game after the finger lifts.
5. **Free shape, not one rectangle.** Many boxes (up to 8) that you move, resize,
   add and delete. The shape must be per game, because each game has a different HUD.
6. **Lock.** Hide the handles so the shape stays fixed and does not cover the HUD.

## Android limits that shape the design (do not fight them)

- When the app sends a tap (accessibility gesture or any injection), Android cancels
  a real finger that is held on the screen. The reverse is also true: a new real
  finger cancels a sent gesture. A window that becomes NOT_TOUCHABLE in the middle
  of a real gesture loses that gesture. This is why:
  - taps are sent only right after a box finger lifts (`ZoneTouch` ACTION_UP);
  - all boxes are set `FLAG_NOT_TOUCHABLE` before `dispatchGesture`, and made
    touchable again in `onCompleted`/`onCancelled`;
  - drags and holds are recorded, then sent as one stroke after lift. They cannot
    be live.
- A window-info change is asynchronous. The app waits 2 Choreographer frames plus
  `LEAD_MS = 24` ms before `dispatchGesture`. Measured in LDPlayer on the TEST BOX:
  2 frames + 24 ms delivered 24/24 taps; 2 frames + 16 ms failed sometimes.
  **Do not lower `LEAD_MS` or the frame count without re-testing delivery.**

## Code map

- `TapAccessibilityService.java`
  - `buildOverlays()` - reads prefs, loads boxes (`boxes` = `x,y,w,h;...`), builds dock.
  - `addZoneView/addZone/removeZone/toggleLock/applyLockTo` - box editing and lock.
  - `saveZones/loadZones` - SharedPreferences `tapboost`.
  - `repositionAll()` - on rotation: rescale boxes by the new/old screen ratio, clamp.
  - `ZoneTouch` - tap (move < 10 dp and dur <= 250 ms) -> `fireBoost`;
    move > slop -> `replayPath`; long press -> `replayPath` (held point).
  - `fireBoost()` - N strokes at the finger point, each `TAP_MS` (12 ms) long,
    gap = `gap` pref, first stroke starts at `LEAD_MS`.
  - `sendGesture()` - closes boxes, waits 2 frames, `dispatchGesture`, watchdog.
- `MainActivity.java` - status, "open accessibility settings" button, steps text,
  2 sliders (taps 1-5, gap 0-40 ms step 2), TEST BOX (logs down/drag/up and taps),
  log view (last 60 lines from `TapState.log`).
- `TapState.java` - shared `running`/`added` flags and the log.

Prefs (`tapboost`): `taps` 1-6 (default 2), `gap` 0-60 ms (default 4),
`boxes` string, `locked` bool. The service clamps wider than the sliders on purpose.

## Verified state (LDPlayer, Android 14 emulator, in-app TEST BOX)

- Tap in box -> log `BOOST 2 taps at x,y` -> TEST BOX counted 2 taps.
- Drag in box -> `Swipe in box sent to game (N ms)` -> TEST BOX down/drag/up.
- Hold in box -> `Hold in box sent to game (N ms)` -> TEST BOX down ... up.
- ADD -> 2 boxes; X -> back to 1; LOCK -> handles hidden, UNLOCK -> shown.
- Boxes over the app work and touches outside boxes go through as normal.

## Not verified / open issues

- **Not tested on the real Samsung devices yet.** The user tests there.
- **Not tested inside a real game.** LDPlayer set the service display info to
  540x960, rotation 3 when the landscape game was in front. Then `buildOverlays()`
  placed the boxes for 540x960 on a 960x540 screen. Also the service sometimes got
  unbound when the game started in LDPlayer. Both may be LDPlayer-only. On a real
  device, check first: do the boxes show in the right place over the game, and does
  a tap in a box give 2 taps in the game?
- `screenSize()` uses `Display.getRealSize` and falls back to
  `WindowManager.getCurrentWindowMetrics`. On real phones `getRealSize` returns the
  current-rotation size. If box positions are wrong on the device, log every
  candidate (real size, current metrics, max metrics, mode, rotation) in the same
  situation and pick a source that is right on both the device and the game.
- `repositionAll()` rescales all boxes by the ratio W/oldW and H/oldH when the screen
  size changes (rotation). Check this on the phone (portrait app -> landscape game).
- The TEST BOX is low in a ScrollView. On small screens scroll down to see it.

## How to test a change

1. Build: `bash build.sh` (needs JDK + Android build-tools; see README).
2. Install and turn on the service:
   `adb install -r TapBoost.apk`, start the app, enable "Tap Boost" in accessibility.
   On Samsung Android 13+: Settings > Apps > Tap Boost > 3 dots > Allow restricted
   settings, then the switch works.
3. On the TEST BOX (drag the box over it if needed):
   - tap in the box -> TEST BOX "Taps seen" +2, log shows `BOOST 2 taps at x,y`;
   - drag in the box -> TEST BOX down/drag/up;
   - hold in the box -> TEST BOX down/up after you lift.
4. In LDPlayer: `settings delete secure enabled_accessibility_services` before
   reinstall, `pm clear` after install, then `settings put secure
   enabled_accessibility_services com.buffy.tapboost/com.buffy.tapboost.TapAccessibilityService`
   and `accessibility_enabled 1`. LDPlayer's fixed-rotation display makes the game
   test unreliable.
5. Clear the log first ("Clear log") so the result is easy to read.

## Rules for changes

- Keep it non-root. Do not read screen content. Do not add third-party libraries:
  the build is a plain `javac` + `d8` against `android.jar`.
- Do not add the keystore, APKs or the `build/` folder to git.
- When you change timing (`LEAD_MS`, `TAP_MS`, frame wait) or the gesture path,
  re-test delivery on the TEST BOX and say what you measured.
- Keep replies short and simple.
