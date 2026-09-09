from __future__ import annotations

import argparse
import json
from pathlib import Path

from .model import Puzzle
from .solver import solve


def main() -> None:
    parser = argparse.ArgumentParser(description="Solve a Meowdoku puzzle JSON file")
    parser.add_argument("puzzle", type=Path)
    args = parser.parse_args()

    data = json.loads(args.puzzle.read_text(encoding="utf-8"))
    puzzle = Puzzle.from_lists(data["regions"], data.get("cats", []), data.get("blocked", []))
    result = solve(puzzle)

    print(f"Board: {puzzle.size}×{puzzle.size}")
    print(f"Unique: {result.unique}")
    print(f"Search nodes: {result.nodes}")
    print("Cats:")
    for r, c in result.solution:
        print(f"  row {r + 1}, col {c + 1}")


if __name__ == "__main__":
    main()
