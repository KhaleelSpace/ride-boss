package com.example

import com.example.model.AreaGroupSearchSide
import com.example.model.GoToGroup
import com.example.model.NoGoGroup
import com.example.model.RideFilterConfig
import com.example.model.SavedAreaConflictKind
import com.example.model.auditSavedAreaConflicts
import com.example.model.findAreaGroupSaveConflict
import com.example.model.findDuplicateSubAreaConflict
import com.example.model.findMasterResumeConflict
import com.example.model.findAreaGroupSearchMatches
import com.example.model.masterResumeConflictMessage
import com.example.model.areaActivationConflictMessage
import com.example.model.countAllGroupsEnableConflictPairs
import com.example.model.AREAS_VALIDATION_NOTICE_MS
import com.example.model.isAreasValidationNotice
import com.example.model.parseBulkSubAreaNames
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Editing-only validation. Never rewrites saved groups or alters live ride precedence. */
class AreaDuplicateConflictAuditTest {
    private val go = GoToGroup(id = "g1", name = "Old GO", isEnabled = true,
        areas = listOf("Yakutpura", "Dabeerpura"))
    private val no = NoGoGroup(id = "n1", name = "Old NO", isEnabled = true,
        areas = listOf("Yakutpura", "Rein Bazar"))

    @Test fun a_sameGoToDuplicateIsAdvisory() {
        val existing = go.copy(isEnabled = false)
        val conflict = findDuplicateSubAreaConflict(
            "  YAKUTPURA ", emptyList(), allGoToGroups = listOf(existing),
            isCandidateGoTo = true, oppositeMasterEnabled = false
        )
        assertEquals("Already in GO TO · Old GO. You can still add it here.", conflict?.userMessage)
    }

    @Test fun b_sameNoGoDuplicateIsAdvisory() {
        val existing = no.copy(isEnabled = false)
        val conflict = findDuplicateSubAreaConflict(
            "rein   bazar", emptyList(), allNoGoGroups = listOf(existing),
            isCandidateGoTo = false, oppositeMasterEnabled = false
        )
        assertEquals("Already in NO GO · Old NO. You can still add it here.", conflict?.userMessage)
    }

    @Test fun c_goToAdditionAllowsActiveNoGoOverlapWithPriorityAdvisory() {
        val conflict = findDuplicateSubAreaConflict(
            "Yakutpura", emptyList(), allNoGoGroups = listOf(no),
            isCandidateGoTo = true, oppositeMasterEnabled = true
        )
        assertNotNull(conflict)
        assertFalse(conflict!!.isBlocking)
        assertEquals("Also in NO GO · Old NO. NO GO takes priority.", conflict.userMessage)
    }

    @Test fun d_goToAdditionAllowedWhileNoGoMasterPaused() {
        assertNull(findDuplicateSubAreaConflict(
            "Yakutpura", emptyList(), allNoGoGroups = listOf(no),
            isCandidateGoTo = true, oppositeMasterEnabled = false
        ))
    }

    @Test fun e_noGoAdditionAllowsActiveGoToOverlapWithPriorityAdvisory() {
        val conflict = findDuplicateSubAreaConflict(
            "Dabeerpura", emptyList(), allGoToGroups = listOf(go),
            isCandidateGoTo = false, oppositeMasterEnabled = true
        )
        assertNotNull(conflict)
        assertFalse(conflict!!.isBlocking)
        assertEquals("Also in GO TO · Old GO. NO GO takes priority.", conflict.userMessage)
    }

    @Test fun f_noGoAdditionAllowedWhileGoToMasterPaused() {
        assertNull(findDuplicateSubAreaConflict(
            "Dabeerpura", emptyList(), allGoToGroups = listOf(go),
            isCandidateGoTo = false, oppositeMasterEnabled = false
        ))
    }

    @Test fun g_resumeEitherMasterBlockedWhenBothSidesWouldBecomeActive() {
        val noResume = findMasterResumeConflict(
            AreaGroupSearchSide.NO_GO, listOf(go), listOf(no),
            RideFilterConfig(goToGroupsMasterEnabled = true, noGoGroupsMasterEnabled = false)
        )
        val goResume = findMasterResumeConflict(
            AreaGroupSearchSide.GO_TO, listOf(go), listOf(no),
            RideFilterConfig(goToGroupsMasterEnabled = false, noGoGroupsMasterEnabled = true)
        )
        assertEquals(SavedAreaConflictKind.CROSS_SIDE_DUPLICATE, noResume?.kind)
        assertEquals(SavedAreaConflictKind.CROSS_SIDE_DUPLICATE, goResume?.kind)
        assertTrue(masterResumeConflictMessage(noResume!!).contains("Old GO"))
        assertTrue(masterResumeConflictMessage(noResume).contains("Old NO"))
    }

