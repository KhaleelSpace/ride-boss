package com.example.service

import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import android.text.Spanned
import android.text.style.StyleSpan
import android.view.accessibility.AccessibilityNodeInfo
import com.example.model.AreaCollectorTextRules
import java.util.ArrayDeque

/**
 * Read-only, fail-closed extraction of Rapido locality titles.
 * A saved title must itself carry bold/heading semantics and be contained by an
 * explicit Pickup or Drop label. No address parsing or sequential text fallback is used.
 */
class RapidoAreaTitleProbe {
    data class Result(
        val pickupTitle: String? = null,
        val dropTitle: String? = null,
        val status: String,
        val textNodeCount: Int = 0,
        val boldNodeCount: Int = 0,
        val headingNodeCount: Int = 0,
        val localityShapedStyledNodeCount: Int = 0,
        val distinctStyledTitleBranches: Int = 0,
        val styledPairCommonAncestorDepth: Int = -1,
        val verticallySeparatedStyledPair: Boolean = false,
        val explicitRoleLabelCount: Int = 0
    )

    private enum class Role { PICKUP, DROP }

    private data class PendingNode(
        val node: AccessibilityNodeInfo,
        val parentIndex: Int,
        val depth: Int,
        val owned: Boolean
    )

    private data class NodeSnapshot(
        val parentIndex: Int,
        val text: String?,
        val isVisible: Boolean,
        val isBold: Boolean,
        val isHeading: Boolean,
        val roleLabel: Role?,
        val depth: Int,
        val boundsTop: Int,
        val boundsBottom: Int,
        val hasBounds: Boolean
    )

