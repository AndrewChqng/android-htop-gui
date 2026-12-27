# Android htop GUI

**A lightweight, zero-permission native `htop` process monitor & task manager for Android.**

Runs `htop` or `top` inside a C JNI pseudo-terminal (`/dev/ptmx` PTY) with full touch, mouse, hardware keyboard, soft keyboard (IME), and Android TV D-pad support. Works with **Root (`su`)**, **[Shizuku](https://shizuku.rikka.app/)** (no root required), and **Non-Root (`USER`)** modes.

- **Zero setup**: Ships a bundled native [`htop 3.5.3`](https://github.com/arter97/android-htop) (`libhtop_bundled.so`) with statically linked `ncurses 6.6` and compiled-in terminfo.
- **Offline by design**: No `INTERNET` permission, no ads, no telemetry.
- **Tiny footprint**: ~270–300 KB per-ABI split APKs (~470–800 KB universal).

<p>
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.andrewchqng.htop%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FAndrewChqng%2Fandroid-htop-gui%22%2C%22author%22%3A%22AndrewChqng%22%2C%22name%22%3A%22Android%20htop%22%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Afalse%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%2C%5C%22autoApkFilterByArch%5C%22%3Atrue%7D%22%7D"><img src="docs/badge_obtainium.png" alt="Get Android htop GUI on Obtainium" height="56"></a>
</p>

> **Join the Google Play closed test:** [Google Group](https://groups.google.com/g/andrewchqng-testing-group) → [Become a tester](https://play.google.com/apps/testing/com.andrewchqng.htop) → [Google Play](https://play.google.com/store/apps/details?id=com.andrewchqng.htop)

![Android htop GUI running as root on LineageOS](docs/screenshots/htop-root.png)

---

## Screenshots

| Root Mode (`ROOT` + `HTOP` on LineageOS) | Shizuku Mode (`SHZ` + `BND` `F5` Tree View) |
| :---: | :---: |
| ![Android htop Root Mode on LineageOS](docs/screenshots/htop-root.png) | ![Android htop Shizuku Mode Bundled htop F5 Tree View](docs/screenshots/htop-tree-shizuku.png) |
| Full `/proc` visibility via `su` | No root required via Shizuku + bundled `htop 3.5.3` |

| Legacy / Classic Device (Android 4.2.2 / API 17) | Interactive `F3` Search |
| :---: | :---: |
| ![Android htop classic variant running on Tesco Hudl HT7S3 Android 4.2.2](docs/screenshots/htop-classic.png) | ![Android htop interactive F3 process search](docs/screenshots/htop-search.png) |
| **`classic` (`ROOT` + `BND`)** on Hudl HT7S3 with dynamic toolbar overflow | Live `F3` search, `F4` filter, `F6` sort, pinch-zoom & touch scroll |

| Built-in Android `top` (`SHZ` + `TOP`) | Android TV Vertical Sidebar |
| :---: | :---: |
| ![Android top process monitor running via Shizuku](docs/screenshots/top-shizuku.png) | ![Android TV 2-column vertical left sidebar](docs/screenshots/tv-vertical-sidebar.png) |
| `/system/bin/top -d 1` from the toolbar picker | 2-column sidebar with `≡ MENU → HIDE` hint & overscan presets |

| Android TV Horizontal Bar |
| :---: |
| ![Android TV horizontal bottom bar with trailing OV0 and orientation toggle](docs/screenshots/tv-horizontal-bar.png) |
| Live-switch between vertical sidebar and horizontal bottom bar via the trailing toggle |

---

## Features

- **3 Backends (`ROOT` / `SHZ` / `USER`)** — switch anytime from the toolbar pill or exit banner:
  - **`ROOT` (`su`)**: Full `/proc` access, renice (`F7`/`F8`), and kill/signal (`F9`) via Magisk, KernelSU, APatch, or SuperSU.
  - **`SHZ` ([Shizuku](https://shizuku.rikka.app/))**: Privileged `UserService` under Android `shell` (`UID 2000`) or root — no rooting needed (`standard` flavor).
  - **`USER` (Non-Root)**: Sandboxed execution limited by Android's `/proc` and SELinux policies.
- **3 Monitor Modes (`HTOP` / `BND` / `TOP`)**:
  - **`HTOP`**: Device's built-in `htop` (e.g., `/system_ext/bin/htop` on LineageOS).
  - **`BND`**: Bundled self-contained `htop 3.5.3` (`libhtop_bundled.so`) with CPU affinity and compiled-in terminfo.
  - **`TOP`**: Built-in `/system/bin/top -d 1`.
- **Touch & Toolbar Controls**: Tap rows, column headers (sort), and `F1`–`F10` (`SGR 1006` mouse); vertical scroll, horizontal pan, long-press copy, pinch-to-zoom (`7sp`–`28sp`), and dynamic overflow toolbar (`KB`, `ESC`, `TAB`, sticky `CTRL`, arrows, `F1`–`F10`, `CPY`, `A-`/`A+`, restart, bar orientation toggle).
- **Hardware Peripherals & TV**: Full USB/Bluetooth keyboard (`F1`–`F12`, `Ctrl`/`Alt`/`Shift`), mouse scroll wheel, Android TV Leanback banner, `OV0`–`OV7` overscan presets, and D-pad remote support (`MENU` / long-press `OK` toggles toolbar).
- **Battery Friendly**: Pauses the child process (`SIGSTOP`/`SIGCONT`) when backgrounded.

---

## Download & Variants

All three flavors target **API 37** (`compileSdk = 37`, `targetSdk = 37`):

| Flavor | Supported Android | API Range | Target API | Backends | ABIs | APK Signing |
| :--- | :---: | :---: | :---: | :--- | :--- | :---: |
| **`standard`** (default) | **Android 7.0+** | `24–37` | `37` | `ROOT`, `SHZ`, `USER` | `arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`, `universal` | v2/v3 |
| **`legacy`** | **Android 5.0–6.0** | `21–37` | `37` | `ROOT`, `USER` | `arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`, `universal` | v1/v2/v3 |
| **`classic`** | **Android 4.1–4.4** | `16–37` | `37` | `ROOT`, `USER` | `armeabi-v7a`, `x86`, `universal` | v1/v2/v3 |

### Install Options

1. **[Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.andrewchqng.htop%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FAndrewChqng%2Fandroid-htop-gui%22%2C%22author%22%3A%22AndrewChqng%22%2C%22name%22%3A%22Android%20htop%22%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Afalse%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%2C%5C%22autoApkFilterByArch%5C%22%3Atrue%7D%22%7D)** *(recommended)* — automatically picks your device's per-ABI APK and keeps it updated.
2. **[GitHub Releases](https://github.com/AndrewChqng/android-htop-gui/releases/latest)** — download the matching per-ABI split APK (~270–300 KB), `universal` APK (~470–800 KB), or `.apks` bundle.
3. **[Google Play (Closed Test)](https://play.google.com/store/apps/details?id=com.andrewchqng.htop)** — join the [Google Group](https://groups.google.com/g/andrewchqng-testing-group) and opt in at the [testing page](https://play.google.com/apps/testing/com.andrewchqng.htop) first. Google Play serves `classic` (API 16–20) and a unified `standard` AAB (API 21–37; Shizuku enabled on API 24+).

### Why Not Just Use Termux?

- **Zero setup & tiny size** — ~400 KB–1.3 MB APK vs. a 200+ MB Linux environment.
- **No root needed for system processes** — Shizuku support built right in.
- **Made for touchscreens & TV remotes** — F-key bar, SGR mouse tap/scroll, overscan presets, and dynamic layout.
- **Offline** — no `INTERNET` permission.

---

## Tested Devices

| Device | Android / ABI | Flavors | Notes |
| :--- | :---: | :---: | :--- |
| **Tesco Hudl (`HT7S3`)** | Android 4.2.2 (API 17) / `armeabi-v7a` | `classic` | Root `su`, bundled `htop`, dynamic toolbar overflow |
| **Xiaomi Mi Box 3 (`MiBOX3`)** | Android 5.1.1 (API 22) / `armeabi-v7a` | `legacy` | SuperSU v2.82, Android TV sidebar + `MENU` toggle, UTF-8 glyphs via `<wctype.h>` shim |
| **Amazon Fire TV (`AFTKRT`)** | Android 11 (API 30) / `armeabi-v7a` | `standard`, `legacy` | MagiskSU (`su -i -c`), TV sidebar/horizontal toggle, `OV0`–`OV7` overscan |
| **Amazon Fire Max 11 (`KFSNWI`)** | Android 17 (API 37) / `arm64-v8a` | `standard`, `legacy` | Magisk root (`ROOT + BND`), Shizuku binder handshake verified |

---

## Launch via ADB

```bash
# Root + System htop
adb shell am start -n com.andrewchqng.htop/.MainActivity --es backend root --es mode htop

# Shizuku + Bundled htop (no root required)
adb shell am start -n com.andrewchqng.htop/.MainActivity --es backend shizuku --es mode bundled

# Shizuku + System top
adb shell am start -n com.andrewchqng.htop/.MainActivity --es backend shizuku --es mode top
```

---

## Permissions & Privacy

The app requests **no standard Android permissions** and has **no `INTERNET` permission**. The only declared permission is the Shizuku API permission (used only by the `SHZ` backend in `standard`).

- `ROOT` runs only inside the root shell authorized by your root manager.
- `SHZ` runs only with the access granted by your running Shizuku service.
- `USER` stays inside the normal Android app sandbox.

---

## Architecture

- **Native PTY** ([`pty.c`](app/src/main/cpp/pty.c), [`PtyNative.kt`](app/src/main/java/com/andrewchqng/htop/pty/PtyNative.kt), [`PtySession.kt`](app/src/main/java/com/andrewchqng/htop/pty/PtySession.kt)) — `/dev/ptmx`, `TIOCSWINSZ`, `IUTF8`, 16 KB ELF page alignment, dedicated I/O and `waitpid` threads.
- **Shizuku IPC** ([`ShizukuPtyService.kt`](app/src/standard/java/com/andrewchqng/htop/shizuku/ShizukuPtyService.kt), [`ShizukuPtySession.kt`](app/src/standard/java/com/andrewchqng/htop/shizuku/ShizukuPtySession.kt)) — PTY runs inside a Shizuku `UserService`, bridged over `ParcelFileDescriptor` pipes with death-recipient cleanup.
- **Command Builder** ([`HtopCommandBuilder.kt`](app/src/main/java/com/andrewchqng/htop/pty/HtopCommandBuilder.kt)) — sets `TERM`, `COLORTERM`, `TERMINFO`, `XDG_CONFIG_HOME`, and handles `su -i -c` / `su -c` fallbacks.
- **Terminal & Renderer** ([`TerminalEmulator.kt`](app/src/main/java/com/andrewchqng/htop/terminal/TerminalEmulator.kt), [`TerminalBuffer.kt`](app/src/main/java/com/andrewchqng/htop/terminal/TerminalBuffer.kt), [`TerminalView.kt`](app/src/main/java/com/andrewchqng/htop/ui/TerminalView.kt)) — VT100/xterm-256color, alternate screen, truecolor, SGR 1006/X10 mouse, zero-allocation `Canvas` drawing.

---

## Build from Source

Requirements: Android SDK (`compileSdk 37`, CMake `3.22.1`), JDK 21+, and NDK `28.2.13676358` (or NDK r23c `23.2.8568313` for `classic`).

```bash
git clone --recurse-submodules https://github.com/AndrewChqng/android-htop-gui.git
cd android-htop-gui

# Unit tests + standard debug APK
./gradlew testDebugUnitTest assembleStandardDebug

# Build both standard (API 24+) and legacy (API 21+)
./gradlew assembleDebug

# Build classic (API 16+, requires NDK r23c + classic jniLibs)
./gradlew -PenableClassic=true testClassicDebugUnitTest assembleClassicDebug
```

### Rebuilding Bundled `htop`

[`scripts/build-bundled-htop.sh`](scripts/build-bundled-htop.sh) cross-compiles [`third_party/android-htop`](third_party/android-htop) (`htop 3.5.3` + static `ncurses 6.6`), checks 16 KB page alignment, installs `app/src/main/jniLibs/<abi>/libhtop_bundled.so`, and updates [`third_party/VERSIONS.txt`](third_party/VERSIONS.txt).

```bash
# standard & legacy (API 21, 4 ABIs)
ANDROID_NDK_HOME=$HOME/Android/Sdk/ndk/28.2.13676358 ./scripts/build-bundled-htop.sh

# classic (API 16, armeabi-v7a + x86)
API=16 ABIS="armeabi-v7a x86" \
  ANDROID_NDK_HOME=$HOME/Android/Sdk/ndk/23.2.8568313 \
  ./scripts/build-bundled-htop.sh --jni-dir app/src/classic/jniLibs
```

A daily GitHub Actions workflow ([`.github/workflows/update-bundled-htop.yml`](.github/workflows/update-bundled-htop.yml)) opens/updates a PR (`chore/update-bundled-htop`) when upstream `arter97/android-htop` or `htop-dev/htop` releases change.

### Release Signing

Copy [`keystore.properties.example`](keystore.properties.example) to `keystore.properties` (gitignored) or export `ANDROID_KEYSTORE_PATH`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD`:

```bash
# GitHub APKs: standard (API 24+, vc = base*10+2) & legacy (API 21+, vc = base*10+1)
./gradlew testDebugUnitTest assembleRelease

# Google Play unified standard AAB (API 21-37, vc = base*10+2; Shizuku gated to API 24+)
./gradlew -PstandardMinSdk21=true lintStandardDebug bundleStandardRelease

# classic APKs & Play AAB (API 16+, vc = base*10)
./gradlew -PenableClassic=true testClassicDebugUnitTest assembleClassicRelease bundleClassicRelease
```

---

## Contributing & License

Contributions are welcome — see [`CONTRIBUTING.md`](CONTRIBUTING.md), [`CODE_OF_CONDUCT.md`](CODE_OF_CONDUCT.md), and [`SECURITY.md`](SECURITY.md).

Original source code is licensed under **`GPL-3.0-or-later OR GPL-2.0-or-later`** (see [`LICENSE`](LICENSE)). Third-party attributions are listed in [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).

---

*Built with assistance from Antigravity (Google DeepMind). Experimental root/Shizuku system utility — behavior depends on your device/ROM `htop` or bundled `htop` binary, SELinux policy, and `su`/Shizuku permissions; verify on your target device before relying on it in production workflows.*
