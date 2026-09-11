package com.example.model

enum class AreaAction(val displayName: String) {
    REJECT("Reject"),
    SKIP("Skip"),
    IGNORE("Ignore")
}

data class GoToAreaItem(
    val id: String,
    val name: String,
    val groupId: String
)

data class GoToGroup(
    val id: String,
    val name: String,
    val isEnabled: Boolean = true,
    val areas: List<String> = emptyList(),
    val minPickupDistanceKm: Float = 0f,
    val maxPickupDistanceKm: Float? = null,
    val minDropDistanceKm: Float = 0f,
    val maxDropDistanceKm: Float? = null,
    val minFareRupees: Float? = null,
    val maxFareRupees: Float? = null,
    val overrideMaxPickupDistance: Boolean = false,
    val overrideMaxDropDistance: Boolean = false,
    val overrideMinFare: Boolean = false,
    val overrideMaxFare: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

data class NoGoGroup(
    val id: String,
    val name: String,
    val isEnabled: Boolean = true,
    val areas: List<String> = if (name.isNotBlank()) listOf(name) else emptyList(),
    val preferredAction: AreaAction = AreaAction.REJECT,
    val createdAt: Long = System.currentTimeMillis()
)

typealias NoGoArea = NoGoGroup

fun normalizeAreaName(name: String): String {
    return name.trim().lowercase().replace("\\s+".toRegex(), " ")
}

fun normalizeAreaNameCrossCategory(name: String): String {
    return name.trim().lowercase().replace("\\s+".toRegex(), "")
}

enum class DuplicateConflictLocation(val userMessage: String) {
    GO_TO("This area already exists in GO TO"),
    NO_GO("This area already exists in NO GO")
}

fun checkDuplicateSubAreaConflict(
    candidate: String,
    currentList: List<String>,
    allGoToGroups: List<GoToGroup> = emptyList(),
    allNoGoGroups: List<NoGoGroup> = emptyList(),
    excludeOriginalName: String? = null,
    isCandidateGoTo: Boolean? = null
): DuplicateConflictLocation? {
    val candidateIsGoTo = isCandidateGoTo ?: (allNoGoGroups.isEmpty() || allGoToGroups.isNotEmpty())
    val normCandidateSame = normalizeAreaName(candidate)
    val normCandidateCross = normalizeAreaNameCrossCategory(candidate)
    if (normCandidateCross.isEmpty()) return null

    val normExcludeSame = excludeOriginalName?.let { normalizeAreaName(it) }
    val normExcludeCross = excludeOriginalName?.let { normalizeAreaNameCrossCategory(it) }

    // 1. Check in current local list (same category as candidate)
    for (area in currentList) {
        val norm = normalizeAreaName(area)
        if (norm == normCandidateSame && norm != normExcludeSame) {
            return if (candidateIsGoTo) DuplicateConflictLocation.GO_TO else DuplicateConflictLocation.NO_GO
        }
    }

    // 2. Check across all GO TO groups
    for (group in allGoToGroups) {
        for (area in group.areas) {
            if (candidateIsGoTo) {
                // Same category check (GO TO candidate vs GO TO group): preserve genuine single spaces
                val norm = normalizeAreaName(area)
                if (norm == normCandidateSame && norm != normExcludeSame) {
                    return DuplicateConflictLocation.GO_TO
                }
            } else {
                // Cross category check (NO GO candidate vs GO TO group): ignore all whitespace
                val normCross = normalizeAreaNameCrossCategory(area)
                if (normCross == normCandidateCross && normCross != normExcludeCross) {
                    return DuplicateConflictLocation.GO_TO
                }
            }
        }
    }

    // 3. Check across all NO GO groups
    for (group in allNoGoGroups) {
        for (area in group.areas) {
            if (!candidateIsGoTo) {
                // Same category check (NO GO candidate vs NO GO group): preserve genuine single spaces
                val norm = normalizeAreaName(area)
                if (norm == normCandidateSame && norm != normExcludeSame) {
                    return DuplicateConflictLocation.NO_GO
                }
            } else {
                // Cross category check (GO TO candidate vs NO GO group): ignore all whitespace
                val normCross = normalizeAreaNameCrossCategory(area)
                if (normCross == normCandidateCross && normCross != normExcludeCross) {
                    return DuplicateConflictLocation.NO_GO
                }
            }
        }
    }

    return null
}

fun isDuplicateSubArea(
    candidate: String,
    currentList: List<String>,
    allGoToGroups: List<GoToGroup> = emptyList(),
    allNoGoGroups: List<NoGoGroup> = emptyList(),
    excludeOriginalName: String? = null,
    isCandidateGoTo: Boolean? = null
): Boolean {
    return checkDuplicateSubAreaConflict(
        candidate = candidate,
        currentList = currentList,
        allGoToGroups = allGoToGroups,
        allNoGoGroups = allNoGoGroups,
        excludeOriginalName = excludeOriginalName,
        isCandidateGoTo = isCandidateGoTo
    ) != null
}

fun reorderSubArea(list: List<String>, fromIndex: Int, toIndex: Int): List<String> {
    if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) {
        return list
    }
    val mutable = list.toMutableList()
    val item = mutable.removeAt(fromIndex)
    mutable.add(toIndex, item)
    return mutable
}
