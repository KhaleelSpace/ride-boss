package com.example.payment

import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

internal data class PaymentOrderRequestToken(
    val planId: String,
    val selectionVersion: Long,
    val requestId: Long,
    val idempotencyKey: String
)

internal class PaymentOrderRequestGate {
    private val selectionVersion = AtomicLong(0L)
    private val requestSequence = AtomicLong(0L)
    private val inFlight = AtomicReference<PaymentOrderRequestToken?>(null)

    @Volatile
    private var selectedPlanId: String? = null

    @Volatile
    private var checkoutIdempotencyKey: String? = null

    @Synchronized
    fun selectPlan(planId: String) {
        if (selectedPlanId != planId || checkoutIdempotencyKey == null) {
            selectedPlanId = planId
            checkoutIdempotencyKey = UUID.randomUUID().toString()
            selectionVersion.incrementAndGet()
        }
    }

    @Synchronized
    fun clearSelection() {
        selectedPlanId = null
        checkoutIdempotencyKey = null
        selectionVersion.incrementAndGet()
    }

    @Synchronized
    fun tryAcquire(
        planId: String,
        forceNewCheckout: Boolean = false
    ): PaymentOrderRequestToken? {
        if (inFlight.get() != null) return null
        if (selectedPlanId != planId || checkoutIdempotencyKey == null) {
            selectPlan(planId)
        }
        if (forceNewCheckout) {
            checkoutIdempotencyKey = UUID.randomUUID().toString()
            selectionVersion.incrementAndGet()
        }

        val token = PaymentOrderRequestToken(
            planId = planId,
            selectionVersion = selectionVersion.get(),
            requestId = requestSequence.incrementAndGet(),
            idempotencyKey = checkNotNull(checkoutIdempotencyKey)
        )
        return if (inFlight.compareAndSet(null, token)) token else null
    }

    fun isCurrent(token: PaymentOrderRequestToken): Boolean =
        selectedPlanId == token.planId && selectionVersion.get() == token.selectionVersion

    fun release(token: PaymentOrderRequestToken): Boolean = inFlight.compareAndSet(token, null)

    fun isInFlight(): Boolean = inFlight.get() != null
}
