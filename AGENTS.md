# Tap Boost - context for an AI agent

Read this before you change anything. It tells you who the user is, what they
want, what is done and what is still open.

## The user and the situation

- The user plays PvP mobile games (Blockman GO) on Android.
- Devices: Samsung Galaxy Tab A11+ (SM-X230, arm64, Android 17) and Galaxy A14.
- The user does not root the device. The tools must stay non-root and permanent.
- The user tests on the real device and reports back.
- The user writes in simple English. Reply in short, simple sentences.

## What the user wants now

The old "boxes" idea (accessibility service + blue boxes) is dropped. The user
called it "horrible". Do not bring the boxes back.

Two tools do the same job: **each short tap becomes 2 to 20 taps** (default 2)
with a **gap of 0 to 200 ms** between them (steps of 5 ms in the app, default
40), and a **round ON/OFF side button** turns it on and off. Drags, holds,
camera and the joystick work live, unchanged.

1. **Android app `TapBoost.apk`** - for Shizuku (no PC needed while playing).
   A round floating side button opens the helper through Shizuku. Tap it: ON/OFF.
   Hold it 1 second: a small menu opens with - / + for the number of taps
   (2..20), - / + for the gap in ms (0..200, steps of 5), and an ON/OFF switch.
   The app also has sliders "Taps per tap: 2 to 20" and "Gap between taps: 0 to
   200 ms" (same prefs `taps` default 2, `gapms` default 40, kept in sync). The
   values are read when the side button turns ON, so new values work at the next
   ON. SHOW / HIDE SIDE BUTTON in the app still show or hide the round button.
   Pref `gapms` is new on purpose: the old boxes app used `gap` in ms and that
   stale value (6) showed up, so do not reuse `gap`.
2. **PC program `TapBoostPC.exe`** - for a USB cable + PC (no Shizuku).
   A small always-on-top window with one big ON/OFF button.

## How it works (the "middleman")

`tapmid` (built from `tapmid.c`, source from the other agent) runs as the shell
user (`/data/local/tmp/tm`). It grabs the real touchscreen (`EVIOCGRAB`), reads
every finger, makes a virtual touchscreen through `/dev/uhid` and copies every
finger to it. After each short tap (<= 200 ms, not moved) it sends one more tap
at the same point.

- Usage: `tm [seconds=60] [gap_ms=10] [taps=2..20]`.
- The extra tap comes `gap_ms` after the real finger lifts. **40 ms is the value
  that works in Blockman GO.** 10 ms worked in the app TEST BOX but the game
  ignored the extra tap.
- A tap longer than 200 ms or moved = drag/hold, no extra tap.
- 5 fingers at once = the helper stops itself (emergency stop).
- The kernel removes the virtual touchscreen and releases the grab when the
  helper dies, so touch goes back to normal at once.
- Both tools start the helper for 86400 s (one day). OFF kills it sooner
  (`kill -TERM`). The helper handles SIGTERM: it lifts all fingers, releases the
  grab and prints `OFF. Most fingers seen: N`.

Android limit that is already solved: only one input device may be "active" per
window, so an app cannot add a second finger next to a real finger. The
middleman avoids that by being the only input device: real fingers are copied
to one virtual touchscreen, so the extra tap is just one more finger on the
same device.

## Repo layout

- `assets/tm` - the helper binary (arm64, 34496 bytes, v2 with `taps` arg).
  Current sha256: d512ecd84372d40e5b54676a019170ac212fc1808a6f2fb030161d8e167991c8.
- `libs/*.jar` - Shizuku API 13.1.5 (api, aidl, shared, provider; MIT) and
  androidx.annotation. Downloaded from Maven; not built here.
