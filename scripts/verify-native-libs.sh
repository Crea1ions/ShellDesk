#!/usr/bin/env bash
# Verifies the native libraries really packaged in an APK:
#  - libtermux.so exists only for the supported ABIs (arm64-v8a, x86_64);
#  - it is the one built from app/src/main/cpp (not the prebuilt AAR copy): it must differ from the AAR
#    and every PT_LOAD segment must be aligned on 16 KB (0x4000) or more;
#  - the APK itself passes zipalign -P 16.
# Usage: scripts/verify-native-libs.sh [path/to/app.apk] [path/to/terminal-emulator.aar]
set -euo pipefail

APK="${1:-app/build/outputs/apk/debug/app-debug.apk}"
AAR="${2:-}"
SDK="${ANDROID_HOME:-$HOME/Android/Sdk}"
ZIPALIGN="$(ls "$SDK"/build-tools/*/zipalign 2>/dev/null | sort -V | tail -1 || true)"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
fail=0

unzip -q -o "$APK" 'lib/*/libtermux.so' -d "$WORK/apk" 2>/dev/null || true
if [ -n "$AAR" ]; then unzip -q -o "$AAR" 'jni/*/libtermux.so' -d "$WORK/aar" 2>/dev/null || true; fi

present="$(cd "$WORK/apk" 2>/dev/null && ls lib 2>/dev/null | sort | tr '\n' ' ' || true)"
if [ "$present" != "arm64-v8a x86_64 " ]; then
  echo "FAIL: libtermux.so ABIs in APK = [${present}], expected [arm64-v8a x86_64 ]"; fail=1
fi

for abi in arm64-v8a x86_64; do
  lib="$WORK/apk/lib/$abi/libtermux.so"
  [ -f "$lib" ] || continue
  aligns="$(readelf -lW "$lib" | awk '/LOAD/{print $NF}' | sort -u)"
  for a in $aligns; do
    if [ $((a)) -lt 16384 ]; then echo "FAIL: $abi PT_LOAD alignment $a < 0x4000"; fail=1; fi
  done
  line="$abi: sha256=$(sha256sum "$lib" | cut -c1-16) PT_LOAD align=$(echo $aligns | tr '\n' ' ')"
  if [ -f "$WORK/aar/jni/$abi/libtermux.so" ]; then
    if cmp -s "$lib" "$WORK/aar/jni/$abi/libtermux.so"; then
      echo "FAIL: $abi libtermux.so is the prebuilt AAR binary"; fail=1
    else
      line="$line (differs from the AAR binary)"
    fi
  fi
  echo "$line"
done

if [ -n "$ZIPALIGN" ]; then
  if "$ZIPALIGN" -c -P 16 4 "$APK" >/dev/null; then echo "zipalign -P 16: OK"; else echo "FAIL: zipalign -P 16"; fail=1; fi
else
  echo "WARN: zipalign not found, zip alignment not checked"
fi

if [ "$fail" -eq 0 ]; then echo "native libs OK"; else echo "native libs check FAILED"; exit 1; fi
