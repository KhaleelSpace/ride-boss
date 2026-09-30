package com.example

import com.example.util.IndiaDateTimeFormatter
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class IndiaDateTimeFormatterTest {

    @Test
    fun `UTC timestamp displays in explicit India time`() {
        assertEquals(
            "30 Sep 2026, 7:59 AM IST",
            IndiaDateTimeFormatter.formatIsoDateTime("2026-09-30T02:29:03Z")
        )
        assertEquals(
            "03 Oct 2026",
            IndiaDateTimeFormatter.formatIsoDate("2026-10-03T02:29:03Z")
        )
    }

    @Test
    fun `India time formatting handles date month and year rollover`() {
        assertEquals(
            "01 Oct 2026, 1:30 AM IST",
            IndiaDateTimeFormatter.formatIsoDateTime("2026-09-30T20:00:00Z")
        )
        assertEquals(
            "01 Nov 2026, 1:30 AM IST",
            IndiaDateTimeFormatter.formatIsoDateTime("2026-10-31T20:00:00Z")
        )
        assertEquals(
            "01 Jan 2027, 1:30 AM IST",
            IndiaDateTimeFormatter.formatIsoDateTime("2026-12-31T20:00:00Z")
        )
    }

    @Test
    fun `null and malformed timestamps render safely`() {
        assertEquals("—", IndiaDateTimeFormatter.formatIsoDateTime(null))
        assertEquals("—", IndiaDateTimeFormatter.formatIsoDateTime("not-a-date"))
        assertEquals("—", IndiaDateTimeFormatter.formatIsoDate(null))
        assertEquals("—", IndiaDateTimeFormatter.formatIsoDate("not-a-date"))
    }
}