    @Test fun h_resumeAllowedWithoutActiveOverlapOrWhileOtherMasterPaused() {
        val noOverlap = no.copy(areas = listOf("Rein Bazar"))
        val paused = RideFilterConfig(goToGroupsMasterEnabled = false, noGoGroupsMasterEnabled = false)
        assertNull(findMasterResumeConflict(AreaGroupSearchSide.GO_TO,
            listOf(go), listOf(no), paused))
        assertNull(findMasterResumeConflict(AreaGroupSearchSide.NO_GO,
            listOf(go), listOf(no), paused))
        assertNull(findMasterResumeConflict(AreaGroupSearchSide.NO_GO,
            listOf(go), listOf(noOverlap), paused.copy(goToGroupsMasterEnabled = true)))
        assertNull(findMasterResumeConflict(AreaGroupSearchSide.NO_GO,
            listOf(go), listOf(no.copy(isEnabled = false)),
            paused.copy(goToGroupsMasterEnabled = true)))
    }

    @Test fun i_editOwnerIsExcludedAndUnchangedLegacyDuplicatesMayStillBeSaved() {
        val otherGoTo = go.copy(id = "g2", name = "Second GO")
        val legacy = listOf(go, otherGoTo)
        assertNotNull(findDuplicateSubAreaConflict(
            "Yakutpura", emptyList(), allGoToGroups = legacy.filter { it.id != go.id },
            isCandidateGoTo = true
        ))
        assertNull(findDuplicateSubAreaConflict(
            "Dabeerpura", listOf("Dabeerpura"),
            allGoToGroups = emptyList(), excludeOriginalName = "Dabeerpura",
            isCandidateGoTo = true
        ))
        assertNull(findAreaGroupSaveConflict(
            go.areas, go.areas, allGoToGroups = listOf(otherGoTo),
            isCandidateGoTo = true, oppositeMasterEnabled = false
        ))
    }

    @Test fun j_bulkPasteAndSaveAllowActiveCrossSideOverlapButBlockCurrentGroupDuplicates() {
        val existingGo = go.copy(areas = listOf("Dabeerpura"))
        var draft = listOf("Charminar")
        val candidates = parseBulkSubAreaNames("Yakutpura, Dabeerpura, Rein Bazar - yakutpura")
        var skipped = 0
        for (area in candidates) {
            val conflict = findDuplicateSubAreaConflict(
                area, draft, allGoToGroups = listOf(existingGo),
                allNoGoGroups = listOf(no), isCandidateGoTo = true,
                oppositeMasterEnabled = false
            )
            if (conflict?.isBlocking != true) draft = draft + area else skipped++
        }
        assertEquals(1, skipped)
        assertEquals(listOf("Charminar", "Yakutpura", "Dabeerpura", "Rein Bazar"), draft)
        assertNull(findAreaGroupSaveConflict(
            draft, listOf("Charminar"), allGoToGroups = listOf(existingGo),
            allNoGoGroups = listOf(no), isCandidateGoTo = true,
            oppositeMasterEnabled = false
        ))
        assertNull(findAreaGroupSaveConflict(
            draft, listOf("Charminar"), allGoToGroups = listOf(existingGo),
            allNoGoGroups = listOf(no), isCandidateGoTo = true,
            oppositeMasterEnabled = true
        ))
        assertNull(findAreaGroupSaveConflict(
            listOf("Charminar", "Dabeerpura"), listOf("Charminar"),
            allGoToGroups = listOf(existingGo), isCandidateGoTo = true,
            oppositeMasterEnabled = false
        ))
    }

