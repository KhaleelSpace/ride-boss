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

    @Test fun a_sameGoToGroupOwnershipBlocksEvenWhenMasterPausedAndIndividualOff() {
        val existing = go.copy(isEnabled = false)
        val conflict = findDuplicateSubAreaConflict(
            "  YAKUTPURA ", emptyList(), allGoToGroups = listOf(existing),
            isCandidateGoTo = true, oppositeMasterEnabled = false
        )
        assertEquals("Already in GO TO · Old GO. Remove duplicate first.", conflict?.userMessage)
    }

    @Test fun b_sameNoGoGroupOwnershipBlocksEvenWhenMasterPausedAndIndividualOff() {
        val existing = no.copy(isEnabled = false)
        val conflict = findDuplicateSubAreaConflict(
            "rein   bazar", emptyList(), allNoGoGroups = listOf(existing),
            isCandidateGoTo = false, oppositeMasterEnabled = false
        )
        assertEquals("Already in NO GO · Old NO. Remove duplicate first.", conflict?.userMessage)
    }

    @Test fun c_goToAdditionBlockedByActiveNoGoMaster() {
        assertNotNull(findDuplicateSubAreaConflict(
            "Yakutpura", emptyList(), allNoGoGroups = listOf(no),
            isCandidateGoTo = true, oppositeMasterEnabled = true
        ))
    }

    @Test fun d_goToAdditionAllowedWhileNoGoMasterPaused() {
        assertNull(findDuplicateSubAreaConflict(
            "Yakutpura", emptyList(), allNoGoGroups = listOf(no),
            isCandidateGoTo = true, oppositeMasterEnabled = false
        ))
    }

    @Test fun e_noGoAdditionBlockedByActiveGoToMaster() {
        assertNotNull(findDuplicateSubAreaConflict(
            "Dabeerpura", emptyList(), allGoToGroups = listOf(go),
            isCandidateGoTo = false, oppositeMasterEnabled = true
        ))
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

    @Test fun j_bulkPasteAndSaveBlockNewDuplicatesButAllowPausedOppositeSide() {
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
            if (conflict == null) draft = draft + area else skipped++
        }
        assertEquals(2, skipped)
        assertEquals(listOf("Charminar", "Yakutpura", "Rein Bazar"), draft)
        assertNull(findAreaGroupSaveConflict(
            draft, listOf("Charminar"), allGoToGroups = listOf(existingGo),
            allNoGoGroups = listOf(no), isCandidateGoTo = true,
            oppositeMasterEnabled = false
        ))
        assertNotNull(findAreaGroupSaveConflict(
            draft, listOf("Charminar"), allGoToGroups = listOf(existingGo),
            allNoGoGroups = listOf(no), isCandidateGoTo = true,
            oppositeMasterEnabled = true
        ))
        assertNotNull(findAreaGroupSaveConflict(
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

    @Test fun wiringContractChecksBothSaveButtonsAndMasterToggleGuard() {
        fun source(relative: String): String {
            val file = "src/main/java/com/example/$relative"
            return listOf(File(file), File("app/$file")).first { it.isFile }.readText()
        }
        val areaScreen = source("ui/screens/areas/AreasScreen.kt")
        val main = source("ui/screens/main/MainScreen.kt")
        assertEquals(2, areaScreen.split("findAreaGroupSaveConflict(").size - 1)
        val areaViewModel = source("viewmodel/AreasViewModel.kt")
        assertTrue(areaViewModel.contains("findAllGroupsEnableConflict(side, go, no, config)"))
        assertTrue(areaViewModel.contains("masterResumeConflictMessage(conflict)"))
        assertTrue(main.contains("onValidationError = filtersViewModel::reportValidationError"))
        assertTrue(areaScreen.split("oppositeMasterEnabled = filterConfig.noGoGroupsMasterEnabled").size - 1 >= 3)
    }
}
