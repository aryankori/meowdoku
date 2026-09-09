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
        area = w * h
        if 16 <= w <= 800 and 16 <= h <= 800 and 0.75 <= w / h <= 1.25 and area >= 300:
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
    med_w = float(np.median(widths))
    med_h = float(np.median(heights))

    # Dimension filtering removes most decorative UI elements, but real screenshots
    # can still contain instruction-panel squares with almost identical dimensions.
    filtered = [
        r for r in rects
        if 0.84 * med_w <= r[2] <= 1.16 * med_w
        and 0.84 * med_h <= r[3] <= 1.16 * med_h
    ]
    if len(filtered) < 16:
        raise VisionError("Colored-cell detection was too noisy")

    centers = np.asarray([(x + w / 2, y + h / 2) for x, y, w, h in filtered], dtype=float)
    spacing_tol = max(med_w, med_h) * 0.55
    xgroups = _cluster_positions(centers[:, 0].tolist(), spacing_tol)
    ygroups = _cluster_positions(centers[:, 1].tolist(), spacing_tol)
    xcenters = [float(np.mean(centers[g, 0])) for g in xgroups]
    ycenters = [float(np.mean(centers[g, 1])) for g in ygroups]

    def windows(count: int, n: int) -> list[list[int]]:
        return [list(range(i, i + n)) for i in range(count - n + 1)]

    best_score = float("-inf")
    best_n = 0
    best_mapping: dict[tuple[int, int], tuple[int, int, int, int]] | None = None
    max_n = min(15, len(xcenters), len(ycenters))

    for n in range(4, max_n + 1):
        for xi in windows(len(xcenters), n):
            xs = [xcenters[i] for i in xi]
            xdiff = np.diff(xs)
            xstep = float(np.median(xdiff)) if n > 1 else med_w
            if xstep <= 0 or (n > 1 and float(np.std(xdiff) / xstep) > 0.12):
                continue

            for yi in windows(len(ycenters), n):
                ys = [ycenters[i] for i in yi]
                ydiff = np.diff(ys)
                ystep = float(np.median(ydiff)) if n > 1 else med_h
                if ystep <= 0 or (n > 1 and float(np.std(ydiff) / ystep) > 0.12):
                    continue

                radius = 0.38 * max(xstep, ystep)
                mapping: dict[tuple[int, int], tuple[int, int, int, int]] = {}
                for row, cy in enumerate(ys):
                    for col, cx in enumerate(xs):
                        dist2 = (centers[:, 0] - cx) ** 2 + (centers[:, 1] - cy) ** 2
                        idx = int(np.argmin(dist2))
                        if float(np.sqrt(dist2[idx])) <= radius:
                            mapping[(row, col)] = filtered[idx]

                fill = len(mapping) / float(n * n)
                if fill < 0.90:
                    continue

                regularity = 0.5 * (
                    float(np.std(xdiff) / xstep) if n > 1 else 0.0
                ) + 0.5 * (
                    float(np.std(ydiff) / ystep) if n > 1 else 0.0
                )
                score = 5.0 * fill + 0.35 * n - 2.0 * regularity
                if score > best_score:
                    best_score = score
                    best_n = n
                    best_mapping = mapping

    if best_mapping is None:
        raise VisionError(
            f"Could not infer a regular square board (x groups={len(xgroups)}, y groups={len(ygroups)})"
        )

    return [best_mapping[(r, c)] for r in range(best_n) for c in range(best_n)], best_n


def _sample_cell(image: np.ndarray, rect: tuple[int, int, int, int]) -> np.ndarray:
    x, y, w, h = rect
    pad_x, pad_y = max(2, int(w * 0.18)), max(2, int(h * 0.18))
    patches = [
        image[y + pad_y:y + h // 2 - 1, x + pad_x:x + w // 2 - 1],
        image[y + pad_y:y + h // 2 - 1, x + w // 2 + 1:x + w - pad_x],
        image[y + h // 2 + 1:y + h - pad_y, x + pad_x:x + w // 2 - 1],
        image[y + h // 2 + 1:y + h - pad_y, x + w // 2 + 1:x + w - pad_x],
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
    cat_cut = 0.045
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

    x0 = min(x for x, _, _, _ in rects)
    y0 = min(y for _, y, _, _ in rects)
    x1 = max(x + w for x, _, w, _ in rects)
    y1 = max(y + h for _, y, _, h in rects)
    centers_grid = tuple(
        tuple((x + w // 2, y + h // 2) for x, y, w, h in rects[r*n:(r+1)*n])
        for r in range(n)
    )

    norm = compactness / max(1.0, float(np.sum(np.var(samples, axis=0)) * len(samples)))
    confidence = float(max(0.0, min(1.0, 1.0 - norm)))
    return DetectedBoard(puzzle, (x0, y0, x1, y1), centers_grid, confidence)


def detect_board_from_file(path: str | Path) -> DetectedBoard:
    return detect_board(load_image(path))
