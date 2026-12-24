# Tap Boost

Non-root Android tap helper for games. It shows blue "boost boxes" over other apps.
A tap inside a box becomes several fast taps at the same finger point (default: 2 taps).
You can build any shape with up to 8 boxes and lock it so the boxes do not cover your HUD.

No root. The app does not read the screen.

## How it works

- The boxes are `TYPE_ACCESSIBILITY_OVERLAY` windows of an accessibility service.
- A short tap in a box is recorded. When the finger lifts, the boxes become
  `FLAG_NOT_TOUCHABLE`, and the app sends N taps at the finger point with
  `dispatchGesture`. When the gesture ends, the boxes become touchable again.
- A drag in a box is recorded as a path. A long press is recorded as a held point.
  The app sends that path or point to the game right after the finger lifts.
- Touches outside all boxes are never taken by the app.

## Limits (Android, not bugs)

- The system cancels a finger that is held on the screen when the app sends a tap.
  So the taps fly right after the finger lifts, and you must not tap a box while
  another finger is held on the screen.
- Drags and holds inside a box arrive after the finger lifts. They are not live.
- Some games ignore gestures sent by an accessibility service.

## Controls

- `ADD` - add a box (max 8).
- `MOVE` (top-left handle) - drag to move a box.
- `SIZE` (bottom-right handle) - drag to resize a box.
- `X` (top-right handle) - delete a box (at least one box stays).
- `LOCK` / `UNLOCK` - hide or show the handles. Locked boxes stay fixed.
- In the app: sliders for "Taps per click" (1-5) and "Gap between taps" (0-40 ms),
  a TEST BOX for testing, and a log.

Settings are saved in SharedPreferences `tapboost`:
`taps`, `gap`, `boxes` (`x,y,w,h;...` in pixels), `locked`.

## Build

`build.sh` uses a JDK and Android SDK build-tools (aapt2, zipalign, d8, apksigner)
and a platform `android.jar`. Set `TAPBOOST_TOOLS` to a folder that holds `jdk/`
and `sdk/` (default: `/tmp/httpsbridge-tools`).

```
bash build.sh
```

The script creates `tapboost.keystore` if it is missing and writes `TapBoost.apk`.
`tapboost.keystore` is not in git. Each builder makes their own key.

## Project layout

- `src/com/buffy/tapboost/TapAccessibilityService.java` - boxes, dock, tap boost,
  drag/hold replay.
- `src/com/buffy/tapboost/MainActivity.java` - setup screen, sliders, TEST BOX, log.
- `src/com/buffy/tapboost/TapState.java` - shared status and log.
- `res/` - strings and the accessibility service config.
- `AndroidManifest.xml` - minSdk 26, targetSdk 34.
- `build.sh`, `add_dex.py` - build and sign script.

Read `AGENTS.md` for the full user context, the verified state and the open issues.
