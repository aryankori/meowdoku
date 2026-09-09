from meowdoku_solver import Puzzle, solve


def test_singleton_regions_force_solution() -> None:
    regions = [
        [0, 0, 1, 1],
        [0, 2, 2, 1],
        [2, 2, 3, 1],
        [2, 3, 3, 3],
    ]
    puzzle = Puzzle.from_lists(regions, cats=[[0, 1]], blocked=[[0, 0], [0, 2], [0, 3], [1, 0], [1, 1], [1, 2], [2, 1], [2, 2], [2, 3], [3, 0], [3, 1], [3, 3]])
    result = solve(puzzle)
    assert result.solution == ((0, 1), (1, 3), (2, 0), (3, 2))
    assert result.unique


def test_no_touching_is_enforced() -> None:
    regions = [[0, 0, 1, 1], [0, 2, 2, 1], [2, 2, 3, 1], [2, 3, 3, 3]]
    puzzle = Puzzle.from_lists(regions, cats=[[0, 1]], blocked=[])
    result = solve(puzzle, require_unique=False)
    assert (0, 1) in result.solution
    for a in result.solution:
        for b in result.solution:
            if a == b:
                continue
            assert a[0] != b[0]
            assert a[1] != b[1]
            assert max(abs(a[0] - b[0]), abs(a[1] - b[1])) > 1


def test_unsatisfiable_puzzle() -> None:
    puzzle = Puzzle.from_lists([[0, 1], [1, 0]], cats=[[0, 0]])
    try:
        solve(puzzle)
    except ValueError as exc:
        assert "no valid solution" in str(exc).lower()
    else:
        raise AssertionError("Expected unsatisfiable puzzle")
