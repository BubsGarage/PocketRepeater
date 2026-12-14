# Releasing PocketRepeater

Same steps as PocketPacket. The app checks `github.com/BubsGarage/PocketRepeater` for releases
(CONFIG > Updates, plus a quiet daily check), downloads the attached APK in the app and installs it.

## One time

**Signing key.** Android only installs updates signed with the same key as the copy on the phone.
Either reuse the PocketPacket key or make one for PocketRepeater, and back it up:

```
keytool -genkeypair -v -keystore ~/keys/pocketrepeater-release.jks -alias pocketrepeater \
        -keyalg RSA -keysize 4096 -validity 36500
```

Then create `keystore.properties` in the project folder (it's in .gitignore; never commit it):

```
storeFile=/home/YOU/keys/pocketrepeater-release.jks
storePassword=the store password
keyAlias=pocketrepeater
keyPassword=the key password
```

**The repo.** Pick a license first (add a LICENSE file), then:

```
gh repo create BubsGarage/PocketRepeater --public --source . --push
```

## Each release

1. Bump `versionCode` (always up by 1) and `versionName` in `app/build.gradle`.
2. Add the changes to `CHANGELOG.md`.
3. Optionally refresh the built-in lists: `./tools/update-repeaters.sh`
4. Build and check the signed APK:
   ```
   ./gradlew assembleRelease
   ~/Android/Sdk/build-tools/*/apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
   cp app/build/outputs/apk/release/app-release.apk PocketRepeater-1.0.0.apk
   ```
5. Commit, tag and publish (one APK per release, named `PocketRepeater-<version>.apk`):
   ```
   git add -A && git commit -m "PocketRepeater 1.0.0"
   git tag v1.0.0 && git push && git push --tags
   gh release create v1.0.0 PocketRepeater-1.0.0.apk --title "PocketRepeater 1.0.0" --notes-file CHANGELOG.md
   ```

## Note on debug builds

A phone with a debug build (`assembleDebug`) can't update to a release build, or the other way
round, because they're signed with different keys. Uninstall first when switching.
