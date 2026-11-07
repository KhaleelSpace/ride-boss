package com.example.repository

import com.example.model.DEFAULT_MEMBERSHIP_PLANS
import com.example.model.MembershipPlan
import com.example.network.RideBossApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class PlanRepository(
    private val apiService: RideBossApi? = null
) {

    private val _plans = MutableStateFlow<List<MembershipPlan>>(DEFAULT_MEMBERSHIP_PLANS)
    val plans: Flow<List<MembershipPlan>> = _plans.asStateFlow()

    fun getPlanById(planId: String): MembershipPlan? {
        return _plans.value.find { it.id == planId }
    }

    suspend fun resolvePlanForCheckout(selectedPlan: MembershipPlan): Result<MembershipPlan> {
        val refreshed = fetchPlansFromBackend()
        if (refreshed.isFailure) {
            return Result.failure(
                refreshed.exceptionOrNull()
                    ?: IllegalStateException("Could not load current membership plans.")
            )
        }

        val authoritativePlans = refreshed.getOrNull().orEmpty()
            .filterNot { it.id.startsWith("plan_") }

        val resolved = authoritativePlans.firstOrNull { it.id == selectedPlan.id }
            ?: authoritativePlans.firstOrNull {
                it.durationDays == selectedPlan.durationDays &&
                    it.priceInRupees == selectedPlan.priceInRupees
            }
            ?: authoritativePlans.firstOrNull {
                it.name.equals(selectedPlan.name, ignoreCase = true)
            }

        return resolved?.let { Result.success(it) }
            ?: Result.failure(
                IllegalStateException("Could not confirm this membership plan with the server.")
            )
    }

    suspend fun fetchPlansFromBackend(): Result<List<MembershipPlan>> {
        if (apiService == null) return Result.success(_plans.value)
        return try {
            val response = apiService.getMembershipPlans()
            if (response.isSuccessful && response.body()?.success == true) {
                val planDtos = response.body()!!.data ?: emptyList()
                if (planDtos.isNotEmpty()) {
                    val mapped = planDtos.map { dto ->
                        MembershipPlan(
                            id = dto.id,
                            name = dto.name,
                            durationDays = dto.durationDays,
                            priceInRupees = dto.priceRupees.toInt(),
                            isPopular = dto.durationDays == 15,
                            description = when (dto.durationDays) {
                                1 -> "One-day access pass for short-term ride preference management"
                                3 -> "Quick access pass for short-term ride preference management"
                                7 -> "Weekly access pass for regular ride preference management"
                                15 -> "Popular bi-weekly plan for regular drivers"
                                30 -> "Best value monthly pass for full-time drivers"
                                else -> "${dto.durationDays} days access to all automated ride filters"
                            },
                            displayOrder = dto.displayOrder
                        )
                    }.sortedBy { it.displayOrder }
                    _plans.value = mapped
                    Result.success(mapped)
                } else {
                    Result.success(_plans.value)
                }
            } else {
                Result.failure(Exception(response.body()?.error?.message ?: "Failed to fetch plans"))
            }
        } catch (e: Exception) {
            // Keep default plans on network failure
            Result.failure(e)
        }
    }

    fun updatePlansFromBackend(newPlans: List<MembershipPlan>) {
        if (newPlans.isNotEmpty()) {
            _plans.value = newPlans.sortedBy { it.displayOrder }
        }
    }
}
