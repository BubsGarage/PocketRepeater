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

Then create `~/keys/pocketrepeater-keystore.properties` (release.sh copies it into the project folder when it is missing; it is in .gitignore, never commit it):

```
storeFile=/home/YOU/keys/pocketrepeater-release.jks
storePassword=the store password
keyAlias=pocketrepeater
keyPassword=the key password
```

**The repo** is BubsGarage/PocketRepeater (MIT, see LICENSE).

## Each release

1. Bump `versionCode` (always up by 1) and `versionName` in `app/build.gradle`.
2. Add a `## PocketRepeater <version>` entry at the top of `CHANGELOG.md`.
3. Optionally refresh the built-in lists (`./tools/update-repeaters.sh`) and the screenshots (`./tools/screenshots.sh`).
4. `./tools/release.sh`

The script stops if the key, license or changelog entry is missing, if the tag already exists, or if a key file is in git.
Then it builds and verifies the signed APK, commits and pushes, offers to make the repo public, tags, and publishes
`PocketRepeater-<version>.apk` with that version's changelog as the notes (the whole changelog for the first release).

## Note on debug builds

A phone with a debug build (`assembleDebug`) can't update to a release build, or the other way
round, because they're signed with different keys. Uninstall first when switching.
