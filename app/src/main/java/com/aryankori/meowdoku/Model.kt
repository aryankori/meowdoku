package com.aryankori.meowdoku

data class Coord(val row: Int, val col: Int)

data class Puzzle(
    val regions: Array<IntArray>,
    val cats: Set<Coord> = emptySet(),
    val blocked: Set<Coord> = emptySet(),
) {
    val size: Int = regions.size

    init {
        require(size > 0) { "Board must not be empty" }
        require(regions.all { it.size == size }) { "regions must be N×N" }
        require(regions.flatMap { it.asIterable() }.toSet() == (0 until size).toSet()) {
            "regions must contain exactly IDs 0..N-1"
        }
        val all = cats + blocked
        all.forEach { require(it.row in 0 until size && it.col in 0 until size) }
        require(cats.intersect(blocked).isEmpty())
        for (cat in cats) {
            for (other in cats) {
                if (cat == other) continue
                require(cat.row != other.row) { "Starting cats share a row" }
                require(cat.col != other.col) { "Starting cats share a column" }
                require(maxOf(kotlin.math.abs(cat.row - other.row), kotlin.math.abs(cat.col - other.col)) > 1) {
                    "Starting cats touch"
                }
            }
        }
        require(cats.map { regionAt(it) }.toSet().size == cats.size) {
            "Starting cats share a region"
        }
    }

    fun regionAt(c: Coord): Int = regions[c.row][c.col]

    fun neighbors(c: Coord): Sequence<Coord> = sequence {
        for (dr in -1..1) for (dc in -1..1) {
            if (dr == 0 && dc == 0) continue
            val r = c.row + dr
            val col = c.col + dc
            if (r in 0 until size && col in 0 until size) yield(Coord(r, col))
        }
    }
}

data class SolveResult(
    val solution: Set<Coord>,
    val unique: Boolean,
    val nodes: Int,
)
