#!/usr/bin/env bash
#
# Wrapper around the third_party/android-htop (arter97/android-htop) git submodule.
# Builds self-contained htop binaries for all app ABIs (arm64-v8a, armeabi-v7a, x86_64, x86),
# enforces reproducible build flags (-ffile-prefix-map, SOURCE_DATE_EPOCH) and SHA-256
# source tarball verification, verifies 16 KB ELF LOAD alignment on 64-bit ABIs,
# installs them into app/src/main/jniLibs/<abi>/libhtop_bundled.so, and records build
# metadata in third_party/VERSIONS.txt while keeping the submodule working tree clean.
#
# Offline / F-Droid build support:
#   - Defaults HTOP_VERSION and NCURSES_VERSION from third_party/VERSIONS.txt so
#     resolve_versions() does not need network access.
#   - Accepts NCURSES_SRC_DIR and HTOP_SRC_DIR (e.g. from F-Droid srclibs) or
#     pre-populated third_party/android-htop/build/{ncurses-*,htop-*} directories,
#     runs autogen.sh/autoreconf when ./configure is absent (git checkouts), and
#     touches archive markers so third_party/android-htop/build.sh performs zero
#     network downloads.
#   - Set SKIP_VERSIONS_UPDATE=1 to leave third_party/VERSIONS.txt untouched
#     (automatically skipped for non-default ABI sets or API < 21 overrides).
#
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SUBMODULE_DIR="$ROOT_DIR/third_party/android-htop"
WORK_DIR="${WORK:-$SUBMODULE_DIR/build}"
JNI_TARGET_DIR="$ROOT_DIR/app/src/main/jniLibs"
VERSIONS_FILE="$ROOT_DIR/third_party/VERSIONS.txt"

