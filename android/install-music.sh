#!/usr/bin/env bash
set -euo pipefail

usage() {
  printf 'Usage: %s [ADB_SERIAL]\n' "$0" >&2
  printf 'If no serial is given, exactly one authorized device must be connected.\n' >&2
}

die() {
  printf 'Error: %s\n' "$1" >&2
  exit 1
}

if [[ $# -gt 1 || ( $# -eq 1 && ( "$1" == '-h' || "$1" == '--help' ) ) ]]; then
  usage
  if [[ $# -eq 1 && ( "$1" == '-h' || "$1" == '--help' ) ]]; then
    exit 0
  fi
  exit 2
fi

command -v adb >/dev/null 2>&1 || die 'adb is not installed or not on PATH.'

# Gradle 8.11.1 supports JDK 17; recent Android Studio bundles may be too new.
if [[ -z "${JAVA_HOME:-}" ]]; then
  for jdk in /opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home \
             /usr/local/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home; do
    if [[ -x "$jdk/bin/java" ]]; then
      export JAVA_HOME="$jdk"
      break
    fi
  done
fi

if [[ -z "${ANDROID_HOME:-}" && -z "${ANDROID_SDK_ROOT:-}" && -d "$HOME/Library/Android/sdk" ]]; then
  export ANDROID_HOME="$HOME/Library/Android/sdk"
fi

if [[ $# -eq 1 ]]; then
  serial=$1
else
  devices=$(adb devices) || die 'Could not list ADB devices.'
  serial=''
  count=0
  while read -r candidate state _; do
    if [[ "$state" == device ]]; then
      serial=$candidate
      ((count += 1))
    fi
  done <<< "$devices"
  if [[ $count -ne 1 ]]; then
    adb devices -l >&2
    die 'Connect and authorize exactly one device, or pass its ADB serial as an argument.'
  fi
fi

state=$(adb -s "$serial" get-state 2>/dev/null) || die "Device $serial is not available or authorized."
[[ "$state" == device ]] || die "Device $serial is not ready (state: $state)."

model=$(adb -s "$serial" shell getprop ro.product.model | tr -d '\r')
case "$model" in
  'Echo Show'* | Portal*) ;;
  *) die "Device $serial is $model; only Echo Show and Portal devices are supported." ;;
esac

script_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
apk="$script_dir/app/build/outputs/apk/debug/app-debug.apk"
package=com.samhuckaby.music

printf 'Building Music for %s (%s)...\n' "$model" "$serial"
"$script_dir/gradlew" -p "$script_dir" :app:assembleDebug
[[ -s "$apk" ]] || die "Build finished without an APK at $apk."

printf 'Updating %s on %s (keeping app data)...\n' "$package" "$serial"
adb -s "$serial" install -r "$apk"

installed=$(adb -s "$serial" shell pm path "$package" | tr -d '\r')
[[ "$installed" == package:* ]] || die "Installation could not be verified for $package."
printf 'Installed %s on %s.\n' "$package" "$serial"
adb -s "$serial" shell dumpsys package "$package" | grep -E 'versionCode=[0-9]+'
