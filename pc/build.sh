#!/usr/bin/env bash
# Builds TapBoostPC.exe with the .NET Framework C# compiler (csc.exe).
# Uses adb.exe + its two DLLs from ADB_DIR (default: LDPlayer) when they are found.
# The helper binary (assets/tm) is always embedded.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
CSC="/c/Windows/Microsoft.NET/Framework64/v4.0.30319/csc.exe"
if [ ! -f "$CSC" ]; then CSC="/c/Windows/Microsoft.NET/Framework/v4.0.30319/csc.exe"; fi
if [ ! -f "$CSC" ]; then echo "[pc] csc.exe not found"; exit 1; fi
ADB_DIR="${ADB_DIR:-/c/LDPlayer/LDPlayer14}"

OUT="$ROOT/build/pc"
rm -rf "$OUT"; mkdir -p "$OUT"
TM="$(cygpath -w "$ROOT/assets/tm")"

ARGS=(/nologo /target:winexe /optimize+ "/out:$(cygpath -w "$OUT/TapBoostPC.exe")"
      /r:System.Windows.Forms.dll /r:System.Drawing.dll
      "/res:$TM,tm")

ADB_C="$ADB_DIR/adb.exe"
for a in "$ADB_DIR/AdbWinApi.dll" "$ADB_DIR/AdbWinUsbApi.dll"; do :; done
if [ -f "$ADB_C" ] && [ -f "$ADB_DIR/AdbWinApi.dll" ] && [ -f "$ADB_DIR/AdbWinUsbApi.dll" ]; then
  for f in adb.exe AdbWinApi.dll AdbWinUsbApi.dll; do
    W="$(cygpath -w "$ADB_DIR/$f")"
    ARGS+=("/res:$W,$f")
  done
  echo "[pc] embedding adb from $ADB_DIR"
else
  echo "[pc] no adb found in $ADB_DIR; the exe will look for adb.exe next to itself or in PATH"
fi

MSYS2_ARG_CONV_EXCL='*' "$CSC" "${ARGS[@]}" "$(cygpath -w "$ROOT/pc/TapBoostPC.cs")"
cp "$OUT/TapBoostPC.exe" "$ROOT/TapBoostPC.exe"
ls -la "$ROOT/TapBoostPC.exe"
