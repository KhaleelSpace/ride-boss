package com.example.service

/**
 * Privacy-safe diagnostics for two styled text candidates inside one already-verified card.
 *
 * This class deliberately does not decide which candidate is Pickup or Drop. A geometric
 * pair is not semantic proof of locality role, so callers must continue to require explicit
 * Pickup/Drop accessibility labels before recording any locality.
 */
internal object RapidoTitleStructureRules {
    data class Candidate(
        val nodeIndex: Int,
        val top: Int,
        val bottom: Int,
        val hasBounds: Boolean
    )

    data class Analysis(
        val distinctBranchCount: Int = 0,
        val commonAncestorDepth: Int = -1,
        val isSeparatedPair: Boolean = false
    )

    fun analyze(
        parentIndices: List<Int>,
        nodeDepths: List<Int>,
        candidates: List<Candidate>
    ): Analysis {
        if (candidates.size != 2 || parentIndices.size != nodeDepths.size) return Analysis()

        val first = candidates[0]
        val second = candidates[1]
        if (first.nodeIndex !in parentIndices.indices || second.nodeIndex !in parentIndices.indices) {
            return Analysis()
        }

        val firstAncestors = linkedSetOf<Int>()
        var cursor = first.nodeIndex
        var steps = 0
        while (cursor in parentIndices.indices && steps++ <= parentIndices.size) {
            firstAncestors += cursor
            cursor = parentIndices[cursor]
        }

        var commonAncestor = -1
        cursor = second.nodeIndex
        steps = 0
        while (cursor in parentIndices.indices && steps++ <= parentIndices.size) {
            if (cursor in firstAncestors) {
                commonAncestor = cursor
                break
            }
            cursor = parentIndices[cursor]
        }
        if (commonAncestor < 0) return Analysis()

        fun branchBelowCommonAncestor(nodeIndex: Int): Int? {
            var branch = nodeIndex
            var branchSteps = 0
            while (branch in parentIndices.indices &&
                parentIndices[branch] != commonAncestor &&
                branchSteps++ <= parentIndices.size
            ) {
                branch = parentIndices[branch]
            }
            return branch.takeIf {
                it in parentIndices.indices && parentIndices[it] == commonAncestor
            }
        }

        val firstBranch = branchBelowCommonAncestor(first.nodeIndex)
        val secondBranch = branchBelowCommonAncestor(second.nodeIndex)
        val distinctBranches = firstBranch != null && secondBranch != null && firstBranch != secondBranch
        val separatedVertically = first.hasBounds && second.hasBounds &&
            first.bottom > first.top && second.bottom > second.top &&
            (first.bottom <= second.top || second.bottom <= first.top)

        return Analysis(
            distinctBranchCount = if (distinctBranches) 2 else 1,
            commonAncestorDepth = nodeDepths[commonAncestor],
            isSeparatedPair = distinctBranches && separatedVertically
        )
    }
}
