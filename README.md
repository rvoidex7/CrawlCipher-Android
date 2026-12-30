# CrawlCipher-Android

Android wrapper for [CrawlCipher](https://github.com/rvoidex7/CrawlCipher): hosts the game's Rust TUI in-process and renders it with vendored [Termux](https://github.com/termux/termux-app) `terminal-view` + `terminal-emulator`.

## How it works

1. `app/src/main/cpp/pty_bridge.cpp` (`libcrawlcipher_pty.so`) creates a PTY and calls `crawlcipher_run()` from `libcrawlcipher_runtime.so` on a native thread. The Rust TUI loads `libCrawlCipher.Core.so` (C# NativeAOT game engine) over its C ABI.
2. `TerminalHost` reads PTY output into `com.termux.terminal.TerminalSession` (an in-process adapter over `PtySession`); `com.termux.view.TerminalView` renders the grid and handles touch, pinch-zoom, selection, clipboard, and hardware keys. Size changes go back to the PTY via `TIOCSWINSZ`.
3. On-screen controls in `activity_main.xml` / `MainActivity.kt` send game input through the same PTY. No WebView, no `libtermux.so`, no child shell process; the soft keyboard stays hidden.
4. The runtime emits in-band state frames over the PTY: `P=<phase>` from the C# core simulation phase, `U=<state>` (`splash`, `menu`, `playing`, `inventory`) from the Rust UI, and `A=<mask>:<0|1>` with the core's valid direction bitmask and strike availability. `SessionSignalParser` removes them before terminal rendering; these frames drive on-screen control visibility and state-aware directions (hidden during splash, including on first launch) and debug logging.

Termux modules are pinned to `v0.118.0` under `vendor/termux/` with their Apache-2.0 license files. Local patches are limited to `TerminalSession.java` (in-process host) and `TextSelectionCursorController.java` (removed `ACTION_MORE`).

## Build

Requires JDK 17, Android SDK Platform 35, NDK `28.2.13676358`, and CMake.

1. Build the ARM64 outputs with [CrawlCipher (main game repo) / dev-build-android.sh](https://github.com/rvoidex7/CrawlCipher/blob/main/dev-build-android.sh) and copy its two `.so` files into `app/src/main/jniLibs/arm64-v8a/` (the same output also includes the standalone `crawlcipher` executable for Termux):

```bash
cp /path/to/CrawlCipher/output/android/lib{CrawlCipher.Core.so,crawlcipher_runtime.so} app/src/main/jniLibs/arm64-v8a/
```

2. Build and verify the APK:

```bash
./build-wrapper.sh
```

The script checks both libraries and the built APK's ARM64 native exports, and prints the output path (`app/build/outputs/apk/debug/app-debug.apk`). Installing and launching the APK is up to you or your IDE.

## Tests

```bash
./gradlew :app:testDebugUnitTest
```

Runs JVM unit tests plus `verifyDebugNativeRuntime` (APK contents, architecture, and native exports).

## Earlier approaches

- `xterm.js` in a WebView with a C++ PTY bridge: dropped for WebView overhead.
- `alacritty_terminal` with a Kotlin Canvas renderer: dropped in favour of the Termux view/emulator pair, which already brings selection, zoom, and key handling.

Both are in git history.

## Current state

Targets `arm64-v8a` only, with touch controls alongside hardware keyboard input and pinch-zoom font scaling. There is no on-screen keyboard: the soft keyboard stays hidden, and text entry requires a hardware keyboard. A clean runtime exit (code 0) finishes the app; non-zero exits stay on screen with an error banner.

Debug builds open the log panel on long-pressing the top-right `ESC` button: auto-scrolling to the newest line, a copy-to-clipboard button, `Size` / `X` / `Y` sliders to tune the direction pad live, and only `runtime` / `error` / `exit` / `state` entries (no raw PTY output). Release builds do not collect the log or show the sliders; state frames are still parsed in release builds.

Control mode, driven by the `P=` and `U=` state frames:
- Controls are hidden during splash, including on first launch; visible buttons stay anchored to the bottom and right edges, and inactive cells stay reserved (`INVISIBLE`) so the pad and `ENTER` never shift.
- The 8-direction pad uses `res/drawable/dpad.xml` as a layered semi-transparent view: angle hit-testing maps touch position to one of 8 directions, sliding a held finger across wedges changes direction continuously, and diagonal directions send two arrow sequences in one input tick. During gameplay, `A=` hides and ignores wedges whose direction bit is `0` (the core's turn legality: 180° turns, energy, and stun); collisions with walls, snails, other snakes, or own body are resolved by the engine on movement; the center `P` wedge stays active.
- Top-right stack: `ESC` changes label with state (`PAUSE`, `RESUME`) and is hidden at game over (`P=3`); `RESTART` appears below it when paused or at game over, and `MENU` below that. The whole stack is hidden in inventory.
- On-screen buttons are built in `MainActivity` from shared size and spacing constants, with the same semi-transparent style as the focus strip and `3dp` gaps.
- `P` (autopilot) is triggered by tapping the center wedge of the direction pad while playing.
- Playing (`P=1`): `SPACE` (fire), `F` (strike, shown only when the core reports a strike preview), `I` (open inventory), `P` at the pad center, plus the focus strip and direction pad.
- Inventory (`U=inventory`): a single bottom row in the 3-column panel — `CLOSE` (I) at the left, `UNEQUIP` (U), `EQUIP` (Enter) at the bottom-right corner; the direction pad and focus strip stay visible.
- Menu (`P=0`) shows `ENTER` at the bottom-right corner and `ESC`.
- A thin horizontal `Z ⟷ A` strip between the direction pad and the button panel controls segment focus: horizontal sliding sends `A`/`Z` step by step, tapping the right/left end sends one step, and holding an end sends `Shift+A`/`Shift+Z` to jump to the head or tail.

Keep the wrapper minimal; wrapper-side rendering changes only if device measurements show terminal drawing is the bottleneck.

## Links

- [CrawlCipher (main game repo)](https://github.com/rvoidex7/CrawlCipher)
- [termux/termux-app](https://github.com/termux/termux-app) (`terminal-view`, `terminal-emulator`, Apache-2.0)
