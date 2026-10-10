package com.example.repository

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppVersionReporterTest {
    @Test fun firstReportAndVersionUpgradeAreNotThrottled() {
        val now = 1_000_000L
        assertTrue(AppVersionReporter.shouldReport("account:build1", null, 0, null, 0, now))
        assertTrue(AppVersionReporter.shouldReport(
            "account:build2", "account:build1", now - 1000,
            "account:build1", now - 1000, now
        ))
    }

    @Test fun recentSuccessfulReportIsThrottledFor24Hours() {
        val marker = "same-device:build2"
        val now = 1_000_000_000L
        assertFalse(AppVersionReporter.shouldReport(marker, marker, now - 1000,
            marker, now - 1000, now))
        assertTrue(AppVersionReporter.shouldReport(
            marker, marker, now - AppVersionReporter.SUCCESS_INTERVAL_MS,
            marker, now - AppVersionReporter.SUCCESS_INTERVAL_MS, now
        ))
    }

    @Test fun failedRequestRetriesAfter15Minutes() {
        val marker = "same-device:build2"
        val now = 1_000_000_000L
        assertFalse(AppVersionReporter.shouldReport(marker, null, 0,
            marker, now - 1000, now))
        assertTrue(AppVersionReporter.shouldReport(marker, null, 0,
            marker, now - AppVersionReporter.FAILURE_RETRY_MS, now))
    }

    @Test fun switchingAccountsDoesNotShareThrottlingState() {
        val now = 1_000_000_000L
        assertTrue(AppVersionReporter.shouldReport("customer:build2", "tester:build2",
            now - 100, "tester:build2", now - 100, now))
    }
}
