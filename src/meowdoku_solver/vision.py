from __future__ import annotations

from dataclasses import dataclass
from pathlib import Path

import cv2
import numpy as np

from .model import Coord, Puzzle


@dataclass(frozen=True)
class DetectedBoard:
    puzzle: Puzzle
    bbox: tuple[int, int, int, int]
    cell_centers: tuple[tuple[tuple[int, int], ...], ...]
    confidence: float


class VisionError(RuntimeError):
    pass


def load_image(path: str | Path) -> np.ndarray:
    image = cv2.imread(str(path), cv2.IMREAD_COLOR)
    if image is None:
        raise VisionError(f"Could not read screenshot: {path}")
    return image


def _cell_contours(image: np.ndarray) -> list[np.ndarray]:
    hsv = cv2.cvtColor(image, cv2.COLOR_BGR2HSV)
    mask = cv2.inRange(hsv, np.array([0, 35, 100]), np.array([179, 255, 255]))
    mask = cv2.morphologyEx(mask, cv2.MORPH_OPEN, np.ones((3, 3), np.uint8))
    contours, _ = cv2.findContours(mask, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
    candidates: list[np.ndarray] = []
    for contour in contours:
        x, y, w, h = cv2.boundingRect(contour)
        if 16 <= w <= 800 and 16 <= h <= 800 and 0.75 <= w / h <= 1.25 and w * h >= 300:
            candidates.append(contour)
    return candidates


def _cluster_positions(values: list[float], tolerance: float) -> list[list[int]]:
    order = np.argsort(values)
    groups: list[list[int]] = []
    for idx in order:
        idx = int(idx)
        if not groups or abs(values[idx] - values[groups[-1][-1]]) > tolerance:
            groups.append([idx])
        else:
            groups[-1].append(idx)
    return groups


def _infer_grid(contours: list[np.ndarray]) -> tuple[list[tuple[int, int, int, int]], int]:
    rects = [cv2.boundingRect(c) for c in contours]
    if len(rects) < 16:
        raise VisionError("Not enough colored cells detected to identify a board")

    widths = np.array([r[2] for r in rects], dtype=float)
    heights = np.array([r[3] for r in rects], dtype=float)
    med_w, med_h = float(np.median(widths)), float(np.median(heights))

    # Instruction-panel squares and other UI icons can also be saturated.
    # Board cells form the dominant, tightly clustered square-size population,
    # so use a narrower size band to exclude those unrelated UI elements.
    filtered = [
        r for r in rects
        if 0.84 * med_w <= r[2] <= 1.16 * med_w
        and 0.84 * med_h <= r[3] <= 1.16 * med_h
    ]
    if len(filtered) < 16:
        raise VisionError("Colored-cell detection was too noisy")

    filtered.sort(key=lambda r: (r[1], r[0]))
    centers = [(x + w / 2, y + h / 2) for x, y, w, h in filtered]
    spacing = max(med_w, med_h) * 0.55
    xgroups = _cluster_positions([x for x, _ in centers], spacing)
    ygroups = _cluster_positions([y for _, y in centers], spacing)

    if len(xgroups) != len(ygroups) or not (4 <= len(xgroups) <= 15):
        raise VisionError(f"Could not infer a square board size (x={len(xgroups)}, y={len(ygroups)})")
    n = len(xgroups)

    x_centers = [float(np.mean([centers[i][0] for i in g])) for g in xgroups]
    y_centers = [float(np.mean([centers[i][1] for i in g])) for g in ygroups]
    by_grid: dict[tuple[int, int], tuple[int, int, int, int]] = {}

    for rect, (cx, cy) in zip(filtered, centers):
        col = int(np.argmin(np.abs(np.asarray(x_centers) - cx)))
        row = int(np.argmin(np.abs(np.asarray(y_centers) - cy)))
        if (row, col) in by_grid:
            raise VisionError("Duplicate cell assignment while reconstructing grid")
        by_grid[(row, col)] = rect

    if len(by_grid) != n * n:
        raise VisionError(f"Expected {n*n} cells, detected {len(by_grid)}")

    return [by_grid[(r, c)] for r in range(n) for c in range(n)], n


def _sample_cell(image: np.ndarray, rect: tuple[int, int, int, int]) -> np.ndarray:
    x, y, w, h = rect
    px, py = max(2, int(w * 0.18)), max(2, int(h * 0.18))
    patches = [
        image[y + py:y + h // 2 - 1, x + px:x + w // 2 - 1],
        image[y + py:y + h // 2 - 1, x + w // 2 + 1:x + w - px],
        image[y + h // 2 + 1:y + h - py, x + px:x + w // 2 - 1],
        image[y + h // 2 + 1:y + h - py, x + w // 2 + 1:x + w - px],
    ]
    pixels = np.concatenate([p.reshape(-1, 3) for p in patches if p.size], axis=0)
    hsv = cv2.cvtColor(pixels.reshape(1, -1, 3).astype(np.uint8), cv2.COLOR_BGR2HSV).reshape(-1, 3)
    keep = (hsv[:, 1] >= 45) & (hsv[:, 2] >= 90) & (hsv[:, 2] <= 250)
    filtered = pixels[keep]
    return np.median(filtered if filtered.size else pixels, axis=0)


def _kmeans_labels(samples: np.ndarray, k: int) -> tuple[np.ndarray, float]:
    data = np.float32(samples)
    criteria = (cv2.TERM_CRITERIA_EPS + cv2.TERM_CRITERIA_MAX_ITER, 100, 0.15)
    compactness, labels, _ = cv2.kmeans(data, k, None, criteria, 10, cv2.KMEANS_PP_CENTERS)
    return labels.reshape(-1), float(compactness)


def _cat_score(image: np.ndarray, rect: tuple[int, int, int, int]) -> float:
    x, y, w, h = rect
    roi = image[y + int(.12*h):y + int(.88*h), x + int(.12*w):x + int(.88*w)]
    return float(np.mean(cv2.cvtColor(roi, cv2.COLOR_BGR2GRAY) < 85))


def _x_score(image: np.ndarray, rect: tuple[int, int, int, int]) -> float:
    x, y, w, h = rect
    roi = image[y + int(.10*h):y + int(.90*h), x + int(.10*w):x + int(.90*w)]
    hsv = cv2.cvtColor(roi, cv2.COLOR_BGR2HSV)
    white = ((hsv[:, :, 1] < 55) & (hsv[:, :, 2] > 185)).astype(np.uint8)
    ys, xs = np.indices(white.shape)
    cx, cy = (white.shape[1] - 1) / 2, (white.shape[0] - 1) / 2
    scale = max(white.shape)
    d1 = np.abs((xs - cx) - (ys - cy)) < max(2, scale * .09)
    d2 = np.abs((xs - cx) + (ys - cy)) < max(2, scale * .09)
    return float(np.mean(white[d1 | d2]))


def detect_board(image: np.ndarray) -> DetectedBoard:
    rects, n = _infer_grid(_cell_contours(image))
    samples = np.vstack([_sample_cell(image, rect) for rect in rects]).astype(np.float32)
    labels, compactness = _kmeans_labels(samples, n)
    centers = [samples[labels == label].mean(axis=0) for label in range(n)]
    order = sorted(range(n), key=lambda i: tuple(float(v) for v in centers[i]))
    remap = {old: new for new, old in enumerate(order)}
    region_grid = [[remap[int(labels[r * n + c])] for c in range(n)] for r in range(n)]

    cat_scores = [_cat_score(image, rect) for rect in rects]
    x_scores = [_x_score(image, rect) for rect in rects]

    # In these screenshots most marked cells contain a large white X, so the
    # median X score is high. A relative-to-median threshold therefore fails.
    # The game uses a very bright white X, while empty cells have almost none.
    cat_cut = max(0.015, float(np.median(cat_scores) * 4.0))
    x_cut = 0.50

    cats: set[Coord] = set()
    blocked: set[Coord] = set()
    for idx, (cs, xs) in enumerate(zip(cat_scores, x_scores)):
        r, c = divmod(idx, n)
        if cs >= cat_cut:
            cats.add((r, c))
        elif xs >= x_cut:
            blocked.add((r, c))

    puzzle = Puzzle.from_lists(region_grid, cats=cats, blocked=blocked)
    x0, y0 = min(x for x, _, _, _ in rects), min(y for _, y, _, _ in rects)
    x1, y1 = max(x + w for x, _, w, _ in rects), max(y + h for _, y, _, h in rects)
    centers_grid = tuple(
        tuple((x + w // 2, y + h // 2) for x, y, w, h in rects[r*n:(r+1)*n])
        for r in range(n)
    )
    norm = compactness / max(1.0, float(np.sum(np.var(samples, axis=0)) * len(samples)))
    confidence = float(max(0.0, min(1.0, 1.0 - norm)))
    return DetectedBoard(puzzle, (x0, y0, x1, y1), centers_grid, confidence)


def detect_board_from_file(path: str | Path) -> DetectedBoard:
    return detect_board(load_image(path))
