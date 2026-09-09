package com.aryankori.meowdoku

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

class ImageDetector {
    data class DetectedBoard(
        val puzzle: Puzzle,
        val centers: List<List<Pair<Float, Float>>>,
        val confidence: Float,
        val cellConfidence: List<List<Float>>,
    )

    private data class Component(val left: Int, val top: Int, val width: Int, val height: Int) {
        val cx = left + width / 2f
        val cy = top + height / 2f
    }

    private data class GridSelection(
        val components: List<Component>,
        val size: Int,
        val xCenters: List<Float>,
        val yCenters: List<Float>,
    )

    fun detect(bitmap: Bitmap): DetectedBoard {
        require(bitmap.width > 0 && bitmap.height > 0) { "Screenshot is empty" }
        val image = bitmap.copy(Bitmap.Config.ARGB_8888, false)
        val components = findColoredComponents(image)
        require(components.size >= 16) { "Could not find enough board cells" }

        val medW = median(components.map { it.width.toDouble() }).toFloat()
        val medH = median(components.map { it.height.toDouble() }).toFloat()
        val filtered = components.filter {
            it.width.toFloat() in (medW * .84f)..(medW * 1.16f) &&
                it.height.toFloat() in (medH * .84f)..(medH * 1.16f)
        }
        require(filtered.size >= 16) { "Colored-cell detection was too noisy" }

        val selection = inferGrid(filtered, medW, medH)
        val n = selection.size
        val grid = selection.components

        val samples = Array(n * n) { idx -> sampleColor(image, grid[idx]) }
        val palette = clusterPalette(samples, n)
        val paletteList = palette.toList()
        val labels = assignPaletteLabels(samples, paletteList)
        val regions = Array(n) { r -> IntArray(n) { c -> labels[r * n + c] } }
        val cats = mutableSetOf<Coord>()
        val blocked = mutableSetOf<Coord>()
        val cellConfidence = Array(n) { MutableList(n) { 0f } }

        val geometricConfidence = Array(n) { r -> FloatArray(n) {
            val cell = grid[r * n + it]
            val dw = abs(cell.width - medW) / medW.coerceAtLeast(1f)
            val dh = abs(cell.height - medH) / medH.coerceAtLeast(1f)
            clamp01(1f - (dw + dh) / 2f)
        } }

        for (r in 0 until n) for (c in 0 until n) {
            val idx = r * n + c
            val cell = grid[idx]
            val cat = catScore(image, cell)
            val cross = xScore(image, cell)
            val markConfidence = when {
                cat > .045f -> clamp01((cat - .045f) / .18f)
                cross > .50f -> clamp01((cross - .50f) / .42f)
                else -> clamp01(1f - maxOf(cat / .045f, cross / .50f) * .65f)
            }
            if (cat > .045f) cats += Coord(r, c)
            else if (cross > .50f) blocked += Coord(r, c)

            val colorConfidence = paletteConfidence(samples[idx], paletteList)
            cellConfidence[r][c] = geometricConfidence[r][c] * .30f +
                colorConfidence * .45f + markConfidence * .25f
        }

        val puzzle = Puzzle(regions, cats, blocked)
        val centers = selection.yCenters.map { y -> selection.xCenters.map { x -> x to y } }
        val flatConfidence = cellConfidence.flatMap { it }
        val average = flatConfidence.average().toFloat()
        val minimum = flatConfidence.minOrNull() ?: 0f
        val confidence = clamp01(average * .75f + minimum * .25f)
        return DetectedBoard(
            puzzle = puzzle,
            centers = centers,
            confidence = confidence,
            cellConfidence = cellConfidence.map { it.toList() },
        )
    }

