package com.aryankori.meowdoku

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SolverTest {
    @Test
    fun solvesSmallBoard() {
        val puzzle = Puzzle(
            regions = arrayOf(
                intArrayOf(0, 0, 1, 1),
                intArrayOf(0, 2, 2, 1),
                intArrayOf(2, 2, 3, 1),
                intArrayOf(2, 3, 3, 3),
            ),
            cats = setOf(Coord(0, 1)),
        )
        val result = Solver(puzzle).solve()
        assertEquals(
            setOf(Coord(0, 1), Coord(1, 3), Coord(2, 0), Coord(3, 2)),
            result.solution,
        )
        assertTrue(result.unique)
    }

    @Test
    fun respectsBlockedCells() {
        val puzzle = Puzzle(
            regions = arrayOf(
                intArrayOf(0, 0, 1, 1),
                intArrayOf(0, 2, 2, 1),
                intArrayOf(2, 2, 3, 1),
                intArrayOf(2, 3, 3, 3),
            ),
            cats = setOf(Coord(0, 1)),
            blocked = setOf(Coord(1, 3)),
        )
        val result = Solver(puzzle).solve()
        assertEquals(
            setOf(Coord(0, 1), Coord(1, 2), Coord(2, 0), Coord(3, 3)),
            result.solution,
        )
        assertTrue(result.solution.none { it in puzzle.blocked })
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsTouchingStartingCats() {
        Puzzle(
            regions = arrayOf(
                intArrayOf(0, 0),
                intArrayOf(1, 1),
            ),
            cats = setOf(Coord(0, 0), Coord(1, 1)),
        )
    }
}
