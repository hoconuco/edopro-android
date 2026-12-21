#!/usr/bin/env bash

set -euo pipefail

OUT_APK=${1}
JKS_PASS=${2:-${JKS_PASS:-}}
KEYSTORE=keys.jks
if [[ -z "$JKS_PASS" && -n "${FORK_JKS_PASS:-}" ]]; then
    # Fork builds: a permanent key of our own, so new builds install as updates.
    # fork.jks is created on the first build with the FORK_JKS_PASS secret and committed back.
    KEYSTORE=fork.jks
    JKS_PASS=$FORK_JKS_PASS
    if [[ ! -f "$KEYSTORE" ]]; then
        keytool -genkeypair -keystore "$KEYSTORE" -storetype PKCS12 -storepass "$JKS_PASS" -keypass "$JKS_PASS" \
            -alias edoproduo -keyalg RSA -keysize 4096 -validity 36500 -dname "CN=EDOPro Duo" -noprompt
        touch .fork-keystore-created
    fi
elif [[ -z "$JKS_PASS" ]]; then
    # No secrets at all: throwaway key, so these builds can't update each other.
    echo "::warning::No FORK_JKS_PASS secret set; signing with a throwaway key"
    KEYSTORE=ci-throwaway.jks
    JKS_PASS=throwaway
    rm -f "$KEYSTORE"
    keytool -genkeypair -keystore "$KEYSTORE" -storepass "$JKS_PASS" -keypass "$JKS_PASS" -alias fork \
        -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=EDOPro fork build" -noprompt
fi
BUILD_TOOLS_PATH=${BUILD_TOOLS_PATH:-$ANDROID_HOME/build-tools/36.0.0}

"$BUILD_TOOLS_PATH"/zipalign -v -P 16 4 build/outputs/apk/release/EDOPro-release-unsigned.apk build/outputs/apk/release/EDOPro-release-unsigned-aligned.apk
mkdir -p release
"$BUILD_TOOLS_PATH"/apksigner sign --ks "$KEYSTORE" --ks-pass pass:"$JKS_PASS" --out release/"$OUT_APK" build/outputs/apk/release/EDOPro-release-unsigned-aligned.apk
