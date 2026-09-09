# Meowdoku Solver

A local, screenshot-first solver for the Android game **Meowdoku**.

## What it does

Give it a normal phone screenshot of a puzzle. The Python implementation detects the coloured board, infers 6×6/7×7/8×8-style grids, identifies existing cats and X marks, and solves the four constraints: one cat per row, one cat per column, one cat per colour region, and no touching even diagonally.

The screenshot detector has been exercised against five real Meowdoku screenshots supplied during development, including 6×6, 7×7 and 8×8 boards, dense X marks, partially solved boards, and the game's surrounding instruction UI.

## Python CLI

```bash
python -m pip install -e '.[dev,vision]'
python -m meowdoku_solver.screenshot_cli path/to/meowdoku-screenshot.png
```

Or directly from the source tree:

```bash
PYTHONPATH=src python -m meowdoku_solver.screenshot_cli path/to/meowdoku-screenshot.png
```

Example:

```text
Detected board: 8×8
Detected cats: 5
Detected blocked/X cells: 50
Vision confidence: 0.99
Solver nodes: 4
Solution:
  (1, 3)
  (2, 7)
  (3, 1)
  (4, 4)
  (5, 2)
  (6, 5)
  (7, 8)
  (8, 6)
```

Coordinates are 1-based row/column positions.

## Native Android MVP

The repository now contains a native Android app under `app/`.

It currently supports:

- importing a screenshot with the Android image picker;
- receiving an image through the Android share sheet;
- pure-Kotlin board/cell recognition;
- the exact puzzle solver running on-device;
- solution markers drawn over the screenshot;
- a readable row/column solution list;
- recognition and solving on `Dispatchers.Default`, keeping the Compose UI responsive;
- a board review mode for correcting detected cat/X cells before re-solving.

In review mode, tap a cell to cycle `empty → cat → X → empty`. Invalid corrections are rejected by the same puzzle constraints used by the solver.

Open the project in a current Android Studio and sync it. The build is configured for Android Gradle Plugin 9.4.0, Kotlin 2.4.20, compile/target SDK 37, and Compose BOM 2026.08.00.

The Android detector intentionally avoids OpenCV/ML runtime dependencies for the first APK. It is based on the flat coloured-cell UI visible in the supplied screenshots, so we can calibrate recognition before making the APK heavier.

The detector was hardened against saturated non-board UI elements and dense X-marked boards: cell components are filtered around the dominant cell dimensions, and X detection uses a fixed geometric hit-ratio threshold rather than a median-relative threshold.

## Continuous integration

`.github/workflows/android.yml` builds the debug APK and runs the Android unit tests on every push to `main` and every pull request. It uses JDK 17 and Gradle 9.6.0.

## Manual puzzle input

```bash
PYTHONPATH=src python -m meowdoku_solver.cli examples/puzzle.json
```

## Solver correctness

The solver uses real constraint backtracking with MRV over unfinished rows, columns and regions, and stops after two complete solutions so it can distinguish unique from ambiguous boards. The earlier prototype was corrected so it actually backtracks instead of committing to one arbitrary candidate.

Python regression tests currently pass with `4 passed`. The native Kotlin model/solver was also compiled locally against the same 4×4 regression puzzle. Full Android packaging is covered by GitHub Actions; the development container itself does not have an Android SDK installation.

## Roadmap

### 0.2

- calibrate per-cell confidence against more real screenshots;
- add region-boundary correction for difficult screenshots;
- add a debug APK artifact to CI for easy installation.

### 0.3

- add a live-screen capture flow;
- show a compact “tap these cells” guide;
- optionally integrate Accessibility/ADB automation after recognition is reliable.
