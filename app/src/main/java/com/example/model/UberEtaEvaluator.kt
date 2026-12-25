package com.example.model

enum class UberEtaStatus {
    PASS,
    FILTERED,
    UNAVAILABLE,
    INVALID_LIMITS
}

data class UberEtaLimits(
    val maxPickupEtaMinutes: Int? = null,
    val maxDropEtaMinutes: Int? = null,
    val maxTotalRideEtaMinutes: Int? = null
)

data class UberEtaEvaluation(
    val status: UberEtaStatus,
    val pickupEtaMinutes: Int?,
    val dropEtaMinutes: Int?,
    val totalEtaMinutes: Long?,
    val violations: List<String> = emptyList(),
    val reason: String
)

object UberEtaEvaluator {

    fun evaluate(
        pickupEtaMinutes: Int?,
        dropEtaMinutes: Int?,
        limits: UberEtaLimits
    ): UberEtaEvaluation {
        val configuredLimits = listOf(
            limits.maxPickupEtaMinutes,
            limits.maxDropEtaMinutes,
            limits.maxTotalRideEtaMinutes
        ).filterNotNull()

        if (configuredLimits.isEmpty()) {
            return unavailable(
                pickupEtaMinutes,
                dropEtaMinutes,
                "No Uber ETA limits configured."
            )
        }

        if (configuredLimits.any { it <= 0 }) {
            return UberEtaEvaluation(
                status = UberEtaStatus.INVALID_LIMITS,
                pickupEtaMinutes = pickupEtaMinutes,
                dropEtaMinutes = dropEtaMinutes,
                totalEtaMinutes = null,
                reason = "Every configured Uber ETA limit must be greater than zero."
            )
        }

        val pickupRequired =
            limits.maxPickupEtaMinutes != null ||
                limits.maxTotalRideEtaMinutes != null

        val dropRequired =
            limits.maxDropEtaMinutes != null ||
                limits.maxTotalRideEtaMinutes != null

        if (pickupRequired && (pickupEtaMinutes == null || pickupEtaMinutes < 0)) {
            return unavailable(
                pickupEtaMinutes,
                dropEtaMinutes,
                "Pickup ETA unavailable or invalid."
            )
        }

        if (dropRequired && (dropEtaMinutes == null || dropEtaMinutes < 0)) {
            return unavailable(
                pickupEtaMinutes,
                dropEtaMinutes,
                "Drop ETA unavailable or invalid."
            )
        }

        val totalEta = if (limits.maxTotalRideEtaMinutes != null) {
            pickupEtaMinutes!!.toLong() + dropEtaMinutes!!.toLong()
        } else {
            null
        }

        val violations = mutableListOf<String>()

        limits.maxPickupEtaMinutes?.let { maximum ->
            val actual = pickupEtaMinutes!!
            if (actual > maximum) {
                violations += "Pickup ETA $actual min exceeds $maximum min."
            }
        }

        limits.maxDropEtaMinutes?.let { maximum ->
            val actual = dropEtaMinutes!!
            if (actual > maximum) {
                violations += "Drop ETA $actual min exceeds $maximum min."
            }
        }

        limits.maxTotalRideEtaMinutes?.let { maximum ->
            val actual = totalEta!!
            if (actual > maximum.toLong()) {
                violations += "Total ETA $actual min exceeds $maximum min."
            }
        }

        val status = if (violations.isEmpty()) {
            UberEtaStatus.PASS
        } else {
            UberEtaStatus.FILTERED
        }

        return UberEtaEvaluation(
            status = status,
            pickupEtaMinutes = pickupEtaMinutes,
            dropEtaMinutes = dropEtaMinutes,
            totalEtaMinutes = totalEta,
            violations = violations,
            reason = if (violations.isEmpty()) {
                "All configured Uber ETA limits passed."
            } else {
                violations.joinToString(" ")
            }
        )
    }

    private fun unavailable(
        pickupEtaMinutes: Int?,
        dropEtaMinutes: Int?,
        reason: String
    ) = UberEtaEvaluation(
        status = UberEtaStatus.UNAVAILABLE,
        pickupEtaMinutes = pickupEtaMinutes,
        dropEtaMinutes = dropEtaMinutes,
        totalEtaMinutes = null,
        reason = reason
    )
}