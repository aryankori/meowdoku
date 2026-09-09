package com.aryankori.meowdoku

class Solver(private val puzzle: Puzzle) {
    private val n = puzzle.size
    private var nodes = 0
    private val solutions = mutableListOf<Set<Coord>>()

    fun solve(): SolveResult {
        val rows = puzzle.cats.map { it.row }.toMutableSet()
        val cols = puzzle.cats.map { it.col }.toMutableSet()
        val regions = puzzle.cats.map { puzzle.regionAt(it) }.toMutableSet()
        search(rows, cols, regions, puzzle.cats.toMutableSet())
        if (solutions.isEmpty()) error("Puzzle has no valid solution")
        return SolveResult(solutions.first(), solutions.size == 1, nodes)
    }

    private fun search(
        usedRows: MutableSet<Int>,
        usedCols: MutableSet<Int>,
        usedRegions: MutableSet<Int>,
        placements: MutableSet<Coord>,
    ) {
        nodes++
        if (solutions.size >= 2) return
        if (usedRows.size == n) {
            solutions += placements.toSet()
            return
        }

        val candidates = candidates(usedRows, usedCols, usedRegions, placements)
        if (candidates.isEmpty()) return

        // MRV over unfinished rows, columns and regions gives exact backtracking.
        val units = buildList {
            for (r in 0 until n) if (r !in usedRows) {
                val options = candidates.filter { it.row == r }
                if (options.isEmpty()) return
                add(options)
            }
            for (c in 0 until n) if (c !in usedCols) {
                val options = candidates.filter { it.col == c }
                if (options.isEmpty()) return
                add(options)
            }
            for (g in 0 until n) if (g !in usedRegions) {
                val options = candidates.filter { puzzle.regionAt(it) == g }
                if (options.isEmpty()) return
                add(options)
            }
        }
        val options = units.minByOrNull { it.size } ?: return
        for (cell in options) {
            if (solutions.size >= 2) return
            val nextRows = usedRows.toMutableSet().apply { add(cell.row) }
            val nextCols = usedCols.toMutableSet().apply { add(cell.col) }
            val nextRegions = usedRegions.toMutableSet().apply { add(puzzle.regionAt(cell)) }
            val nextPlacements = placements.toMutableSet().apply { add(cell) }
            search(nextRows, nextCols, nextRegions, nextPlacements)
        }
    }

    private fun candidates(
        usedRows: Set<Int>,
        usedCols: Set<Int>,
        usedRegions: Set<Int>,
        placements: Set<Coord>,
    ): List<Coord> {
        return buildList {
            for (r in 0 until n) {
                if (r in usedRows) continue
                for (c in 0 until n) {
                    if (c in usedCols) continue
                    val cell = Coord(r, c)
                    if (cell in puzzle.blocked) continue
                    if (puzzle.regionAt(cell) in usedRegions) continue
                    if (puzzle.neighbors(cell).any { it in placements }) continue
                    add(cell)
                }
            }
        }
    }
}
