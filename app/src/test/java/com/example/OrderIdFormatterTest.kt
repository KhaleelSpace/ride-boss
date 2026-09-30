package com.example

import com.example.util.OrderIdFormatter
import org.junit.Assert.assertEquals
import org.junit.Test

class OrderIdFormatterTest {
    @Test
    fun `full Ride Boss Order ID becomes short uppercase display ID`() {
        assertEquals(
            "RB-539052D8",
            OrderIdFormatter.formatDisplayOrderId("RB_ORD_1790726480_539052d8")
        )
        assertEquals(
            "RB-ABCD12EF",
            OrderIdFormatter.formatDisplayOrderId("RB_ORD_1790726480_abcd12ef")
        )
    }

    @Test
    fun `blank IDs render safely and legacy unknown formats are preserved`() {
        assertEquals("—", OrderIdFormatter.formatDisplayOrderId(null))
        assertEquals("—", OrderIdFormatter.formatDisplayOrderId(""))
        assertEquals("legacy-order", OrderIdFormatter.formatDisplayOrderId("legacy-order"))
    }
}
