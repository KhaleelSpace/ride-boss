package com.example

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import com.example.repository.RidePreferencesRepository
import com.example.repository.dataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AcceptedOrderVoicePreferencesTest {
    private lateinit var context: Context
    private lateinit var repository: RidePreferencesRepository

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        context.dataStore.edit { it.clear() }
        repository = RidePreferencesRepository(context)
    }

    @Test
    fun acceptedOrderVoiceDefaultsOffAndEnglishWithoutChangingRideFilters() = runBlocking {
        val originalFilters = repository.filterConfig.first()

        assertFalse(repository.acceptedOrderVoiceEnabled.first())
        assertEquals("en", repository.acceptedOrderVoiceLanguage.first())

        repository.setAcceptedOrderVoiceEnabled(true)
        repository.setAcceptedOrderVoiceLanguage("hi")

        assertTrue(repository.acceptedOrderVoiceEnabled.first())
        assertEquals("hi", repository.acceptedOrderVoiceLanguage.first())
        assertEquals(originalFilters, repository.filterConfig.first())
    }

    @Test
    fun acceptedOrderVoiceSettingsSurviveBackupAndRestore() = runBlocking {
        repository.setAcceptedOrderVoiceEnabled(true)
        repository.setAcceptedOrderVoiceLanguage("te")

        val snapshot = repository.createBackupSnapshot()
        repository.setAcceptedOrderVoiceEnabled(false)
        repository.setAcceptedOrderVoiceLanguage("en")
        repository.restoreBackupSnapshot(snapshot)

        assertTrue(repository.acceptedOrderVoiceEnabled.first())
        assertEquals("te", repository.acceptedOrderVoiceLanguage.first())
    }

    @Test
    fun unsupportedVoiceLanguageIsNormalizedToEnglish() = runBlocking {
        repository.setAcceptedOrderVoiceLanguage("fr")
        assertEquals("en", repository.acceptedOrderVoiceLanguage.first())
    }
}