    private fun inferGrid(
        filtered: List<Component>,
        medW: Float,
        medH: Float,
    ): GridSelection {
        val centers = filtered.map { it.cx to it.cy }
        val spacingTolerance = maxOf(medW, medH) * .55f
        val xCenters = clusterCenters(centers.map { it.first }, spacingTolerance)
        val yCenters = clusterCenters(centers.map { it.second }, spacingTolerance)
        val maxN = minOf(15, xCenters.size, yCenters.size)

        var bestScore = Float.NEGATIVE_INFINITY
        var bestN = 0
        var bestIndices: IntArray? = null
        var bestX = emptyList<Float>()
        var bestY = emptyList<Float>()

        for (n in 4..maxN) {
            for (xStart in 0..(xCenters.size - n)) {
                val xs = xCenters.subList(xStart, xStart + n)
                val xDiffs = diffs(xs)
                val xStep = if (n > 1) median(xDiffs) else medW.toDouble()
                if (xStep <= 0.0) continue
                val xRegularity = if (n > 1) stddev(xDiffs) / xStep else 0.0
                if (xRegularity > .12) continue

                for (yStart in 0..(yCenters.size - n)) {
                    val ys = yCenters.subList(yStart, yStart + n)
                    val yDiffs = diffs(ys)
                    val yStep = if (n > 1) median(yDiffs) else medH.toDouble()
                    if (yStep <= 0.0) continue
                    val yRegularity = if (n > 1) stddev(yDiffs) / yStep else 0.0
                    if (yRegularity > .12) continue

                    val radius = .38f * maxOf(xStep, yStep).toFloat()
                    val chosen = IntArray(n * n) { -1 }
                    val used = BooleanArray(filtered.size)
                    var valid = true

                    for (r in 0 until n) {
                        for (c in 0 until n) {
                            val targetX = xs[c]
                            val targetY = ys[r]
                            var bestIndex = -1
                            var bestDistance = Float.POSITIVE_INFINITY
                            for (i in filtered.indices) {
                                if (used[i]) continue
                                val dx = centers[i].first - targetX
                                val dy = centers[i].second - targetY
                                val distance = sqrt(dx * dx + dy * dy)
                                if (distance < bestDistance) {
                                    bestDistance = distance
                                    bestIndex = i
                                }
                            }
                            if (bestIndex < 0 || bestDistance > radius) {
                                valid = false
                                break
                            }
                            chosen[r * n + c] = bestIndex
                            used[bestIndex] = true
                        }
                        if (!valid) break
                    }
                    if (!valid) continue

                    val regularity = ((xRegularity + yRegularity) / 2.0).toFloat()
                    val sizeBonus = n.toFloat() / 15f
                    val score = 5f + sizeBonus - 2f * regularity
                    if (score > bestScore) {
                        bestScore = score
                        bestN = n
                        bestIndices = chosen
                        bestX = xs.toList()
                        bestY = ys.toList()
                    }
                }
            }
        }

        // Real screenshots can contain a board edge whose cells are almost entirely
        // desaturated by clipping, fading, or a translucent overlay. The colored-cell
        // mask may therefore find only a subset of one row/column. When the X/Y
        // lattices still expose the same number of regular positions, prefer the full
        // lattice and synthesize missing component geometry from the regular spacing.
        if (xCenters.size == yCenters.size && xCenters.size >= 4) {
            val n = xCenters.size
            val xs = xCenters.toList()
            val ys = yCenters.toList()
            val xDiffs = diffs(xs)
            val yDiffs = diffs(ys)
            val xStep = median(xDiffs).toFloat()
            val yStep = median(yDiffs).toFloat()
            val xRegularity = if (n > 1) stddev(xDiffs) / xStep else 0.0
            val yRegularity = if (n > 1) stddev(yDiffs) / yStep else 0.0
            if (xStep > 0f && yStep > 0f && xRegularity <= .12 && yRegularity <= .12) {
                val radius = .42f * maxOf(xStep, yStep)
                val chosen = mutableListOf<Component>()
                val used = BooleanArray(filtered.size)
                var realCount = 0
                var valid = true
                for (r in 0 until n) {
                    for (c in 0 until n) {
                        val tx = xs[c]
                        val ty = ys[r]
                        var bestIndex = -1
                        var bestDistance = Float.POSITIVE_INFINITY
                        for (i in filtered.indices) {
                            if (used[i]) continue
                            val dx = centers[i].first - tx
                            val dy = centers[i].second - ty
                            val distance = sqrt(dx * dx + dy * dy)
                            if (distance < bestDistance) {
                                bestDistance = distance
                                bestIndex = i
                            }
                        }
                        if (bestIndex >= 0 && bestDistance <= radius) {
                            used[bestIndex] = true
                            chosen += filtered[bestIndex]
                            realCount++
                        } else {
                            chosen += Component(
                                left = (tx - medW / 2f).toInt(),
                                top = (ty - medH / 2f).toInt(),
                                width = medW.toInt().coerceAtLeast(1),
                                height = medH.toInt().coerceAtLeast(1),
                            )
                        }
                    }
                }
                // Require substantial occupancy so an unrelated decorative grid does
                // not win merely because it has a regular-looking lattice.
                if (realCount >= (n * n * .78f).toInt()) {
                    return GridSelection(chosen, n, xs, ys)
                } else {
                    valid = false
                }
                if (!valid) {
                    // fall through to the normal complete-grid result
                }
            }
        }

        if (xCenters.size == yCenters.size + 1 && yCenters.size >= 4) {
            val n = xCenters.size
            val xs = xCenters
            val step = median(diffs(yCenters)).toFloat()
            val candidates = listOf(
                yCenters.first() - step,
                yCenters.last() + step,
            )
            for (missingY in candidates) {
                val ys = if (missingY < yCenters.first()) listOf(missingY) + yCenters else yCenters + missingY
                val components = mutableListOf<Component>()
                var valid = true
                for (r in ys.indices) {
                    for (c in xs.indices) {
                        val targetX = xs[c]
                        val targetY = ys[r]
                        var bestIndex = -1
                        var bestDistance = Float.POSITIVE_INFINITY
                        for (i in filtered.indices) {
                            val dx = centers[i].first - targetX
                            val dy = centers[i].second - targetY
                            val distance = sqrt(dx * dx + dy * dy)
                            if (distance < bestDistance) {
                                bestDistance = distance
                                bestIndex = i
                            }
                        }
                        val isSynthetic = abs(targetY - yCenters.first()) > step * .45f &&
                            abs(targetY - yCenters.last()) > step * .45f
                        if (bestDistance <= .38f * maxOf(medW, medH) && !isSynthetic) {
                            components += filtered[bestIndex]
                        } else if (isSynthetic) {
                            components += Component(
                                left = (targetX - medW / 2f).toInt(),
                                top = (targetY - medH / 2f).toInt(),
                                width = medW.toInt().coerceAtLeast(1),
                                height = medH.toInt().coerceAtLeast(1),
                            )
                        } else {
                            valid = false
                            break
                        }
                    }
                    if (!valid) break
                }
                if (valid) {
                    return GridSelection(components, n, xs, ys)
                }
            }
        }

        if (yCenters.size == xCenters.size + 1 && xCenters.size >= 4) {
            val n = yCenters.size
            val ys = yCenters
            val step = median(diffs(xCenters)).toFloat()
            val candidates = listOf(
                xCenters.first() - step,
                xCenters.last() + step,
            )
            for (missingX in candidates) {
                val xs = if (missingX < xCenters.first()) listOf(missingX) + xCenters else xCenters + missingX
                val components = mutableListOf<Component>()
                var valid = true
                for (r in ys.indices) {
                    for (c in xs.indices) {
                        val targetX = xs[c]
                        val targetY = ys[r]
                        var bestIndex = -1
                        var bestDistance = Float.POSITIVE_INFINITY
                        for (i in filtered.indices) {
                            val dx = centers[i].first - targetX
                            val dy = centers[i].second - targetY
                            val distance = sqrt(dx * dx + dy * dy)
                            if (distance < bestDistance) {
                                bestDistance = distance
                                bestIndex = i
                            }
                        }
                        val isSynthetic = abs(targetX - xCenters.first()) > step * .45f &&
                            abs(targetX - xCenters.last()) > step * .45f
                        if (bestDistance <= .38f * maxOf(medW, medH) && !isSynthetic) {
                            components += filtered[bestIndex]
                        } else if (isSynthetic) {
                            components += Component(
                                left = (targetX - medW / 2f).toInt(),
                                top = (targetY - medH / 2f).toInt(),
                                width = medW.toInt().coerceAtLeast(1),
                                height = medH.toInt().coerceAtLeast(1),
                            )
                        } else {
                            valid = false
                            break
                        }
                    }
                    if (!valid) break
                }
                if (valid) return GridSelection(components, n, xs, ys)
            }
        }

        require(bestIndices != null && bestN >= 4) {
            "Could not infer a regular square board (x groups=${xCenters.size}, y groups=${yCenters.size})"
        }
        return GridSelection(bestIndices!!.map { filtered[it] }, bestN, bestX, bestY)
    }