    @Test fun k_legacyAuditListsEveryOwnerAndDoesNotRewriteSavedGroups() {
        val goSecond = go.copy(id = "g2", name = "Second GO", isEnabled = false,
            areas = listOf("YAKUTPURA", "Rein Bazar"))
        val noSecond = no.copy(id = "n2", name = "Second NO", isEnabled = false,
            areas = listOf("reIn   bAzaR"))
        val beforeGo = listOf(go, goSecond)
        val beforeNo = listOf(no, noSecond)
        val state = RideFilterConfig(goToGroupsMasterEnabled = true, noGoGroupsMasterEnabled = false)
        val conflicts = auditSavedAreaConflicts(beforeGo, beforeNo, state)
        assertEquals(1, conflicts.count { it.kind == SavedAreaConflictKind.GO_TO_DUPLICATE })
        assertEquals(1, conflicts.count { it.kind == SavedAreaConflictKind.NO_GO_DUPLICATE })
        assertTrue(conflicts.any { it.kind == SavedAreaConflictKind.CROSS_SIDE_DUPLICATE &&
            it.areaName.equals("Yakutpura", ignoreCase = true) })
        assertTrue(conflicts.any { it.kind == SavedAreaConflictKind.CROSS_SIDE_DUPLICATE &&
            it.areaName.equals("Rein Bazar", ignoreCase = true) })
        val owners = conflicts.first { it.kind == SavedAreaConflictKind.GO_TO_DUPLICATE }.owners
        assertEquals(listOf("Old GO", "Second GO"), owners.map { it.groupName })
        assertEquals(listOf(true, false), owners.map { it.isEnabled })
        assertTrue(owners.all { it.masterEnabled })
        val noOwners = conflicts.first { it.kind == SavedAreaConflictKind.NO_GO_DUPLICATE }.owners
        assertTrue(noOwners.all { !it.masterEnabled })
        val search = findAreaGroupSearchMatches("Yakutpura", beforeGo, beforeNo)
        assertEquals(3, search.size)
        assertEquals(listOf(go, goSecond), beforeGo)
        assertEquals(listOf(no, noSecond), beforeNo)
    }

    @Test fun l_blockedOperationsNeverMutateMasterOrIndividualSwitchState() {
        val initial = RideFilterConfig(goToGroupsMasterEnabled = true, noGoGroupsMasterEnabled = false)
        val originalGo = listOf(go.copy(isEnabled = true), go.copy(id = "g2", isEnabled = false))
        val originalNo = listOf(no.copy(isEnabled = true), no.copy(id = "n2", isEnabled = false))
        assertNotNull(findMasterResumeConflict(AreaGroupSearchSide.NO_GO, originalGo, originalNo, initial))
        assertFalse(initial.noGoGroupsMasterEnabled)
        assertEquals(listOf(true, false), originalGo.map { it.isEnabled })
        assertEquals(listOf(true, false), originalNo.map { it.isEnabled })
        assertEquals(listOf("Yakutpura", "Dabeerpura"), go.areas)
        assertEquals(listOf("Yakutpura", "Rein Bazar"), no.areas)
    }


    @Test fun m_sameSideDifferentGroupAllowedAndSameCurrentGroupBlocked() {
        val a = findDuplicateSubAreaConflict("ABIDS", listOf("Abids"), isCandidateGoTo = true)
        assertTrue(a!!.isBlocking)
        assertEquals("Already added to this group.", a.userMessage)
        val metro = GoToGroup(id = "metro", name = "Metro Core", areas = listOf("Abids"))
        val other = findDuplicateSubAreaConflict("Abids", emptyList(),
            allGoToGroups = listOf(metro), isCandidateGoTo = true)
        assertEquals("Already in GO TO · Metro Core. You can still add it here.", other?.userMessage)
        assertFalse(other!!.isBlocking)
        assertNull(findAreaGroupSaveConflict(listOf("Abids"), emptyList(),
            allGoToGroups = listOf(metro), isCandidateGoTo = true,
            oppositeMasterEnabled = true))
        assertNotNull(findAreaGroupSaveConflict(listOf("Abids", "abids"), emptyList(),
            isCandidateGoTo = true, oppositeMasterEnabled = true))
    }

    @Test fun n_crossSideOverlapIsAllowedAndNoGoPriorityIsExplained() {
        val metro = GoToGroup(id = "metro", name = "Metro Core", areas = listOf("Abids"))
        val central = NoGoGroup(id = "central", name = "Central Traffic", areas = listOf("Abids"))
        val crossSide = findDuplicateSubAreaConflict("Abids", emptyList(),
            allGoToGroups = listOf(metro), allNoGoGroups = listOf(central),
            isCandidateGoTo = true, oppositeMasterEnabled = true)
        assertFalse(crossSide!!.isBlocking)
        assertEquals("Also in NO GO · Central Traffic. NO GO takes priority.", crossSide.userMessage)
        val sameSide = findDuplicateSubAreaConflict("Abids", emptyList(),
            allNoGoGroups = listOf(central), isCandidateGoTo = false)
        assertFalse(sameSide!!.isBlocking)
        assertEquals("Already in NO GO · Central Traffic. You can still add it here.",
            sameSide.userMessage)
        assertNull(findAreaGroupSaveConflict(listOf("Abids"), emptyList(),
            allGoToGroups = listOf(metro), allNoGoGroups = listOf(central),
            isCandidateGoTo = true, oppositeMasterEnabled = true))
    }

