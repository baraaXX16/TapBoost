# Tap Boost

Non-root tap helper for PvP games on Android. Each short tap becomes 2 to 20 fast
taps at the same point (default 2), with a gap of 0 to 200 ms between them
(default 40 ms). A round ON/OFF side button turns it on and off. Drags, holds,
camera swipes and the joystick work live and unchanged.

Two versions, same job:

- **`TapBoost.apk`** (Android app) - uses Shizuku, so no PC is needed while playing.
- **`TapBoostPC.exe`** (Windows) - uses a USB cable and the PC. No Shizuku.

No root. The tools do not read the screen. No boxes to set up.

## How it works

A small helper (`tm`, from `tapmid.c`) runs with shell rights. It takes over the
real touchscreen, makes a virtual touchscreen, and copies every finger to it.
After each short tap (not moved, 200 ms or less) it adds one more tap at the
same point. A long press or a drag gets no extra tap. 5 fingers at once stop
the helper by itself.

## Android app (Shizuku)

Setup (one time):

1. Install Shizuku. Start it: easiest is Wireless debugging in Developer options
   and "Start via wireless debugging" in Shizuku. With a PC, open the Shizuku
   screen "Start by connecting to a computer" > "View command" and run the shown
   `adb shell ...` command.
2. Open Tap Boost, tap ALLOW SHIZUKU, then Allow (choose "Allow all the time").
3. Tap SHOW SIDE BUTTON. Allow "Display over other apps" if Android asks.
4. In the app, move the "Taps per tap" slider (2 to 20, default 2) and the "Gap
   between taps" slider (0 to 200 ms, steps of 5, default 40). New values work
   the next time you turn the side button ON.
5. Open your game. The round button stays on the right side. Tap it once: green
   ON. Tap again: grey OFF. Drag it up or down if it covers a button.
6. Hold the round button for 1 second: a small menu opens. Use - and + to set the
   number of taps and the gap in ms, and the switch to turn ON or OFF. Tap CLOSE
   to hide the menu. New values work the next time you turn ON.

- After a tablet restart Shizuku stops. Start Shizuku again; the permission is
  kept, so the side button works at once.
- HIDE SIDE BUTTON removes the button and stops the helper.
- 20 is the top value the helper supports.

## PC program

1. Connect the tablet with a USB cable, USB debugging on. (adb.exe is inside the
   exe; it also looks in LDPlayer, platform-tools and PATH.)
2. Run `TapBoostPC.exe`. Pick the tablet if the list shows more than one.
3. Tap OFF -> ON. The button turns green: all short taps on the tablet become
   the set number of taps (Taps 2-20, default 2; Gap default 40 ms).
4. Tap ON -> OFF to stop. Closing the window also stops the helper.
   If you unplug the cable while it is ON, the helper keeps running: stop it by
   tapping again after you plug back in, or put 5 fingers on the tablet at once.

Settings take effect the next time you turn it on.

## Build

Android: `bash build.sh` (JDK + Android build-tools + android.jar; see script).
It uses the Shizuku jars in `libs/` and the helper in `assets/tm`.

Windows: `bash pc/build.sh` (uses csc.exe from .NET Framework). Put `adb.exe`,
`AdbWinApi.dll`, `AdbWinUsbApi.dll` in `$ADB_DIR` (default LDPlayer) to embed
them; otherwise the exe uses adb from PATH or next to itself.

## Limits

- The extra tap needed 40 ms in the game tested. A shorter gap (10 ms) worked in
  the app TEST BOX but the game ignored it. 40 ms is still the default.
- Both tools use the helper for one day. Restart it after that.

Read `AGENTS.md` for the full context, verified state and open items.
