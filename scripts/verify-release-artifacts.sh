#!/usr/bin/env bash
set -euo pipefail

CLASSIC_MODE=0
STANDARD_API21_MODE=0
if [ "${1:-}" = "--classic" ]; then
    CLASSIC_MODE=1
    shift
elif [ "${1:-}" = "--standard-api21" ]; then
    STANDARD_API21_MODE=1
    shift
fi

if [ "$#" -lt 2 ]; then
    echo "Usage: $0 [--classic|--standard-api21] <readelf-bin> <sdk-root>" >&2
    exit 1
fi

READELF="$1"
SDK_ROOT="$2"
ZIPALIGN="$(find "$SDK_ROOT/build-tools" -name zipalign | sort -V | tail -n1)"
[ -x "$ZIPALIGN" ] || { echo "ERROR: zipalign not found under $SDK_ROOT/build-tools" >&2; exit 1; }

if [ "$STANDARD_API21_MODE" -eq 1 ]; then
    if "$READELF" -s app/build/intermediates/merged_native_libs/standardRelease/mergeStandardReleaseNativeLibs/out/lib/*/libhtoppty.so \
        | grep -E "@LIBC_"; then
        echo "ERROR: Found post-API-21 Bionic symbol dependency in standard API 21 libhtoppty.so" >&2
        exit 1
    fi

    for abi in arm64-v8a x86_64; do
        bash scripts/verify-elf.sh "$READELF" \
            "app/build/intermediates/merged_native_libs/standardRelease/mergeStandardReleaseNativeLibs/out/lib/$abi/libhtoppty.so"
    done

    if "$READELF" -n app/build/intermediates/stripped_native_libs/standardRelease/stripStandardReleaseDebugSymbols/out/lib/*/libhtoppty.so \
        | grep -q "NT_GNU_BUILD_ID"; then
        echo "ERROR: Found non-deterministic NT_GNU_BUILD_ID note in standard API 21 libhtoppty.so" >&2
        exit 1
    fi

    echo "All standard API 21 AAB ELF and reproducibility checks passed."
    exit 0
fi

if [ "$CLASSIC_MODE" -eq 1 ]; then
    if "$READELF" -s app/src/classic/jniLibs/*/libhtop_bundled.so \
        app/build/intermediates/merged_native_libs/classicRelease/mergeClassicReleaseNativeLibs/out/lib/*/libhtoppty.so \
        | grep -E "@LIBC_"; then
        echo "ERROR: Found post-API-16 Bionic symbol dependency in classic native libs" >&2
        exit 1
    fi

    for bin in app/src/classic/jniLibs/*/libhtop_bundled.so \
        app/build/intermediates/merged_native_libs/classicRelease/mergeClassicReleaseNativeLibs/out/lib/*/libhtoppty.so; do
        if ! "$READELF" -lW "$bin" | awk '$1 == "GNU_RELRO" { found = 1 } END { exit !found }'; then
            echo "ERROR: $bin is missing GNU_RELRO segment" >&2
            exit 1
        fi
    done

    if strings app/src/classic/jniLibs/*/libhtop_bundled.so | grep -q "/home/"; then
        echo "ERROR: Found unmapped /home/ path in classic libhtop_bundled.so" >&2
        exit 1
    fi

    for bin in app/src/classic/jniLibs/*/libhtop_bundled.so \
        app/build/intermediates/stripped_native_libs/classicRelease/stripClassicReleaseDebugSymbols/out/lib/*/libhtoppty.so; do
        if "$READELF" -SW "$bin" | grep -q '\.note\.gnu\.build-id'; then
            echo "ERROR: Found non-deterministic .note.gnu.build-id section in $bin" >&2
            exit 1
        fi
    done

    for apk in app/build/outputs/apk/classic/release/*.apk; do
        "$ZIPALIGN" -c -P 16 4 "$apk"
    done

    echo "All classic ELF, zipalign -P 16, and reproducibility checks passed."
    exit 0
fi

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
        case "$lib" in
            *classicRelease*) continue ;;
        esac
        bash scripts/verify-elf.sh "$READELF" "$lib"
    done
done

if strings app/src/main/jniLibs/*/libhtop_bundled.so | grep -q "/home/"; then
    echo "ERROR: Found unmapped /home/ path in libhtop_bundled.so" >&2
    exit 1
fi

if "$READELF" -n app/src/main/jniLibs/*/libhtop_bundled.so \
    app/build/intermediates/stripped_native_libs/standardRelease/stripStandardReleaseDebugSymbols/out/lib/*/libhtoppty.so \
    app/build/intermediates/stripped_native_libs/legacyRelease/stripLegacyReleaseDebugSymbols/out/lib/*/libhtoppty.so \
    | grep -q "NT_GNU_BUILD_ID"; then
    echo "ERROR: Found non-deterministic NT_GNU_BUILD_ID note in native libs" >&2
    exit 1
fi

for apk in app/build/outputs/apk/standard/release/*.apk app/build/outputs/apk/legacy/release/*.apk; do
    "$ZIPALIGN" -c -P 16 4 "$apk"
done

echo "All ELF, zipalign -P 16, and reproducibility checks passed."
