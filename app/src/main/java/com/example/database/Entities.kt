package com.example.database

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.model.AreaAction
import com.example.model.GoToGroup
import com.example.model.NoGoGroup

@Entity(tableName = "goto_groups")
data class GoToGroupEntity(
    @PrimaryKey val id: String,
    val name: String,
    val isEnabled: Boolean,
    val areasCsv: String,
    val minPickupDistanceKm: Float = 0f,
    val maxPickupDistanceKm: Float?,
    val minDropDistanceKm: Float = 0f,
    val maxDropDistanceKm: Float?,
    val minFareRupees: Float? = null,
    val maxFareRupees: Float? = null,
    val overrideMaxPickupDistance: Boolean = false,
    val overrideMaxDropDistance: Boolean = false,
    val overrideMinFare: Boolean = false,
    val overrideMaxFare: Boolean = false,
    val createdAt: Long
) {
    fun toDomain(): GoToGroup {
        val areaList = if (areasCsv.isBlank()) emptyList() else areasCsv.split(";;;").filter { it.isNotBlank() }
        return GoToGroup(
            id = id,
            name = name,
            isEnabled = isEnabled,
            areas = areaList,
            minPickupDistanceKm = minPickupDistanceKm,
            maxPickupDistanceKm = maxPickupDistanceKm,
            minDropDistanceKm = minDropDistanceKm,
            maxDropDistanceKm = maxDropDistanceKm,
            minFareRupees = minFareRupees,
            maxFareRupees = maxFareRupees,
            overrideMaxPickupDistance = overrideMaxPickupDistance,
            overrideMaxDropDistance = overrideMaxDropDistance,
            overrideMinFare = overrideMinFare,
            overrideMaxFare = overrideMaxFare,
            createdAt = createdAt
        )
    }

    companion object {
        fun fromDomain(group: GoToGroup): GoToGroupEntity {
            return GoToGroupEntity(
                id = group.id,
                name = group.name,
                isEnabled = group.isEnabled,
                areasCsv = group.areas.joinToString(";;;"),
                minPickupDistanceKm = group.minPickupDistanceKm,
                maxPickupDistanceKm = group.maxPickupDistanceKm,
                minDropDistanceKm = group.minDropDistanceKm,
                maxDropDistanceKm = group.maxDropDistanceKm,
                minFareRupees = group.minFareRupees,
                maxFareRupees = group.maxFareRupees,
                overrideMaxPickupDistance = group.overrideMaxPickupDistance,
                overrideMaxDropDistance = group.overrideMaxDropDistance,
                overrideMinFare = group.overrideMinFare,
                overrideMaxFare = group.overrideMaxFare,
                createdAt = group.createdAt
            )
        }
    }
}

@Entity(tableName = "nogo_groups")
data class NoGoGroupEntity(
    @PrimaryKey val id: String,
    val name: String,
    val isEnabled: Boolean,
    val areasCsv: String,
    val actionName: String,
    val createdAt: Long
) {
    fun toDomain(): NoGoGroup {
        val action = try {
            AreaAction.valueOf(actionName)
        } catch (_: Exception) {
            AreaAction.REJECT
        }
        val areaList = if (areasCsv.isBlank()) emptyList() else areasCsv.split(";;;").filter { it.isNotBlank() }
        return NoGoGroup(
            id = id,
            name = name,
            isEnabled = isEnabled,
            areas = areaList,
            preferredAction = action,
            createdAt = createdAt
        )
    }

    companion object {
        fun fromDomain(group: NoGoGroup): NoGoGroupEntity {
            return NoGoGroupEntity(
                id = group.id,
                name = group.name,
                isEnabled = group.isEnabled,
                areasCsv = group.areas.joinToString(";;;"),
                actionName = group.preferredAction.name,
                createdAt = group.createdAt
            )
        }
    }
}

typealias NoGoAreaEntity = NoGoGroupEntity

@Entity(tableName = "ride_history", primaryKeys = ["id", "accountUserId"])
data class RideHistoryEntity(
    val id: String,
    /** Local account partition only; never uploaded to the backend. */
    val accountUserId: String = "",
    val platform: String,
    val dateString: String,
    val timeString: String,
    val fare: Float,
    val pickupDistance: Float,
    val pickupArea: String,
    val dropDistance: Float,
    val dropArea: String,
    val decision: String,
    val decisionReason: String,
    val processingTimeMs: Long,
    val screenshotRef: String? = null,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "payment_records")
data class PaymentRecordEntity(
    @PrimaryKey val id: String,
    val orderId: String,
    val planId: String,
    val planName: String,
    val amountInRupees: Int,
    val durationDays: Int,
    val paymentMethod: String,
    val providerReference: String,
    val transactionId: String?,
    val timestamp: Long,
    val status: String,
    val failureReason: String? = null
)
