package com.example

import com.example.platform.DefaultRapidoActionExecutor
import com.example.platform.RapidoObservationStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class RapidoConfirmationObservationTest {

    @Test
    fun autoOrderDetailsWithPickupDropInfo_confirmsAcceptedOrder() {
        val observation = DefaultRapidoActionExecutor.checkConfirmationObservation(
            listOf(
                "Auto Order Details",
                "Order ID : #RD17911408225247363",
                "Pickup and Drop info",
                "Pickup",
                "Drop"
            )
        )

        assertEquals(RapidoObservationStatus.CONFIRMED, observation.status)
        assertEquals("auto order details", observation.matchedMarker)
    }

    @Test
    fun genericAutoOrderDetailsAlone_doesNotConfirm() {
        val observation = DefaultRapidoActionExecutor.checkConfirmationObservation(
            listOf("Auto Order Details")
        )

        assertEquals(RapidoObservationStatus.NONE, observation.status)
    }
}
