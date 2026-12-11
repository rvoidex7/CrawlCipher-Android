#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
NATIVE_LIB_DIR="${ROOT_DIR}/app/src/main/jniLibs/arm64-v8a"

for library in libCrawlCipher.Core.so libcrawlcipher_runtime.so; do
    if [[ ! -f "${NATIVE_LIB_DIR}/${library}" ]]; then
        echo "ERROR: Required Android ARM64 library is missing:" >&2
        echo "  ${NATIVE_LIB_DIR}/${library}" >&2
        echo "Build the CrawlCipher Android libraries and copy them into app/src/main/jniLibs/arm64-v8a/." >&2
        exit 1
    fi
done

"${ROOT_DIR}/gradlew" --no-configuration-cache :app:verifyDebugNativeRuntime

echo
echo "Debug APK: ${ROOT_DIR}/app/build/outputs/apk/debug/app-debug.apk"
