#!/usr/bin/env bash

set -euo pipefail

OUT_APK=${1}
JKS_PASS=${2:-${JKS_PASS:-}}
KEYSTORE=keys.jks
if [[ -z "$JKS_PASS" ]]; then
    # Forks don't have the upstream signing secret: sign with a throwaway key instead.
    # (Such an APK can't update over the official EDOPro install - uninstall that first or keep both.)
    KEYSTORE=ci-fork.jks
    JKS_PASS=forkbuild
    rm -f "$KEYSTORE"
    keytool -genkeypair -keystore "$KEYSTORE" -storepass "$JKS_PASS" -keypass "$JKS_PASS" -alias fork \
        -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=EDOPro fork build" -noprompt
fi
BUILD_TOOLS_PATH=${BUILD_TOOLS_PATH:-$ANDROID_HOME/build-tools/36.0.0}

"$BUILD_TOOLS_PATH"/zipalign -v -p 4 build/outputs/apk/release/EDOPro-release-unsigned.apk build/outputs/apk/release/EDOPro-release-unsigned-aligned.apk
mkdir -p release
"$BUILD_TOOLS_PATH"/apksigner sign --ks "$KEYSTORE" --ks-pass pass:"$JKS_PASS" --out release/"$OUT_APK" build/outputs/apk/release/EDOPro-release-unsigned-aligned.apk
