# Music

A touch-friendly Navidrome web client built with Vite, React, TypeScript, and Bun.

The native Android and iOS apps are in `android/` and `ios/`. An installable iPhone-style PWA with its own build and deployment instructions is in [`pwa/`](pwa/README.md).

## Install or update on an Echo Show or Portal

Connect an Echo Show or Portal with USB debugging enabled and authorize this computer.
With Android SDK platform-tools (`adb`) and JDK 17 installed, run from the
`Music/` directory (the script finds Homebrew's JDK 17 and the default Android
Studio SDK location on macOS; otherwise set `JAVA_HOME` and `ANDROID_HOME`):

```sh
./android/install-music.sh
```

If multiple devices are connected, specify the serial shown by `adb devices -l`:

```sh
./android/install-music.sh G6G11B06036704DW  # Echo Show
./android/install-music.sh 818PGF02P116X003   # Portal
```

The script builds the native Android debug APK with the Gradle wrapper, installs
it in place, and verifies the installed package. It works from any current
directory. Updates preserve Music's server settings and downloads; if Android
rejects the update because the APK is signed with a different debug key, use
the original signing environment rather than uninstalling the app.
The earlier `./android/install-echo-show.sh` command remains available and runs
the same installer.

## Signed Android release for a private F-Droid repository

Run `make publish` to publish the next minor Android version, or `make publish MAJOR=1`
for the next major version. Add `DRY_RUN=1` to preview without building or uploading.
`./publish --major` provides the equivalent flag-based command. Plain `make` shows help.

Use `./android/publish-release.sh --version VERSION --dry-run` to preview a release,
then `./android/publish-release.sh --version VERSION` to build, sign, validate, and
publish through the shared Huckaby Apps publisher. Choose the actual release
version; the publisher selects the next published version code.

For a build without publication, use `./android/build-release.sh`. See
[Android release instructions](android/RELEASE.md) for signing-key backup,
versioning, exact-APK retries, and the distinction between build and publication.

## Run locally

```sh
bun install
bun run dev --host 0.0.0.0
```

Open the printed LAN address from another device. When using a same-network HTTP
Navidrome server, load Music over HTTP as well; browsers block HTTP media and API
requests from an HTTPS page.

Navidrome must allow browser requests from the address hosting Music. Server
profiles and their credentials are stored in the browser's local storage, so use
this prototype only on a trusted device and network.

## Checks

```sh
bun run lint
bun run test
bun run build
```

## Included

- Multiple saved Navidrome server profiles with connection testing
- Recently played, genre, and newest album rows
- Artist and paginated album libraries
- Alphabetical genre library with paginated album and song views
- Play an entire genre on web, PWA, or Android, starting with shuffle off and
  albums in alphabetical order (disc and track order within each album); optional
  shuffle covers all remaining songs, including genres larger than the visible queue
- Play downloaded genres using saved tracks on PWA and Android
- Search across artists, albums, and songs, including matches from genre names
- Album, artist, and genre detail views
- In-memory playback queue, scrobbling, seeking, and skip controls
- Persistent mini-player and full-screen Now Playing view
- Full-viewport Now Playing visualization with persisted album-cover and muted video modes
- Web and PWA visualization: top-left time with a Show time toggle, plus persisted
  Fill (default) and Fit settings for album artwork in the gear menu
- Optional top-left time in the Android visualization (enabled by default,
  toggled from the visualization gear); follows the device's 12/24-hour format
- On Android, the screen stays awake during music or audiobook playback and while
  the Now Playing visualization is open; when paused outside visualization, the
  device's normal screensaver timeout applies
- Compact landscape styling for a 960x480 Android display
