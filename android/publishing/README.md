# Music publication through the shared Huckaby Apps publisher

The publisher is maintained once at `~/development/app-store/publisher`. Its `apps.json` registers
Music and Home Weather with their existing permanent signing certificates. There is no per-app
server helper or sudo rule. See `~/development/app-store/publisher/README.md` for full instructions.

Install/migrate the shared server helper from your Mac:

```sh
bash ~/development/app-store/publisher/deploy.sh
~/echo-show-dev/Music/android/publish-release.sh --check-server
```

Deployment requires your normal SSH/sudo authentication. It preserves repository signing keys and
existing Music catalog metadata and uses the same repository lock as the original Music helper.
It does not publish an APK. Add future apps through the shared manifest, then run
`bash ~/development/app-store/publisher/deploy.sh --manifest-only`.

From `~/echo-show-dev/Music`, normal commands remain:

```sh
./android/publish-release.sh --version 1.1 --dry-run
./android/publish-release.sh --version 1.1
./android/build-release.sh --version-code 4 --version-name 1.1
./android/publish-release.sh --apk \
  android/app/build/outputs/apk/release/com.samhuckaby.music_3.apk
```

The publisher selects the next code from the repository; explicit new codes must exceed existing
versions. `--apk` retries an exact signed artifact without rebuilding or using Keychain. A different
binary cannot replace an existing version code. Build/checksum/receipt files stay beside the APK.

`HUCKABY_PUBLISHER_DIR` overrides the central source path. The local build still uses Music's existing
keystore `~/.android/music-release.p12`, alias `music-release`, and Keychain service
`com.samhuckaby.music.release-signing`. APK certificate SHA-256 remains
`97363bcd03b890bd6c2cdcdc4b6821ddd77260d204bd75f991885ac6cfe384f5`.
No signing key or password is sent to the server.

The shared publisher performs per-app package, certificate, compatibility, version, and hash checks,
then verifies repository signing and the published HTTPS index. Its multi-app tests and server
deployment scripts live centrally, rather than being copied into Music.