    @Test fun o_individualAndMasterMessagesLeadWithGroupsAndCountPairs() {
        val metro = GoToGroup(id = "g1", name = "Metro Core", areas = listOf("Abids"))
        val central = NoGoGroup(id = "n1", name = "Central Traffic", areas = listOf("Abids"))
        val config = RideFilterConfig(goToGroupsMasterEnabled = true, noGoGroupsMasterEnabled = true)
        val conflict = findMasterResumeConflict(AreaGroupSearchSide.GO_TO,
            listOf(metro), listOf(central), config)!!
        assertEquals("Cannot turn ON Metro Core: conflicts with NO GO · Central Traffic.",
            areaActivationConflictMessage(AreaGroupSearchSide.GO_TO, conflict, "Metro Core"))
        assertEquals("Cannot turn ON Central Traffic: conflicts with GO TO · Metro Core.",
            areaActivationConflictMessage(AreaGroupSearchSide.NO_GO, conflict, "Central Traffic"))
        assertEquals("Cannot turn all GO TO groups ON: Metro Core conflicts with NO GO · Central Traffic.",
            areaActivationConflictMessage(AreaGroupSearchSide.GO_TO, conflict))
        assertEquals("Cannot turn all NO GO groups ON: Central Traffic conflicts with GO TO · Metro Core.",
            areaActivationConflictMessage(AreaGroupSearchSide.NO_GO, conflict))
        val count = countAllGroupsEnableConflictPairs(AreaGroupSearchSide.GO_TO,
            listOf(metro, metro.copy(id = "g2")), listOf(central, central.copy(id = "n2")), config)
        assertEquals(4, count)
        val brief = areaActivationConflictMessage(AreaGroupSearchSide.GO_TO, conflict, pairCount = count)
        assertTrue(brief.contains("4 group conflicts found. Example:"))
        assertTrue(brief.length < 125)
        assertFalse(brief.contains("Abids"))
    }

    @Test fun p_areasNoticesUseFourSecondsOnly() {
        assertEquals(4_000L, AREAS_VALIDATION_NOTICE_MS)
        assertTrue(isAreasValidationNotice("Already added to this group."))
        assertTrue(isAreasValidationNotice("Already in GO TO · Metro Core. You can still add it here."))
        assertTrue(isAreasValidationNotice("Also in NO GO · Central Traffic. NO GO takes priority."))
        assertFalse(isAreasValidationNotice("Cannot turn ON Metro Core: conflicts with NO GO · Central Traffic."))
        assertFalse(isAreasValidationNotice("Filter changes applied successfully"))
        val file = listOf(File("src/main/java/com/example/ui/screens/main/MainScreen.kt"),
            File("app/src/main/java/com/example/ui/screens/main/MainScreen.kt")).first { it.isFile }
        val main = file.readText()
        assertTrue(main.contains("isAreasValidationNotice(shown.second) -> AREAS_VALIDATION_NOTICE_MS"))
        assertTrue(main.contains("shown.second.startsWith(\"Time-Based Filters\", ignoreCase = true) -> 3_000L"))
        assertTrue(main.contains("else -> 1_800L"))
    }

    @Test fun wiringContractChecksBothSaveButtonsAndMasterToggleGuard() {
        fun source(relative: String): String {
            val file = "src/main/java/com/example/$relative"
            return listOf(File(file), File("app/$file")).first { it.isFile }.readText()
        }
        val areaScreen = source("ui/screens/areas/AreasScreen.kt")
        val main = source("ui/screens/main/MainScreen.kt")
        assertEquals(2, areaScreen.split("findAreaGroupSaveConflict(").size - 1)
        val areaViewModel = source("viewmodel/AreasViewModel.kt")
        assertFalse(areaViewModel.contains("findAllGroupsEnableConflict(side, go, no, config)"))
        assertFalse(areaViewModel.contains("findMasterResumeConflict("))
        assertTrue(areaViewModel.contains("areaRepository.setAllGoToGroupsEnabled(enabled)"))
        assertTrue(areaViewModel.contains("areaRepository.setAllNoGoGroupsEnabled(enabled)"))
        assertTrue(main.contains("onValidationError = filtersViewModel::reportValidationError"))
        // Individual locality editing was intentionally removed. Keep the
        // opposite-master conflict guard on Add Sub-Area and Save Group.
        assertEquals(2, areaScreen.split("oppositeMasterEnabled = filterConfig.noGoGroupsMasterEnabled").size - 1)
        assertEquals(2, areaScreen.split("oppositeMasterEnabled = filterConfig.goToGroupsMasterEnabled").size - 1)
    }
}
