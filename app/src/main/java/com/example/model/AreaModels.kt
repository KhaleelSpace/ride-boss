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