PASSTHROUGH_ARGS=()
while [ "$#" -gt 0 ]; do
  case "$1" in
    --clean-prebuilt)
      rm -f "$JNI_TARGET_DIR"/*/libhtop_bundled.so
      shift
      ;;
    --jni-dir)
      [ "$#" -ge 2 ] || { echo "Missing value for $1" >&2; exit 1; }
      JNI_TARGET_DIR="$2"
      shift 2
      ;;
    --ncurses-src)
      [ "$#" -ge 2 ] || { echo "Missing value for $1" >&2; exit 1; }
      NCURSES_SRC_DIR="$2"
      shift 2
      ;;
    --htop-src)
      [ "$#" -ge 2 ] || { echo "Missing value for $1" >&2; exit 1; }
      HTOP_SRC_DIR="$2"
      shift 2
      ;;
    *)
      PASSTHROUGH_ARGS+=("$1")
      shift
      ;;
  esac
done

export ABIS="${ABIS:-arm64-v8a armeabi-v7a x86_64 x86}"
export API="${API:-21}"
export WORK="$WORK_DIR"
export FALLBACKS="${FALLBACKS:-xterm-256color}"
export SOURCE_DATE_EPOCH="${SOURCE_DATE_EPOCH:-315532800}"
export ZERO_AR_DATE=1
export LC_ALL=C
export TZ=UTC

PINNED_NCURSES_VERSION=""
PINNED_NCURSES_SHA256=""
PINNED_HTOP_VERSION=""
PINNED_HTOP_SHA256=""
if [ -f "$VERSIONS_FILE" ]; then
  PINNED_NCURSES_VERSION="$(sed -n 's/^ncurses=//p' "$VERSIONS_FILE" | head -n1)"
  PINNED_NCURSES_SHA256="$(sed -n 's/^ncurses_sha256=//p' "$VERSIONS_FILE" | head -n1)"
  PINNED_HTOP_VERSION="$(sed -n 's/^htop=//p' "$VERSIONS_FILE" | head -n1)"
  PINNED_HTOP_SHA256="$(sed -n 's/^htop_sha256=//p' "$VERSIONS_FILE" | head -n1)"
fi

# Default pinned versions from third_party/VERSIONS.txt so offline builds never query the network.
if [ -z "${NCURSES_VERSION:-}" ] && [ -n "$PINNED_NCURSES_VERSION" ]; then
  export NCURSES_VERSION="$PINNED_NCURSES_VERSION"
fi
if [ -z "${HTOP_VERSION:-}" ] && [ -n "$PINNED_HTOP_VERSION" ]; then
  export HTOP_VERSION="$PINNED_HTOP_VERSION"
fi

# Auto-detect ANDROID_NDK_HOME from ANDROID_HOME / ANDROID_SDK_ROOT if unset (e.g. on F-Droid).
if [ -z "${ANDROID_NDK_HOME:-}" ]; then
  if [ -n "${ANDROID_NDK_ROOT:-}" ] && [ -d "$ANDROID_NDK_ROOT" ]; then
    export ANDROID_NDK_HOME="$ANDROID_NDK_ROOT"
  else
    SDK_DIR="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
    if [ -z "$SDK_DIR" ] && [ -f "$ROOT_DIR/local.properties" ]; then
      SDK_DIR="$(sed -n 's/^sdk\.dir=//p' "$ROOT_DIR/local.properties" | head -n1)"
    fi
    if [ -n "$SDK_DIR" ] && [ -d "$SDK_DIR/ndk" ]; then
      LATEST_LOCAL_NDK="$(find "$SDK_DIR/ndk" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -n1)"
      if [ -n "$LATEST_LOCAL_NDK" ]; then
        export ANDROID_NDK_HOME="$LATEST_LOCAL_NDK"
      fi
    fi
  fi
fi

if [ ! -x "$SUBMODULE_DIR/build.sh" ]; then
  echo "Submodule not initialized at $SUBMODULE_DIR; running git submodule update --init"
  git -C "$ROOT_DIR" submodule update --init --recursive
fi

mkdir -p "$WORK_DIR"

# Provide compat <langinfo.h> and <wctype.h> shims when targeting Android API < 26 so ncurses and
# htop retain UTF-8 CODESET detection and full Unicode iswprint() classification on Android 5.x
# (whose Bionic libc returns 0 for iswprint() on box-drawing/symbol glyphs like ▽, ├, ─).
COMPAT_INC_DIR="$WORK_DIR/compat-include"
mkdir -p "$COMPAT_INC_DIR"
cat > "$COMPAT_INC_DIR/langinfo.h" <<'EOF'
#ifndef ANDROID_HTOP_COMPAT_LANGINFO_H
#define ANDROID_HTOP_COMPAT_LANGINFO_H
#ifdef __clang__
#pragma clang system_header
#endif
#include_next <langinfo.h>

#if defined(__ANDROID__) && defined(__ANDROID_API__) && (__ANDROID_API__ < 26)
#include <stdlib.h>

static inline char *nl_langinfo(nl_item __item) {
    static char __utf8[] = "UTF-8";
    static char __ascii[] = "ASCII";
    static char __empty[] = "";
    if (__item == CODESET) {
        return (MB_CUR_MAX == 1) ? __ascii : __utf8;
    }
    return __empty;
}
#endif

#endif
EOF

cat > "$COMPAT_INC_DIR/wctype.h" <<'EOF'
#ifndef ANDROID_HTOP_COMPAT_WCTYPE_H
#define ANDROID_HTOP_COMPAT_WCTYPE_H
#ifdef __clang__
#pragma clang system_header
#endif
#include_next <wctype.h>

#if defined(__ANDROID__) && defined(__ANDROID_API__) && (__ANDROID_API__ < 26)
#include <android/api-level.h>

static inline int __android_htop_iswprint(wint_t __wc) {
    static int __device_api = 0;
    unsigned long __cp = (unsigned long)__wc;
    if ((iswprint)(__wc)) {
        return 1;
    }
    int api = __atomic_load_n(&__device_api, __ATOMIC_RELAXED);
    if (api == 0) {
        api = android_get_device_api_level();
        __atomic_store_n(&__device_api, api, __ATOMIC_RELAXED);
    }
    if (api >= 26) {
        return 0;
    }
    if (__cp < 0xA0UL || __cp == 0xADUL) {
        return 0;
    }
    if (__cp > 0x10FFFFUL ||
        (__cp >= 0xD800UL && __cp <= 0xDFFFUL) ||
        (__cp >= 0xFDD0UL && __cp <= 0xFDEFUL) ||
        ((__cp & 0xFFFEUL) == 0xFFFEUL) ||
        (__cp >= 0x200BUL && __cp <= 0x200FUL) ||
        (__cp >= 0x2028UL && __cp <= 0x202FUL) ||
        (__cp >= 0x2060UL && __cp <= 0x206FUL) ||
        (__cp >= 0xFE00UL && __cp <= 0xFE0FUL) ||
        __cp == 0xFEFFUL) {
        return 0;
    }
    return 1;
}
#undef iswprint
#define iswprint(__wc) __android_htop_iswprint(__wc)
#endif

#endif
EOF

# Inject API < 21 shims for stpcpy (htop Process.c) and twalk (ncurses lib_tparm.c cleanup).
if [ "$API" -lt 21 ]; then
  cat > "$COMPAT_INC_DIR/string.h" <<'EOF'
#ifndef ANDROID_HTOP_COMPAT_STRING_H
#define ANDROID_HTOP_COMPAT_STRING_H
#ifdef __clang__
#pragma clang system_header
#endif
#include_next <string.h>

#if defined(__ANDROID__) && defined(__ANDROID_API__) && (__ANDROID_API__ < 21)
static inline char *__android_htop_stpcpy(char *__dst, const char *__src) {
    size_t __len = strlen(__src);
    memcpy(__dst, __src, __len + 1);
    return __dst + __len;
}
#undef stpcpy
#define stpcpy(__dst, __src) __android_htop_stpcpy((__dst), (__src))
#endif

#endif
EOF
  cat > "$COMPAT_INC_DIR/search.h" <<'EOF'
#ifndef ANDROID_HTOP_COMPAT_SEARCH_H
#define ANDROID_HTOP_COMPAT_SEARCH_H
#ifdef __clang__
#pragma clang system_header
#endif
#include_next <search.h>

#if defined(__ANDROID__) && defined(__ANDROID_API__) && (__ANDROID_API__ < 21)
static inline void __android_htop_twalk_noop(
    const void *__root,
    void (*__action)(const void *, VISIT, int)
) {
    (void)__root;
    (void)__action;
}
#undef twalk
#define twalk(__root, __action) __android_htop_twalk_noop((__root), (__action))
#endif

#endif
EOF
else
  rm -f "$COMPAT_INC_DIR/string.h" "$COMPAT_INC_DIR/search.h"
fi

# Inject compat include (API < 26) and reproducible path-mapping flags into autoconf configure
# runs via CONFIG_SITE without modifying the upstream third_party/android-htop submodule.
COMPAT_CFLAGS=""
if [ "$API" -lt 26 ]; then
  COMPAT_CFLAGS="-isystem $COMPAT_INC_DIR "
fi
CONFIG_SITE_FILE="$WORK_DIR/config.site"
cat > "$CONFIG_SITE_FILE" <<EOF
CFLAGS="\${CFLAGS:-} -DNDEBUG -Oz -flto -fno-semantic-interposition ${COMPAT_CFLAGS}-fvisibility=hidden -fno-unwind-tables -fno-asynchronous-unwind-tables -ffile-prefix-map=$WORK_DIR=/build -fdebug-prefix-map=$WORK_DIR=/build"
LDFLAGS="\${LDFLAGS:-} -Oz -flto -Wl,--icf=all -Wl,-Bsymbolic -Wl,--no-export-dynamic -Wl,--build-id=none"
EOF
export CONFIG_SITE="$CONFIG_SITE_FILE"

# Stage offline ncurses source directory if provided (e.g. F-Droid srclibs).
if [ -n "${NCURSES_SRC_DIR:-}" ]; then
  [ -d "$NCURSES_SRC_DIR" ] || { echo "NCURSES_SRC_DIR does not exist: $NCURSES_SRC_DIR" >&2; exit 1; }
  if [ -z "${NCURSES_VERSION:-}" ] && [ -f "$NCURSES_SRC_DIR/VERSION" ]; then
    NCURSES_VERSION="$(awk '{print $2}' "$NCURSES_SRC_DIR/VERSION" | head -n1)"
    export NCURSES_VERSION
  fi
  target_ncurses="$WORK_DIR/ncurses-$NCURSES_VERSION"
  if [ "$(cd "$NCURSES_SRC_DIR" && pwd)" != "$(mkdir -p "$target_ncurses" && cd "$target_ncurses" && pwd)" ]; then
    rm -rf "$target_ncurses"
    cp -a "$NCURSES_SRC_DIR" "$target_ncurses"
  fi
fi

# Stage offline htop source directory if provided (e.g. F-Droid srclibs).
if [ -n "${HTOP_SRC_DIR:-}" ]; then
  [ -d "$HTOP_SRC_DIR" ] || { echo "HTOP_SRC_DIR does not exist: $HTOP_SRC_DIR" >&2; exit 1; }
  target_htop="$WORK_DIR/htop-${HTOP_VERSION#v}"
  if [ "$(cd "$HTOP_SRC_DIR" && pwd)" != "$(mkdir -p "$target_htop" && cd "$target_htop" && pwd)" ]; then
    rm -rf "$target_htop"
    cp -a "$HTOP_SRC_DIR" "$target_htop"
  fi
fi

# If unpacked source directories already exist in WORK_DIR, prepare configure (for git checkouts)
# and touch archive markers so third_party/android-htop/build.sh skips curl & tar.
if [ -n "${NCURSES_VERSION:-}" ] && [ -d "$WORK_DIR/ncurses-$NCURSES_VERSION" ]; then
  [ -f "$WORK_DIR/ncurses-$NCURSES_VERSION.tar.gz" ] || : > "$WORK_DIR/ncurses-$NCURSES_VERSION.tar.gz"
fi
if [ -n "${HTOP_VERSION:-}" ] && [ -d "$WORK_DIR/htop-${HTOP_VERSION#v}" ]; then
  htop_dir="$WORK_DIR/htop-${HTOP_VERSION#v}"
  if [ ! -x "$htop_dir/configure" ]; then
    echo "==> Running autogen.sh / autoreconf in $htop_dir"
    ( cd "$htop_dir" && if [ -x ./autogen.sh ]; then ./autogen.sh; else autoreconf -fi; fi )
  fi
  [ -f "$WORK_DIR/htop-$HTOP_VERSION.tar.xz" ] || : > "$WORK_DIR/htop-$HTOP_VERSION.tar.xz"
fi

NCURSES_TAR="$WORK_DIR/ncurses-${NCURSES_VERSION:-}.tar.gz"
HTOP_TAR="$WORK_DIR/htop-${HTOP_VERSION:-}.tar.xz"
ACTUAL_NCURSES_SHA256="$PINNED_NCURSES_SHA256"
ACTUAL_HTOP_SHA256="$PINNED_HTOP_SHA256"

# Download and verify pinned source tarballs BEFORE executing third_party/android-htop/build.sh.
if [ -n "${NCURSES_VERSION:-}" ] && [ ! -d "$WORK_DIR/ncurses-$NCURSES_VERSION" ]; then
  if [ ! -f "$NCURSES_TAR" ]; then
    NCURSES_MIRRORS="${NCURSES_MIRRORS:-https://ftp.gnu.org/gnu/ncurses https://invisible-mirror.net/archives/ncurses https://ftpmirror.gnu.org/gnu/ncurses}"
    downloaded_ncurses=0
    for mirror in $NCURSES_MIRRORS; do
      if curl --retry 3 --retry-delay 2 --connect-timeout 20 -fsSL \
          "$mirror/ncurses-$NCURSES_VERSION.tar.gz" -o "$NCURSES_TAR.tmp"; then
        mv -f "$NCURSES_TAR.tmp" "$NCURSES_TAR"
        downloaded_ncurses=1
        break
      fi
      rm -f "$NCURSES_TAR.tmp"
    done
    if [ "$downloaded_ncurses" -ne 1 ]; then
      echo "ERROR: failed to download ncurses-$NCURSES_VERSION.tar.gz from all mirrors" >&2
      exit 1
    fi
  fi
  if [ -s "$NCURSES_TAR" ]; then
    ACTUAL_NCURSES_SHA256="$(sha256sum "$NCURSES_TAR" | awk '{print $1}')"
    if [ "$NCURSES_VERSION" = "$PINNED_NCURSES_VERSION" ] && [ -n "$PINNED_NCURSES_SHA256" ] && \
       [ "$ACTUAL_NCURSES_SHA256" != "$PINNED_NCURSES_SHA256" ]; then
      echo "ERROR: ncurses tarball SHA-256 mismatch: expected $PINNED_NCURSES_SHA256, got $ACTUAL_NCURSES_SHA256" >&2
      rm -f "$NCURSES_TAR"
      exit 1
    fi
  fi
fi

if [ -n "${HTOP_VERSION:-}" ] && [ ! -d "$WORK_DIR/htop-${HTOP_VERSION#v}" ]; then
  if [ ! -f "$HTOP_TAR" ]; then
    if ! curl --retry 3 --retry-delay 2 --connect-timeout 20 -fsSL \
        "https://github.com/htop-dev/htop/releases/download/$HTOP_VERSION/htop-${HTOP_VERSION#v}.tar.xz" \
        -o "$HTOP_TAR.tmp"; then
      rm -f "$HTOP_TAR.tmp"
      echo "ERROR: failed to download htop-${HTOP_VERSION#v}.tar.xz" >&2
      exit 1
    fi
    mv -f "$HTOP_TAR.tmp" "$HTOP_TAR"
  fi
  if [ -s "$HTOP_TAR" ]; then
    ACTUAL_HTOP_SHA256="$(sha256sum "$HTOP_TAR" | awk '{print $1}')"
    if [ "$HTOP_VERSION" = "$PINNED_HTOP_VERSION" ] && [ -n "$PINNED_HTOP_SHA256" ] && \
       [ "$ACTUAL_HTOP_SHA256" != "$PINNED_HTOP_SHA256" ]; then
      echo "ERROR: htop tarball SHA-256 mismatch: expected $PINNED_HTOP_SHA256, got $ACTUAL_HTOP_SHA256" >&2
      rm -f "$HTOP_TAR"
      exit 1
    fi
  fi
fi

"$SUBMODULE_DIR/build.sh" "${PASSTHROUGH_ARGS[@]}"

READELF=""
if [ -n "${ANDROID_NDK_HOME:-}" ] && [ -x "$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf" ]; then
  READELF="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf"
elif command -v llvm-readelf >/dev/null 2>&1; then
  READELF="$(command -v llvm-readelf)"
elif command -v readelf >/dev/null 2>&1; then
  READELF="$(command -v readelf)"
fi

STRIP_BIN=""
if [ -n "${ANDROID_NDK_HOME:-}" ] && [ -x "$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip" ]; then
  STRIP_BIN="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip"
elif command -v llvm-strip >/dev/null 2>&1; then
  STRIP_BIN="$(command -v llvm-strip)"
fi

for abi in $ABIS; do
  bin="$SUBMODULE_DIR/dist/$abi/htop"
  [ -f "$bin" ] || { echo "Missing built binary: $bin" >&2; exit 1; }

  if [ -n "$STRIP_BIN" ]; then
    "$STRIP_BIN" --strip-all --remove-section=.comment --remove-section=.note.gnu.build-id "$bin"
  fi

  if [ -n "$READELF" ]; then
    case "$abi" in
      arm64-v8a|x86_64)
        if ! bash "$(dirname "$0")/verify-elf.sh" "$READELF" "$bin"; then
          echo "ERROR: $abi binary is not 16 KB (0x4000) page-aligned on all LOAD segments (use Android NDK r28+)" >&2
          exit 1
        fi
        ;;
    esac
  fi

  mkdir -p "$JNI_TARGET_DIR/$abi"
  install -m 755 "$bin" "$JNI_TARGET_DIR/$abi/libhtop_bundled.so"
  touch -d "@$SOURCE_DATE_EPOCH" "$JNI_TARGET_DIR/$abi/libhtop_bundled.so"
done

SUBMODULE_COMMIT="$(git -C "$SUBMODULE_DIR" rev-parse HEAD 2>/dev/null || echo unknown)"
BUILT_NDK="$(sed -n 's/^ndk=//p' "$SUBMODULE_DIR/dist/versions.txt")"
BUILT_NCURSES="$(sed -n 's/^ncurses=//p' "$SUBMODULE_DIR/dist/versions.txt")"
BUILT_HTOP="$(sed -n 's/^htop=//p' "$SUBMODULE_DIR/dist/versions.txt")"
BUILT_API="$(sed -n 's/^api=//p' "$SUBMODULE_DIR/dist/versions.txt")"
DEFAULT_ABIS="arm64-v8a armeabi-v7a x86_64 x86"
if [ "${SKIP_VERSIONS_UPDATE:-0}" = "1" ] || [ "$ABIS" != "$DEFAULT_ABIS" ] || [ "$API" -lt 21 ]; then
  echo "==> Skipping $VERSIONS_FILE update (partial ABI set, API=$API, or SKIP_VERSIONS_UPDATE=1)"
else
  {
    echo "submodule_commit=$SUBMODULE_COMMIT"
    echo "ndk=$BUILT_NDK"
    echo "ncurses=$BUILT_NCURSES"
    [ -n "$ACTUAL_NCURSES_SHA256" ] && echo "ncurses_sha256=$ACTUAL_NCURSES_SHA256"
    echo "htop=$BUILT_HTOP"
    [ -n "$ACTUAL_HTOP_SHA256" ] && echo "htop_sha256=$ACTUAL_HTOP_SHA256"
    echo "api=$BUILT_API"
  } > "$VERSIONS_FILE"
  echo "==> Updated $VERSIONS_FILE"
  cat "$VERSIONS_FILE"
fi

echo "==> Installed bundled htop binaries into $JNI_TARGET_DIR"
