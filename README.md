# CrawlCipher-Android

CrawlCipher-Android wrapper project.

## Scope
This repository provides an Android wrapper host for the main project at `https://github.com/rvoidex7/CrawlCipher`.

- Runtime-agnostic architecture (no game feature logic in wrapper code)
- PTY-backed Rust TUI hosted inside the Android app process
- Embedded terminal emulator renderer for ANSI/alternate screen/cursor behavior
- Control overlay + hardware key forwarding (wrapper is not exposed as command-shell UX)

## Android Runtime Prototype

The Android build invokes Cargo for the neighboring `../CrawlCipher/CrawlCipher.Tui` project and packages its Android ARM64 shared library. The app loads that library and runs the Rust TUI in-process, using a PTY for terminal input/output. This avoids Android's restriction on executing a copied binary from the app data directory.

The current prototype targets `arm64-v8a` and displays the Rust TUI/menu only. The proprietary C# game engine is not built or packaged for Android yet, so starting a game is not supported.

## Runtime Debugging
- In-app **Logs** button shows runtime lifecycle and output debug buffer.
- Debug log includes launch events, output fragments, and exit code.
- This keeps runtime diagnosis in wrapper scope without adding game-specific code.

## Build and Run
```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

The Android SDK must include NDK `28.2.13676358`; Rust and Cargo must also be available on `PATH`.

## Play Store Deployment
Fastlane files are included:

```bash
bundle install
bundle exec fastlane android build_release_bundle
bundle exec fastlane android deploy_internal
```

Required secret:
- `GOOGLE_PLAY_JSON_KEY`: Google Play service account JSON key (workflow or local environment)

GitHub Actions workflow: `.github/workflows/android-release.yml`