- `src/com/buffy/tapboost/Middleman.java` - Shizuku side: copies the asset to
  `/sdcard/Android/data/com.buffy.tapboost/files/tm`, then via Shizuku
  (`IShizukuService.Stub.asInterface(Shizuku.getBinder()).newProcess`) puts it
  in `/data/local/tmp/tm`, kills an old copy and starts
  `exec tm 86400 <gap> <taps>` (`gap` pref `gapms` clamped 0..200, `taps` pref
  clamped 2..20; logged in `Middleman starting (N taps, M ms gap)...`). Reads stdout on a thread and
  tracks `on`/`starting`. `Shizuku.pingBinder()` + `Shizuku.checkSelfPermission()`
  run on a watcher thread.
- `src/com/buffy/tapboost/BoostService.java` - foreground service (type
  specialUse) with the round side button (`TYPE_APPLICATION_OVERLAY`). Draggable
  up/down; position saved as a fraction (`btnY`). Taps within 700 ms are ignored
  because the middleman doubles a tap on the button too. ON = green, OFF = grey.
  Hold 1 s (`longPress` runnable) opens the menu: a second overlay window
  (`panel`, `FLAG_NOT_FOCUSABLE`, left of the button) with "-  N taps  +",
  "-  M ms gap  +", a "Tap boost: ON/OFF" switch, the note "New values start
  at next ON." and CLOSE. Panel taps use a 180 ms guard because the middleman
  doubles those taps too. Rows write prefs `taps` (2..20) and `gapms`
  (0..200 step 5). No live restart; the switch is in the same menu.
  The menu closes on CLOSE, on rotation, and in `onDestroy` (which stops the helper).
- `src/com/buffy/tapboost/MainActivity.java` - status (Shizuku running, permission,
  side button, tap boost), buttons OPEN SHIZUKU / ALLOW SHIZUKU / SHOW SIDE
  BUTTON / HIDE SIDE BUTTON, setup text, "Taps per tap" slider 2..20 (pref
  `taps`), TEST BOX, log.
- `src/com/buffy/tapboost/TapState.java` - log (tag `TapBoost`).
- `AndroidManifest.xml` - SYSTEM_ALERT_WINDOW, FOREGROUND_SERVICE,
  FOREGROUND_SERVICE_SPECIAL_USE, POST_NOTIFICATIONS,
  moe.shizuku.manager.permission.API_V23; service; ShizukuProvider (authority
  `com.buffy.tapboost.shizuku`).
- `build.sh` - aapt2 (with `-A assets`) + javac (classpath from `libs/`) + d8
  (our classes + libs jars) + zipalign + apksigner. Toolchain in
  `$TAPBOOST_TOOLS` (default `/tmp/httpsbridge-tools`).
- `pc/TapBoostPC.cs` - C# 5 WinForms (csc.exe from .NET Framework 4). Window:
  tablet list + Find, big ON/OFF button, gap (default 40 ms), taps (2-20,
  default 2), status, log. Finds adb: embedded copy in `%TEMP%\TapBoostPC`
  (extracted from resources), then next to the exe, PATH, LDPlayer, platform-tools.
  ON: push tm, chmod, kill old copy, start `tm 86400 gap taps`, find pid. OFF or
  window close: `kill -TERM` + stop the local adb. Every 2 s it checks
  `pidof tm` and shows ON if a helper is already running on the tablet.
- `pc/build.sh` - csc.exe with `/res` for `assets/tm` and (if found in `$ADB_DIR`,
  default LDPlayer) `adb.exe`, `AdbWinApi.dll`, `AdbWinUsbApi.dll`. Writes
  `TapBoostPC.exe` (6.1 MB). adb is not committed; the exe falls back to
  PATH/known folders.
- Built files at the workspace root: `TapBoost.apk`, `TapBoostPC.exe`.

## Verified on the real tablet (SM-X230, Dec 24-25 2026)

- Helper on the tablet through adb (`tm 180 40`): user confirmed in the game:
  "great it works very well". Joystick held while tapping, camera swipes fine,
  up to 4 fingers seen, clean OFF.
- TEST BOX with the helper: each tap became 2 taps (+1 then +1, ~10 ms apart
  with 10 ms gap). With 10 ms the game ignored the extra tap; with 40 ms the
  game showed it.
