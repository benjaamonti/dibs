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

# The file the GitHub release carries: dist/dibs-<versionName>.apk (*.apk is git-ignored).
version="$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)"
apk="dist/dibs-$version.apk"
mkdir -p dist
cp app/build/outputs/apk/release/app-release.apk "$apk"

apksigner="$(ls -d "${ANDROID_HOME:-$HOME/Android/Sdk}"/build-tools/*/ | sort -V | tail -1)apksigner"
cert="$("$apksigner" verify --print-certs "$apk" | sed -n 's/^Signer #1 certificate SHA-256 digest: //p')"
[[ -n "$cert" ]] || { echo "apksigner could not verify $apk" >&2; exit 1; }

# The two lines every release note ends with.
echo
echo "APK: $apk"
echo "SHA-256 del APK: $(sha256sum "$apk" | cut -d' ' -f1)"
echo "Certificado de firma (SHA-256): $cert"
[[ "$cert" == c86a97829374da99b895a58fe784b209d8cc750f4af9401867ad9d132bd166ba ]] \
    || echo "WARNING: this is not the certificate of 1.0-1.2: phones with Dibs installed can't update to it." >&2
