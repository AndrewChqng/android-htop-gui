# Contributing

Thanks for helping improve Android htop GUI. Bug fixes, focused feature
proposals, terminal compatibility work, and documentation improvements are
welcome.

## Before you start

- For substantial changes, open an issue first to discuss the approach.
- Keep pull requests focused and explain the problem they solve.
- For changes to native code, execution backends, or terminal input, consider
  the `standard` and `legacy` flavors and their different Android minimum
  versions.
- Do not add analytics, advertising, network access, or proprietary build
  requirements. The app is designed to work without an `INTERNET` permission.
- If you add or update third-party code or dependencies, document their source
  and license in `THIRD_PARTY_NOTICES.md`.

## Build and test

Install the requirements listed in [Build from Source](README.md#build-from-source),
including JDK 21, the Android SDK, NDK `28.2.13676358`, and CMake `3.22.1`.
Clone with submodules so the bundled `htop` source is available:

```bash
git clone --recurse-submodules https://github.com/AndrewChqng/android-htop-gui.git
cd android-htop-gui
```

Run unit tests and Android lint checks for both flavors before submitting:

```bash
./gradlew testDebugUnitTest lintDebug
```

For changes that affect packaging or native builds, also build both flavors:

```bash
./gradlew assembleDebug
```

If you change behavior that depends on Android version, device permissions,
root, or Shizuku, include the device model, Android version, flavor, and
execution backend used to verify it. If you cannot test on a device, say so in
the pull request.

## Bundled `htop`

The bundled monitor is built from the `third_party/android-htop` submodule by
`scripts/build-bundled-htop.sh`. If you change this build or its source, follow
the rebuild instructions in the README and include the updated version
information. CI rebuilds the binary and checks reproducibility, ABI coverage,
and native compatibility.

## Pull requests

Use the pull-request template to summarize the change, list verification
performed, and call out any user-visible or compatibility impact. Link related
issues where applicable. Keep generated files and unrelated formatting changes
out of the diff.
