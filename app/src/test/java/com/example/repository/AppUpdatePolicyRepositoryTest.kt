package com.example.repository

import org.junit.Assert.assertEquals
import org.junit.Test

class AppUpdatePolicyRepositoryTest {
    @Test fun latestOptionalMandatory() {
        assertEquals(UpdateEligibility.SUPPORTED, AppUpdatePolicyRepository.classify(5, 5, 5))
        assertEquals(UpdateEligibility.OPTIONAL, AppUpdatePolicyRepository.classify(4, 4, 5))
        assertEquals(UpdateEligibility.MANDATORY, AppUpdatePolicyRepository.classify(4, 5, 5))
    }

    @Test fun confirmedBlockSurvivesOfflineAndClockChanges() {
        assertEquals(UpdateEligibility.MANDATORY,
            AppUpdatePolicyRepository.cacheEligibility(4, 5, 5, 1, Long.MAX_VALUE))
        assertEquals(UpdateEligibility.MANDATORY,
            AppUpdatePolicyRepository.cacheEligibility(4, 5, 5, 12345, 1))
    }

    @Test fun currentlySupportedDriverGets24HourOfflineGraceOnly() {
        val now = 100_000_000L
        assertEquals(UpdateEligibility.SUPPORTED,
            AppUpdatePolicyRepository.cacheEligibility(5, 5, 5, now - 1000, now))
        assertEquals(UpdateEligibility.OPTIONAL,
            AppUpdatePolicyRepository.cacheEligibility(4, 4, 5, now - 1000, now))
        assertEquals(UpdateEligibility.VERIFY_REQUIRED,
            AppUpdatePolicyRepository.cacheEligibility(5, 5, 5, now - AppUpdatePolicyRepository.GRACE_MS - 1, now))
    }

    @Test fun unverifiedPolicyNeverEnablesAutomation() {
        assertEquals(UpdateEligibility.VERIFY_REQUIRED,
            AppUpdatePolicyRepository.cacheEligibility(1, 0, 0, 0, 10))
    }
}
