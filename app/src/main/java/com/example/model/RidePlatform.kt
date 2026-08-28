package com.example.model

enum class RidePlatform(val id: String, val displayName: String) {
    RAPIDO("rapido", "Rapido"),
    UBER("uber", "Uber"),
    OLA("ola", "Ola");

    companion object {
        fun fromId(id: String): RidePlatform? = entries.find { it.id.equals(id, ignoreCase = true) }
    }
}

data class PlatformSetting(
    val platform: RidePlatform,
    val isEnabled: Boolean = true
)
