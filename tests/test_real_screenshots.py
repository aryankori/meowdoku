from pathlib import Path

import pytest

from meowdoku_solver import solve
from meowdoku_solver.vision import VisionError, detect_board_from_file


FIXTURES = Path(__file__).parent / "fixtures" / "real"


@pytest.mark.parametrize(
    "filename,size,cats,blocked",
    [
        ("level-11-8x8.jpg", 8, 5, 50),
        ("level-7-7x7.jpg", 7, 5, 38),
        ("level-8-8x8.jpg", 8, 5, 51),
        ("level-6-6x6-partial.jpg", 6, 3, 26),
        ("level-6-6x6-initial.jpg", 6, 1, 0),
    ],
)
def test_real_meowdoku_screenshot(filename: str, size: int, cats: int, blocked: int) -> None:
    path = FIXTURES / filename
    if not path.exists():
        pytest.skip(f"fixture not present: {filename}")

    detected = detect_board_from_file(path)
    assert detected.puzzle.size == size
    assert len(detected.puzzle.cats) == cats
    assert len(detected.puzzle.blocked) == blocked

    result = solve(detected.puzzle, require_unique=False)
    assert len(result.solution) == size


def test_real_screenshot_detection_failure_is_explicit() -> None:
    with pytest.raises(VisionError):
        detect_board_from_file(FIXTURES / "does-not-exist.jpg")
