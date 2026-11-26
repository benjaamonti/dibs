#!/usr/bin/env bash
# Builds a signed release APK. The keystore stays where you keep it and its password is read here, hidden, and given
# only to this one Gradle run (no daemon, no configuration cache, so it doesn't linger in a process or on disk).
set -euo pipefail
cd "$(dirname "$0")/.."

keystore="${DIBS_KEYSTORE:-$HOME/.android-signing/dibs-release.jks}"
[[ -f "$keystore" ]] || { echo "No keystore at $keystore (set DIBS_KEYSTORE to its path)." >&2; exit 1; }

read -rsp "Keystore password: " password; echo
DIBS_KEYSTORE="$keystore" DIBS_KEYSTORE_PASSWORD="$password" \
    ./gradlew --no-daemon --no-configuration-cache :app:assembleRelease
unset password

apk=app/build/outputs/apk/release/app-release.apk
echo "Signed APK: $apk"
apksigner="$(ls -d "${ANDROID_HOME:-$HOME/Android/Sdk}"/build-tools/*/ | sort -V | tail -1)apksigner"
[[ -x "$apksigner" ]] && "$apksigner" verify --print-certs "$apk" | grep -E "Signer #1 certificate (DN|SHA-256)"
