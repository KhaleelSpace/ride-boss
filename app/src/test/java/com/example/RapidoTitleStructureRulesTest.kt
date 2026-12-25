package com.example

import com.example.service.RapidoTitleStructureRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RapidoTitleStructureRulesTest {
    @Test
    fun `two styled candidates in separate branches and non-overlapping vertical bands are a structural pair`() {
        // Card root -> two independent stop branches -> styled titles.
        val parents = listOf(-1, 0, 0, 1, 2)
        val depths = listOf(0, 1, 1, 2, 2)
        val analysis = RapidoTitleStructureRules.analyze(
            parentIndices = parents,
            nodeDepths = depths,
            candidates = listOf(
                RapidoTitleStructureRules.Candidate(3, top = 100, bottom = 132, hasBounds = true),
                RapidoTitleStructureRules.Candidate(4, top = 240, bottom = 272, hasBounds = true)
            )
        )

        assertEquals(2, analysis.distinctBranchCount)
        assertEquals(0, analysis.commonAncestorDepth)
        assertTrue(analysis.isSeparatedPair)
    }

    @Test
    fun `overlapping candidate bounds are not a structural pair`() {
        val parents = listOf(-1, 0, 0, 1, 2)
        val depths = listOf(0, 1, 1, 2, 2)
        val analysis = RapidoTitleStructureRules.analyze(
            parents,
            depths,
            listOf(
                RapidoTitleStructureRules.Candidate(3, 100, 150, true),
                RapidoTitleStructureRules.Candidate(4, 140, 190, true)
            )
        )

        assertEquals(2, analysis.distinctBranchCount)
        assertFalse(analysis.isSeparatedPair)
    }

    @Test
    fun `candidate ancestor and descendant are not separate route branches`() {
        val parents = listOf(-1, 0, 1)
        val depths = listOf(0, 1, 2)
        val analysis = RapidoTitleStructureRules.analyze(
            parents,
            depths,
            listOf(
                RapidoTitleStructureRules.Candidate(1, 100, 130, true),
                RapidoTitleStructureRules.Candidate(2, 240, 270, true)
            )
        )

        assertEquals(1, analysis.distinctBranchCount)
        assertFalse(analysis.isSeparatedPair)
    }

    @Test
    fun `pair analysis fails closed unless there are exactly two candidates`() {
        val parents = listOf(-1, 0, 0, 1, 2, 2)
        val depths = listOf(0, 1, 1, 2, 2, 2)
        val candidates = listOf(
            RapidoTitleStructureRules.Candidate(3, 100, 130, true),
            RapidoTitleStructureRules.Candidate(4, 240, 270, true),
            RapidoTitleStructureRules.Candidate(5, 340, 370, true)
        )

        val analysis = RapidoTitleStructureRules.analyze(parents, depths, candidates)

        assertEquals(0, analysis.distinctBranchCount)
        assertFalse(analysis.isSeparatedPair)
    }

    @Test
    fun `missing accessibility bounds fail closed`() {
        val parents = listOf(-1, 0, 0, 1, 2)
        val depths = listOf(0, 1, 1, 2, 2)
        val analysis = RapidoTitleStructureRules.analyze(
            parents,
            depths,
            listOf(
                RapidoTitleStructureRules.Candidate(3, 100, 130, true),
                RapidoTitleStructureRules.Candidate(4, 240, 270, false)
            )
        )

        assertFalse(analysis.isSeparatedPair)
    }
}
