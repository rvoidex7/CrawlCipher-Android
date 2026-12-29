#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
NATIVE_LIB_DIR="${ROOT_DIR}/app/src/main/jniLibs/arm64-v8a"
APK="${ROOT_DIR}/app/build/outputs/apk/debug/app-debug.apk"
ANDROID_SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-${HOME}/Android/Sdk}}"
ADB="${ANDROID_SDK}/platform-tools/adb"
[[ -x "${ADB}" ]] || ADB="$(command -v adb || true)"

for library in libCrawlCipher.Core.so libcrawlcipher_runtime.so; do
    if [[ ! -f "${NATIVE_LIB_DIR}/${library}" ]]; then
        echo "ERROR: Required Android ARM64 library is missing:" >&2
        echo "  ${NATIVE_LIB_DIR}/${library}" >&2
        echo "Build the CrawlCipher Android libraries and copy them into app/src/main/jniLibs/arm64-v8a/." >&2
        exit 1
    fi
done

echo "Building and verifying the Android wrapper APK..."
"${ROOT_DIR}/gradlew" :app:testDebugUnitTest

echo
echo "Debug APK: ${APK}"

if [[ -z "${ADB}" || ! -t 0 ]]; then
    exit 0
fi

mapfile -t DEVICES < <("${ADB}" devices | awk '$2 == "device" { print $1 }')
if [[ ${#DEVICES[@]} -eq 0 ]]; then
    echo "No attached device; build only."
    exit 0
fi

echo "Attached devices:"
echo "  0) Build only (do not install)"
for i in "${!DEVICES[@]}"; do
    serial="${DEVICES[$i]}"
    kind="physical device"
    if [[ "${serial}" == emulator-* ]]; then
        kind="emulator"
    fi
    echo "  $((i + 1))) ${serial} (${kind})"
done

read -r -p "Select target [0]: " choice
choice="${choice:-0}"
if [[ "${choice}" == "0" ]]; then
    exit 0
fi
if ! [[ "${choice}" =~ ^[0-9]+$ ]] || (( choice < 1 || choice > ${#DEVICES[@]} )); then
    echo "Invalid selection" >&2
    exit 1
fi

serial="${DEVICES[$((choice - 1))]}"
"${ADB}" -s "${serial}" install -r "${APK}"
"${ADB}" -s "${serial}" shell am start -n com.crawlcipher.wrapper/.MainActivity
