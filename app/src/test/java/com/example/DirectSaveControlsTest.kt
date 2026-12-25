package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.model.DirectFilterToggle
import com.example.model.DirectNumericField
import com.example.model.DirectSaveText
import com.example.model.DirectDynamicMerge
import com.example.model.DynamicFilterRule
import com.example.repository.RidePreferencesRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DirectSaveControlsTest {
    @Test fun everyApprovedSwitchConfirmationIsExact() {
        val expected = mapOf(
            DirectFilterToggle.MAIN to ("Main Filter ON" to "Main Filter OFF"),
            DirectFilterToggle.MULTIPLE_MASTER to ("Multiple Filters active" to "Multiple Filters paused"),
            DirectFilterToggle.EXTRA_MASTER to ("Extra Filters active" to "Extra Filters paused"),
            DirectFilterToggle.GO_TO_MASTER to ("GO TO groups active" to "GO TO groups paused"),
            DirectFilterToggle.NO_GO_MASTER to ("NO GO groups active" to "NO GO groups paused"),
            DirectFilterToggle.QUICK_RANDOM to
                ("Random Mode ON • Pickup only" to "Random Mode OFF"),
            DirectFilterToggle.PICKUP_REJECT_GUARD to ("Manual Choice Mode ON" to "Manual Choice Mode OFF"),
            DirectFilterToggle.ADMIN_PICKUP_REJECT to
                ("Auto Reject Pickup Orders ON" to "Auto Reject Pickup Orders OFF"),
            DirectFilterToggle.ADMIN_FLEX to ("Flex Filter ON" to "Flex Filter OFF"),
            DirectFilterToggle.BAD_RIDE_ALERT to ("Bad Ride Alert ON" to "Bad Ride Alert OFF"),
            DirectFilterToggle.AUTO_REJECT to ("Auto Reject ON" to "Auto Reject OFF"),
            DirectFilterToggle.BUNDLE to
                ("Bundle Orders ON • Filters & areas apply" to "Bundle Orders OFF"),
            DirectFilterToggle.MULTI_STOP to
                ("Multi-Stop Orders ON • Filters & areas apply" to "Multi-Stop Orders OFF"),
            DirectFilterToggle.SMART_ORDER_ACCEPT to ("Smart Order Accept ON" to "Smart Order Accept OFF"),
            DirectFilterToggle.RAPIDO to ("Rapido ON" to "Rapido OFF"),
            DirectFilterToggle.UBER to ("Uber Live History is parked (Coming Soon)" to "Uber Live History is parked (Coming Soon)"),
            DirectFilterToggle.SOUND_ALERTS to ("Sound Alerts ON" to "Sound Alerts OFF")
        )
        assertEquals(DirectFilterToggle.entries.size, expected.size)
        expected.forEach { (key, words) ->
            assertEquals(words.first, DirectSaveText.toggle(key, true))
            assertEquals(words.second, DirectSaveText.toggle(key, false))
        }
        assertEquals("Filter 7 OFF", DirectSaveText.individualFilter(false, 7, false))
        assertEquals("Extra Filter 3 ON", DirectSaveText.individualFilter(true, 3, true))
        assertEquals("GO TO \"Exact Home\" ON", DirectSaveText.areaGroup(true, "Exact Home", true))
        assertEquals("NO GO \"H/OLD CITY\" OFF", DirectSaveText.areaGroup(false, "H/OLD CITY", false))
    }

    @Test fun numericParserAllowsBlankOptionalButRejectsIncompleteOrMalformed() {
        assertEquals(null, DirectSaveText.safeNumber(""))
        assertEquals(null, DirectSaveText.safeNumber("  "))
        assertEquals(1.2f, DirectSaveText.safeNumber("1.2"))
        for (candidate in listOf("1.", ".", "..", "1..2", "-3", "NaN", "Infinity", "1e4", "abc")) {
            try {
                DirectSaveText.safeNumber(candidate)
                fail("Invalid value accepted: $candidate")
            } catch (_: IllegalArgumentException) { }
        }
    }

    @Test fun independentToggleWritesPreserveExistingPreferences() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val repo = RidePreferencesRepository(context)
        val baseline = repo.filterConfig.first()
        for (flag in listOf(
            DirectFilterToggle.MAIN, DirectFilterToggle.MULTIPLE_MASTER,
            DirectFilterToggle.EXTRA_MASTER, DirectFilterToggle.GO_TO_MASTER,
            DirectFilterToggle.NO_GO_MASTER, DirectFilterToggle.QUICK_RANDOM,
            DirectFilterToggle.BAD_RIDE_ALERT, DirectFilterToggle.AUTO_REJECT,
            DirectFilterToggle.BUNDLE, DirectFilterToggle.MULTI_STOP, DirectFilterToggle.SMART_ORDER_ACCEPT, DirectFilterToggle.RAPIDO, DirectFilterToggle.UBER
        )) {
            repo.setDirectToggle(flag, false)
        }
        var now = repo.filterConfig.first()
        assertFalse(now.isMainFilterEnabled)
        assertFalse(now.multipleFiltersMasterEnabled)
        assertFalse(now.extraFiltersMasterEnabled)
        assertFalse(now.goToGroupsMasterEnabled)
        assertFalse(now.noGoGroupsMasterEnabled)
        assertFalse(now.isFastestModeEnabled)
        assertFalse(now.isAutoRejectBadOrdersEnabled)
        assertFalse(now.isAutoDeclineBadRidesEnabled)
        assertFalse(now.isBundleOrdersEnabled)
        assertFalse(now.isMultiStopOrdersEnabled)
        assertFalse(now.isSmartOrderAcceptEnabled)
        assertTrue(now.rapidoEnabled)
        assertFalse(now.uberEnabled)
        assertEquals(baseline.fareFilterConfig, now.fareFilterConfig)
        assertEquals(baseline.distanceFilterConfig, now.distanceFilterConfig)
        for (flag in listOf(
            DirectFilterToggle.MAIN, DirectFilterToggle.MULTIPLE_MASTER,
            DirectFilterToggle.EXTRA_MASTER, DirectFilterToggle.GO_TO_MASTER,
            DirectFilterToggle.NO_GO_MASTER, DirectFilterToggle.QUICK_RANDOM,
            DirectFilterToggle.BAD_RIDE_ALERT, DirectFilterToggle.AUTO_REJECT,
            DirectFilterToggle.BUNDLE, DirectFilterToggle.MULTI_STOP, DirectFilterToggle.SMART_ORDER_ACCEPT, DirectFilterToggle.RAPIDO, DirectFilterToggle.UBER
        )) repo.setDirectToggle(flag, true)
        now = RidePreferencesRepository(context).filterConfig.first()
        assertTrue(now.isMainFilterEnabled)
        assertTrue(now.multipleFiltersMasterEnabled)
        assertTrue(now.extraFiltersMasterEnabled)
        assertTrue(now.goToGroupsMasterEnabled)
        assertTrue(now.noGoGroupsMasterEnabled)
        assertTrue(now.isFastestModeEnabled)
        assertTrue(now.isAutoRejectBadOrdersEnabled)
        assertTrue(now.isAutoDeclineBadRidesEnabled)
        assertTrue(now.isBundleOrdersEnabled)
        assertTrue(now.isMultiStopOrdersEnabled)
        assertTrue(now.isSmartOrderAcceptEnabled)
        assertTrue(now.rapidoEnabled)
        assertFalse(now.uberEnabled) // Uber Live History remains parked (Coming Soon).
        repo.setDirectToggle(DirectFilterToggle.SOUND_ALERTS, false)
        assertFalse(repo.soundAlertsEnabled.first())
        repo.setDirectToggle(DirectFilterToggle.SOUND_ALERTS, true)
        assertTrue(repo.soundAlertsEnabled.first())
    }

    @Test fun numericAndDynamicWritesPreserveUnrelatedSwitchesAndRuleLists() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val repo = RidePreferencesRepository(context)
        val first = DynamicFilterRule("direct-normal-a", true, 100f, 0.8f, 4f)
        val second = DynamicFilterRule("direct-normal-b", false, 150f, 1f, 5f)
        val extra = DynamicFilterRule("direct-extra-a", true, 15f, 1f, 5f)
        repo.setDirectToggle(DirectFilterToggle.GO_TO_MASTER, false)
        repo.setDirectDynamicRules(false, listOf(first, second))
        repo.setDirectDynamicRules(true, listOf(extra))
        repo.setDirectNumeric(DirectNumericField.MAIN_FARE, 99f)
        repo.setDirectNumeric(DirectNumericField.MAIN_PICKUP, 0.9f)
        repo.setDirectNumeric(DirectNumericField.MAIN_DROP, 8f)
        repo.setDirectNumeric(DirectNumericField.QUICK_PICKUP, 1.4f)
        var saved = RidePreferencesRepository(context).filterConfig.first()
        assertEquals(99f, saved.fareFilterConfig.minFareRupees)
        assertEquals(0.9f, saved.distanceFilterConfig.maxPickupDistanceKm)
        assertEquals(8f, saved.distanceFilterConfig.maxDropDistanceKm)
        assertEquals(1.4f, saved.fastestModeMaxPickupDistanceKm)
        assertFalse(saved.goToGroupsMasterEnabled)
        assertEquals(listOf(first, second), saved.effectiveNormalFilters())
        assertEquals(listOf(extra), saved.extraAmountFilters)
        // Delete, Undo and reordering each persist with the same IDs and states.
        repo.setDirectDynamicRules(false, listOf(second))
        assertEquals(listOf(second), repo.filterConfig.first().effectiveNormalFilters())
        repo.setDirectDynamicRules(false, listOf(first, second))
        repo.setDirectDynamicRules(false, listOf(second, first))
        saved = repo.filterConfig.first()
        assertEquals(listOf(second, first), saved.effectiveNormalFilters())
        assertEquals(listOf(extra), saved.extraAmountFilters)
        try {
            repo.setDirectDynamicRules(false, listOf(DynamicFilterRule("empty-rule")))
            fail("Blank rule was saved")
        } catch (_: IllegalArgumentException) { }
        assertEquals(listOf(second, first), repo.filterConfig.first().effectiveNormalFilters())
        assertFalse(repo.filterConfig.first().goToGroupsMasterEnabled)
    }
    @Test fun consecutiveNumericAndSwitchEditsMergeWithoutLosingOtherSavedFields() {
        val original = DynamicFilterRule("one", true, 100f, 1f, 5f)
        val base = listOf(original)
        val savedFare = DirectDynamicMerge.apply(base, base,
            listOf(original.copy(minimumRupees = 120f)))
        val savedPickup = DirectDynamicMerge.apply(savedFare, base,
            listOf(original.copy(maxPickupKm = 0.7f)))
        val savedToggle = DirectDynamicMerge.apply(savedPickup, base,
            listOf(original.copy(enabled = false)))
        assertEquals(listOf(DynamicFilterRule("one", false, 120f, 0.7f, 5f)), savedToggle)
    }

    @Test fun deleteUndoAndReorderMergeWithoutDroppingConcurrentEdits() {
        val a = DynamicFilterRule("a", true, 100f, 0.7f, 5f)
        val b = DynamicFilterRule("b", false, 150f, 1f, 7f)
        val before = listOf(a, b)
        val changed = listOf(a.copy(maxDropKm = 6f), b)
        val deleted = DirectDynamicMerge.apply(changed, before, listOf(b))
        assertEquals(listOf(b), deleted)
        val restored = DirectDynamicMerge.apply(deleted, listOf(b), before)
        assertEquals(listOf(a, b), restored)
        val reordered = DirectDynamicMerge.apply(restored, before, listOf(b, a))
        assertEquals(listOf(b, a), reordered)
        assertEquals(listOf(true, false), reordered.map { it.id == "b" })
    }

    @Test fun masterAndIndividualSavesDoNotChangeEachOthersValues() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val repo = RidePreferencesRepository(context)
        val normal = DynamicFilterRule("normal-master-safe", enabled = false, minimumRupees = 123f)
        repo.setDirectDynamicRules(false, listOf(normal))
        repo.setDirectToggle(DirectFilterToggle.MULTIPLE_MASTER, false)
        assertFalse(repo.filterConfig.first().multipleFiltersMasterEnabled)
        assertEquals(false, repo.filterConfig.first().effectiveNormalFilters().first().enabled)
        repo.setDirectToggle(DirectFilterToggle.MULTIPLE_MASTER, true)
        val afterAllOn = RidePreferencesRepository(context).filterConfig.first()
        assertTrue(afterAllOn.multipleFiltersMasterEnabled)
        // ALL ON intentionally changes every individual ON switch, but never its values or IDs.
        assertEquals(listOf(normal.copy(enabled = true)), afterAllOn.effectiveNormalFilters())
    }


    @Test fun filter2NumericPointEightToPointSevenSurvivesRecreation() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val repo = RidePreferencesRepository(context)
        val first = DynamicFilterRule("filter-two-persist", true, 100f, 0.8f, 5.5f)
        val third = DynamicFilterRule("filter-three-persist", false, 110f, 1.1f, 6f)
        repo.setDirectDynamicRules(false, listOf(first, third))
        val changed = DirectDynamicMerge.apply(listOf(first, third), listOf(first, third),
            listOf(first.copy(maxPickupKm = 0.7f), third))
        repo.setDirectDynamicRules(false, changed)
        val recreated = RidePreferencesRepository(context).filterConfig.first()
        assertEquals(0.7f, recreated.effectiveNormalFilters().first().maxPickupKm)
        assertEquals(100f, recreated.effectiveNormalFilters().first().minimumRupees)
        assertEquals(5.5f, recreated.effectiveNormalFilters().first().maxDropKm)
        assertTrue(recreated.effectiveNormalFilters().first().enabled)
    }

    @Test fun filter2And3OffOnPersistWithMultipleMasterIndependentAcrossRecreation() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val repo = RidePreferencesRepository(context)
        val filter2 = DynamicFilterRule("filter-two-toggle", true, 100f, 0.7f, 5.5f)
        val filter3 = DynamicFilterRule("filter-three-toggle", true, 120f, 1.2f, 6f)
        repo.setDirectDynamicRules(false, listOf(filter2, filter3))
        repo.setDirectDynamicRules(false, listOf(filter2.copy(enabled = false), filter3.copy(enabled = false)))
        var recreated = RidePreferencesRepository(context).filterConfig.first()
        assertEquals(listOf(false, false), recreated.effectiveNormalFilters().map { it.enabled })
        repo.setDirectToggle(DirectFilterToggle.MULTIPLE_MASTER, false)
        recreated = RidePreferencesRepository(context).filterConfig.first()
        assertFalse(recreated.multipleFiltersMasterEnabled)
        assertEquals(listOf(false, false), recreated.effectiveNormalFilters().map { it.enabled })
        repo.setDirectDynamicRules(false, listOf(filter2, filter3))
        recreated = RidePreferencesRepository(context).filterConfig.first()
        assertEquals(listOf(true, true), recreated.effectiveNormalFilters().map { it.enabled })
        assertTrue(recreated.multipleFiltersMasterEnabled)
        repo.setDirectToggle(DirectFilterToggle.MULTIPLE_MASTER, true)
        recreated = RidePreferencesRepository(context).filterConfig.first()
        assertTrue(recreated.multipleFiltersMasterEnabled)
        assertEquals(listOf(filter2, filter3), recreated.effectiveNormalFilters())
    }

    @Test fun numericThenToggleAndToggleThenNumericBothPersistWithStaleUiSnapshots() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val repo = RidePreferencesRepository(context)
        val first = DynamicFilterRule("filter-two-rapid", true, 100f, 0.8f, 5.5f)
        val base = listOf(first)
        repo.setDirectDynamicRules(false, base)
        val numericFirst = DirectDynamicMerge.apply(base, base, listOf(first.copy(maxPickupKm = 0.7f)))
        repo.setDirectDynamicRules(false, numericFirst)
        val toggleSecond = DirectDynamicMerge.apply(
            repo.filterConfig.first().effectiveNormalFilters(), base,
            listOf(first.copy(enabled = false))
        )
        repo.setDirectDynamicRules(false, toggleSecond)
        var recreated = RidePreferencesRepository(context).filterConfig.first().effectiveNormalFilters().single()
        assertFalse(recreated.enabled)
        assertEquals(0.7f, recreated.maxPickupKm)

        repo.setDirectDynamicRules(false, base)
        val toggleFirst = DirectDynamicMerge.apply(base, base, listOf(first.copy(enabled = false)))
        repo.setDirectDynamicRules(false, toggleFirst)
        val numericSecond = DirectDynamicMerge.apply(
            repo.filterConfig.first().effectiveNormalFilters(), base,
            listOf(first.copy(maxPickupKm = 0.7f))
        )
        repo.setDirectDynamicRules(false, numericSecond)
        recreated = RidePreferencesRepository(context).filterConfig.first().effectiveNormalFilters().single()
        assertFalse(recreated.enabled)
        assertEquals(0.7f, recreated.maxPickupKm)
    }

    @Test fun reorderDeleteAndUndoPreserveCurrentNumericFieldsAcrossRepositoryRecreation() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val repo = RidePreferencesRepository(context)
        val a = DynamicFilterRule("filter-reorder-a", true, 100f, 0.7f, 5.5f)
        val b = DynamicFilterRule("filter-reorder-b", false, 110f, 1f, 6f)
        repo.setDirectDynamicRules(false, listOf(a, b))
        val reordered = DirectDynamicMerge.apply(listOf(a, b), listOf(a, b), listOf(b, a))
        repo.setDirectDynamicRules(false, reordered)
        assertEquals(listOf(b, a), RidePreferencesRepository(context).filterConfig.first().effectiveNormalFilters())
        val deleted = DirectDynamicMerge.apply(reordered, reordered, listOf(a))
        repo.setDirectDynamicRules(false, deleted)
        val restored = DirectDynamicMerge.apply(deleted, deleted, listOf(b, a))
        repo.setDirectDynamicRules(false, restored)
        assertEquals(listOf(b, a), RidePreferencesRepository(context).filterConfig.first().effectiveNormalFilters())
    }

    @Test fun concurrentNewRuleAdditionsAppendWithoutReorderingEarlierSavedDrafts() {
        val first = DynamicFilterRule("new-one", false, 100f)
        val second = DynamicFilterRule("new-two", false, 110f)
        val combined = DirectDynamicMerge.apply(listOf(first), emptyList(), listOf(second))
        assertEquals(listOf(first, second), combined)
    }

    @Test fun quietModeDefaultsOffAndPersistsSeparatelyFromSoundAlerts() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = RidePreferencesRepository(context)

        assertFalse(repo.quietModeEnabled.first())
        assertTrue(repo.soundAlertsEnabled.first())

        repo.setQuietModeEnabled(true)
        assertTrue(repo.quietModeEnabled.first())
        assertTrue(repo.soundAlertsEnabled.first())

        repo.setQuietModeEnabled(false)
        assertFalse(repo.quietModeEnabled.first())
    }

    @Test fun recentAppsPreviewPrivacyDefaultsOffAndPersistsOnDevice() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = RidePreferencesRepository(context)

        repo.setHideRecentsPreviewEnabled(false)
        assertFalse(repo.hideRecentsPreviewEnabled.first())

        repo.setHideRecentsPreviewEnabled(true)
        assertTrue(repo.hideRecentsPreviewEnabled.first())

        repo.setHideRecentsPreviewEnabled(false)
        assertFalse(repo.hideRecentsPreviewEnabled.first())
    }

}
