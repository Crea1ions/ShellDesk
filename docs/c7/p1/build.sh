#!/bin/sh
# C7/P1 : exécutable Bionic arm64 livré comme lib*.so (variante debug uniquement).
set -e
TC=/home/gui/Android/Sdk/ndk/28.2.13676358/toolchains/llvm/prebuilt/linux-x86_64/bin
OUT=app/src/debug/jniLibs/arm64-v8a/libc7hello.so
"$TC/aarch64-linux-android24-clang" -O2 -fPIE -pie -Wl,-z,max-page-size=16384 docs/c7/p1/c7hello.c -o "$OUT"
"$TC/llvm-readelf" -h -l "$OUT" | grep -E 'Type:|Machine:|LOAD|interpreter'
