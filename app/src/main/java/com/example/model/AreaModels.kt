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
    val maxPickupDistanceKm: Float = 10f,
    val minDropDistanceKm: Float = 0f,
    val maxDropDistanceKm: Float = 35f,
    val createdAt: Long = System.currentTimeMillis()
)

data class NoGoArea(
    val id: String,
    val name: String,
    val isEnabled: Boolean = true,
    val preferredAction: AreaAction = AreaAction.REJECT,
    val createdAt: Long = System.currentTimeMillis()
)
