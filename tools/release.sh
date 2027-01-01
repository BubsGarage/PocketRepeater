#!/usr/bin/env bash
# Builds, signs and publishes the version in app/build.gradle as a GitHub release.
# Run from anywhere: ./tools/release.sh
set -euo pipefail
cd "$(dirname "$0")/.."
REPO=BubsGarage/PocketRepeater
VER=$(sed -n "s/.*versionName '\(.*\)'.*/\1/p" app/build.gradle)
APK="PocketRepeater-$VER.apk"
echo "== PocketRepeater $VER"

# checks before anything changes
[ -f keystore.properties ] || { [ -f "$HOME/keys/pocketrepeater-keystore.properties" ] && cp "$HOME/keys/pocketrepeater-keystore.properties" keystore.properties && echo "keystore.properties copied from ~/keys"; }
[ -f keystore.properties ] || { echo "keystore.properties is missing (see RELEASING.md)"; exit 1; }
[ -f LICENSE ] || { echo "LICENSE is missing"; exit 1; }
[ -s app/src/main/assets/hearham.json ] || { echo "The built-in ham list is missing: run ./tools/update-repeaters.sh first"; exit 1; }
[ -s app/src/main/assets/winlink.json ] || { echo "The built-in Winlink list is missing: run ./tools/update-repeaters.sh first"; exit 1; }
grep -q "^## PocketRepeater $VER\$" CHANGELOG.md || { echo "CHANGELOG.md has no '## PocketRepeater $VER' entry"; exit 1; }
if git rev-parse -q --verify "refs/tags/v$VER" >/dev/null || git ls-remote --exit-code --tags origin "v$VER" >/dev/null 2>&1; then
  echo "v$VER is already tagged. Bump versionCode and versionName in app/build.gradle first."; exit 1
fi
if git ls-files --error-unmatch keystore.properties >/dev/null 2>&1 || git ls-files | grep -qE '\.(jks|keystore)$'; then
  echo "A signing key file is tracked by git. Remove it from git before going public."; exit 1
fi

# build and check the signature
./gradlew -q clean assembleRelease
cp app/build/outputs/apk/release/app-release.apk "$APK"
AS=$(ls -d "$HOME"/Android/Sdk/build-tools/*/apksigner 2>/dev/null | sort -V | tail -1 || true)
if [ -n "$AS" ]; then "$AS" verify --print-certs "$APK" | grep -m1 "SHA-256"; fi
ls -lh "$APK"

# release notes: this version's entry, or the whole changelog for the first release
NOTES=$(mktemp)
if [ -z "$(gh release list -R "$REPO" --limit 1 2>/dev/null)" ]; then
  cp CHANGELOG.md "$NOTES"
else
  awk -v v="## PocketRepeater $VER" '$0==v{f=1;next} /^## /{if(f)exit} f' CHANGELOG.md > "$NOTES"
fi

# commit and push
git add -A
git commit -qm "PocketRepeater $VER" || echo "(nothing new to commit)"
git push -q

# public?
VIS=$(gh api "repos/$REPO" -q .visibility)
if [ "$VIS" != public ]; then
  read -r -p "The repo is $VIS. Make it public now? [y/N] " a
  if [ "${a:-}" = y ]; then gh api -X PATCH "repos/$REPO" -f visibility=public -q .visibility; else echo "Staying $VIS: the in-app updater can't see private releases."; fi
fi

git tag "v$VER" && git push -q origin "v$VER"
gh release create "v$VER" "$APK" -R "$REPO" --title "PocketRepeater $VER" --notes-file "$NOTES"
rm -f "$NOTES"
echo "== Released: https://github.com/$REPO/releases/tag/v$VER"
