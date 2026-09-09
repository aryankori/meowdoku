from __future__ import annotations

from dataclasses import dataclass

from .model import Coord, Puzzle


@dataclass(frozen=True)
class SolveResult:
    solution: tuple[Coord, ...]
    unique: bool
    nodes: int


class _Search:
    def __init__(self, puzzle: Puzzle) -> None:
        self.puzzle = puzzle
        self.n = puzzle.size
        self.solutions: list[tuple[Coord, ...]] = []
        self.nodes = 0

    def initial_state(self) -> tuple[set[int], set[int], set[int], set[Coord]]:
        used_rows = {r for r, _ in self.puzzle.cats}
        used_cols = {c for _, c in self.puzzle.cats}
        used_regions = {self.puzzle.region_at(r, c) for r, c in self.puzzle.cats}
        placements = set(self.puzzle.cats)
        return used_rows, used_cols, used_regions, placements

    def candidates(
        self,
        used_rows: set[int],
        used_cols: set[int],
        used_regions: set[int],
        placements: set[Coord],
    ) -> set[Coord]:
        result: set[Coord] = set()
        for r in range(self.n):
            if r in used_rows:
                continue
            for c in range(self.n):
                if c in used_cols:
                    continue
                cell = (r, c)
                if cell in self.puzzle.blocked:
                    continue
                region = self.puzzle.region_at(r, c)
                if region in used_regions:
                    continue
                if self.puzzle.neighbors(r, c) & placements:
                    continue
                result.add(cell)
        return result

    def search(
        self,
        used_rows: set[int],
        used_cols: set[int],
        used_regions: set[int],
        placements: set[Coord],
    ) -> None:
        self.nodes += 1
        if len(self.solutions) >= 2:
            return
        if len(used_rows) == self.n:
            self.solutions.append(tuple(sorted(placements)))
            return

        candidates = self.candidates(used_rows, used_cols, used_regions, placements)
        if not candidates:
            return

        # Treat every unfinished row, column, and region as a CSP unit. If one
        # unit has no legal location, this branch is dead. Otherwise branch on
        # the smallest unit (MRV), which gives actual backtracking rather than
        # committing to one arbitrary candidate.
        units: list[tuple[int, list[Coord]]] = []
        for r in range(self.n):
            if r not in used_rows:
                options = [cell for cell in candidates if cell[0] == r]
                if not options:
                    return
                units.append((0, options))
        for c in range(self.n):
            if c not in used_cols:
                options = [cell for cell in candidates if cell[1] == c]
                if not options:
                    return
                units.append((1, options))
        for region in range(self.n):
            if region not in used_regions:
                options = [cell for cell in candidates if self.puzzle.region_at(*cell) == region]
                if not options:
                    return
                units.append((2, options))

        _, options = min(units, key=lambda item: (len(item[1]), item[0]))
        options.sort(key=lambda cell: self._cell_pressure(cell, candidates))
        for cell in options:
            r, c = cell
            region = self.puzzle.region_at(r, c)
            self.search(
                used_rows | {r},
                used_cols | {c},
                used_regions | {region},
                placements | {cell},
            )
            if len(self.solutions) >= 2:
                return

    def _cell_pressure(self, cell: Coord, candidates: set[Coord]) -> tuple[int, int, int, int]:
        r, c = cell
        region = self.puzzle.region_at(r, c)
        row_options = sum(rr == r for rr, _ in candidates)
        col_options = sum(cc == c for _, cc in candidates)
        region_options = sum(self.puzzle.region_at(rr, cc) == region for rr, cc in candidates)
        return (
            min(row_options, col_options, region_options),
            row_options + col_options + region_options,
            r,
            c,
        )


def solve(puzzle: Puzzle, *, require_unique: bool = True) -> SolveResult:
    """Solve a puzzle with exact constraint search and stop after two solutions."""
    search = _Search(puzzle)
    search.search(*search.initial_state())
    if not search.solutions:
        raise ValueError("Puzzle has no valid solution")
    unique = len(search.solutions) == 1
    return SolveResult(search.solutions[0], unique, search.nodes)
