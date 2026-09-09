# Meowdoku Solver

A local, screenshot-first solver for the Android game **Meowdoku**.

## What it does now

Give it a normal phone screenshot of a puzzle. It will:

1. locate the coloured game board;
2. infer the board size (6×6, 7×7, 8×8, etc.);
3. identify coloured regions;
4. identify existing cats;
5. identify the game's white X marks;
6. solve the resulting constraint puzzle;
7. print the coordinates where cats belong.

The solver enforces:

- exactly one cat in every row;
- exactly one cat in every column;
- exactly one cat in every coloured region;
- no two cats touching, including diagonally.

## Architecture

```text
Android screenshot
       │
       ▼
┌──────────────────┐
│ Board detector   │  locate square grid + N×N cells
└────────┬─────────┘
         │
         ▼
┌──────────────────┐
│ Cell classifier  │  region color / cat / X / empty
└────────┬─────────┘
         │
         ▼
┌──────────────────┐
│ Constraint model │  rows + cols + regions + no-touch
└────────┬─────────┘
         │
         ▼
┌──────────────────┐
│ Solver            │  propagation + exact backtracking
└────────┬─────────┘
         │
         └──────────────► solution coordinates
```

## Use it

Install the project with the vision and development dependencies:

```bash
python -m pip install -e '.[dev,vision]'
```

Then give the screenshot CLI a screenshot file:

```bash
python -m meowdoku_solver.screenshot_cli path/to/meowdoku-screenshot.png
```

If you do not want to install the package, run it directly from the source tree:

```bash
PYTHONPATH=src python -m meowdoku_solver.screenshot_cli path/to/meowdoku-screenshot.png
```

Example output:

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

Coordinates are **1-based row/column positions**, so `(3, 1)` means the third row, first column.

## Manual puzzle input

The core solver can also consume a JSON puzzle directly:

```bash
PYTHONPATH=src python -m meowdoku_solver.cli examples/puzzle.json
```

Input format:

```json
{
  "regions": [[0, 0, 1, 1], [0, 2, 2, 1], [3, 2, 2, 1], [3, 3, 3, 1]],
  "cats": [[0, 1]],
  "blocked": []
}
```

`regions` is an N×N integer grid with exactly N region IDs. `cats` and `blocked` contain `[row, col]` coordinates.

## Real screenshot validation

The detector was exercised against the five Meowdoku screenshots supplied during development, covering:

- 6×6 boards with and without X marks;
- a 7×7 board;
- 8×8 boards;
- existing cats at different positions;
- dense X-marked boards;
- the actual game's surrounding UI and instruction panels.

Those screenshots exposed two important real-world issues that are now handled: unrelated coloured squares in the instruction UI could be mistaken for board cells, and the large number of white X marks makes a median-relative X threshold unreliable. The detector now filters by the dominant board-cell size and uses a calibrated bright-X threshold.

## Tests

The solver and synthetic vision regression tests pass with:

```text
4 passed
```

## Roadmap

### Phase 2 — robust screenshot recognition

- add confidence/error reporting per cell;
- support additional device scaling and display modes;
- add a small correction UI when recognition is uncertain;
- build a screenshot test corpus from more real puzzles.

### Phase 3 — Android app

- accept a screenshot through the Android share sheet;
- solve fully on-device;
- render the solution as an overlay/grid guide;
- optionally add ADB/Accessibility automation after recognition is reliable.

The design is N-agnostic and does not depend on a fixed screen resolution.
