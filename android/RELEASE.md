# Music Android releases

## One-command publication

After the [one-time Ubuntu publisher setup](publishing/README.md), run from `Music/`:

```sh
./android/publish-release.sh --version 1.1
```

This selects the next published version code, builds/signs with the existing key, enforces the
expected signer, uploads through one SSH login and asks Ubuntu to regenerate/sign/publish the repo.
It verifies the HTTPS index and signed entry before reporting success. Preview without publishing:

```sh
./android/publish-release.sh --version 1.1 --dry-run
```

See [publishing/README.md](publishing/README.md) for setup, password authentication, checks, exact-APK
retry and recovery. The publisher is now shared with other Huckaby Apps applications; install/migrate
it using `bash ~/development/app-store/publisher/deploy.sh` before using the updated clients.

## Build a signed APK on this Mac

From `Music/`:

```sh
./android/build-release.sh
```

The script finds Homebrew JDK 17 and the standard macOS Android SDK, runs release
unit tests, builds the minified release (including Android's release lint checks),
then signs and verifies it using the SDK build tools. It does not install or
upload anything. `JAVA_HOME` and `ANDROID_HOME` can override the tool locations.

For a build-only version override (no upload):

```sh
./android/build-release.sh --version-code 3 --version-name 1.1
```

Builds now reject a different signing certificate, debuggable APK or incompatible Portal minimum SDK.
The central `~/development/app-store/publisher/apps.json` records the expected APK/repository public identities and
server paths. Version properties do not rewrite tracked Gradle defaults. Existing no-argument builds
still use the defaults below and should not be republished as different APKs with the same code.

The current output is:

```text
android/app/build/outputs/apk/release/com.samhuckaby.music_2.apk
android/app/build/outputs/apk/release/com.samhuckaby.music_2.apk.sha256
```

Use the **signed, package-named APK**, not `app-release-unsigned.apk`. Build output
is not tracked by Git. Preserve published APKs separately before cleaning builds.

## Signing identity

- Keystore: `~/.android/music-release.p12` (PKCS#12, file permissions `600`)
- Key alias: `music-release`
- Key type: RSA 4096, certificate validity 10,000 days from creation
- macOS Keychain generic password service: `com.samhuckaby.music.release-signing`
- Keychain account: `music-release`
- Certificate SHA-256:
  `97363bcd03b890bd6c2cdcdc4b6821ddd77260d204bd75f991885ac6cfe384f5`

The script retrieves the password from Keychain without printing it and supplies
it to `apksigner` through an environment variable. The keystore and passwords are
not stored in the repository. `MUSIC_RELEASE_KEYSTORE` can select a restored
keystore at another path; the alias and Keychain identity stay the same.

Back up **both the keystore and its password** to an encrypted backup/password
manager. In Keychain Access, find the service/account above to retrieve the
password when making that backup. The key password and store password are the
same. Restoring just this repository is not enough to sign future updates.
Continue using this signing identity for every release of this package.

## Versioning and updates

`app/build.gradle` holds the application version. This first release-signed APK
is `versionName 1.0`, `versionCode 2`. Increase `versionCode` for every new
published APK; do not publish different binaries under an existing version code.
The filename is derived automatically from the built manifest's version code.

Earlier APKs on the devices were debug-signed. Android will reject an in-place
update from that debug identity to this release identity. Device migration is a
separate step; the release build script never uninstalls apps or clears data.

## Hosting in a private F-Droid repository

Copy the signed APK into the existing F-Droid server's `repo/` directory, supply
the app metadata as required by that repository, and run its normal index-update
and publishing procedure (commonly `fdroid update`). Simply hosting the APK does
not add it to a signed F-Droid index.

Keep the APK's signature intact. The APK signing key is **different from** the
F-Droid repository/index signing key; the server only needs the signed APK, not
this private keystore or password. Minimum supported Android version is 9/API 28.

The version 2 APK SHA-256 is:

```text
8ded58be878d9ff393995667165961aa5475ad55d0a2467bad6343476788b40b
```

The build script generates a fresh `.sha256` file alongside every build. Release
unit tests and APK verification do not replace a release-build runtime smoke
test; this APK has not been installed on a device.
