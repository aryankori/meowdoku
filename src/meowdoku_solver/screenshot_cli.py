from __future__ import annotations

import argparse

from .solver import solve
from .vision import VisionError, detect_board_from_file


def main() -> None:
    parser = argparse.ArgumentParser(description="Detect and solve a Meowdoku screenshot")
    parser.add_argument("image")
    args = parser.parse_args()
    try:
        detected = detect_board_from_file(args.image)
    except VisionError as exc:
        raise SystemExit(f"Detection failed: {exc}") from exc
    result = solve(detected.puzzle, require_unique=False)
    print(f"Detected board: {detected.puzzle.size}×{detected.puzzle.size}")
    print(f"Detected cats: {len(detected.puzzle.cats)}")
    print(f"Detected blocked/X cells: {len(detected.puzzle.blocked)}")
    print(f"Vision confidence: {detected.confidence:.2f}")
    print(f"Solver nodes: {result.nodes}")
    print("Solution:")
    for r, c in result.solution:
        print(f"  ({r + 1}, {c + 1})")


if __name__ == "__main__":
    main()
