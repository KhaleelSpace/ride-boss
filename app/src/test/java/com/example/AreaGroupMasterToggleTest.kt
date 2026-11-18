package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.model.DynamicFilterRule
import com.example.model.findDuplicateSubAreaConflict
import com.example.model.checkDuplicateSubAreaConflict
import com.example.model.isDuplicateSubArea
import com.example.model.parseBulkSubAreaNames
import com.example.model.GoToGroup
import com.example.model.NoGoGroup
import com.example.model.RideFilterConfig
import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.model.RuleDecision
import com.example.network.model.UserSettingsBackupDto
import com.example.repository.RidePreferencesRepository
import com.example.rules.RideRuleEngine
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AreaGroupMasterToggleTest {
    private val engine = RideRuleEngine()
    private val originalGoTo = listOf(
        GoToGroup(id = "go-1", name = "Going now", isEnabled = true,
            areas = listOf("Charminar", "Shalibanda"), createdAt = 100L),
        GoToGroup(id = "go-2", name = "Service centre", isEnabled = false,
            areas = listOf("LB Nagar"), createdAt = 101L),
        GoToGroup(id = "go-3", name = "Com/Sec Areas", isEnabled = true,
            areas = listOf("Secunderabad"), createdAt = 102L)
    )
    private val originalNoGo = listOf(
        NoGoGroup(id = "no-1", name = "H/OLD CITY", isEnabled = true,
            areas = listOf("Charminar", "Shalibanda"), createdAt = 200L),
        NoGoGroup(id = "no-2", name = "BP-RJNR SIDE", isEnabled = false,
            areas = listOf("LB Nagar"), createdAt = 201L),
        NoGoGroup(id = "no-3", name = "SC/OLD CITY", isEnabled = true,
            areas = listOf("Moghulpura"), createdAt = 202L)
    )
    private val config = RideFilterConfig(
        isMainFilterEnabled = true,
        additionalNormalFilters = emptyList(),
        extraAmountFilters = emptyList()
    )
    private fun ride(destination: String) = RideRuleInput(
        platform = RidePlatform.RAPIDO, fareInRupees = 120f,
        pickupDistanceKm = 0.5f, dropDistanceKm = 3f,
        pickupArea = "Falaknuma", dropArea = "$destination, Hyderabad"
    )
    private fun decide(
        input: RideRuleInput,
        settings: RideFilterConfig = config,
        go: List<GoToGroup> = originalGoTo,
        no: List<NoGoGroup> = emptyList()
    ) = engine.evaluateRide(input, settings, noGoAreas = no, goToGroups = go)

    @Test fun existingCustomersAndBackupsDefaultBothMastersOn() {
        assertTrue(RideFilterConfig().goToGroupsMasterEnabled)
        assertTrue(RideFilterConfig().noGoGroupsMasterEnabled)
        assertTrue(UserSettingsBackupDto().goToGroupsMasterEnabled)
        assertTrue(UserSettingsBackupDto().noGoGroupsMasterEnabled)
    }

    @Test fun goToOffIgnoresDestinationsButRestoresOriginalIndividualStatesOnReenable() {
        val unmatched = ride("Mehdipatnam")
        assertEquals("GO_TO_AREA_MISMATCH_RULE", decide(unmatched).appliedRule)
        val paused = config.copy(goToGroupsMasterEnabled = false)
        assertEquals(RuleDecision.ACCEPT, decide(unmatched, paused).decision)
        assertEquals("GO_TO_AREA_MISMATCH_RULE",
            decide(unmatched, paused.copy(goToGroupsMasterEnabled = true)).appliedRule)
        assertEquals(originalGoTo, originalGoTo.toList())
        assertEquals(listOf(true, false, true), originalGoTo.map { it.isEnabled })
        assertEquals(listOf("go-1", "go-2", "go-3"), originalGoTo.map { it.id })
        assertEquals(RuleDecision.ACCEPT, decide(ride("Charminar"), config).decision)
        // Inactive individual group stays inactive even when its master is ON.
        assertEquals("GO_TO_AREA_MISMATCH_RULE", decide(ride("LB Nagar"), config).appliedRule)
    }

    @Test fun noGoOffTemporarilyIgnoresOnlyItsGroupsAndReenableRestoresHardBlock() {
        val shared = ride("Charminar")
        assertEquals("NO_GO_AREA_RULE",
            decide(shared, config, go = originalGoTo, no = originalNoGo).appliedRule)
        val paused = config.copy(noGoGroupsMasterEnabled = false)
        assertEquals(RuleDecision.ACCEPT,
            decide(shared, paused, go = originalGoTo, no = originalNoGo).decision)
        assertEquals("NO_GO_AREA_RULE", decide(shared,
            paused.copy(noGoGroupsMasterEnabled = true), originalGoTo, originalNoGo).appliedRule)
        assertEquals(listOf(true, false, true), originalNoGo.map { it.isEnabled })
        assertEquals("GO_TO_AREA_MISMATCH_RULE",
            decide(ride("LB Nagar"), config, originalGoTo, originalNoGo).appliedRule)
    }

    @Test fun goToAndNoGoMastersAreIndependentAndNoGoPrecedenceIsPreserved() {
        val shared = ride("Charminar")
        assertEquals("NO_GO_AREA_RULE", decide(shared, config, originalGoTo, originalNoGo).appliedRule)
        assertEquals("NO_GO_AREA_RULE", decide(shared,
            config.copy(goToGroupsMasterEnabled = false), originalGoTo, originalNoGo).appliedRule)
        assertEquals(RuleDecision.ACCEPT, decide(shared,
            config.copy(noGoGroupsMasterEnabled = false), originalGoTo, originalNoGo).decision)
        assertEquals(RuleDecision.ACCEPT, decide(shared,
            config.copy(goToGroupsMasterEnabled = false, noGoGroupsMasterEnabled = false),
            originalGoTo, originalNoGo).decision)
        // NO GO OFF must not disable GO TO restrictions.
        assertEquals("GO_TO_AREA_MISMATCH_RULE", decide(ride("Mehdipatnam"),
            config.copy(noGoGroupsMasterEnabled = false), originalGoTo, originalNoGo).appliedRule)
    }

    @Test fun useFilterSettingsMatchesBeforeAndAfterMastersToggleWithoutCriteriaChanges() {
        val allowed = ride("Charminar")
        val before = decide(allowed, config).appliedRule
        val resumed = decide(allowed, config.copy(goToGroupsMasterEnabled = false)
            .copy(goToGroupsMasterEnabled = true)).appliedRule
        assertTrue(before.startsWith("GO_TO"))
        assertEquals(before, resumed)
        assertEquals(RuleDecision.ACCEPT, decide(allowed, config).decision)
        val configWithNormal = config.copy(isMainFilterEnabled = false,
            additionalNormalFilters = listOf(DynamicFilterRule("extra-normal", true, 110f, 1f, 8f)))
        assertEquals(RuleDecision.ACCEPT, decide(allowed, configWithNormal).decision)
        assertTrue(decide(allowed, configWithNormal).appliedRule.startsWith("GO_TO"))
    }

    @Test fun customAreaSettingsStayUnchangedWhenMasterOnAndAreSkippedOnlyWhenOff() {
        val custom = GoToGroup(id = "custom-1", name = "Custom", isEnabled = true,
            areas = listOf("Charminar"), overrideMinFare = true, minFareRupees = 150f)
        val list = listOf(custom)
        val candidate = ride("Charminar")
        assertEquals("MIN_FARE_FILTER_RULE",
            decide(candidate, config, list).appliedRule)
        assertEquals(RuleDecision.ACCEPT,
            decide(candidate, config.copy(goToGroupsMasterEnabled = false), list).decision)
        assertEquals("MIN_FARE_FILTER_RULE",
            decide(candidate, config.copy(goToGroupsMasterEnabled = false)
                .copy(goToGroupsMasterEnabled = true), list).appliedRule)
        assertEquals(list, listOf(custom))
    }

    @Test fun switchingMastersNeverChangesAreaIdsNamesOrderSubareasOrSwitches() {
        val storedGoTo = originalGoTo.map { it.copy(areas = it.areas.toList()) }
        val storedNoGo = originalNoGo.map { it.copy(areas = it.areas.toList()) }
        val disabled = config.copy(goToGroupsMasterEnabled = false, noGoGroupsMasterEnabled = false)
        decide(ride("Charminar"), disabled, storedGoTo, storedNoGo)
        decide(ride("Charminar"), config, storedGoTo, storedNoGo)
        assertEquals(originalGoTo, storedGoTo)
        assertEquals(originalNoGo, storedNoGo)
        assertEquals(originalGoTo.map { it.id }, storedGoTo.map { it.id })
        assertEquals(originalNoGo.map { it.name }, storedNoGo.map { it.name })
        assertEquals(originalNoGo.map { it.areas }, storedNoGo.map { it.areas })
        assertEquals(originalGoTo.map { it.areas }, storedGoTo.map { it.areas })
    }


    private val duplicateGoTo = GoToGroup(
        id = "go-shared", name = "GO TO Test", isEnabled = true, areas = listOf("Arafath Nagar")
    )
    private val duplicateNoGo = NoGoGroup(
        id = "no-shared", name = "H/OLD CITY", isEnabled = true, areas = listOf("Arafath Nagar")
    )

    @Test fun noGoMasterPausedAllowsGoToAreaFromIndividuallyEnabledNoGo() {
        val paused = config.copy(noGoGroupsMasterEnabled = false)
        assertTrue(duplicateNoGo.isEnabled)
        assertNull(findDuplicateSubAreaConflict(
            "Arafath Nagar", emptyList(), allNoGoGroups = listOf(duplicateNoGo),
            isCandidateGoTo = true, oppositeMasterEnabled = paused.noGoGroupsMasterEnabled
        ))
    }

    @Test fun noGoMasterOnStillBlocksGoToAreaFromEnabledNoGo() {
        val active = config.copy(noGoGroupsMasterEnabled = true)
        val conflict = findDuplicateSubAreaConflict(
            "Arafath Nagar", emptyList(), allNoGoGroups = listOf(duplicateNoGo),
            isCandidateGoTo = true, oppositeMasterEnabled = active.noGoGroupsMasterEnabled
        )
        assertNotNull(conflict)
        assertEquals("Already in NO GO · H/OLD CITY. Turn OFF first.", conflict?.userMessage)
    }

    @Test fun goToMasterPausedAllowsNoGoAreaFromIndividuallyEnabledGoTo() {
        val paused = config.copy(goToGroupsMasterEnabled = false)
        assertTrue(duplicateGoTo.isEnabled)
        assertNull(findDuplicateSubAreaConflict(
            "Arafath Nagar", emptyList(), allGoToGroups = listOf(duplicateGoTo),
            isCandidateGoTo = false, oppositeMasterEnabled = paused.goToGroupsMasterEnabled
        ))
    }

    @Test fun goToMasterOnStillBlocksNoGoAreaFromEnabledGoTo() {
        val active = config.copy(goToGroupsMasterEnabled = true)
        val conflict = findDuplicateSubAreaConflict(
            "Arafath Nagar", emptyList(), allGoToGroups = listOf(duplicateGoTo),
            isCandidateGoTo = false, oppositeMasterEnabled = active.goToGroupsMasterEnabled
        )
        assertNotNull(conflict)
        assertEquals("Already in GO TO · GO TO Test. Turn OFF first.", conflict?.userMessage)
    }

    @Test fun pausingMastersForEditingNeverAltersIndividualSwitchesOrAreaLists() {
        val originalsGo = listOf(duplicateGoTo, duplicateGoTo.copy(id = "disabled-go", isEnabled = false))
        val originalsNo = listOf(duplicateNoGo, duplicateNoGo.copy(id = "disabled-no", isEnabled = false))
        val paused = config.copy(goToGroupsMasterEnabled = false, noGoGroupsMasterEnabled = false)
        assertNull(findDuplicateSubAreaConflict(
            "Arafath Nagar", emptyList(), allNoGoGroups = originalsNo,
            isCandidateGoTo = true, oppositeMasterEnabled = paused.noGoGroupsMasterEnabled
        ))
        assertNull(findDuplicateSubAreaConflict(
            "Arafath Nagar", emptyList(), allGoToGroups = originalsGo,
            isCandidateGoTo = false, oppositeMasterEnabled = paused.goToGroupsMasterEnabled
        ))
        assertEquals(listOf(true, false), originalsGo.map { it.isEnabled })
        assertEquals(listOf(true, false), originalsNo.map { it.isEnabled })
        assertEquals(listOf("Arafath Nagar"), duplicateGoTo.areas)
        assertEquals(listOf("Arafath Nagar"), duplicateNoGo.areas)
        // Live NO GO hard block is unchanged once both masters are ON.
        val liveGo = duplicateGoTo.copy(areas = listOf("Charminar"))
        val liveNo = duplicateNoGo.copy(areas = listOf("Charminar"))
        assertEquals("NO_GO_AREA_RULE", decide(ride("Charminar"), config,
            listOf(liveGo), listOf(liveNo)).appliedRule)
    }

    @Test fun activeMasterPreservesCrossSideNormalizationAndDisabledGroupRules() {
        assertNotNull(findDuplicateSubAreaConflict(
            "  ARAFATH  nagar  ", emptyList(), allNoGoGroups = listOf(duplicateNoGo),
            isCandidateGoTo = true, oppositeMasterEnabled = true
        ))
        assertNotNull(findDuplicateSubAreaConflict(
            "ArafathNagar", emptyList(), allGoToGroups = listOf(duplicateGoTo),
            isCandidateGoTo = false, oppositeMasterEnabled = true
        ))
        assertNull(findDuplicateSubAreaConflict(
            "Arafath Nagar", emptyList(),
            allNoGoGroups = listOf(duplicateNoGo.copy(isEnabled = false)),
            isCandidateGoTo = true, oppositeMasterEnabled = true
        ))
        assertNull(findDuplicateSubAreaConflict(
            "Arafath Nagar", emptyList(),
            allGoToGroups = listOf(duplicateGoTo.copy(isEnabled = false)),
            isCandidateGoTo = false, oppositeMasterEnabled = true
        ))
        // Even with the opposite side paused, duplicates within the current group stay blocked.
        assertNotNull(findDuplicateSubAreaConflict(
            "arafath nagar", listOf("Arafath Nagar"),
            isCandidateGoTo = true, oppositeMasterEnabled = false
        ))
        assertFalse(isDuplicateSubArea(
            "Arafath Nagar", emptyList(), allNoGoGroups = listOf(duplicateNoGo),
            isCandidateGoTo = true, oppositeMasterEnabled = false
        ))
        assertNull(checkDuplicateSubAreaConflict(
            "Arafath Nagar", emptyList(), allGoToGroups = listOf(duplicateGoTo),
            isCandidateGoTo = false, oppositeMasterEnabled = false
        ))
    }

    @Test fun bulkAddAndSaveAllowsPausedOppositeOverlapButRejectsCurrentGroupDuplicates() {
        val paused = config.copy(noGoGroupsMasterEnabled = false)
        var groupAreas = listOf("Charminar")
        val incoming = parseBulkSubAreaNames("Arafath Nagar, ARAfath  Nagar - Falaknuma")
        var skipped = 0
        incoming.forEach { candidate ->
            if (findDuplicateSubAreaConflict(
                    candidate, groupAreas, allNoGoGroups = listOf(duplicateNoGo),
                    isCandidateGoTo = true, oppositeMasterEnabled = paused.noGoGroupsMasterEnabled
                ) == null) {
                groupAreas = groupAreas + candidate
            } else {
                skipped += 1
            }
        }
        assertEquals(1, skipped)
        val saved = duplicateGoTo.copy(areas = groupAreas)
        assertEquals(listOf("Charminar", "Arafath Nagar", "Falaknuma"), saved.areas)
        assertTrue(duplicateNoGo.isEnabled)
        assertEquals(listOf("Arafath Nagar"), duplicateNoGo.areas)
    }

    @Test fun mastersPersistIndependentlyThroughRestartEquivalentAndExistingBackupRestore() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val repository = RidePreferencesRepository(context)
        repository.setGoToGroupsMasterEnabled(false)
        repository.setNoGoGroupsMasterEnabled(false)
        val reloaded = RidePreferencesRepository(context).filterConfig.first()
        assertFalse(reloaded.goToGroupsMasterEnabled)
        assertFalse(reloaded.noGoGroupsMasterEnabled)
        val snapshot = repository.createBackupSnapshot()
        assertFalse(snapshot.goToGroupsMasterEnabled)
        assertFalse(snapshot.noGoGroupsMasterEnabled)
        repository.setGoToGroupsMasterEnabled(true)
        repository.setNoGoGroupsMasterEnabled(true)
        repository.restoreBackupSnapshot(snapshot)
        val restored = RidePreferencesRepository(context).filterConfig.first()
        assertFalse(restored.goToGroupsMasterEnabled)
        assertFalse(restored.noGoGroupsMasterEnabled)
        assertEquals(snapshot.goToGroupsMasterEnabled, restored.goToGroupsMasterEnabled)
        assertEquals(snapshot.noGoGroupsMasterEnabled, restored.noGoGroupsMasterEnabled)
    }

    @Test fun oldBackupsOmittingMasterFieldsRestoreOnWithoutSchemaChange() = runBlocking {
        val adapter = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
            .adapter(UserSettingsBackupDto::class.java)
        val legacy = adapter.fromJson("""{"mainFilterEnabled":true}""")
            ?: error("Legacy settings did not parse")
        assertTrue(legacy.goToGroupsMasterEnabled)
        assertTrue(legacy.noGoGroupsMasterEnabled)
        val context: Context = ApplicationProvider.getApplicationContext()
        val repo = RidePreferencesRepository(context)
        repo.setGoToGroupsMasterEnabled(false)
        repo.setNoGoGroupsMasterEnabled(false)
        repo.restoreBackupSnapshot(legacy)
        val saved = RidePreferencesRepository(context).filterConfig.first()
        assertTrue(saved.goToGroupsMasterEnabled)
        assertTrue(saved.noGoGroupsMasterEnabled)
    }
}