- PC exe (built Dec 25): finds R5GL15MNHZY; ON pushes helper, starts it
  (`pidof tm` shows the pid, log `ON for 86400 seconds`), button turns ON;
  OFF -> `OFF. Most fingers seen: 1`, no tm process, button OFF. Closing the
  window stops the helper.
- Android app on the tablet (Shizuku 13.6.0 installed, started via adb with the
  command Shizuku shows: `adb shell /data/app/.../lib/arm64/libshizuku.so`,
  started from the Shizuku screen "Start by connecting to a computer" >
  "View command"). Permission "Allow all the time" granted to Tap Boost.
  Side button shown (round, right edge, grey OFF) -> tap: log `Install:
  INSTALL_OK`, `tm: Screen 1199 x 1919 ...`, `tm: ON for 86400 seconds`,
  button green ON, status `Tap boost: ON (extra taps are added)`; tap again:
  `tm: OFF. Most fingers seen: 0`, `Middleman is off.`, no tm process.
  The 3 s countdown means the button is still tappable for 3 s after ON.

## Not verified yet

- A real finger on the tablet through the **app** path: tap the round button
  ON, open the game, tap. The helper is the same and was already proven in the
  game through adb, so it should work; the user must confirm.
- Galaxy A14 (arm64 too; same APK).
- Shizuku after a tablet restart: Shizuku stops and must be started again
  (Wireless debugging in the Shizuku app, or the adb command it shows). The app
  then needs no new permission.
- The helper itself clamps `taps` to 20 (v2 source: `if (taps > 20) taps = 20;`).
  The user first asked 2..25, then said 2..20 is fine. If 25 is wanted later,
  the helper needs a rebuild with a higher clamp; there is no ARM compiler on
  the PC, the other agent supplies the binary.
- Real fingers through the app: with the slider at 5, the user tapped TEST BOX
  5 times; the log showed 5 taps per tap (#1-#5, #6-#10, ...). So the app path
  through Shizuku works with real fingers.
- Side button menu (Dec 25, tested with adb input on the tablet): hold 1 s opens
  the panel next to the button; "+" gave `Taps per tap set to 4` and the app
  slider moved to 4; the gap "+" twice gave `Gap between taps set to 45 ms` and
  `... 50 ms`; the panel switch started the helper with `Middleman starting
  (4 taps, 50 ms gap)...` (tm pid found, `tm: ON for 86400 seconds`); the switch
  again printed `Stop: KILLED`, `tm: OFF. Most fingers seen: 0`, `Middleman is
  off.`; gap set back to 40 ms; CLOSE hid the panel. A short tap on the round
  button still toggles ON/OFF. Not yet tested with a real finger hold (only adb
  swipe), and the gap was not tested with a real finger in the game.
  adb note: the round button is at about (1148, 896) when `btnY` is 0.5, but a
  user drag changes `btnY`; find the circle in a screenshot first.

## Notes for testing

- adb: `/c/LDPlayer/LDPlayer14/adb.exe`. Two devices may show up (tablet +
  LDPlayer emulator): always use `-s R5GL15MNHZY`.
- `adb shell input tap` is injected at the InputManager level, so the helper
  does NOT see it and does not double it. Use it to press app buttons and the
  side button (center: screen 1199x1919, density 240 -> about (1148, 959)).
- `adb shell pidof tm` shows whether the helper runs. `logcat -d -s TapBoost`
  shows its lines (`tm: ...`).
- Shizuku can be started from adb without the UI: open Shizuku app, "View
  command", run the shown `adb shell /data/app/.../libshizuku.so` line. A
  background shell that exits is fine; `shizuku_server` stays.
- On the tablet the game keeps itself in front over Shizuku's UI; leave the game
  first (HOME) to use Shizuku's screens.

## Rules for changes

- Keep it non-root. Do not read screen content. Do not add other libraries
  (the build is plain javac + d8 + csc).
- Do not commit APKs, exe files, the keystore, `build/` or adb binaries.
- Keep replies short and simple.
