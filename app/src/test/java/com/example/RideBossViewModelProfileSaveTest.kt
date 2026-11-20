package com.example

import com.example.model.UserProfile
import com.example.viewmodel.saveDriverProfileWithPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RideBossViewModelProfileSaveTest {

    private val savedProfile = UserProfile(
        userId = "profile-save-test",
        displayName = "Test Driver",
        email = "profile-save-test@example.com"
    )

    @Test
    fun registrationTimeoutFailsInsteadOfReturningLocalSuccess() = runTest {
        var localFallbackUsed = false

        val result = saveDriverProfileWithPolicy(requireRemoteSave = true) {
            delay(20_001L)
            localFallbackUsed = true
            Result.success(savedProfile)
        }

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("Saving took too long"))
        assertFalse(localFallbackUsed)
    }

    @Test
    fun ordinaryProfileEditDoesNotUseRegistrationDeadline() = runTest {
        val result = saveDriverProfileWithPolicy(requireRemoteSave = false) {
            delay(20_001L)
            Result.success(savedProfile)
        }

        assertTrue(result.isSuccess)
        assertEquals(savedProfile, result.getOrThrow())
    }

    @Test
    fun parentCoroutineCancellationIsPropagated() = runTest {
        try {
            withTimeout(1L) {
                saveDriverProfileWithPolicy(requireRemoteSave = true) {
                    awaitCancellation()
                }
            }
            throw AssertionError("Expected parent timeout cancellation to propagate")
        } catch (_: TimeoutCancellationException) {
            // The caller's timeout must not be converted into a save result.
        }
    }

    @Test
    fun cancellationFromProfileSaveIsPropagated() = runTest {
        val cancellation = CancellationException("profile save cancelled")

        try {
            saveDriverProfileWithPolicy(requireRemoteSave = true) {
                throw cancellation
            }
            throw AssertionError("Expected profile-save cancellation to propagate")
        } catch (actual: CancellationException) {
            assertEquals(cancellation.message, actual.message)
        }
    }
}
