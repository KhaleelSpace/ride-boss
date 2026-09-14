package com.example.payment

import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

internal data class PaymentOrderRequestToken(
    val planId: String,
    val selectionVersion: Long,
    val requestId: Long
)

internal class PaymentOrderRequestGate {
    private val selectionVersion = AtomicLong(0L)
    private val requestSequence = AtomicLong(0L)
    private val inFlight = AtomicReference<PaymentOrderRequestToken?>(null)

    @Volatile
    private var selectedPlanId: String? = null

    fun selectPlan(planId: String) {
        if (selectedPlanId != planId) {
            selectedPlanId = planId
            selectionVersion.incrementAndGet()
        }
    }

    fun clearSelection() {
        selectedPlanId = null
        selectionVersion.incrementAndGet()
    }

    fun tryAcquire(planId: String): PaymentOrderRequestToken? {
        if (selectedPlanId != planId) {
            selectPlan(planId)
        }
        val token = PaymentOrderRequestToken(
            planId = planId,
            selectionVersion = selectionVersion.get(),
            requestId = requestSequence.incrementAndGet()
        )
        return if (inFlight.compareAndSet(null, token)) token else null
    }

    fun isCurrent(token: PaymentOrderRequestToken): Boolean =
        selectedPlanId == token.planId && selectionVersion.get() == token.selectionVersion

    fun release(token: PaymentOrderRequestToken): Boolean = inFlight.compareAndSet(token, null)

    fun isInFlight(): Boolean = inFlight.get() != null
}
