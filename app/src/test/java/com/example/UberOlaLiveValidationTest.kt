package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.model.RideFilterConfig
import com.example.model.RidePlatform
import com.example.platform.LiveOlaAdapter
import com.example.platform.LiveUberAdapter
import com.example.repository.RidePreferencesRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UberOlaLiveValidationTest {
    private lateinit var context: Context
    private lateinit var prefs: RidePreferencesRepository

    @Before fun setup() {
        context = ApplicationProvider.getApplicationContext()
        java.io.File(context.filesDir, "datastore").deleteRecursively()
        prefs = RidePreferencesRepository(context)
    }

    @Test fun uberPackageIsStrictlySupported() {
        val adapter = LiveUberAdapter()
        assertTrue(adapter.isMatchingPackage("com.ubercab.driver"))
        assertFalse(adapter.isMatchingPackage("com.example.rideboss"))
    }

    @Test fun olaSupportsRepositoryAndObservedAlternatePackage() {
        val adapter = LiveOlaAdapter()
        assertTrue(adapter.isMatchingPackage("com.olacabs.partner"))
        assertTrue(adapter.isMatchingPackage("com.olacabs.oladriver"))
        assertFalse(adapter.isMatchingPackage("com.example.ola.fake"))
    }

    @Test fun ordinaryOlaScreenDoesNotValidateAsOffer() {
        val adapter = LiveOlaAdapter()
        assertNull(adapter.parseNodeTexts(listOf("Earnings", "Wallet", "Go online", "₹250", "1.2 km")))
    }

    @Test fun ordinaryUberScreenDoesNotValidateAsOffer() {
        val adapter = LiveUberAdapter()
        assertNull(adapter.parseNodeTexts(listOf("You're online", "Earnings activity", "Search for places")))
    }

    @Test fun uberTogglePersistsImmediately() = runTest {
        prefs.setPlatformEnabled(RidePlatform.UBER, false)
        assertFalse(prefs.filterConfig.first().uberEnabled)
        prefs.setPlatformEnabled(RidePlatform.UBER, true)
        assertTrue(prefs.filterConfig.first().uberEnabled)
    }

    @Test fun olaTogglePersistsImmediately() = runTest {
        prefs.setPlatformEnabled(RidePlatform.OLA, false)
        assertFalse(prefs.filterConfig.first().olaEnabled)
        prefs.setPlatformEnabled(RidePlatform.OLA, true)
        assertTrue(prefs.filterConfig.first().olaEnabled)
    }

    @Test fun savingGlobalFiltersPreservesUberAndOlaSelections() = runTest {
        prefs.setPlatformEnabled(RidePlatform.UBER, true)
        prefs.setPlatformEnabled(RidePlatform.OLA, true)
        val current = prefs.filterConfig.first()
        prefs.updateFilterConfig(current.copy(uberEnabled = true, olaEnabled = true))
        val saved = prefs.filterConfig.first()
        assertTrue(saved.uberEnabled)
        assertTrue(saved.olaEnabled)
    }

    @Test fun rapidoSelectionRemainsIndependent() = runTest {
        prefs.setPlatformEnabled(RidePlatform.RAPIDO, true)
        prefs.setPlatformEnabled(RidePlatform.UBER, false)
        prefs.setPlatformEnabled(RidePlatform.OLA, false)
        val saved: RideFilterConfig = prefs.filterConfig.first()
        assertTrue(saved.rapidoEnabled)
        assertFalse(saved.uberEnabled)
        assertFalse(saved.olaEnabled)
    }
}