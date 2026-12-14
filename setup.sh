#!/usr/bin/env bash
# One-time setup: borrow the Gradle wrapper, SDK path, Android plugin version and
# HRL fonts from the PocketPacket repo so PocketRepeater builds the same way.
set -euo pipefail
PP="${PP:-$HOME/PocketPacket-repo/PocketPacket}"
cd "$(dirname "$0")"

if [ ! -d "$PP" ]; then
  echo "PocketPacket repo not found at $PP"
  echo "Run again as:  PP=/path/to/PocketPacket ./setup.sh"
  exit 1
fi

cp -r "$PP/gradle" .
cp "$PP/gradlew" . && chmod +x gradlew
[ -f "$PP/local.properties" ] && cp "$PP/local.properties" . && echo "copied local.properties (SDK path)"

# use the same Android Gradle Plugin version PocketPacket builds with
AGP=$(grep -hoE "com\.android\.(application|library)['\"]? *\)? *version *['\"][0-9.]+" "$PP"/build.gradle* 2>/dev/null | grep -oE "[0-9]+\.[0-9]+\.[0-9]+" | head -1 || true)
[ -z "$AGP" ] && AGP=$(grep -hoE "^agp *= *\"[0-9.]+\"" "$PP/gradle/libs.versions.toml" 2>/dev/null | grep -oE "[0-9]+\.[0-9]+\.[0-9]+" | head -1 || true)
[ -z "$AGP" ] && AGP=$(grep -hoE "com\.android\.tools\.build:gradle:[0-9.]+" "$PP"/build.gradle* 2>/dev/null | grep -oE "[0-9]+\.[0-9]+\.[0-9]+" | head -1 || true)
if [ -n "$AGP" ]; then
  sed -i -E "s/(com\.android\.application' version ')[0-9.]+/\1$AGP/" build.gradle
  echo "Android Gradle Plugin set to $AGP (same as PocketPacket)"
else
  echo "Couldn't find PocketPacket's plugin version; keeping $(grep -oE "[0-9]+\.[0-9]+\.[0-9]+" build.gradle)"
fi

mkdir -p app/src/main/res/font
if cp "$PP"/app/src/main/res/font/dejavu_sans_mono*.ttf app/src/main/res/font/ 2>/dev/null; then
  echo "copied HRL DejaVu Sans Mono fonts"
else
  rmdir app/src/main/res/font 2>/dev/null || true
  echo "fonts not found; app will use the system monospace font"
fi

[ -d .git ] || { git init -q && git add -A && git commit -qm "PocketRepeater 0.1.0: connect, read, back up" && echo "git repo started"; }
echo "Setup done. Build with: ./gradlew assembleDebug"