    fun inspectVerifiedCard(cardRoot: AccessibilityNodeInfo): Result {
        val cardPackage = cardRoot.packageName?.toString().orEmpty()
        if (!cardPackage.equals(RAPIDO_PACKAGE, ignoreCase = true)) {
            return Result(status = "PACKAGE_MISMATCH")
        }

        val stack = ArrayDeque<PendingNode>()
        stack.add(PendingNode(cardRoot, -1, 0, owned = false))
        val nodes = ArrayList<NodeSnapshot>()
        var visited = 0
        var textCount = 0
        var boldCount = 0
        var headingCount = 0
        var treeLimitReached = false

        try {
            while (stack.isNotEmpty()) {
                if (visited >= MAX_NODES) {
                    treeLimitReached = true
                    break
                }
                val pending = stack.removeLast()
                val node = pending.node
                visited++
                try {
                    if (pending.depth > MAX_DEPTH) {
                        treeLimitReached = true
                        break
                    }
                    val nodePackage = node.packageName?.toString().orEmpty()
                    if (nodePackage.isNotEmpty() && !nodePackage.equals(RAPIDO_PACKAGE, ignoreCase = true)) {
                        continue
                    }

                    val text = runCatching { node.text }.getOrNull()
                    val description = runCatching { node.contentDescription }.getOrNull()
                    val bold = text?.let(::hasBoldStyle) == true
                    val heading = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                        runCatching { node.isHeading }.getOrDefault(false)
                    val visible = runCatching { node.isVisibleToUser }.getOrDefault(false)
                    val bounds = Rect()
                    val hasBounds = runCatching {
                        node.getBoundsInScreen(bounds)
                        !bounds.isEmpty && bounds.height() > 0
                    }.getOrDefault(false)
                    if (!text.isNullOrBlank()) textCount++
                    if (bold) boldCount++
                    if (heading) headingCount++

                    val index = nodes.size
                    nodes.add(
                        NodeSnapshot(
                            parentIndex = pending.parentIndex,
                            text = text?.toString(),
                            isVisible = visible,
                            isBold = bold,
                            isHeading = heading,
                            roleLabel = parseRole(text?.toString()) ?: parseRole(description?.toString()),
                            depth = pending.depth,
                            boundsTop = bounds.top,
                            boundsBottom = bounds.bottom,
                            hasBounds = hasBounds
                        )
                    )

                    val childCount = runCatching { node.childCount }.getOrDefault(0)
                    if (childCount > MAX_CHILDREN_PER_NODE) {
                        treeLimitReached = true
                        break
                    }
                    for (childIndex in 0 until childCount) {
                        val child = runCatching { node.getChild(childIndex) }.getOrNull() ?: continue
                        stack.add(PendingNode(child, index, pending.depth + 1, owned = true))
                    }
                } finally {
                    if (pending.owned) runCatching { node.recycle() }
                }
            }
        } finally {
            // Release child handles which were queued but not visited after a hard limit.
            while (stack.isNotEmpty()) {
                val pending = stack.removeLast()
                if (pending.owned) runCatching { pending.node.recycle() }
            }
        }

        if (treeLimitReached) {
            return Result(
                status = "TREE_LIMIT_REACHED",
                textNodeCount = textCount,
                boldNodeCount = boldCount,
                headingNodeCount = headingCount
            )
        }

        // Count title-shaped styled nodes without retaining or persisting their text.
        // The separate structure analysis is diagnostic only: it never assigns Pickup/Drop.
        val styledTitleCandidates = nodes.mapIndexedNotNull { index, snapshot ->
            val text = snapshot.text
            if ((!snapshot.isBold && !snapshot.isHeading) || !snapshot.isVisible || text == null) {
                null
            } else if (AreaCollectorTextRules.normalizeTitle(text) == null) {
                null
            } else {
                RapidoTitleStructureRules.Candidate(
                    nodeIndex = index,
                    top = snapshot.boundsTop,
                    bottom = snapshot.boundsBottom,
                    hasBounds = snapshot.hasBounds
                )
            }
        }
        val structure = RapidoTitleStructureRules.analyze(
            parentIndices = nodes.map { it.parentIndex },
            nodeDepths = nodes.map { it.depth },
            candidates = styledTitleCandidates
        )
        val explicitRoleLabelCount = nodes.count { it.isVisible && it.roleLabel != null }

        // Find explicit role labels once, then propagate each role to its ancestors.
        // Candidate-to-role matching is therefore O(nodes × depth), without rescanning subtrees.
        val roleSets = Array(nodes.size) { linkedSetOf<Role>() }
        nodes.forEachIndexed { index, snapshot ->
            if (!snapshot.isVisible) return@forEachIndexed
            val role = snapshot.roleLabel ?: return@forEachIndexed
            var ancestorIndex = index
            while (ancestorIndex >= 0) {
                roleSets[ancestorIndex].add(role)
                ancestorIndex = nodes[ancestorIndex].parentIndex
            }
        }

        val pickup = linkedSetOf<String>()
        val drop = linkedSetOf<String>()
        var ambiguousRoleCount = 0
        var titleSignalCount = 0

        nodes.forEach { snapshot ->
            if ((!snapshot.isBold && !snapshot.isHeading) || !snapshot.isVisible || snapshot.text == null) return@forEach
            titleSignalCount++
            val title = AreaCollectorTextRules.normalizeTitle(snapshot.text) ?: return@forEach

            var ancestorIndex = snapshot.parentIndex
            var resolvedRole: Role? = null
            var roleWasAmbiguous = false
            while (ancestorIndex >= 0) {
                val roles = roleSets[ancestorIndex]
                if (roles.isNotEmpty()) {
                    resolvedRole = roles.singleOrNull()
                    roleWasAmbiguous = resolvedRole == null
                    break
                }
                ancestorIndex = nodes[ancestorIndex].parentIndex
            }

            when (resolvedRole) {
                Role.PICKUP -> pickup.add(title)
                Role.DROP -> drop.add(title)
                null -> if (roleWasAmbiguous) ambiguousRoleCount++
            }
        }

        val pickupList = pickup.toList()
        val dropList = drop.toList()
        val pickupUnique = pickupList.singleOrNull()
        val dropUnique = dropList.singleOrNull()
        val status = when {
            pickupUnique != null && dropUnique != null -> "PASS_STYLED_TITLES_AND_ROLE_LABELS"
            pickupList.size > 1 || dropList.size > 1 || ambiguousRoleCount > 0 -> "AMBIGUOUS_LOCALITY_TITLE_OR_ROLE"
            pickupUnique != null || dropUnique != null -> "PARTIAL_EXPLICIT_ROLE_MATCH"
            structure.isSeparatedPair -> "STRUCTURAL_PAIR_ROLE_UNVERIFIED"
            titleSignalCount == 0 -> "NO_BOLD_OR_HEADING_TEXT"
            else -> "NO_EXPLICIT_PICKUP_DROP_LABEL_MATCH"
        }
        return Result(
            pickupTitle = pickupUnique,
            dropTitle = dropUnique,
            status = status,
            textNodeCount = textCount,
            boldNodeCount = boldCount,
            headingNodeCount = headingCount,
            localityShapedStyledNodeCount = styledTitleCandidates.size,
            distinctStyledTitleBranches = structure.distinctBranchCount,
            styledPairCommonAncestorDepth = structure.commonAncestorDepth,
            verticallySeparatedStyledPair = structure.isSeparatedPair,
            explicitRoleLabelCount = explicitRoleLabelCount
        )
    }

    private fun hasBoldStyle(text: CharSequence): Boolean {
        if (text !is Spanned || text.isEmpty()) return false
        return runCatching {
            text.getSpans(0, text.length, StyleSpan::class.java).any { span ->
                span.style and Typeface.BOLD != 0
            }
        }.getOrDefault(false)
    }

    private fun parseRole(raw: String?): Role? = when (raw?.trim()?.lowercase()) {
        "pickup", "pick up", "pickup location", "pick up location", "from" -> Role.PICKUP
        "drop", "drop off", "drop-off", "drop location", "destination", "to" -> Role.DROP
        else -> null
    }

    companion object {
        private const val RAPIDO_PACKAGE = "com.rapido.rider"
        private const val MAX_NODES = 1200
        private const val MAX_DEPTH = 18
        private const val MAX_CHILDREN_PER_NODE = 120
    }
}