    private fun findColoredComponents(bitmap: Bitmap): List<Component> {
        val w = bitmap.width
        val h = bitmap.height
        val step = 2
        val sw = (w + step - 1) / step
        val sh = (h + step - 1) / step
        val mask = BooleanArray(sw * sh)
        val visited = BooleanArray(sw * sh)
        for (y in 0 until sh) for (x in 0 until sw) {
            val color = bitmap.getPixel(minOf(w - 1, x * step), minOf(h - 1, y * step))
            val hsv = FloatArray(3)
            Color.colorToHSV(color, hsv)
            mask[y * sw + x] = hsv[1] > .30f && hsv[2] > .45f
        }

        val out = mutableListOf<Component>()
        val queue = IntArray(sw * sh)
        for (sy in 0 until sh) for (sx in 0 until sw) {
            val start = sy * sw + sx
            if (!mask[start] || visited[start]) continue
            var head = 0
            var tail = 0
            queue[tail++] = start
            visited[start] = true
            var minX = sx
            var maxX = sx
            var minY = sy
            var maxY = sy
            var count = 0
            while (head < tail) {
                val id = queue[head++]
                val x = id % sw
                val y = id / sw
                count++
                minX = minOf(minX, x); maxX = maxOf(maxX, x)
                minY = minOf(minY, y); maxY = maxOf(maxY, y)
                val dirs = intArrayOf(1, 0, -1, 0, 0, 1, 0, -1)
                for (d in 0 until 8 step 2) {
                    val nx = x + dirs[d]
                    val ny = y + dirs[d + 1]
                    if (nx !in 0 until sw || ny !in 0 until sh) continue
                    val nid = ny * sw + nx
                    if (mask[nid] && !visited[nid]) {
                        visited[nid] = true
                        queue[tail++] = nid
                    }
                }
            }
            val cw = (maxX - minX + 1) * step
            val ch = (maxY - minY + 1) * step
            if (cw in 24..400 && ch in 24..400 && count > 80) {
                out += Component(minX * step, minY * step, cw, ch)
            }
        }
        return out
    }

