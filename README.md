# Meowdoku Solver

A local, screenshot-first solver for the Android game **Meowdoku**.

[![tests](https://github.com/aryankori/meowdoku/actions/workflows/tests.yml/badge.svg)](https://github.com/aryankori/meowdoku/actions/workflows/tests.yml)
[![Android CI](https://github.com/aryankori/meowdoku/actions/workflows/android.yml/badge.svg)](https://github.com/aryankori/meowdoku/actions/workflows/android.yml)

Screenshot in, solution out: a Python and Kotlin solver that reads a puzzle screenshot, rebuilds the grid and solves it with constraint backtracking, on a laptop or on the phone.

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

The repository contains a native Android app under `app/`.

It supports:

- importing a screenshot with the Android image picker;
- receiving an image through the Android share sheet;
- pure-Kotlin board/cell recognition;
- the exact puzzle solver running on-device;
- solution markers drawn over the screenshot;
- a readable row/column solution list;
- recognition and solving on `Dispatchers.Default`, keeping the Compose UI responsive;
- a board review mode for correcting detected cat/X cells before re-solving.

In review mode, tap a cell to cycle `empty → cat → X → empty`. Invalid corrections are rejected by the same puzzle constraints used by the solver. If the solver cannot produce a solution from the first recognition pass, the detected board is now retained and review mode opens automatically instead of discarding the detection.

### Recognition confidence

The Android detector now reports an overall confidence and a weakest-cell confidence. Confidence combines cell geometry, separation between the inferred colour palette entries, and the confidence of the cat/X/empty classification. Cells with ambiguous recognition can therefore be reviewed before the user taps the result into the game.

Colour sampling was also changed to a median over an inner ring around each cell rather than a few diagonal points. That makes the inferred region colour substantially less sensitive to the game's large white X marks and to centered cat artwork.

Open the project in a current Android Studio and sync it. The build is configured for Android Gradle Plugin 9.4.0, Kotlin 2.4.20, compile/target SDK 37, and Compose BOM 2026.08.00.

The Android detector intentionally avoids OpenCV/ML runtime dependencies for the first APK. It is based on the flat coloured-cell UI visible in the supplied screenshots, so we can calibrate recognition before making the APK heavier.

## Continuous integration

`.github/workflows/android.yml` builds the debug APK and runs the Android unit tests on every push to `main` and every pull request. It uses JDK 17 and Gradle 9.6.0.

## Latest release

### v0.2.0: 9 Sep 2026

**Android debug APK: latest build**

This release candidate packages the current native Android MVP with screenshot import/share support, on-device recognition and solving, confidence-gated solution overlays, asynchronous solving, and manual board correction/review.

The APK is produced by the Android CI workflow as the `meowdoku-debug-apk` artifact. Because this build is a debug APK, Android may require installation permission for the source used to install it.

**Release checklist**

- [x] Python solver and vision regression tests
- [x] Native Kotlin solver tests
- [x] Screenshot import and Android share-sheet flow
- [x] Recognition confidence and low-confidence review gate
- [x] Manual cat/X correction with re-solving
- [x] CI debug APK artifact
- [ ] Signed production APK / Play-ready release
- [ ] Direct GitHub Release asset publication

## Manual puzzle input

```bash
PYTHONPATH=src python -m meowdoku_solver.cli examples/puzzle.json
```

## Solver correctness

The solver uses real constraint backtracking with MRV over unfinished rows, columns and regions, and stops after two complete solutions so it can distinguish unique from ambiguous boards. The earlier prototype was corrected so it actually backtracks instead of committing to one arbitrary candidate.

Python regression tests cover the solver and synthetic screenshot recognition. The native Kotlin model/solver has regression tests for normal solving, blocked cells, and rejection of touching starting cats. Full Android packaging is covered by GitHub Actions; the development container itself does not have an Android SDK installation.

## Roadmap

### 0.2

- calibrate per-cell confidence against more real screenshots;
- add region-boundary correction for difficult screenshots;
- add a debug APK artifact to CI for easy installation.

### 0.3

- add a live-screen capture flow;
- show a compact “tap these cells” guide;
- optionally integrate Accessibility/ADB automation after recognition is reliable.

## License

[MIT](LICENSE)
