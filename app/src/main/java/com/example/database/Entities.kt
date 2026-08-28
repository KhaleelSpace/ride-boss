package com.example.database

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.model.AreaAction
import com.example.model.GoToGroup
import com.example.model.NoGoArea

@Entity(tableName = "goto_groups")
data class GoToGroupEntity(
    @PrimaryKey val id: String,
    val name: String,
    val isEnabled: Boolean,
    val areasCsv: String,
    val minPickupDistanceKm: Float,
    val maxPickupDistanceKm: Float,
    val minDropDistanceKm: Float,
    val maxDropDistanceKm: Float,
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
                createdAt = group.createdAt
            )
        }
    }
}

@Entity(tableName = "nogo_areas")
data class NoGoAreaEntity(
    @PrimaryKey val id: String,
    val name: String,
    val isEnabled: Boolean,
    val actionName: String,
    val createdAt: Long
) {
    fun toDomain(): NoGoArea {
        val action = try {
            AreaAction.valueOf(actionName)
        } catch (_: Exception) {
            AreaAction.REJECT
        }
        return NoGoArea(
            id = id,
            name = name,
            isEnabled = isEnabled,
            preferredAction = action,
            createdAt = createdAt
        )
    }

    companion object {
        fun fromDomain(area: NoGoArea): NoGoAreaEntity {
            return NoGoAreaEntity(
                id = area.id,
                name = area.name,
                isEnabled = area.isEnabled,
                actionName = area.preferredAction.name,
                createdAt = area.createdAt
            )
        }
    }
}

@Entity(tableName = "ride_history")
data class RideHistoryEntity(
    @PrimaryKey val id: String,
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
