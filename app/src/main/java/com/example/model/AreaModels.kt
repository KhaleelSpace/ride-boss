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

enum class AreaGroupSearchSide {
    GO_TO,
    NO_GO
}

data class AreaGroupSearchMatch(
    val side: AreaGroupSearchSide,
    val groupId: String,
    val groupName: String,
    val isEnabled: Boolean
)

fun findAreaGroupSearchMatches(
    query: String,
    goToGroups: List<GoToGroup>,
    noGoGroups: List<NoGoGroup>
): List<AreaGroupSearchMatch> {
    val normalizedQuery = normalizeAreaNameCrossCategory(query)
    if (normalizedQuery.isEmpty()) return emptyList()

    val goToMatches = goToGroups
        .filter { group ->
            group.areas.any { area ->
                normalizeAreaNameCrossCategory(area).contains(normalizedQuery)
            }
        }
        .map { group ->
            AreaGroupSearchMatch(
                side = AreaGroupSearchSide.GO_TO,
                groupId = group.id,
                groupName = group.name,
                isEnabled = group.isEnabled
            )
        }

    val noGoMatches = noGoGroups
        .filter { group ->
            group.areas.any { area ->
                normalizeAreaNameCrossCategory(area).contains(normalizedQuery)
            }
        }
        .map { group ->
            AreaGroupSearchMatch(
                side = AreaGroupSearchSide.NO_GO,
                groupId = group.id,
                groupName = group.name,
                isEnabled = group.isEnabled
            )
        }

    return goToMatches + noGoMatches
}

fun normalizeAreaName(name: String): String {
    return name.trim().lowercase().replace("\\s+".toRegex(), " ")
}

fun normalizeAreaNameCrossCategory(name: String): String {
    return name.trim().lowercase().replace("\\s+".toRegex(), "")
}

/**
 * Parses one or many pasted Sub-Area names.
 *
 * Supported separators:
 * - comma
 * - semicolon
 * - line break
 * - pipe
 * - bullet / middle dot
 * - a dash surrounded by whitespace: "Area A - Area B"
 *
 * Dashes inside real names/addresses are preserved, for example:
 * "HI-TECH City" and "19-2-422/1".
 */
fun parseBulkSubAreaNames(input: String): List<String> {
    if (input.isBlank()) return emptyList()

    return input
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        .split(Regex("""\s*(?:[,;|•·]|\n)\s*|\s+[-–—]\s+"""))
        .map { it.trim() }
        .filter { it.isNotEmpty() }
}

enum class DuplicateConflictLocation(val userMessage: String) {
    GO_TO("This area already exists in GO TO"),
    NO_GO("This area already exists in NO GO")
}

data class DuplicateSubAreaConflict(
    val location: DuplicateConflictLocation,
    val groupName: String? = null
) {
    val userMessage: String
        get() = if (groupName.isNullOrBlank()) {
            "Already added in this group."
        } else {
            val side = if (location == DuplicateConflictLocation.GO_TO) "GO TO" else "NO GO"
            "Already in $side · $groupName. Turn OFF first."
        }
}

fun findDuplicateSubAreaConflict(
    candidate: String,
    currentList: List<String>,
    allGoToGroups: List<GoToGroup> = emptyList(),
    allNoGoGroups: List<NoGoGroup> = emptyList(),
    excludeOriginalName: String? = null,
    isCandidateGoTo: Boolean? = null,
    oppositeMasterEnabled: Boolean = true
): DuplicateSubAreaConflict? {
    val candidateIsGoTo = isCandidateGoTo ?: (allNoGoGroups.isEmpty() || allGoToGroups.isNotEmpty())
    val normCandidateSame = normalizeAreaName(candidate)
    val normCandidateCross = normalizeAreaNameCrossCategory(candidate)
    if (normCandidateCross.isEmpty()) return null

    val normExcludeSame = excludeOriginalName?.let { normalizeAreaName(it) }
    val normExcludeCross = excludeOriginalName?.let { normalizeAreaNameCrossCategory(it) }

    // 1. The exact same Sub-Area cannot be duplicated inside the current group.
    for (area in currentList) {
        val norm = normalizeAreaName(area)
        if (norm == normCandidateSame && norm != normExcludeSame) {
            val location = if (candidateIsGoTo) DuplicateConflictLocation.GO_TO else DuplicateConflictLocation.NO_GO
            return DuplicateSubAreaConflict(location = location)
        }
    }

    // 2. Same-side reuse in OTHER groups is allowed.

    // 3. Cross-category reuse is blocked only when the opposite MASTER is ON
    // and the conflicting opposite group is individually enabled.
    // This only affects editing; live ride precedence is unchanged.
    if (!oppositeMasterEnabled) return null
    if (candidateIsGoTo) {
        for (group in allNoGoGroups.filter { it.isEnabled }) {
            for (area in group.areas) {
                val normCross = normalizeAreaNameCrossCategory(area)
                if (normCross == normCandidateCross && normCross != normExcludeCross) {
                    return DuplicateSubAreaConflict(
                        location = DuplicateConflictLocation.NO_GO,
                        groupName = group.name.trim().ifBlank { "Unnamed group" }
                    )
                }
            }
        }
    } else {
        for (group in allGoToGroups.filter { it.isEnabled }) {
            for (area in group.areas) {
                val normCross = normalizeAreaNameCrossCategory(area)
                if (normCross == normCandidateCross && normCross != normExcludeCross) {
                    return DuplicateSubAreaConflict(
                        location = DuplicateConflictLocation.GO_TO,
                        groupName = group.name.trim().ifBlank { "Unnamed group" }
                    )
                }
            }
        }
    }

    return null
}

fun checkDuplicateSubAreaConflict(
    candidate: String,
    currentList: List<String>,
    allGoToGroups: List<GoToGroup> = emptyList(),
    allNoGoGroups: List<NoGoGroup> = emptyList(),
    excludeOriginalName: String? = null,
    isCandidateGoTo: Boolean? = null,
    oppositeMasterEnabled: Boolean = true
): DuplicateConflictLocation? {
    return findDuplicateSubAreaConflict(
        candidate = candidate,
        currentList = currentList,
        allGoToGroups = allGoToGroups,
        allNoGoGroups = allNoGoGroups,
        excludeOriginalName = excludeOriginalName,
        isCandidateGoTo = isCandidateGoTo,
        oppositeMasterEnabled = oppositeMasterEnabled
    )?.location
}

fun isDuplicateSubArea(
    candidate: String,
    currentList: List<String>,
    allGoToGroups: List<GoToGroup> = emptyList(),
    allNoGoGroups: List<NoGoGroup> = emptyList(),
    excludeOriginalName: String? = null,
    isCandidateGoTo: Boolean? = null,
    oppositeMasterEnabled: Boolean = true
): Boolean {
    return checkDuplicateSubAreaConflict(
        candidate = candidate,
        currentList = currentList,
        allGoToGroups = allGoToGroups,
        allNoGoGroups = allNoGoGroups,
        excludeOriginalName = excludeOriginalName,
        isCandidateGoTo = isCandidateGoTo,
        oppositeMasterEnabled = oppositeMasterEnabled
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