    private fun sampleColor(bitmap: Bitmap, c: Component): IntArray {
        val points = listOf(
            .16f to .22f, .28f to .14f, .50f to .14f, .72f to .14f, .84f to .22f,
            .14f to .50f, .86f to .50f,
            .14f to .72f, .28f to .86f, .50f to .86f, .72f to .86f, .86f to .72f,
            .22f to .84f, .22f to .28f, .78f to .22f, .78f to .78f,
        )
        val colors = points.map { (px, py) ->
            bitmap.getPixel(
                (c.left + c.width * px).toInt().coerceIn(0, bitmap.width - 1),
                (c.top + c.height * py).toInt().coerceIn(0, bitmap.height - 1),
            )
        }
        val saturated = colors.filter { color ->
            val hsv = FloatArray(3)
            Color.colorToHSV(color, hsv)
            hsv[1] > .20f && hsv[2] > .35f && hsv[2] < .99f
        }
        val usable = if (saturated.size >= 6) saturated else colors
        return intArrayOf(
            channelMedian(usable.map(Color::red)),
            channelMedian(usable.map(Color::green)),
            channelMedian(usable.map(Color::blue)),
        )
    }

    private fun clusterPalette(samples: Array<IntArray>, k: Int): Array<IntArray> {
        val centers = mutableListOf<IntArray>()
        // Farthest-point seeding avoids duplicate/empty palette entries when some
        // colors are much more common than others.
        centers += samples.maxByOrNull { saturationScore(it) }?.copyOf() ?: samples[0].copyOf()
        while (centers.size < k) {
            val next = samples.maxByOrNull { sample ->
                centers.minOf { distance(sample, it) }
            } ?: break
            if (centers.none { distance(it, next) < 8f }) centers += next.copyOf() else break
        }
        while (centers.size < k) {
            val candidate = samples[centers.size % samples.size]
            centers += candidate.copyOf()
        }

        repeat(12) {
            val groups = Array(k) { mutableListOf<IntArray>() }
            samples.forEach { s -> groups[nearestPalette(s, centers.toList())] += s }
            for (i in 0 until k) {
                if (groups[i].isNotEmpty()) {
                    centers[i] = intArrayOf(
                        groups[i].map { it[0] }.average().toInt(),
                        groups[i].map { it[1] }.average().toInt(),
                        groups[i].map { it[2] }.average().toInt(),
                    )
                } else {
                    val replacement = samples.maxByOrNull { sample ->
                        centers.minOf { distance(sample, it) }
                    }
                    if (replacement != null) centers[i] = replacement.copyOf()
                }
            }
        }
        return centers.toTypedArray()
    }

