package com.aryankori.meowdoku

import org.junit.Assert.assertEquals
import org.junit.Test

class RegionRepairTest {
    @Test
    fun puzzleAcceptsAllRegionIdsWhenEveryIdIsPresent() {
        val regions = arrayOf(
            intArrayOf(0, 0, 1, 1),
            intArrayOf(0, 2, 2, 1),
            intArrayOf(2, 2, 3, 1),
            intArrayOf(2, 3, 3, 3),
        )
        val puzzle = Puzzle(regions)
        assertEquals(4, puzzle.size)
        assertEquals(3, puzzle.regionAt(Coord(3, 3)))
    }
}
