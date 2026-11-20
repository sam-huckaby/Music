#!/usr/bin/env bash
set -euo pipefail

# The APK key is separate from the F-Droid repository/index signing key.
script_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
keystore="${MUSIC_RELEASE_KEYSTORE:-$HOME/.android/music-release.p12}"
alias="music-release"
keychain_service="com.samhuckaby.music.release-signing"

if [[ -z "${JAVA_HOME:-}" ]]; then
  for jdk in /opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home \
             /usr/local/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home; do
    if [[ -x "$jdk/bin/java" ]]; then
      export JAVA_HOME="$jdk"
      break
    fi
  done
fi
export ANDROID_HOME="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
[[ -f "$keystore" ]] || { printf 'Release keystore not found: %s\n' "$keystore" >&2; exit 1; }

tools=''
for candidate in "$ANDROID_HOME"/build-tools/*; do
  if [[ -x "$candidate/apksigner" && -x "$candidate/zipalign" && -x "$candidate/aapt" ]]; then
    tools="$candidate"
  fi
done
[[ -n "$tools" ]] || { printf 'Android SDK build tools not found.\n' >&2; exit 1; }

"$script_dir/gradlew" -p "$script_dir" --no-daemon :app:testReleaseUnitTest :app:assembleRelease
unsigned="$script_dir/app/build/outputs/apk/release/app-release-unsigned.apk"
output="$script_dir/app/build/outputs/apk/release"
version_code=$("$tools/aapt" dump badging "$unsigned" | python3 -c 'import re,sys; print(re.search(r"versionCode=\x27(\d+)\x27", sys.stdin.read()).group(1))')
apk="$output/com.samhuckaby.music_${version_code}.apk"

# Only expose the password to the signing subprocess environment, never print it.
export MUSIC_RELEASE_PASSWORD
MUSIC_RELEASE_PASSWORD=$(security find-generic-password -a "$alias" -s "$keychain_service" -w)
trap 'unset MUSIC_RELEASE_PASSWORD' EXIT
"$tools/apksigner" sign --ks "$keystore" --ks-key-alias "$alias" \
  --ks-pass env:MUSIC_RELEASE_PASSWORD --key-pass env:MUSIC_RELEASE_PASSWORD \
  --out "$apk" "$unsigned"
unset MUSIC_RELEASE_PASSWORD
"$tools/apksigner" verify --verbose --print-certs "$apk"
"$tools/zipalign" -c -P 16 4 "$apk"
"$tools/aapt" dump badging "$apk"
shasum -a 256 "$apk" > "$apk.sha256"
printf '\nSigned APK: %s\nChecksum: %s.sha256\n' "$apk" "$apk"
