# Meowdoku Solver

A local, screenshot-first solver for the Android game **Meowdoku**.

## Project direction

The current Android game uses an N×N grid divided into N colored regions. A valid completed board has:

- exactly one cat in every row;
- exactly one cat in every column;
- exactly one cat in every colored region;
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
│ Solver            │  MRV backtracking + propagation
└────────┬─────────┘
         │
         ├──────────────► solution coordinates
         └──────────────► next safe move / explanation
```

## Phase 1

The puzzle model and exact constraint solver are implemented independently of image processing. The solver enforces rows, columns, regions, and 8-neighbour no-touching, with propagation and backtracking.

### CLI

```bash
PYTHONPATH=src python -m meowdoku_solver.cli examples/puzzle.json
PYTHONPATH=src python -m meowdoku_solver.screenshot_cli path/to/meowdoku-screenshot.png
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

## Phase 2 — screenshot recognition

OpenCV-based detection currently:

1. detects saturated board cells;
2. reconstructs the square grid and board size;
3. samples cell colours and clusters them into regions;
4. detects dark cat artwork and bright X marks;
5. feeds the result into the same deterministic solver.

The detector has a synthetic screenshot regression test. Real-device screenshots still need calibration against the current Meowdoku UI.

## Phase 3 — Android integration

Planned next steps:

- accept a screenshot through the Android share sheet;
- solve fully on-device;
- render solution coordinates as an overlay/grid guide;
- optionally add ADB/Accessibility automation after recognition is reliable.

## Development

```bash
python -m pip install -e '.[dev,vision]'
pytest
```

The design is N-agnostic and does not depend on a fixed screen resolution.