import cv2
import numpy as np

from meowdoku_solver.solver import solve
from meowdoku_solver.vision import detect_board_from_file


def make_synthetic(path):
    n, cell, gap = 8, 42, 4
    ox, oy = 80, 180
    h, w = oy + n * (cell + gap) + 80, ox + n * (cell + gap) + 80
    img = np.full((h, w, 3), (236, 230, 224), np.uint8)
    palette = [(180, 120, 70), (160, 90, 190), (80, 150, 205), (100, 190, 125), (55, 190, 180), (205, 155, 80), (170, 100, 150), (110, 180, 225)]
    solution = [(r, c) for r, c in enumerate([0, 2, 4, 6, 1, 3, 5, 7])]
    region_grid = []
    for r in range(n):
        row = []
        for c in range(n):
            reg = min(range(n), key=lambda i: abs(r-solution[i][0]) + abs(c-solution[i][1]))
            row.append(reg)
        region_grid.append(row)
    cats, blocked = set(solution), {(0,1), (0,3), (1,1), (1,3), (2,3), (3,3), (4,2), (6,6)}
    for r in range(n):
        for c in range(n):
            x, y = ox + c*(cell+gap), oy + r*(cell+gap)
            cv2.rectangle(img, (x,y), (x+cell,y+cell), palette[region_grid[r][c]], -1)
            cx, cy = x + cell//2, y + cell//2
            if (r,c) in cats:
                cv2.circle(img, (cx,cy+4), 11, (30,30,30), -1)
                cv2.ellipse(img, (cx,cy+1), (10,13), 0, 0, 360, (30,30,30), -1)
                cv2.fillConvexPoly(img, np.array([[cx-9,cy-4],[cx-13,cy-14],[cx-4,cy-8]], np.int32), (30,30,30))
                cv2.fillConvexPoly(img, np.array([[cx+9,cy-4],[cx+13,cy-14],[cx+4,cy-8]], np.int32), (30,30,30))
            elif (r,c) in blocked:
                cv2.line(img, (x+9,y+9), (x+cell-9,y+cell-9), (245,245,245), 4)
                cv2.line(img, (x+cell-9,y+9), (x+9,y+cell-9), (245,245,245), 4)
    cv2.imwrite(str(path), img)
    return solution


def test_synthetic_detector(tmp_path):
    path = tmp_path / 'board.png'
    expected = make_synthetic(path)
    detected = detect_board_from_file(path)
    assert detected.puzzle.size == 8
    assert len(detected.puzzle.cats) == 8
    result = solve(detected.puzzle, require_unique=False)
    assert set(result.solution) == set(expected)
