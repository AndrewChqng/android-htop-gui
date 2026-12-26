#!/usr/bin/env bash
set -euo pipefail

if [ "$#" -lt 2 ]; then
    echo "Usage: $0 <readelf-bin> <sdk-root>" >&2
    exit 1
fi

READELF="$1"
SDK_ROOT="$2"

if "$READELF" -s app/src/main/jniLibs/*/libhtop_bundled.so \
    app/build/intermediates/merged_native_libs/legacyRelease/mergeLegacyReleaseNativeLibs/out/lib/*/libhtoppty.so \
    | grep -E "@LIBC_"; then
    echo "ERROR: Found post-API-21 Bionic symbol dependency in legacy native libs" >&2
    exit 1
fi

if "$READELF" -s app/build/intermediates/merged_native_libs/standardRelease/mergeStandardReleaseNativeLibs/out/lib/*/libhtoppty.so \
    | grep -E "@LIBC_[^N]"; then
    echo "ERROR: Found post-API-24 Bionic symbol dependency in standard libhtoppty.so" >&2
    exit 1
fi

for abi in arm64-v8a x86_64; do
    bash scripts/verify-elf.sh "$READELF" "app/src/main/jniLibs/$abi/libhtop_bundled.so"
    for lib in app/build/intermediates/merged_native_libs/*Release/merge*ReleaseNativeLibs/out/lib/"$abi"/libhtoppty.so; do
        bash scripts/verify-elf.sh "$READELF" "$lib"
    done
done

if strings app/src/main/jniLibs/*/libhtop_bundled.so | grep -q "/home/"; then
    echo "ERROR: Found unmapped /home/ path in libhtop_bundled.so" >&2
    exit 1
fi

if "$READELF" -n app/src/main/jniLibs/*/libhtop_bundled.so \
    app/build/intermediates/stripped_native_libs/*Release/strip*ReleaseDebugSymbols/out/lib/*/libhtoppty.so \
    | grep -q "NT_GNU_BUILD_ID"; then
    echo "ERROR: Found non-deterministic NT_GNU_BUILD_ID note in native libs" >&2
    exit 1
fi

ZIPALIGN="$(find "$SDK_ROOT/build-tools" -name zipalign | sort -V | tail -n1)"
[ -x "$ZIPALIGN" ] || { echo "ERROR: zipalign not found under $SDK_ROOT/build-tools" >&2; exit 1; }
for apk in app/build/outputs/apk/standard/release/*.apk app/build/outputs/apk/legacy/release/*.apk; do
    "$ZIPALIGN" -c -P 16 4 "$apk"
done

echo "All ELF, zipalign -P 16, and reproducibility checks passed."
