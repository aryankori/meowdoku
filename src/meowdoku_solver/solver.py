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
        self.all_rows = set(range(self.n))
        self.all_cols = set(range(self.n))
        self.all_regions = set(range(self.n))
        self.solutions: list[tuple[Coord, ...]] = []
        self.nodes = 0

    def initial_state(self) -> tuple[set[int], set[int], set[int], set[Coord]]:
        used_rows = {r for r, _ in self.puzzle.cats}
        used_cols = {c for _, c in self.puzzle.cats}
        used_regions = {self.puzzle.region_at(r, c) for r, c in self.puzzle.cats}
        return used_rows, used_cols, used_regions, set(self.puzzle.cats)

    def candidates(self, used_rows: set[int], used_cols: set[int], used_regions: set[int], placements: set[Coord]) -> set[Coord]:
        candidates: set[Coord] = set()
        for r in range(self.n):
            if r in used_rows:
                continue
            for c in range(self.n):
                if c in used_cols:
                    continue
                region = self.puzzle.region_at(r, c)
                if region in used_regions or (r, c) in self.puzzle.blocked:
                    continue
                if self.puzzle.neighbors(r, c) & placements:
                    continue
                candidates.add((r, c))
        return candidates

    def choose_cell(self, candidates: set[Coord]) -> Coord | None:
        if not candidates:
            return None
        def score(cell: Coord) -> tuple[int, int, int]:
            r, c = cell
            region = self.puzzle.region_at(r, c)
            rp = sum(rr == r for rr, _ in candidates)
            cp = sum(cc == c for _, cc in candidates)
            gp = sum(self.puzzle.region_at(rr, cc) == region for rr, cc in candidates)
            return (min(rp, cp, gp), rp + cp + gp, r * self.n + c)
        return min(candidates, key=score)

    def search(self, used_rows: set[int], used_cols: set[int], used_regions: set[int], placements: set[Coord]) -> None:
        self.nodes += 1
        if len(used_rows) == self.n:
            self.solutions.append(tuple(sorted(placements)))
            return
        if len(self.solutions) >= 2:
            return
        candidates = self.candidates(used_rows, used_cols, used_regions, placements)
        if not candidates:
            return
        forced = self.find_forced(candidates, used_rows, used_cols, used_regions)
        if forced is not None:
            r, c = forced
            self.search(used_rows | {r}, used_cols | {c}, used_regions | {self.puzzle.region_at(r, c)}, placements | {forced})
            return
        cell = self.choose_cell(candidates)
        assert cell is not None
        r, c = cell
        self.search(used_rows | {r}, used_cols | {c}, used_regions | {self.puzzle.region_at(r, c)}, placements | {cell})

    def find_forced(self, candidates: set[Coord], used_rows: set[int], used_cols: set[int], used_regions: set[int]) -> Coord | None:
        for r in self.all_rows - used_rows:
            cells = [cell for cell in candidates if cell[0] == r]
            if len(cells) == 1:
                return cells[0]
        for c in self.all_cols - used_cols:
            cells = [cell for cell in candidates if cell[1] == c]
            if len(cells) == 1:
                return cells[0]
        for region in self.all_regions - used_regions:
            cells = [cell for cell in candidates if self.puzzle.region_at(*cell) == region]
            if len(cells) == 1:
                return cells[0]
        return None


def solve(puzzle: Puzzle, *, require_unique: bool = True) -> SolveResult:
    """Solve using exact constraint search; stop after two solutions."""
    search = _Search(puzzle)
    search.search(*search.initial_state())
    if not search.solutions:
        raise ValueError("Puzzle has no valid solution")
    unique = len(search.solutions) == 1
    return SolveResult(search.solutions[0], unique, search.nodes)
