package com.example.model

enum class AreaAction(val displayName: String) {
    REJECT("Reject"),
    SKIP("Skip"),
    // Retained only so older saved settings still deserialize; the rule engine maps it to SKIP.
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

/**
 * UI-only detection for matching cross-side copies already saved on the device.
 * A match requires the same group name AND complete normalized sub-area list.
 * Different or renamed/edited groups are never marked. No DB or ride rules change.
 */
fun findMatchingAreaCopyIds(
    goToGroups: List<GoToGroup>,
    noGoGroups: List<NoGoGroup>
): Pair<Set<String>, Set<String>> {
    val goMatches = mutableSetOf<String>()
    val noMatches = mutableSetOf<String>()
    val noByName = noGoGroups.groupBy { normalizeAreaName(it.name) }
    goToGroups.forEach { go ->
        if (go.areas.isEmpty()) return@forEach
        val goAreas = go.areas.map(::normalizeAreaName)
        noByName[normalizeAreaName(go.name)].orEmpty().forEach { no ->
            if (no.areas.map(::normalizeAreaName) == goAreas) {
                goMatches.add(go.id)
                noMatches.add(no.id)
            }
        }
    }
    return goMatches to noMatches
}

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
    val groupName: String? = null,
    val sameSide: Boolean = false,
    val crossSide: Boolean = false
) {
    // Only a duplicate inside the group currently being edited blocks saving.
    // Cross-side overlaps are allowed; the live rule engine gives NO GO priority.
    val isBlocking: Boolean get() = !sameSide && !crossSide

    val userMessage: String
        get() = if (groupName.isNullOrBlank()) {
            "Already added to this group."
        } else {
            val side = if (location == DuplicateConflictLocation.GO_TO) "GO TO" else "NO GO"
            when {
                sameSide -> "Already in $side · $groupName. You can still add it here."
                crossSide && location == DuplicateConflictLocation.NO_GO ->
                    "Also in NO GO · $groupName. NO GO takes priority."
                crossSide ->
                    "Also in GO TO · $groupName. NO GO takes priority."
                else -> "Already in $side · $groupName. Turn OFF first."
            }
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

    // Cross-category reuse is permitted. When the opposite side is active,
    // surface an advisory because the live rule engine gives NO GO priority.
    if (oppositeMasterEnabled && candidateIsGoTo) {
        for (group in allNoGoGroups.filter { it.isEnabled }) {
            for (area in group.areas) {
                val normCross = normalizeAreaNameCrossCategory(area)
                if (normCross == normCandidateCross && normCross != normExcludeCross) {
                    return DuplicateSubAreaConflict(
                        location = DuplicateConflictLocation.NO_GO,
                        groupName = group.name.trim().ifBlank { "Unnamed group" },
                        crossSide = true
                    )
                }
            }
        }
    } else if (oppositeMasterEnabled) {
        for (group in allGoToGroups.filter { it.isEnabled }) {
            for (area in group.areas) {
                val normCross = normalizeAreaNameCrossCategory(area)
                if (normCross == normCandidateCross && normCross != normExcludeCross) {
                    return DuplicateSubAreaConflict(
                        location = DuplicateConflictLocation.GO_TO,
                        groupName = group.name.trim().ifBlank { "Unnamed group" },
                        crossSide = true
                    )
                }
            }
        }
    }

    // 3. Other groups on the SAME side provide only an advisory, regardless
    // of master pause or individual switches. The editing group is excluded by callers.
    val sameSideGroups = if (candidateIsGoTo) allGoToGroups else emptyList()
    val sameSideNoGoGroups = if (!candidateIsGoTo) allNoGoGroups else emptyList()
    for (group in sameSideGroups) {
        if (group.areas.any { normalizeAreaName(it) == normCandidateSame }) {
            return DuplicateSubAreaConflict(DuplicateConflictLocation.GO_TO,
                group.name.trim().ifBlank { "Unnamed group" }, sameSide = true)
        }
    }
    for (group in sameSideNoGoGroups) {
        if (group.areas.any { normalizeAreaName(it) == normCandidateSame }) {
            return DuplicateSubAreaConflict(DuplicateConflictLocation.NO_GO,
                group.name.trim().ifBlank { "Unnamed group" }, sameSide = true)
        }
    }

    return null
}

/** Immutable diagnostic: read-only ownership of a stored sub-area. */
data class SavedAreaOwner(
    val side: AreaGroupSearchSide,
    val groupId: String,
    val groupName: String,
    val isEnabled: Boolean,
    val masterEnabled: Boolean
)

/** Read-only exact-name scan across ALL saved groups, including groups switched OFF. */
data class RepeatedSubArea(
    val name: String,
    val owners: List<SavedAreaOwner>
)

/** Read-only index used by both review modes. Never changes or normalizes stored names. */
fun findAllSubAreasForReview(
    goToGroups: List<GoToGroup>,
    noGoGroups: List<NoGoGroup>
): List<RepeatedSubArea> {
    val occurrences = buildList<Pair<String, SavedAreaOwner>> {
        goToGroups.forEach { group ->
            group.areas.forEach { name ->
                add(name to SavedAreaOwner(AreaGroupSearchSide.GO_TO, group.id, group.name,
                    group.isEnabled, true))
            }
        }
        noGoGroups.forEach { group ->
            group.areas.forEach { name ->
                add(name to SavedAreaOwner(AreaGroupSearchSide.NO_GO, group.id, group.name,
                    group.isEnabled, true))
            }
        }
    }
    return occurrences.filter { normalizeAreaName(it.first).isNotEmpty() }
        .groupBy { normalizeAreaName(it.first) }
        .values.mapNotNull { sameName ->
            val owners = sameName.map { it.second }.distinctBy { it.side to it.groupId }
            if (owners.isNotEmpty()) RepeatedSubArea(sameName.first().first.trim(), owners) else null
        }
        .sortedBy { normalizeAreaName(it.name) }
}

/** Exact-name repeated groups are a filtered view over the same read-only index. */
fun findRepeatedSubAreas(
    goToGroups: List<GoToGroup>,
    noGoGroups: List<NoGoGroup>
): List<RepeatedSubArea> =
    findAllSubAreasForReview(goToGroups, noGoGroups).filter { it.owners.size > 1 }

/** Pure search over the read-only index: Repeated Only defaults to showing all repeats,
 * while All Areas waits for a query to avoid rendering hundreds of unused entries. */
fun filterSubAreasForReview(
    areas: List<RepeatedSubArea>,
    query: String,
    repeatedOnly: Boolean
): List<RepeatedSubArea> {
    val key = normalizeAreaNameCrossCategory(query)
    if (!repeatedOnly && key.isEmpty()) return emptyList()
    return areas.filter { item ->
        (!repeatedOnly || item.owners.size > 1) &&
            (key.isEmpty() || normalizeAreaNameCrossCategory(item.name).contains(key))
    }
}

enum class SavedAreaConflictKind { GO_TO_DUPLICATE, NO_GO_DUPLICATE, CROSS_SIDE_DUPLICATE }

data class SavedAreaConflict(
    val kind: SavedAreaConflictKind,
    val areaName: String,
    val owners: List<SavedAreaOwner>
)

/** Report legacy duplicates without modifying or normalizing saved records. */
fun auditSavedAreaConflicts(
    goToGroups: List<GoToGroup>,
    noGoGroups: List<NoGoGroup>,
    config: RideFilterConfig
): List<SavedAreaConflict> {
    data class LocatedArea(val name: String, val owner: SavedAreaOwner)
    val go = goToGroups.flatMap { group ->
        group.areas.map { area ->
            LocatedArea(area, SavedAreaOwner(AreaGroupSearchSide.GO_TO, group.id, group.name,
                group.isEnabled, config.goToGroupsMasterEnabled))
        }
    }
    val no = noGoGroups.flatMap { group ->
        group.areas.map { area ->
            LocatedArea(area, SavedAreaOwner(AreaGroupSearchSide.NO_GO, group.id, group.name,
                group.isEnabled, config.noGoGroupsMasterEnabled))
        }
    }
    val results = mutableListOf<SavedAreaConflict>()
    fun addWithinSide(items: List<LocatedArea>, kind: SavedAreaConflictKind) {
        items.filter { normalizeAreaName(it.name).isNotEmpty() }
            .groupBy { normalizeAreaName(it.name) }.values.forEach { occurrences ->
                val owners = occurrences.map { it.owner }.distinctBy { it.groupId }
                if (owners.size > 1) results += SavedAreaConflict(kind, occurrences[0].name, owners)
            }
    }
    addWithinSide(go, SavedAreaConflictKind.GO_TO_DUPLICATE)
    addWithinSide(no, SavedAreaConflictKind.NO_GO_DUPLICATE)
    val noByKey = no.filter { normalizeAreaNameCrossCategory(it.name).isNotEmpty() }
        .groupBy { normalizeAreaNameCrossCategory(it.name) }
    go.filter { normalizeAreaNameCrossCategory(it.name).isNotEmpty() }
        .groupBy { normalizeAreaNameCrossCategory(it.name) }.forEach { (key, occurrences) ->
            val opposite = noByKey[key] ?: return@forEach
            val owners = (occurrences + opposite).map { it.owner }
                .distinctBy { it.side to it.groupId }
            results += SavedAreaConflict(SavedAreaConflictKind.CROSS_SIDE_DUPLICATE,
                occurrences.first().name, owners)
        }
    return results
}

/** Only an ON transition that activates both sides can be rejected. */
fun findMasterResumeConflict(
    sideToEnable: AreaGroupSearchSide,
    goToGroups: List<GoToGroup>,
    noGoGroups: List<NoGoGroup>,
    current: RideFilterConfig
): SavedAreaConflict? {
    val proposed = when (sideToEnable) {
        AreaGroupSearchSide.GO_TO -> current.copy(goToGroupsMasterEnabled = true)
        AreaGroupSearchSide.NO_GO -> current.copy(noGoGroupsMasterEnabled = true)
    }
    if (!proposed.goToGroupsMasterEnabled || !proposed.noGoGroupsMasterEnabled) return null
    return auditSavedAreaConflicts(goToGroups, noGoGroups, proposed).firstOrNull { conflict ->
        conflict.kind == SavedAreaConflictKind.CROSS_SIDE_DUPLICATE &&
            conflict.owners.any { it.side == AreaGroupSearchSide.GO_TO && it.isEnabled && it.masterEnabled } &&
            conflict.owners.any { it.side == AreaGroupSearchSide.NO_GO && it.isEnabled && it.masterEnabled }
            // Require a matching active pair, not just unrelated enabled owners.
            && run {
                val key = normalizeAreaNameCrossCategory(conflict.areaName)
                goToGroups.any { g -> g.isEnabled && g.areas.any { normalizeAreaNameCrossCategory(it) == key } } &&
                    noGoGroups.any { g -> g.isEnabled && g.areas.any { normalizeAreaNameCrossCategory(it) == key } }
            }
    }
}

/** Audit the entire post-ALL-ON state, including groups currently switched OFF. */
fun findAllGroupsEnableConflict(
    sideToEnable: AreaGroupSearchSide,
    goToGroups: List<GoToGroup>,
    noGoGroups: List<NoGoGroup>,
    current: RideFilterConfig
): SavedAreaConflict? {
    val proposedGo = if (sideToEnable == AreaGroupSearchSide.GO_TO)
        goToGroups.map { it.copy(isEnabled = true) } else goToGroups
    val proposedNo = if (sideToEnable == AreaGroupSearchSide.NO_GO)
        noGoGroups.map { it.copy(isEnabled = true) } else noGoGroups
    return findMasterResumeConflict(sideToEnable, proposedGo, proposedNo, current)
}

fun masterResumeConflictMessage(conflict: SavedAreaConflict): String {
    val go = conflict.owners.firstOrNull { it.side == AreaGroupSearchSide.GO_TO && it.isEnabled }
    val no = conflict.owners.firstOrNull { it.side == AreaGroupSearchSide.NO_GO && it.isEnabled }
    return "Cannot turn all groups ON: ${conflict.areaName} exists in GO TO · ${go?.groupName ?: "group"} " +
        "and NO GO · ${no?.groupName ?: "group"}. Resolve conflicting areas first."
}


/** Only Areas validation notices receive a four-second timeout. */
const val AREAS_VALIDATION_NOTICE_MS = 4_000L

fun isAreasValidationNotice(message: String): Boolean =
    message.startsWith("Already added to this group.") ||
        message.startsWith("Already in GO TO ·") ||
        message.startsWith("Already in NO GO ·") ||
        message.startsWith("Also in GO TO ·") ||
        message.startsWith("Also in NO GO ·")

fun areaActivationConflictMessage(
    side: AreaGroupSearchSide,
    conflict: SavedAreaConflict,
    groupName: String? = null,
    pairCount: Int = 1
): String {
    fun short(name: String): String = name.trim().ifBlank { "group" }.let {
        if (it.length > 24) it.take(23) + "…" else it
    }
    val go = short(conflict.owners.firstOrNull {
        it.side == AreaGroupSearchSide.GO_TO && it.isEnabled
    }?.groupName ?: "group")
    val no = short(conflict.owners.firstOrNull {
        it.side == AreaGroupSearchSide.NO_GO && it.isEnabled
    }?.groupName ?: "group")
    if (groupName != null) {
        val opposite = if (side == AreaGroupSearchSide.GO_TO) "NO GO · $no" else "GO TO · $go"
        return "Cannot turn ON ${short(groupName)}: conflicts with $opposite."
    }
    val currentSide = if (side == AreaGroupSearchSide.GO_TO) "GO TO" else "NO GO"
    val prefix = "Cannot turn all $currentSide groups ON: "
    return if (pairCount > 1) {
        prefix + "$pairCount group conflicts found. Example: $go ↔ $no."
    } else if (side == AreaGroupSearchSide.GO_TO) {
        prefix + "$go conflicts with NO GO · $no."
    } else {
        prefix + "$no conflicts with GO TO · $go."
    }
}

/** Count distinct overlapping group pairs rather than repeating sub-area names. */
fun countAllGroupsEnableConflictPairs(
    sideToEnable: AreaGroupSearchSide,
    goToGroups: List<GoToGroup>,
    noGoGroups: List<NoGoGroup>,
    current: RideFilterConfig
): Int {
    if (sideToEnable == AreaGroupSearchSide.GO_TO && !current.noGoGroupsMasterEnabled) return 0
    if (sideToEnable == AreaGroupSearchSide.NO_GO && !current.goToGroupsMasterEnabled) return 0
    val go = if (sideToEnable == AreaGroupSearchSide.GO_TO) goToGroups else goToGroups.filter { it.isEnabled }
    val no = if (sideToEnable == AreaGroupSearchSide.NO_GO) noGoGroups else noGoGroups.filter { it.isEnabled }
    val pairs = mutableSetOf<Pair<String, String>>()
    for (g in go) {
        val keys = g.areas.map(::normalizeAreaNameCrossCategory).filter { it.isNotEmpty() }.toSet()
        for (n in no) {
            if (n.areas.any { normalizeAreaNameCrossCategory(it) in keys }) pairs += g.id to n.id
        }
    }
    return pairs.size
}

/** Validate only NEW saved entries, so unchanged legacy duplicates remain untouched. */
fun findAreaGroupSaveConflict(
    candidateAreas: List<String>,
    originalAreas: List<String>,
    allGoToGroups: List<GoToGroup> = emptyList(),
    allNoGoGroups: List<NoGoGroup> = emptyList(),
    isCandidateGoTo: Boolean,
    oppositeMasterEnabled: Boolean
): DuplicateSubAreaConflict? {
    val oldNames = originalAreas.map(::normalizeAreaName).toMutableList()
    val checked = mutableListOf<String>()
    for (candidate in candidateAreas) {
        val key = normalizeAreaName(candidate)
        val index = oldNames.indexOf(key)
        if (index != -1) {
            oldNames.removeAt(index)
        } else {
            val conflict = findDuplicateSubAreaConflict(candidate, checked, allGoToGroups,
                allNoGoGroups, isCandidateGoTo = isCandidateGoTo,
                oppositeMasterEnabled = oppositeMasterEnabled)
            if (conflict?.isBlocking == true) return conflict
        }
        checked += candidate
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
    )?.takeIf { it.isBlocking }?.location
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
