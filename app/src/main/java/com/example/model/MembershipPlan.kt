package com.example.model

data class MembershipPlan(
    val id: String,
    val name: String,
    val durationDays: Int,
    val priceInRupees: Int,
    val isPopular: Boolean = false,
    val description: String = "",
    val isEnabled: Boolean = true,
    val displayOrder: Int = 0
)

// Approved paid catalogue. The separate one-day free trial is not a paid plan.
val DEFAULT_MEMBERSHIP_PLANS = listOf(
    MembershipPlan(
        id = "plan_3_days",
        name = "3 Days Access",
        durationDays = 3,
        priceInRupees = 59,
        isPopular = false,
        description = "Short access pass for drivers who need a few days",
        displayOrder = 1
    ),
    MembershipPlan(
        id = "plan_7_days",
        name = "7 Days Access",
        durationDays = 7,
        priceInRupees = 99,
        isPopular = false,
        description = "Weekly access pass for regular ride preference management",
        displayOrder = 2
    ),
    MembershipPlan(
        id = "plan_15_days",
        name = "15 Days Access",
        durationDays = 15,
        priceInRupees = 149,
        isPopular = true,
        description = "Popular bi-weekly plan for regular drivers",
        displayOrder = 3
    ),
    MembershipPlan(
        id = "plan_30_days",
        name = "30 Days Access",
        durationDays = 30,
        priceInRupees = 249,
        isPopular = false,
        description = "Best value monthly pass for full-time drivers",
        displayOrder = 4
    )
)
