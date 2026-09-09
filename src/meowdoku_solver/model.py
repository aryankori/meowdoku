from __future__ import annotations

from dataclasses import dataclass
from typing import Iterable, Sequence

Coord = tuple[int, int]


@dataclass(frozen=True)
class Puzzle:
    """Immutable representation of a Meowdoku board."""

    regions: tuple[tuple[int, ...], ...]
    cats: frozenset[Coord] = frozenset()
    blocked: frozenset[Coord] = frozenset()

    def __post_init__(self) -> None:
        n = len(self.regions)
        if n == 0:
            raise ValueError("Board must not be empty")
        if any(len(row) != n for row in self.regions):
            raise ValueError("regions must be an N×N square")
        ids = {value for row in self.regions for value in row}
        if ids != set(range(n)):
            raise ValueError(f"regions must contain exactly IDs 0..{n - 1}")
        for coord in (*self.cats, *self.blocked):
            self._validate_coord(coord)
        if self.cats & self.blocked:
            raise ValueError("A cell cannot be both a cat and blocked")
        for r, c in self.cats:
            for other in self.cats:
                if other == (r, c):
                    continue
                if other[0] == r or other[1] == c or max(abs(other[0] - r), abs(other[1] - c)) <= 1:
                    raise ValueError("Starting cats violate row, column, or no-touch constraints")
        if len({self.region_at(*coord) for coord in self.cats}) != len(self.cats):
            raise ValueError("Starting cats must occupy different regions")

    @classmethod
    def from_lists(cls, regions: Sequence[Sequence[int]], cats: Iterable[Sequence[int]] = (), blocked: Iterable[Sequence[int]] = ()) -> "Puzzle":
        return cls(tuple(tuple(row) for row in regions), frozenset((int(r), int(c)) for r, c in cats), frozenset((int(r), int(c)) for r, c in blocked))

    @property
    def size(self) -> int:
        return len(self.regions)

    def _validate_coord(self, coord: Coord) -> None:
        r, c = coord
        if not (0 <= r < self.size and 0 <= c < self.size):
            raise ValueError(f"Coordinate out of bounds: {coord}")

    def region_at(self, r: int, c: int) -> int:
        return self.regions[r][c]

    def neighbors(self, r: int, c: int) -> frozenset[Coord]:
        cells: set[Coord] = set()
        for dr in (-1, 0, 1):
            for dc in (-1, 0, 1):
                if dr == 0 and dc == 0:
                    continue
                rr, cc = r + dr, c + dc
                if 0 <= rr < self.size and 0 <= cc < self.size:
                    cells.add((rr, cc))
        return frozenset(cells)
