package com.example.repository

import android.util.Log
import com.example.model.DEFAULT_MEMBERSHIP_PLANS
import com.example.model.MembershipPlan
import com.example.network.RideBossApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class PlanRepository(
    private val apiService: RideBossApi? = null
) {

    companion object {
        private const val TAG = "PlanRepository"
    }

    private val _plans = MutableStateFlow<List<MembershipPlan>>(DEFAULT_MEMBERSHIP_PLANS)
    val plans: Flow<List<MembershipPlan>> = _plans.asStateFlow()

    private val authoritativePlanIds = mutableSetOf<String>()

    fun getPlanById(planId: String): MembershipPlan? = _plans.value.find { it.id == planId }

    fun isAuthoritativePlan(plan: MembershipPlan): Boolean = plan.id in authoritativePlanIds

    fun resolveAuthoritativePlan(plan: MembershipPlan): MembershipPlan? {
        if (authoritativePlanIds.isEmpty()) return null
        return _plans.value.firstOrNull { it.id == plan.id && it.id in authoritativePlanIds }
            ?: _plans.value.firstOrNull {
                it.id in authoritativePlanIds && it.durationDays == plan.durationDays && it.priceInRupees == plan.priceInRupees
            }
    }

    suspend fun fetchPlansFromBackend(): Result<List<MembershipPlan>> {
        if (apiService == null) {
            Log.w(TAG, "Plan refresh unavailable: apiService=null")
            return Result.failure(IllegalStateException("Membership plans are temporarily unavailable. Please retry."))
        }
        return try {
            val response = apiService.getMembershipPlans()
            val body = response.body()
            val planDtos = body?.data ?: emptyList()

            Log.d(
                TAG,
                "Plan refresh: httpStatus=${response.code()}, httpSuccess=${response.isSuccessful}, " +
                    "apiSuccess=${body?.success == true}, planCount=${planDtos.size}"
            )

            if (response.isSuccessful && body?.success == true) {
                if (planDtos.isEmpty()) {
                    authoritativePlanIds.clear()
                    return Result.failure(IllegalStateException("Membership plans are temporarily unavailable. Please retry."))
                }
                val mapped = planDtos.map { dto ->
                    MembershipPlan(
                        id = dto.id,
                        name = dto.name,
                        durationDays = dto.durationDays,
                        priceInRupees = dto.priceRupees.toInt(),
                        isPopular = dto.durationDays == 15,
                        description = when (dto.durationDays) {
                            3 -> "Quick access pass for short-term ride preference management"
                            15 -> "Most popular bi-weekly plan for regular drivers"
                            30 -> "Best value monthly pass for full-time drivers"
                            else -> "${dto.durationDays} days access to all automated ride filters"
                        },
                        displayOrder = dto.displayOrder
                    )
                }.sortedBy { it.displayOrder }
                authoritativePlanIds.clear()
                authoritativePlanIds.addAll(mapped.map { it.id })
                _plans.value = mapped
                Result.success(mapped)
            } else {
                authoritativePlanIds.clear()
                Result.failure(IllegalStateException(body?.error?.message ?: "Membership plans are temporarily unavailable. Please retry."))
            }
        } catch (e: Exception) {
            authoritativePlanIds.clear()
            Log.w(
                TAG,
                "Plan refresh exception: ${e::class.java.simpleName}: ${e.message ?: "no message"}"
            )
            Result.failure(e)
        }
    }

    fun updatePlansFromBackend(newPlans: List<MembershipPlan>) {
        if (newPlans.isNotEmpty()) {
            val sorted = newPlans.sortedBy { it.displayOrder }
            authoritativePlanIds.clear()
            authoritativePlanIds.addAll(sorted.map { it.id })
            _plans.value = sorted
        }
    }
}
