# CrawlCipher-Android

An Android wrapper prototype for the CrawlCipher game. The app hosts the Rust TUI in its own process, renders its terminal output in an embedded emulator, and forwards touch and hardware input to the game.

## How it works

The Android app does not launch a copied executable or require Termux:

1. `libcrawlcipher_runtime.so` is the Rust TUI compiled as an Android ARM64 shared library. The JNI PTY bridge starts its exported runtime entry point on a native thread inside the app process.
2. `libcrawlcipher_pty.so` creates a pseudo-terminal (PTY). Rust reads terminal input and writes its ANSI output through this PTY.
3. `TerminalHost` feeds raw PTY output bytes into `libcrawlcipher_term.so` (`alacritty_terminal`'s `Processor` + `Term`), and `TerminalView` draws the resulting cell grid on an Android `Canvas`. The view measures its character grid and reports terminal size changes back to the PTY.
4. The Rust TUI dynamically loads `libCrawlCipher.Core.so`, the C# game engine compiled as an Android ARM64 NativeAOT shared library. The Rust/C# boundary uses the engine's exported C ABI functions.
5. On-screen controls and hardware keys send game input through the PTY. The wrapper provides the terminal and input surface; game behavior remains in CrawlCipher.

This is an experimental NativeAOT Android prototype. Successful compilation and APK packaging do not by themselves establish that the C# engine will run correctly on every device; runtime behavior must be tested on a device.

## Build and run

### Requirements

- JDK 17
- Android SDK with Android SDK Platform 35, NDK `28.2.13676358`, and CMake installed
- Two CrawlCipher ARM64 shared libraries built for Android
- `adb` for installing on a connected device

This wrapper repository does not build or fetch the CrawlCipher game libraries. Build them in CrawlCipher using its Android build instructions. The two output files are:

- `libCrawlCipher.Core.so` — C# game engine
- `libcrawlcipher_runtime.so` — Rust TUI runtime

### 1. Copy the native libraries into the wrapper

From the root of this repository, set `CRAWLCIPHER_OUTPUT` to the `output/android` directory created by CrawlCipher's Android build:

```bash
CRAWLCIPHER_OUTPUT="/path/to/CrawlCipher/output/android"
mkdir -p app/src/main/jniLibs/arm64-v8a
cp "$CRAWLCIPHER_OUTPUT/libCrawlCipher.Core.so" app/src/main/jniLibs/arm64-v8a/
cp "$CRAWLCIPHER_OUTPUT/libcrawlcipher_runtime.so" app/src/main/jniLibs/arm64-v8a/
```

Replace `/path/to/CrawlCipher` with the location of your CrawlCipher checkout. Keep the filenames unchanged; the Rust loader and Android packaging expect these names. These local native libraries are ignored by Git and are not committed.

### 2. Build and verify the wrapper APK

From this repository's root:

```bash
./build-android.sh
```

The script stops with a specific missing-file message if either library was not copied. Otherwise it builds the Android app and verifies the APK contains the Rust runtime, C# engine, and PTY library, including the expected ARM64 architecture and native exports.

The debug APK is written to:

```text
app/build/outputs/apk/debug/app-debug.apk
```

### 3. Install and launch on a device

Connect an ARM64 Android device with USB debugging enabled, then run:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell monkey -p com.crawlcipher.wrapper 1
```

`-r` updates an existing installation. The build script does not install or launch the app.

## Testing

Run the Android unit tests and native packaging verification with:

```bash
./gradlew --no-configuration-cache :app:testDebugUnitTest
```

The `--no-configuration-cache` option is needed because the project's native verification tasks are not configuration-cache compatible.

## Current prototype scope

- Targets `arm64-v8a`.
- Uses `alacritty_terminal` (`Processor` + `Term`) in a native ARM64 library with a Canvas-based terminal view; a separate terminal app or WebView is not needed. Prebuilt `app/src/main/jniLibs/arm64-v8a/libcrawlcipher_term.so` comes from `terminal-rust/` (`cargo ndk -t arm64-v8a -P 26 build --release`).
- Creates the PTY and runs the Rust TUI inside the app process.
- Packages the C# engine as a native shared library for Rust FFI.
- Provides touch controls for game actions and forwards supported hardware key input.
- Requires manual device testing; APK verification checks packaging and native interfaces, not the complete gameplay experience.
