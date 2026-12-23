# Android htop GUI — Native Process Monitor & Task Manager (Root, Shizuku & LineageOS)

> **Join the Android htop GUI closed test:** [Join the Google Group](https://groups.google.com/g/andrewchqng-testing-group), [become a Google Play tester](https://play.google.com/apps/testing/com.andrewchqng.htop), then [install or update on Google Play](https://play.google.com/store/apps/details?id=com.andrewchqng.htop).

**`android-htop-gui`** is a lightweight, zero-permission native **Android `htop` GUI, process viewer, and system task manager**. It runs `htop` or `top` inside a C JNI pseudo-terminal (`/dev/ptmx` PTY) — supporting **Root (`su` / Magisk / KernelSU / APatch)**, **[Shizuku](https://shizuku.rikka.app/) (no root required, ADB / wireless debugging)**, and **Non-Root (`USER`)** modes — with full **touchscreen**, **hardware mouse/scroll wheel**, **hardware keyboard**, **virtual keyboard (IME)**, and **extra-keys toolbar** passthrough.

Works out of the box on **LineageOS** and custom ROMs with `/system_ext/bin/htop` preinstalled, and also ships an internal **bundled `htop`** binary ([`arter97/android-htop`](https://github.com/arter97/android-htop) with statically linked `ncurses` and compiled-in `xterm-256color` terminfo) for devices without `htop`.

<p>
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.andrewchqng.htop%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FAndrewChqng%2Fandroid-htop-gui%22%2C%22author%22%3A%22AndrewChqng%22%2C%22name%22%3A%22Android%20htop%22%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Afalse%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%2C%5C%22autoApkFilterByArch%5C%22%3Atrue%7D%22%7D"><img src="docs/badge_obtainium.png" alt="Get Android htop GUI on Obtainium" height="56"></a>
</p>

![Android htop GUI running as root on LineageOS with per-core CPU, memory, swap, and process list](docs/screenshots/htop-root.png)

---

## Why Use This Instead of Termux?

- **Zero setup & tiny footprint**: Ships a self-contained native `htop` binary (~1.5 MB APK) — no `pkg install`, no shell setup, and no 200+ MB Linux userspace.
- **Non-root process visibility via Shizuku**: Inspect system processes on stock Android using wireless debugging or ADB without rooting.
- **Purpose-built TUI controls**: Dedicated touch and D-pad extra-keys bar (`F1`–`F10`, search `/`, filter `\`, tree view, sort, sticky `CTRL`, zoom, copy snapshot) with SGR 1006 mouse/touch passthrough.
- **First-class Android TV / Fire TV support**: Leanback launcher banner, 10-foot sizing, live bottom-bar ↔ 2-column sidebar toggle, and configurable overscan presets (`OV0`–`OV7`).
- **Offline by design**: No `INTERNET` permission, no ads, and no telemetry.

---

## Key Features

- **3 Execution Backends (`ROOT` / `SHZ` / `USER`)**:
  - **`ROOT` (`su`)**: Full `/proc` process & thread visibility, per-core CPU/RAM/swap meters, process priority renicing (`F7`/`F8`), and signal/kill (`F9`) via MagiskSU, KernelSU, or APatch.
  - **`SHZ` ([Shizuku](https://shizuku.rikka.app/))**: Runs a privileged `ShizukuPtyService` (`UserService`) under Android's `shell` UID (`2000`, `readproc` group) or root — view system processes on unrooted devices using wireless debugging or ADB.
  - **`USER` (Non-Root)**: Unprivileged app sandbox execution (Android 10–17 W^X compliant via `jniLibs` native library extraction).
- **3 Process Monitor Binaries (`HTOP` / `BND` / `TOP`)**:
  - **`HTOP` (System `htop`, default)**: Launches the ROM's built-in `htop` (`/system_ext/bin/htop` on LineageOS, `/system/bin/htop`, `/system/xbin/htop`, `/data/local/tmp/htop`, or Termux `htop`).
- **`BND` (Bundled `htop 3.5.3` via [`arter97/android-htop`](https://github.com/arter97/android-htop))**: Self-contained Android `htop` executable (`libhtop_bundled.so`) with CPU core affinity (`a` key) and compiled-in `ncurses` terminfo fallbacks (`xterm-256color`, `vt100`, etc.) — works on stock ROMs with zero external dependencies and **no `INTERNET` permission**.
- **`TOP` (System `top`)**: Launches Android's built-in `/system/bin/top -d 1`.
- **Touch, Mouse, Lifecycle & Keyboard TUI Control**:
  - **Touch**: Tap any process row, column header (to sort by `CPU%`, `MEM%`, `PID`, `TIME+`), or `F1`–`F10` footer key (`SGR 1006` mouse reporting); drag vertically to scroll; drag horizontally to pan command lines; pinch-to-zoom font size (`7sp`–`28sp`) with live `TIOCSWINSZ` / `SIGWINCH` terminal reflow.
  - **Extra-Keys Toolbar**: Leading **`ROOT`/`SHZ`/`USER`** and **`HTOP`/`BND`/`TOP`** popup pickers, virtual keyboard toggle (`KB`), `ESC`, `TAB`, sticky `CTRL`, auto-repeating arrow keys (`←`/`↓`/`↑`/`→`), `/`, `\`, `SPC`, `PGUP`, `PGDN`, `HOME`, `END`, `F1`–`F10`, clipboard snapshot (`CPY`), font zoom (`A-`/`A+`), session restart (`↻`), and a trailing curved-arrow orientation toggle (plus trailing `OV*` overscan picker on TV) at the end of the bar to switch live between horizontal bottom bar and 2-column vertical left sidebar.
  - **Hardware Peripherals & Navigation**: Full USB/Bluetooth keyboard (`F1`–`F12`, `Ctrl`/`Alt`/`Shift` combos), mouse click + scroll wheel (`AXIS_VSCROLL`/`AXIS_HSCROLL`), Back sends `ESC` first (double-Back exits), and background pause (`SIGSTOP`/`SIGCONT`) avoids battery drain when minimized.
  - **Android TV / Fire TV (`LEANBACK_LAUNCHER`)**: 16:9 vector launcher banner, 10-foot default font sizing, 2-column vertical left sidebar with `≡ MENU → HIDE` indicator, configurable overscan presets (`OV0` 0% / `OV2` 2.5% / `OV5` 5% / `OV7` 7.5%), and full D-pad remote control (`OK`/`DPAD_CENTER` = Enter, `Channel Up/Down` & `Rewind/Fast-Forward` = `PGUP`/`PGDN`, `MENU` or long-press `OK` toggles between showing/focusing the action bar and hiding it to focus fullscreen `htop`, `Back` = close bar / `ESC`).

---

## Screenshots

| Root Mode (`ROOT` + System `HTOP` on LineageOS) | Shizuku Mode (`SHZ` + Bundled `BND` `F5` Tree View) |
| :---: | :---: |
| ![Android htop Root Mode on LineageOS](docs/screenshots/htop-root.png) | ![Android htop Shizuku Mode Bundled htop 3.5.3 F5 Tree View](docs/screenshots/htop-tree-shizuku.png) |
| **`ROOT` + `HTOP`** — native `/system_ext/bin/htop` with full `/proc` visibility and leading toolbar pickers | **`SHZ` + `BND`** — bundled `arter97/android-htop 3.5.3` in `F5` process tree view via Shizuku (no root) |

| Interactive `F3` Process Search | Built-in Android `top` Mode (`SHZ` + `TOP`) |
| :---: | :---: |
| ![Android htop interactive F3 process search](docs/screenshots/htop-search.png) | ![Android top process monitor running via Shizuku](docs/screenshots/top-shizuku.png) |
| Live **`F3` Search** (`F4` filter, `F6` sort, pinch-zoom & touch scroll/tap) | **`SHZ` + `TOP`** — Android `/system/bin/top -d 1` selectable anytime from the toolbar picker |

| Android TV 2-Column Vertical Sidebar | Android TV Horizontal Bottom Bar & Trailing Toggle |
| :---: | :---: |
| ![Android TV 2-column vertical left sidebar](docs/screenshots/tv-vertical-sidebar.png) | ![Android TV horizontal bottom bar with trailing OV0 and orientation toggle](docs/screenshots/tv-horizontal-bar.png) |
| **Android TV Vertical Sidebar (`ROOT` + `BND`)** — bundled `htop 3.5.3`, `≡ MENU → HIDE` toggle hint, `KB`, D-pad/function keys, and trailing `OV0` / orientation toggle | **Android TV Horizontal Bar (`ROOT` + `BND`)** — live-switched via the trailing curved-arrow toggle (`≡ MENU → HIDE` pinned at left, `OV0` + toggle at right) |

---

## Download & Install

### Android Requirements & Build Flavors

Two product flavors are built from the same source tree:

- **`standard`** (default): **Android 7.0 (API 24)+** · Root (`su`), Shizuku (`SHZ`), & Non-Root (`USER`) · v2/v3 APK signing
- **`legacy`**: **Android 5.0 (API 21)+** · Root (`su` / SuperSU / Magisk) & Non-Root (`USER`), Shizuku excluded · v1/v2/v3 APK signing (`versionNameSuffix = "-legacy"`)

Both flavors have been tested on Android 17 (API 37) on the Fire Max 11 listed below. API 37 is the app's compile and target SDK.

Root and Shizuku features require an appropriately configured root solution or
the separately installed Shizuku app. All monitor modes work only to the extent
allowed by the device's Android and SELinux process-visibility policies.

### Option 1: Obtainium (Recommended for Auto-Updates)
Click the **[Get it on Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.andrewchqng.htop%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FAndrewChqng%2Fandroid-htop-gui%22%2C%22author%22%3A%22AndrewChqng%22%2C%22name%22%3A%22Android%20htop%22%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Afalse%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%2C%5C%22autoApkFilterByArch%5C%22%3Atrue%7D%22%7D)** badge above or add `https://github.com/AndrewChqng/android-htop-gui` in [Obtainium](https://github.com/ImranR98/Obtainium). With architecture filtering enabled, Obtainium automatically downloads the slim per-ABI APK for your device.

### Option 2: GitHub Releases (Per-ABI Split APKs, Universal APK, or `.apks`)
Download the latest **`standard`** (Android 7.0+, v2/v3-signed) or **`legacy`** (Android 5.0–6.0+, v1/v2/v3-signed, Shizuku-free) package from [**GitHub Releases**](https://github.com/AndrewChqng/android-htop-gui/releases/latest):

| Package (`standard`, Android 7.0+) | Size | Target Devices |
| :--- | :---: | :--- |
| `android-htop-gui-v*-arm64-v8a-release.apk` | ~419 KB | Modern 64-bit ARM phones & tablets (`arm64-v8a`) |
| `android-htop-gui-v*-armeabi-v7a-release.apk` | ~398 KB | 32-bit ARM devices (`armeabi-v7a`) |
| `android-htop-gui-v*-x86_64-release.apk` | ~423 KB | `x86_64` tablets, ChromeOS, Waydroid & Android emulators |
| `android-htop-gui-v*-x86-release.apk` | ~421 KB | Legacy 32-bit `x86` tablets & Android emulators |
| `android-htop-gui-v*-universal-release.apk` | ~1.3 MB | Universal standalone APK containing all ABIs |
| `android-htop-gui-v*-release.apks` | ~1.3 MB | Split APK Set archive for Obtainium, SAI, App Manager & `bundletool` |

For **Android 5.0–6.0** devices (or root-only setups without Shizuku), download the matching **`legacy`** build (`android-htop-gui-v*-legacy-<abi>-release.apk` ~377–401 KB, `-legacy-universal-release.apk` ~1.2 MB, or `-legacy-release.apks` ~1.3 MB).

### Option 3: Google Play Closed Testing

To install the app through Google's closed testing program:

1. Join [the Android htop GUI Google Group](https://groups.google.com/g/andrewchqng-testing-group) with the same Google account you use on your Android device.
2. Open [the Android htop GUI closed-testing signup page](https://play.google.com/apps/testing/com.andrewchqng.htop) in a browser.
3. Sign in with the Google account that joined the test group. Closed testing may require that the account was previously added to the test by the app owner.
4. Select **Become a tester**. If the page says that the app is not available for testing, verify that you used an eligible Google account and wait for your test invitation or account approval.
5. After enrollment, open **[Android htop GUI on Google Play](https://play.google.com/store/apps/details?id=com.andrewchqng.htop)** and select **Install** or **Update**.
6. In the Play Store app, verify that the app shows a testing or preview label, if one is displayed. A closed-testing update is delivered through Google Play, not through GitHub Releases or Obtainium.

If the closed-testing build is not offered, open the Play Store app, switch to the eligible account under the profile menu, check for Play Store updates, and try signing out and back in. The **standard** build supports Android 7.0+; the **legacy** build supports Android 5.0–6.0.

---

## Tested Devices

| Device | Android / ABI | Flavors Verified | Root / IPC & Notes |
| :--- | :---: | :---: | :--- |
| **Xiaomi Mi Box 3 (`MiBOX3` / `once`)** | Android 5.1.1 (API 22) / `armeabi-v7a` | `legacy` | SuperSU v2.82 (`su -c`), Android TV sidebar + `MENU` toggle, `ROOT + BND`, `USER + BND`/`TOP`, and UTF-8 `▽`/`△`/`F5` tree glyphs via `<wctype.h>` shim |
| **Amazon Fire TV (`AFTKRT` / `karat`)** | Android 11 (API 30) / `armeabi-v7a` | `standard`, `legacy` | MagiskSU (`su -i -c`), Android TV vertical/horizontal toggle, `MENU` 2-state show/hide toggle, `OV0`–`OV7` overscan presets, bundled `htop 3.5.3` |
| **Amazon Fire Max 11 (`KFSNWI` / `sunstone`)** | Android 17 (API 37) / `arm64-v8a` | `standard`, `legacy` | Magisk root (`legacy` `ROOT + BND` running `libhtop_bundled.so` as root); `standard` verified install, launch, `libhtoppty.so` load, and Shizuku binder handshake |

---

## Execution Backends & Monitor Modes

### Privilege and Permission Behavior

The app requests no Android permissions for normal operation. The only declared
permission is the Shizuku API permission, used only when the **SHZ** backend is
selected.

| Backend | What it provides | Important behavior |
| :--- | :--- | :--- |
| **ROOT** | Runs the monitor through `su -i -c` or `su -c` | Requires a separately installed and authorized root solution. The elevated shell can view and may control all processes visible to that root implementation. |
| **SHZ** | Runs the PTY inside a Shizuku `UserService` | Requires the Shizuku app and user approval. Depending on the setup, the service runs with Shizuku's shell UID and process visibility or as root. |
| **USER** | Runs the PTY with the app's normal Android UID | Uses only Android app sandbox permissions. Process and system information are limited by `/proc`, SELinux, and Android's process-visibility rules. |

`ROOT` mode can expose process details and enable privileged actions such as
renicing or signaling processes. `SHZ` mode grants only the access authorized by
the running Shizuku service and is independent of root on supported setups.
`USER` mode is recommended for unprivileged monitoring.

The app does not contain an `INTERNET` permission, does not download executable
updates at runtime, and does not send process or terminal data to any service.
Selecting root or Shizuku mode only changes where the local shell and bundled or
system monitor binary run.

Select both the **execution backend** (`ROOT` / `SHZ` / `USER`) and **monitor binary** (`HTOP` / `BND` / `TOP`) manually via the two leading pills at the far left of the extra-keys toolbar or from the session exit banner.

| Toolbar Pill | Options | Description |
| :--- | :--- | :--- |
| **Backend (`ROOT` / `SHZ` / `USER`)** | `Root (su)` · `Shizuku` · `Non-Root` | Controls whether the PTY shell runs via `su -i -c` (Root), `ShizukuPtyService` (`shell` UID 2000 / root), or the unprivileged app UID. |
| **Monitor (`HTOP` / `BND` / `TOP`)** | `System htop` · `Bundled htop (arter97)` · `System top` | Selects the device's ROM `htop`, the bundled self-contained `htop 3.5.3` (`libhtop_bundled.so`), or `/system/bin/top -d 1`. |

You can also launch a specific combination directly over `adb`:

```bash
# Root + System htop
adb shell am start -n com.andrewchqng.htop/.MainActivity --es backend root --es mode htop

# Shizuku + Bundled htop 3.5.3 (no root or ROM htop required)
adb shell am start -n com.andrewchqng.htop/.MainActivity --es backend shizuku --es mode bundled

# Shizuku + System top
adb shell am start -n com.andrewchqng.htop/.MainActivity --es backend shizuku --es mode top
```

---

## Architecture

- **Native PTY Bridge ([`pty.c`](app/src/main/cpp/pty.c), [`PtyNative.kt`](app/src/main/java/com/andrewchqng/htop/pty/PtyNative.kt), [`PtySession.kt`](app/src/main/java/com/andrewchqng/htop/pty/PtySession.kt))**:
  - Opens `/dev/ptmx` with `TIOCSWINSZ`, `IUTF8`, 16 KB page-size alignment (`-Wl,-z,max-page-size=16384`), and clean FD/signal hygiene before `execve("/system/bin/sh", ...)`.
  - Dedicated reader, writer, and `waitpid` threads keep UI rendering and touch callbacks lock-free.
- **Shizuku `UserService` IPC (`standard` flavor: [`ShizukuPtyService.kt`](app/src/standard/java/com/andrewchqng/htop/shizuku/ShizukuPtyService.kt), [`ShizukuPtySession.kt`](app/src/standard/java/com/andrewchqng/htop/shizuku/ShizukuPtySession.kt))**:
  - Opens the PTY inside Shizuku's privileged process and bridges I/O over `ParcelFileDescriptor` kernel pipes (`PtyNative.bridgeFd`) with zero per-chunk Binder marshalling and automatic death-recipient cleanup.
- **Command & Environment Builder ([`HtopCommandBuilder.kt`](app/src/main/java/com/andrewchqng/htop/pty/HtopCommandBuilder.kt))**:
  - Exports `TERM=xterm-256color`, `COLORTERM=truecolor`, `LANG=C.UTF-8`, auto-detects device `TERMINFO` (`/system_ext/etc/terminfo`, `/system/etc/terminfo`, Termux), and sets `XDG_CONFIG_HOME` so `htoprc` preferences persist across sessions.
  - Uses `stty raw -echo` + `su -i -c` on MagiskSU (falling back to `su -c`) so `SIGWINCH` window resizes and raw escape sequences propagate cleanly.
- **VT100 / xterm-256color Terminal Emulator & Canvas Renderer ([`TerminalEmulator.kt`](app/src/main/java/com/andrewchqng/htop/terminal/TerminalEmulator.kt), [`TerminalBuffer.kt`](app/src/main/java/com/andrewchqng/htop/terminal/TerminalBuffer.kt), [`TerminalView.kt`](app/src/main/java/com/andrewchqng/htop/ui/TerminalView.kt))**:
  - Alternate screen buffer (`?1049h`/`l`), SGR 16/256/24-bit truecolor, DEC line-drawing & UTF-8 block meters, scroll regions (`DECSTBM`), `DECCKM` (`?1h`/`l`), and SGR 1006 / X10 mouse tracking (`?1006;1000h`).
  - Zero-allocation `Canvas` frame rendering.

---

## Rebuilding & Auto-Updating Bundled `htop`

[`arter97/android-htop`](https://github.com/arter97/android-htop) is mounted as a Git submodule at `third_party/android-htop` and invoked through [`scripts/build-bundled-htop.sh`](scripts/build-bundled-htop.sh), which cross-compiles static `ncurses` + `htop` for `arm64-v8a`, `armeabi-v7a`, `x86_64`, and `x86`, verifies 16 KB ELF page alignment, installs `app/src/main/jniLibs/<abi>/libhtop_bundled.so`, and writes [`third_party/VERSIONS.txt`](third_party/VERSIONS.txt).

- **Automated CI Sync**: [`.github/workflows/update-bundled-htop.yml`](.github/workflows/update-bundled-htop.yml) runs daily (and on `workflow_dispatch`) to check for new `arter97/android-htop` commits or upstream `htop-dev/htop` releases, rebuilds all `jniLibs`, runs unit tests, and opens/updates a PR (`chore/update-bundled-htop`) updating `third_party/android-htop` and `third_party/VERSIONS.txt`.
- **Local Rebuild**: On Linux, install the same host packages used by CI (`ncurses-bin`, `ncurses-term`, `xz-utils`, `file`, and `binutils`), and install Android NDK `28.2.13676358` through the Android SDK. The script accepts `ANDROID_NDK_HOME` to select that NDK:

```bash
ANDROID_NDK_HOME=$HOME/Android/Sdk/ndk/28.2.13676358 \
  ./scripts/build-bundled-htop.sh
```

---

## Build from Source

Requirements: Android SDK (`compileSdk 37`, NDK `28.2.13676358`, CMake `3.22.1`), JDK 21+, `adb`.

Builds output `standard` and `legacy` flavor per-ABI split APKs (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`) and combined `universal` APKs under `app/build/outputs/apk/<flavor>/<buildType>/`. Signed builds also produce `.apks` archives under `app/build/outputs/apks/<flavor>/<buildType>/`; debug builds are signed by default, while release archives require release signing to be configured:

```bash
git clone --recurse-submodules https://github.com/AndrewChqng/android-htop-gui.git
cd android-htop-gui
./gradlew testDebugUnitTest assembleStandardDebug
# Replace arm64-v8a with your device's ABI, or install the universal APK instead.
adb install -r app/build/outputs/apk/standard/debug/app-standard-arm64-v8a-debug.apk
# Or build both standard (Android 7+) and legacy (Android 5+) APKs:
./gradlew assembleDebug
```

### Release Signing & Play Store Multi-AAB

`standard` release builds use APK Signature Scheme v2/v3 (PKCS12, RSA 4096-bit) and `legacy` release builds add v1 JAR signing for Android 5.0–6.0 compatibility (`isMinifyEnabled = true`, `isShrinkResources = true`, no Google dependency metadata blobs). Play Store releases ship both `standard` (`minSdk = 24`, `versionCode = base * 10 + 2`) and `legacy` (`minSdk = 21`, `versionCode = base * 10 + 1`) AABs so Play serves `standard` to Android 7.0+ and `legacy` to Android 5.0–6.0. Copy [`keystore.properties.example`](keystore.properties.example) to a gitignored `keystore.properties` file or export `ANDROID_KEYSTORE_PATH`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD`, then run:

```bash
./gradlew testDebugUnitTest assembleRelease bundleStandardRelease bundleLegacyRelease
```

---

## Contributing

Contributions are welcome. Bug reports, focused pull requests, terminal
compatibility fixes, documentation improvements, and reproducible build fixes
are all appreciated.

See [`CONTRIBUTING.md`](CONTRIBUTING.md) for setup, build and test instructions,
and pull-request guidance. Please also review the [Code of Conduct](CODE_OF_CONDUCT.md)
and [Security Policy](SECURITY.md).

---

## Credits & License Notices

The original source code in this repository is licensed under **`GPL-3.0-or-later OR GPL-2.0-or-later`** (at your option). See [`LICENSE`](LICENSE).

See [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md) for full open-source attributions ([`arter97/android-htop`](https://github.com/arter97/android-htop), [`htop-dev/htop`](https://github.com/htop-dev/htop) `GPL-2.0-only`, GNU `ncurses`, and [`Shizuku`](https://github.com/RikkaApps/Shizuku-API) `Apache-2.0`).

---

*Built with assistance from Antigravity (Google DeepMind). Experimental root/Shizuku system utility — behavior depends on your device/ROM `htop` or bundled `htop` binary, SELinux policy, and `su`/Shizuku permissions; verify on your target device before relying on it in production workflows.*