    private fun assignPaletteLabels(samples: Array<IntArray>, palette: List<IntArray>): IntArray {
        val labels = IntArray(samples.size) { nearestPalette(samples[it], palette) }
        val counts = IntArray(palette.size)
        labels.forEach { counts[it]++ }

        // K-means can converge with two very similar palette entries receiving no
        // nearest samples. Move the least-expensive sample from a populated cluster
        // to each missing cluster so Puzzle's region-ID invariant is always true.
        for (missing in palette.indices) {
            if (counts[missing] > 0) continue
            var bestIndex = -1
            var bestPenalty = Float.POSITIVE_INFINITY
            for (i in samples.indices) {
                val current = labels[i]
                if (counts[current] <= 1) continue
                val penalty = distance(samples[i], palette[missing]) - distance(samples[i], palette[current])
                if (penalty < bestPenalty) {
                    bestPenalty = penalty
                    bestIndex = i
                }
            }
            if (bestIndex >= 0) {
                val old = labels[bestIndex]
                counts[old]--
                labels[bestIndex] = missing
                counts[missing]++
            }
        }
        return labels
    }

    private fun saturationScore(rgb: IntArray): Float {
        val hsv = FloatArray(3)
        Color.RGBToHSV(rgb[0], rgb[1], rgb[2], hsv)
        return hsv[1]
    }

    private fun nearestPalette(sample: IntArray, palette: List<IntArray>): Int =
        palette.indices.minByOrNull { distance(sample, palette[it]) }!!

    private fun paletteConfidence(sample: IntArray, palette: List<IntArray>): Float {
        val distances = palette.map { distance(sample, it) }.sorted()
        if (distances.size < 2) return 0.5f
        return clamp01((distances[1] - distances[0]) / distances[1].coerceAtLeast(1f))
    }

    private fun distance(a: IntArray, b: IntArray): Float =
        sqrt((0..2).sumOf { (a[it] - b[it]).toDouble().pow(2.0) }).toFloat()

    private fun catScore(bitmap: Bitmap, c: Component): Float {
        var dark = 0
        var total = 0
        val x0 = c.left + (c.width * .15f).toInt()
        val x1 = c.left + (c.width * .85f).toInt()
        val y0 = c.top + (c.height * .15f).toInt()
        val y1 = c.top + (c.height * .85f).toInt()
        val step = maxOf(1, c.width / 60)
        for (y in y0 until y1 step step) for (x in x0 until x1 step step) {
            val p = bitmap.getPixel(x.coerceIn(0, bitmap.width - 1), y.coerceIn(0, bitmap.height - 1))
            val gray = Color.red(p) * .299 + Color.green(p) * .587 + Color.blue(p) * .114
            if (gray < 75) dark++
            total++
        }
        return dark / total.coerceAtLeast(1).toFloat()
    }

    private fun xScore(bitmap: Bitmap, c: Component): Float {
        var hits = 0
        var total = 0
        val cx = c.left + c.width / 2f
        val cy = c.top + c.height / 2f
        val band = c.width * .10f
        val samples = 24
        for (i in -samples..samples) {
            val t = i / samples.toFloat()
            for (diag in -1..1) {
                val xA = (cx + t * c.width * .30f).toInt()
                val yA = (cy + t * c.height * .30f + diag * band * .12f).toInt()
                val xB = xA
                val yB = (cy - t * c.height * .30f + diag * band * .12f).toInt()
                for ((x, y) in arrayOf(xA to yA, xB to yB)) {
                    val p = bitmap.getPixel(x.coerceIn(0, bitmap.width - 1), y.coerceIn(0, bitmap.height - 1))
                    val hsv = FloatArray(3)
                    Color.colorToHSV(p, hsv)
                    if (hsv[1] < .18f && hsv[2] > .88f) hits++
                    total++
                }
            }
        }
        return hits / total.coerceAtLeast(1).toFloat()
    }

    private fun clusterCenters(values: List<Float>, tolerance: Float): List<Float> {
        val sorted = values.sorted()
        val groups = mutableListOf<MutableList<Float>>()
        for (v in sorted) {
            if (groups.isEmpty() || abs(v - groups.last().average().toFloat()) > tolerance) groups += mutableListOf(v)
            else groups.last() += v
        }
        return groups.map { it.average().toFloat() }
    }

    private fun diffs(values: List<Float>): List<Double> =
        values.zipWithNext { a, b -> (b - a).toDouble() }

    private fun median(values: List<Double>): Double {
        val s = values.sorted()
        return when {
            s.isEmpty() -> 0.0
            s.size % 2 == 1 -> s[s.size / 2]
            else -> (s[s.size / 2 - 1] + s[s.size / 2]) / 2.0
        }
    }

    private fun stddev(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val mean = values.average()
        return sqrt(values.map { (it - mean).pow(2.0) }.average())
    }

    private fun channelMedian(values: List<Int>): Int {
        val s = values.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }

    private fun clamp01(value: Float): Float = value.coerceIn(0f, 1f)
}
