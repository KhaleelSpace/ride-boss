package com.example

import com.example.service.BAD_RIDE_BANNER_BACKGROUND_COLOR
import com.example.service.shouldAutoCollapseRidePopup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RideOverlayDisplayContractTest {
    @Test
    fun badRideAlertBackgroundAllowsMoreUnderlyingOfferTextToShowThrough() {
        val alpha = (BAD_RIDE_BANNER_BACKGROUND_COLOR ushr 24) and 0xFF
        assertEquals(0x73, alpha)
        assertTrue(alpha < 0xBF)
    }

    @Test
    fun confirmedAcceptedPopupCollapsesEvenWhenAutomationReminderIsPresent() {
        // The reminder remains in the expanded content; it must not block the amount-only ball.
        assertTrue(shouldAutoCollapseRidePopup(296, isExpanded = true, requiresDriverConfirmation = false))
        assertFalse(shouldAutoCollapseRidePopup(296, isExpanded = false, requiresDriverConfirmation = false))
        assertFalse(shouldAutoCollapseRidePopup(295, isExpanded = true, requiresDriverConfirmation = false))
        assertFalse(shouldAutoCollapseRidePopup(296, isExpanded = true, requiresDriverConfirmation = true))
    }
}
