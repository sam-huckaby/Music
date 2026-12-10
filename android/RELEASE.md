# Music Android releases

## One-command publication

From `Music/`, automatically increment the latest published Android version:

```sh
make publish                 # Minor: 1.5 → 1.6
make publish MAJOR=1         # Major: 1.5 → 2.0
make publish DRY_RUN=1       # Preview only
make publish MAJOR=1 DRY_RUN=1
```

The equivalent flag-based commands are `./publish`, `./publish --major`, and
`./publish --major --dry-run`. Make itself does not accept `--major`.
Plain `make` shows help without publishing. These commands publish Android only.
They read the current HTTPS repository index using the shared publisher's configuration
(`HUCKABY_PUBLISHER_DIR` is respected), then delegate to the existing release wrapper.
Two-part versions stay two-part; three-part versions reset the patch to zero.
Missing, invalid, or prerelease versions stop with an error rather than guessing.
If another release advances the version code during selection, rerun the command.
After an interrupted upload, use the exact-APK retry below rather than a new build.

Test the automatic version selector without publishing:

```sh
python3 -m unittest discover -s android/publishing -p 'test_*.py'
```

Check the [shared publisher setup](publishing/README.md), then run from `Music/`
using the desired release version (the version below is illustrative):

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
retry and recovery. The publisher is shared with other Huckaby Apps applications.
Verify readiness with `./android/publish-release.sh --check-server`; if setup or
migration is needed, follow the central instructions as a separate administrative
operation rather than redeploying the helper for each app release. SSH/sudo
authentication may need to be completed in the owner's terminal.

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
./android/build-release.sh --version-code CODE --version-name VERSION
```

Builds now reject a different signing certificate, debuggable APK or incompatible Portal minimum SDK.
The central `~/development/app-store/publisher/apps.json` records the expected APK/repository public identities and
server paths. Version properties do not rewrite tracked Gradle defaults. Existing no-argument builds
still use the defaults below and should not be republished as different APKs with the same code.

Output names use the built APK's actual version code:

```text
android/app/build/outputs/apk/release/com.samhuckaby.music_CODE.apk
android/app/build/outputs/apk/release/com.samhuckaby.music_CODE.apk.sha256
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

`app/build.gradle` provides build defaults (`versionName 1.0`, `versionCode 2`),
not the latest published version. The publisher passes the selected version
through Gradle properties. Increase `versionCode` for every new published APK;
do not publish different binaries under an existing version code.
The filename is derived automatically from the built manifest's version code.

Earlier APKs on the devices were debug-signed. Android will reject an in-place
update from that debug identity to this release identity. Device migration is a
separate step; the release build script never uninstalls apps or clears data.

## Retry and verification

Retry an interrupted publication using the exact signed artifact, without rebuilding:

```sh
./android/publish-release.sh --apk /absolute/path/to/com.samhuckaby.music_CODE.apk
```

Do not manually copy APKs into the published repository or run `fdroid update`
alongside the publisher; it owns validation, repository locking, indexing, and
publication verification. The APK key is **different from** the repository/index
key. The server receives signed APKs, not the APK keystore or its password.
Minimum supported Android version is 9/API 28.

Keep the `.apk`, generated `.sha256`, and successful `.publish.json` receipt
together outside disposable build output. The authoritative publication history
is maintained by the shared publisher, not a fixed checksum in this document.
Report build checks, publication verification, and actual device smoke tests
separately; a signed or published APK has not necessarily been runtime-tested.
