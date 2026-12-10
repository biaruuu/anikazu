#!/usr/bin/env bash
# Builds cpp-core into Android .so libraries under app/src/main/jniLibs. Needs the Android NDK (ANDROID_NDK_HOME).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
: "${ANDROID_NDK_HOME:=${ANDROID_NDK_LATEST_HOME:-}}"
[ -n "$ANDROID_NDK_HOME" ] || { echo "ANDROID_NDK_HOME is not set" >&2; exit 1; }
BIN="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"

# Host test first, a broken core never gets packed
g++ -std=c++17 -Wall -O2 "$ROOT/cpp-core/test/test.cpp" "$ROOT/cpp-core/subtitle.cpp" -o /tmp/cpp-core-test
/tmp/cpp-core-test

build() { # abi compiler
  mkdir -p "$ROOT/app/src/main/jniLibs/$1"
  "$BIN/$2" -std=c++17 -O2 -fPIC -shared -fno-exceptions -fno-rtti -static-libstdc++ \
    -Wl,-z,max-page-size=16384 -Wl,--gc-sections -s \
    "$ROOT/cpp-core/jni.cpp" "$ROOT/cpp-core/subtitle.cpp" -o "$ROOT/app/src/main/jniLibs/$1/libanikazu_cpp.so"
}
build arm64-v8a aarch64-linux-android23-clang++
build armeabi-v7a armv7a-linux-androideabi23-clang++
build x86_64 x86_64-linux-android23-clang++
ls -R "$ROOT/app/src/main/jniLibs" | grep -E "anikazu_cpp|:"
