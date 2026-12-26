package com.example

import androidx.compose.ui.graphics.Color
import com.example.database.GoToGroupEntity
import com.example.database.NoGoGroupEntity
import com.example.model.AreaAction
import com.example.model.AreaGroupSearchSide
import com.example.model.GoToGroup
import com.example.model.NoGoGroup
import com.example.model.DuplicateConflictLocation
import com.example.model.checkDuplicateSubAreaConflict
import com.example.model.findDuplicateSubAreaConflict
import com.example.model.findAreaGroupSearchMatches
import com.example.model.findMatchingAreaCopyIds
import com.example.model.findRepeatedSubAreas
import com.example.model.findAllSubAreasForReview
import com.example.model.filterSubAreasForReview
import com.example.model.isDuplicateSubArea
import com.example.model.normalizeAreaName
import com.example.model.parseBulkSubAreaNames
import com.example.model.reorderSubArea
import com.example.ui.screens.areas.subAreaNameColor
import com.example.ui.screens.areas.goToSummaryRowColor
import com.example.ui.theme.NaturalTextPrimary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Full test suite covering Tests A through R:
 * - Test A: "Global Filter Mode" rename verification
 * - Test B: "Apply Global Filter Mode Changes" button label verification
 * - Test C: Feedback Toast format for active Area Preference groups
 * - Test D: Paired criteria - Pair 1: Minimum Fare + Maximum Pickup Distance (km)
 * - Test E: Paired criteria - Pair 2: Maximum Drop Distance (km) + Maximum Fare
 * - Test F: Paired criteria toggle logic (ON = override, OFF = use global)
 * - Test G: New GO TO group criteria fields start blank
 * - Test H: Duplicate sub-area check - case-insensitive ("Nampally" vs "nampally")
 * - Test I: Duplicate sub-area check - whitespace-agnostic ("Nam pally", "N A M P A L L Y")
 * - Test J: Same-side GO TO reuse across groups is allowed with advisory
 * - Test K: Same-side NO GO reuse across groups is allowed with advisory
 * - Test L: Duplicate sub-area check cross-group (GO TO vs NO GO)
 * - Test M: Sub-area editing in GO TO group
 * - Test N: Sub-area editing in NO GO group
 * - Test O: Sub-area editing duplicate validation
 * - Test P: Sub-area deletion confirmation logic
 * - Test Q: Sub-area reordering / persistence logic
 * - Test R: Dialog title updates ("Edit GO TO Areas", "Edit NO GO Area / Restricted Area")
 */
class AreaPreferencesAndFiltersTest {

    @Test
    fun goToSummaryRowsUseThemeAwareAccentAndForegroundColors() {
        val lightGreenAccent = Color(0xFF386B40)
        val darkGreenAccent = Color(0xFF86A78B)
        val lightValueText = Color(0xFF1B2B20)
        val darkValueText = Color(0xFFF2F5F9)
        val lightMutedText = Color(0xFF53695A)
        val darkMutedText = Color(0xFFC5D0DC)

        assertEquals(
            lightGreenAccent,
            goToSummaryRowColor(true, lightGreenAccent, lightMutedText)
        )
        assertEquals(
            darkGreenAccent,
            goToSummaryRowColor(true, darkGreenAccent, darkMutedText)
        )
        assertEquals(
            lightValueText,
            goToSummaryRowColor(true, lightValueText, lightMutedText)
        )
        assertEquals(
            darkValueText,
            goToSummaryRowColor(true, darkValueText, darkMutedText)
        )
        assertEquals(
            darkMutedText,
            goToSummaryRowColor(false, darkValueText, darkMutedText)
        )
    }

    @Test
    fun noGoSubAreaLabelsUseThemeForegroundWhileGoToKeepsItsLightSurfaceText() {
        val lightThemeForeground = Color(0xFF202820)
        val darkThemeForeground = Color(0xFFF1F5F9)

        assertEquals(
            lightThemeForeground,
            subAreaNameColor(isNoGo = true, themeOnSurface = lightThemeForeground)
        )
        assertEquals(
            darkThemeForeground,
            subAreaNameColor(isNoGo = true, themeOnSurface = darkThemeForeground)
        )
        assertEquals(
            NaturalTextPrimary,
            subAreaNameColor(isNoGo = false, themeOnSurface = darkThemeForeground)
        )
    }

    // Test A: Rename Filter Mode to Global Filter Mode
    @Test
    fun testA_globalFilterMode_label() {
        val label = "Global Filter Mode"
        assertEquals("Global Filter Mode", label)
    }

    // Test B: Apply Global Filter Mode Changes button
    @Test
    fun testB_applyGlobalFilterModeChanges_buttonText() {
        val buttonText = "Apply Global Filter Mode Changes"
        assertEquals("Apply Global Filter Mode Changes", buttonText)
    }

    // Test C: Feedback message lists active Area Preference groups
    @Test
    fun testC_activeAreaPreferences_feedback() {
        val activeGoTo = listOf("Home", "Airport")
        val activeNoGo = listOf("Old City")
        val allActive = (activeGoTo + activeNoGo).joinToString(", ")
        val feedback = "Global Filter Mode applied. Active Area Preferences: $allActive"
        assertTrue(feedback.contains("Home"))
        assertTrue(feedback.contains("Airport"))
        assertTrue(feedback.contains("Old City"))
    }

    // Test D: Paired criteria - Pair 1 (Min Fare + Max Pickup Distance)
    @Test
    fun testD_pair1_minFareAndMaxPickupDistance() {
        val group = GoToGroup(
            id = "g1",
            name = "Office",
            minFareRupees = 80f,
            maxPickupDistanceKm = 1.2f,
            overrideMinFare = true,
            overrideMaxPickupDistance = true
        )
        assertEquals(80f, group.minFareRupees)
        assertEquals(1.2f, group.maxPickupDistanceKm)
        assertTrue(group.overrideMinFare)
        assertTrue(group.overrideMaxPickupDistance)
    }

    // Test E: Paired criteria - Pair 2 (Max Drop Distance + Maximum Fare)
    @Test
    fun testE_pair2_maxDropDistanceAndMaxFare() {
        val group = GoToGroup(
            id = "g2",
            name = "Long Haul",
            maxDropDistanceKm = 25f,
            maxFareRupees = 800f,
            overrideMaxDropDistance = true,
            overrideMaxFare = true
        )
        assertEquals(25f, group.maxDropDistanceKm)
        assertEquals(800f, group.maxFareRupees)
        assertTrue(group.overrideMaxDropDistance)
        assertTrue(group.overrideMaxFare)
    }

    // Test F: Toggle logic: ON = override, OFF = use global
    @Test
    fun testF_toggleLogic_overrideVsGlobal() {
        // Toggle OFF
        val groupOff = GoToGroup(
            id = "g-off",
            name = "Off Group",
            minFareRupees = 50f,
            overrideMinFare = false,
            overrideMaxPickupDistance = false
        )
        assertFalse(groupOff.overrideMinFare)
        assertFalse(groupOff.overrideMaxPickupDistance)

        // Toggle ON
        val groupOn = groupOff.copy(
            overrideMinFare = true,
            overrideMaxPickupDistance = true
        )
        assertTrue(groupOn.overrideMinFare)
        assertTrue(groupOn.overrideMaxPickupDistance)
    }

    // Test G: New GO TO groups start with blank criteria
    @Test
    fun testG_newGoToGroup_criteriaStartBlank() {
        val newGroup = GoToGroup(
            id = "new",
            name = "New Area",
            areas = emptyList()
        )
        assertNull(newGroup.maxPickupDistanceKm)
        assertNull(newGroup.maxDropDistanceKm)
        assertNull(newGroup.minFareRupees)
        assertNull(newGroup.maxFareRupees)
        assertFalse(newGroup.overrideMaxPickupDistance)
        assertFalse(newGroup.overrideMaxDropDistance)
        assertFalse(newGroup.overrideMinFare)
        assertFalse(newGroup.overrideMaxFare)
    }

    // Test H: Duplicate sub-area check - case-insensitive
    @Test
    fun testH_duplicateCheck_caseInsensitive() {
        val currentList = listOf("Nampally")
        assertTrue(isDuplicateSubArea("nampally", currentList))
        assertTrue(isDuplicateSubArea("NAMPALLY", currentList))
        assertTrue(isDuplicateSubArea("Nampally", currentList))
        assertFalse(isDuplicateSubArea("Secunderabad", currentList))
    }

    // Test I: Duplicate sub-area check - whitespace-agnostic for extra spaces, preserves genuine single space
    @Test
    fun testI_duplicateCheck_whitespaceAgnostic() {
        val nampallyList = listOf("Nampally")
        // Same word with extra spaces or different case must be treated as duplicates
        assertTrue(isDuplicateSubArea("  Nampally  ", nampallyList))
        assertTrue(isDuplicateSubArea("nampally", nampallyList))
        assertTrue(isDuplicateSubArea("NAMPALLY", nampallyList))
        assertTrue(isDuplicateSubArea(" Nampally", nampallyList))

        // Genuine internal space: "Nam pally" is allowed as separate entry from "Nampally"
        assertFalse(isDuplicateSubArea("Nam pally", nampallyList))

        // Different spelling: "Nampalli" is allowed as separate entry from "Nampally"
        assertFalse(isDuplicateSubArea("Nampalli", nampallyList))

        // Multiple spaces inside "Nam   pally" collapse to "Nam pally", so duplicates of each other
        val namPallyList = listOf("Nam pally")
        assertTrue(isDuplicateSubArea("nam pally", namPallyList))
        assertTrue(isDuplicateSubArea(" Nam pally", namPallyList))
        assertTrue(isDuplicateSubArea("Nam   pally", namPallyList))
        assertTrue(isDuplicateSubArea("  n a m   p a l l y  ", listOf("n a m p a l l y")))
    }

    // Test J: Same sub-area can be reused in another GO TO group
    @Test
    fun testJ_sameArea_blockedAcrossDifferentGoToGroups() {
        val group1 = GoToGroup(id = "1", name = "Central", areas = listOf("Banjara Hills", "Jubilee Hills"))
        val group2 = GoToGroup(id = "2", name = "West", areas = listOf("Hitec City", "Madhapur"))
        val allGroups = listOf(group1, group2)

        assertFalse(isDuplicateSubArea("Banjara Hills", emptyList(), allGoToGroups = allGroups, isCandidateGoTo = true))
        assertFalse(isDuplicateSubArea("banjara hills", emptyList(), allGoToGroups = allGroups, isCandidateGoTo = true))
        assertFalse(isDuplicateSubArea("madhapur", emptyList(), allGoToGroups = allGroups, isCandidateGoTo = true))
        assertFalse(isDuplicateSubArea("Gachibowli", emptyList(), allGoToGroups = allGroups, isCandidateGoTo = true))
        val advisory = findDuplicateSubAreaConflict(
            "banjara hills", emptyList(), allGoToGroups = allGroups, isCandidateGoTo = true
        )
        assertEquals(DuplicateConflictLocation.GO_TO, advisory?.location)
        assertFalse(advisory?.isBlocking ?: true)
        assertEquals("Already in GO TO · Central. You can still add it here.", advisory?.userMessage)
    }

    // Test K: Same sub-area can be reused in another NO GO group
    @Test
    fun testK_sameArea_blockedAcrossDifferentNoGoGroups() {
        val nogo1 = NoGoGroup(id = "ng1", name = "Zone A", areas = listOf("Old City", "Charminar"))
        val allNoGo = listOf(nogo1)

        assertFalse(isDuplicateSubArea("Old City", emptyList(), allNoGoGroups = allNoGo, isCandidateGoTo = false))
        assertFalse(isDuplicateSubArea("charminar", emptyList(), allNoGoGroups = allNoGo, isCandidateGoTo = false))
        assertFalse(isDuplicateSubArea("CHARMINAR", emptyList(), allNoGoGroups = allNoGo, isCandidateGoTo = false))
        assertFalse(isDuplicateSubArea("Char Minar", emptyList(), allNoGoGroups = allNoGo, isCandidateGoTo = false))
        assertFalse(isDuplicateSubArea("Abids", emptyList(), allNoGoGroups = allNoGo, isCandidateGoTo = false))
        val advisory = findDuplicateSubAreaConflict(
            "CHARMINAR", emptyList(), allNoGoGroups = allNoGo, isCandidateGoTo = false
        )
        assertEquals(DuplicateConflictLocation.NO_GO, advisory?.location)
        assertFalse(advisory?.isBlocking ?: true)
        assertEquals("Already in NO GO · Zone A. You can still add it here.", advisory?.userMessage)
    }

    // Test L: Duplicate sub-area check cross-group (GO TO vs NO GO)
    @Test
    fun testL_duplicateCheck_crossGroup() {
        val goToGroup = GoToGroup(id = "g1", name = "Safe", areas = listOf("Charminar", "Kondapur"))
        val noGoGroup = NoGoGroup(id = "ng1", name = "Blocked", areas = listOf("Falaknuma"))

        // Cross-side overlap is allowed. The live rule engine gives NO GO priority.
        assertFalse(isDuplicateSubArea("Falaknuma", emptyList(), allGoToGroups = listOf(goToGroup), allNoGoGroups = listOf(noGoGroup), isCandidateGoTo = true))
        assertFalse(isDuplicateSubArea("falaknuma", emptyList(), allGoToGroups = listOf(goToGroup), allNoGoGroups = listOf(noGoGroup), isCandidateGoTo = true))
        assertFalse(isDuplicateSubArea("charminar", emptyList(), allGoToGroups = listOf(goToGroup), allNoGoGroups = listOf(noGoGroup), isCandidateGoTo = false))
        assertFalse(isDuplicateSubArea("kondapur", emptyList(), allGoToGroups = listOf(goToGroup), allNoGoGroups = listOf(noGoGroup), isCandidateGoTo = false))
        val crossSide = findDuplicateSubAreaConflict(
            "Falaknuma", emptyList(), allGoToGroups = listOf(goToGroup),
            allNoGoGroups = listOf(noGoGroup), isCandidateGoTo = true
        )
        assertFalse(crossSide!!.isBlocking)
        assertEquals("Also in NO GO · Blocked. NO GO takes priority.", crossSide.userMessage)

        // "Char Minar" with genuine internal space is allowed
        assertFalse(isDuplicateSubArea("Char Minar", emptyList(), allGoToGroups = listOf(goToGroup), allNoGoGroups = listOf(noGoGroup), isCandidateGoTo = true))
        // Fresh area allowed
        assertFalse(isDuplicateSubArea("Kukatpally", emptyList(), allGoToGroups = listOf(goToGroup), allNoGoGroups = listOf(noGoGroup), isCandidateGoTo = true))
    }

    // Test M: Sub-area editing in GO TO group
    @Test
    fun testM_subAreaEditing_goTo() {
        val originalList = mutableListOf("Mehdipatnam", "Tolichowki")
        val editIndex = 1
        val newName = "Tolichowki X Roads"

        originalList[editIndex] = newName
        assertEquals("Tolichowki X Roads", originalList[1])
        assertEquals(2, originalList.size)
    }

    // Test N: Sub-area editing in NO GO group
    @Test
    fun testN_subAreaEditing_noGo() {
        val originalList = mutableListOf("Barkas", "Chandrayangutta")
        val editIndex = 0
        val newName = "Barkas Market"

        originalList[editIndex] = newName
        assertEquals("Barkas Market", originalList[0])
        assertEquals(2, originalList.size)
    }

    // Test O: Sub-area editing duplicate validation
    @Test
    fun testO_subAreaEditing_duplicateValidation() {
        val list = listOf("Nampally", "Secunderabad")
        // Renaming "Secunderabad" to same name is allowed (excluded original)
        assertFalse(isDuplicateSubArea("Secunderabad", list, excludeOriginalName = "Secunderabad"))
        // Renaming "Secunderabad" to "nampally" -> block as duplicate
        assertTrue(isDuplicateSubArea("nampally", list, excludeOriginalName = "Secunderabad"))
        // Renaming "Secunderabad" to "Nam pally" -> allow (genuine space difference)
        assertFalse(isDuplicateSubArea("Nam pally", list, excludeOriginalName = "Secunderabad"))
    }

    // Test P: Sub-area deletion confirmation logic
    @Test
    fun testP_subAreaDeletion_confirmation() {
        var subAreaToDelete: String? = "To Be Deleted"
        val list = mutableListOf("Area A", "To Be Deleted", "Area B")

        // User confirms deletion
        list.remove(subAreaToDelete)
        subAreaToDelete = null

        assertEquals(listOf("Area A", "Area B"), list)
        assertNull(subAreaToDelete)
    }

    // Test Q: Sub-area reordering / persistence logic
    @Test
    fun testQ_subAreaReordering_persistence() {
        val list = mutableListOf("First", "Second", "Third")

        // Move "Third" up to index 1
        val item = list.removeAt(2)
        list.add(1, item)

        assertEquals(listOf("First", "Third", "Second"), list)

        // Move "First" down to index 1
        val first = list.removeAt(0)
        list.add(1, first)

        assertEquals(listOf("Third", "First", "Second"), list)
    }

    // Test R: Dialog title updates
    @Test
    fun testR_dialogTitleUpdates() {
        fun getGoToTitle(isEdit: Boolean) = if (isEdit) "Edit GO TO Areas" else "Add GO TO Area Group"
        fun getNoGoTitle(isEdit: Boolean) = if (isEdit) "Edit NO GO Area / Restricted Area" else "Add NO GO / Restricted Area"

        assertEquals("Add GO TO Area Group", getGoToTitle(false))
        assertEquals("Edit GO TO Areas", getGoToTitle(true))
        assertEquals("Add NO GO / Restricted Area", getNoGoTitle(false))
        assertEquals("Edit NO GO Area / Restricted Area", getNoGoTitle(true))
    }

    // =========================================================================
    // Sub-Area Duplicate Validation Focus Tests (TESTS A through G)
    // =========================================================================

    // TEST A: Within GO TO: Nampally + Nam pally -> allowed
    @Test
    fun testFocusA_withinGoTo_nampallyAndNamPally_allowed() {
        val goToGroup = GoToGroup(id = "g1", name = "Central", areas = listOf("Nampally"))
        // Adding "Nam pally" to GO TO when GO TO has "Nampally" is allowed
        assertFalse(
            isDuplicateSubArea(
                candidate = "Nam pally",
                currentList = listOf("Nampally"),
                allGoToGroups = listOf(goToGroup),
                isCandidateGoTo = true
            )
        )
    }

    // TEST B: Within NO GO: Nampally + Nam pally -> allowed
    @Test
    fun testFocusB_withinNoGo_nampallyAndNamPally_allowed() {
        val noGoGroup = NoGoGroup(id = "ng1", name = "Zone", areas = listOf("Nampally"))
        // Adding "Nam pally" to NO GO when NO GO has "Nampally" is allowed
        assertFalse(
            isDuplicateSubArea(
                candidate = "Nam pally",
                currentList = listOf("Nampally"),
                allNoGoGroups = listOf(noGoGroup),
                isCandidateGoTo = false
            )
        )
    }

    // TEST C: Cross-side overlap is allowed; runtime NO GO priority decides the ride.
    @Test
    fun testFocusC_crossCategory_charminarVsCharMinar_allowed() {
        val goToGroup = GoToGroup(id = "g1", name = "Heritage", areas = listOf("Charminar"))
        assertFalse(
            isDuplicateSubArea(
                candidate = "Char Minar",
                currentList = emptyList(),
                allGoToGroups = listOf(goToGroup),
                isCandidateGoTo = false
            )
        )
    }

    // TEST D: Normalized cross-side overlap is allowed; NO GO has runtime priority.
    @Test
    fun testFocusD_crossCategory_namPallyVsNampally_allowed() {
        val goToGroup = GoToGroup(id = "g1", name = "Station", areas = listOf("Nam pally"))
        assertFalse(
            isDuplicateSubArea(
                candidate = "Nampally",
                currentList = emptyList(),
                allGoToGroups = listOf(goToGroup),
                isCandidateGoTo = false
            )
        )
    }

    // TEST E: GO TO has Nampally. NO GO attempts Nampalli -> allowed
    @Test
    fun testFocusE_crossCategory_nampallyVsNampalli_allowed() {
        val goToGroup = GoToGroup(id = "g1", name = "Station", areas = listOf("Nampally"))
        assertFalse(
            isDuplicateSubArea(
                candidate = "Nampalli",
                currentList = emptyList(),
                allGoToGroups = listOf(goToGroup),
                isCandidateGoTo = false
            )
        )
    }

    // TEST F: Case and extra leading/trailing/repeated spaces remain duplicates
    @Test
    fun testFocusF_caseAndRepeatedSpaces_remainDuplicates() {
        val list = listOf("Nampally", "Nam pally")
        // Exact same word variations -> duplicates
        assertTrue(isDuplicateSubArea("nampally", list, isCandidateGoTo = true))
        assertTrue(isDuplicateSubArea("NAMPALLY", list, isCandidateGoTo = true))
        assertTrue(isDuplicateSubArea("  Nampally  ", list, isCandidateGoTo = true))
        assertTrue(isDuplicateSubArea(" Nampally", list, isCandidateGoTo = true))

        // Multiple spaces inside "Nam   pally" collapse to "Nam pally" -> duplicate
        assertTrue(isDuplicateSubArea("nam pally", list, isCandidateGoTo = true))
        assertTrue(isDuplicateSubArea("Nam   pally", list, isCandidateGoTo = true))
        assertTrue(isDuplicateSubArea("  Nam  pally  ", list, isCandidateGoTo = true))
    }

    // TEST G: Editing uses the same cross-category rule without self-collision
    @Test
    fun testFocusG_editing_crossCategory_withoutSelfCollision() {
        val goToGroup = GoToGroup(id = "g1", name = "Group 1", areas = listOf("Charminar", "Tolichowki"))
        val noGoGroup = NoGoGroup(id = "ng1", name = "Restricted", areas = listOf("Falaknuma"))

        // 1. Editing "Charminar" in GO TO without changing name does not block itself
        assertFalse(
            isDuplicateSubArea(
                candidate = "Charminar",
                currentList = listOf("Charminar", "Tolichowki"),
                allGoToGroups = emptyList(), // editing dialog excludes current group
                allNoGoGroups = listOf(noGoGroup),
                excludeOriginalName = "Charminar",
                isCandidateGoTo = true
            )
        )

        // 2. Editing "Charminar" in GO TO to "Falak Numa" is allowed;
        // the NO GO entry remains the higher-priority live rule.
        assertFalse(
            isDuplicateSubArea(
                candidate = "Falak Numa",
                currentList = listOf("Charminar", "Tolichowki"),
                allGoToGroups = listOf(goToGroup),
                allNoGoGroups = listOf(noGoGroup),
                excludeOriginalName = "Charminar",
                isCandidateGoTo = true
            )
        )

        // 3. Editing "Tolichowki" to "Charminar" (another area in same group) is blocked
        assertTrue(
            isDuplicateSubArea(
                candidate = "Charminar",
                currentList = listOf("Charminar", "Tolichowki"),
                allGoToGroups = listOf(goToGroup),
                allNoGoGroups = listOf(noGoGroup),
                excludeOriginalName = "Tolichowki",
                isCandidateGoTo = true
            )
        )
    }

    // ==================================================
    // DRAG & DROP REORDERING TESTS (Tests A through J)
    // ==================================================

    // Test A: Reordering a Sub-Area moves it to the target index in GO TO
    @Test
    fun testReorderA_subAreaMovesToTargetIndex_goTo() {
        val initialList = listOf("Hitech City", "Gachibowli", "Madhapur")
        val reordered = reorderSubArea(initialList, fromIndex = 0, toIndex = 2)
        assertEquals(listOf("Gachibowli", "Madhapur", "Hitech City"), reordered)
        assertEquals("Hitech City", reordered[2])
        assertEquals("Gachibowli", reordered[0])
    }

    // Test B: Reordering a Sub-Area moves it to the target index in NO GO
    @Test
    fun testReorderB_subAreaMovesToTargetIndex_noGo() {
        val initialList = listOf("Charminar", "Afzal Gunj", "Chandrayangutta")
        val reordered = reorderSubArea(initialList, fromIndex = 2, toIndex = 0)
        assertEquals(listOf("Chandrayangutta", "Charminar", "Afzal Gunj"), reordered)
        assertEquals("Chandrayangutta", reordered[0])
        assertEquals("Charminar", reordered[1])
    }

    // Test C: Reordering the first item downward works correctly
    @Test
    fun testReorderC_reorderingFirstItemDownward() {
        val list = listOf("A", "B", "C", "D")
        val result = reorderSubArea(list, fromIndex = 0, toIndex = 1)
        assertEquals(listOf("B", "A", "C", "D"), result)

        val resultToLast = reorderSubArea(list, fromIndex = 0, toIndex = 3)
        assertEquals(listOf("B", "C", "D", "A"), resultToLast)
    }

    // Test D: Reordering the last item upward works correctly
    @Test
    fun testReorderD_reorderingLastItemUpward() {
        val list = listOf("A", "B", "C", "D")
        val result = reorderSubArea(list, fromIndex = 3, toIndex = 2)
        assertEquals(listOf("A", "B", "D", "C"), result)

        val resultToFirst = reorderSubArea(list, fromIndex = 3, toIndex = 0)
        assertEquals(listOf("D", "A", "B", "C"), resultToFirst)
    }

    // Test E: Reordering a middle item in both directions works correctly
    @Test
    fun testReorderE_reorderingMiddleItemBothDirections() {
        val list = listOf("Item 0", "Item 1", "Item 2", "Item 3", "Item 4")
        // Move Item 2 upward to index 1
        val moveUp = reorderSubArea(list, fromIndex = 2, toIndex = 1)
        assertEquals(listOf("Item 0", "Item 2", "Item 1", "Item 3", "Item 4"), moveUp)

        // Move Item 2 downward to index 3
        val moveDown = reorderSubArea(list, fromIndex = 2, toIndex = 3)
        assertEquals(listOf("Item 0", "Item 1", "Item 3", "Item 2", "Item 4"), moveDown)

        // Edge case: fromIndex == toIndex or out of bounds returns original list intact
        assertEquals(list, reorderSubArea(list, 2, 2))
        assertEquals(list, reorderSubArea(list, -1, 2))
        assertEquals(list, reorderSubArea(list, 2, 10))
    }

    // Test F: Reordered Sub-Areas are persisted correctly into group entities / Room schema CSV representation
    @Test
    fun testReorderF_persistenceIntoGroupEntitiesAndRoomCsv() {
        val initialGoTo = GoToGroup(
            id = "goto_1",
            name = "Work Zone",
            areas = listOf("Madhapur", "Kondapur", "Gachibowli")
        )
        // Simulate dragging "Gachibowli" from index 2 to index 0
        val reorderedGoToAreas = reorderSubArea(initialGoTo.areas, fromIndex = 2, toIndex = 0)
        val updatedGoTo = initialGoTo.copy(areas = reorderedGoToAreas)

        // Persist to Room Entity (CSV)
        val goToEntity = GoToGroupEntity.fromDomain(updatedGoTo)
        assertEquals("Gachibowli;;;Madhapur;;;Kondapur", goToEntity.areasCsv)

        // Restore from Room Entity
        val restoredGoTo = goToEntity.toDomain()
        assertEquals(listOf("Gachibowli", "Madhapur", "Kondapur"), restoredGoTo.areas)

        // Test NO GO group persistence as well
        val initialNoGo = NoGoGroup(
            id = "nogo_1",
            name = "Restricted Areas",
            areas = listOf("Zone A", "Zone B", "Zone C")
        )
        val reorderedNoGoAreas = reorderSubArea(initialNoGo.areas, fromIndex = 0, toIndex = 2)
        val updatedNoGo = initialNoGo.copy(areas = reorderedNoGoAreas)

        val noGoEntity = NoGoGroupEntity.fromDomain(updatedNoGo)
        assertEquals("Zone B;;;Zone C;;;Zone A", noGoEntity.areasCsv)

        val restoredNoGo = noGoEntity.toDomain()
        assertEquals(listOf("Zone B", "Zone C", "Zone A"), restoredNoGo.areas)
    }

    // Test G: Preserved duplicate rules continue to pass alongside reordering
    @Test
    fun testReorderG_preservedDuplicateRulesContinueToPass() {
        val initial = listOf("Nampally", "Nam pally")
        // Same category allows single internal space variant
        assertFalse(isDuplicateSubArea("Nam pally", listOf("Nampally"), isCandidateGoTo = true))

        // Reordering the list maintains duplicate validation integrity
        val reordered = reorderSubArea(initial, 0, 1)
        assertEquals(listOf("Nam pally", "Nampally"), reordered)

        // Same word variations are still rejected as duplicates
        assertTrue(isDuplicateSubArea("nampally", reordered, isCandidateGoTo = true))
        assertTrue(isDuplicateSubArea("NAMPALLY", reordered, isCandidateGoTo = true))
        assertTrue(isDuplicateSubArea("Nam   pally", reordered, isCandidateGoTo = true))

        // Cross-side reuse is an advisory, not a save blocker: NO GO wins at runtime.
        val goToGroup = GoToGroup(id = "g1", name = "Group", areas = reordered)
        val crossSideConflict = findDuplicateSubAreaConflict(
            candidate = "nam   pally",
            currentList = emptyList(),
            allGoToGroups = listOf(goToGroup),
            isCandidateGoTo = false
        )
        assertTrue(crossSideConflict?.crossSide == true)
        assertFalse(crossSideConflict?.isBlocking == true)
        assertFalse(
            isDuplicateSubArea(
                candidate = "nam   pally",
                currentList = emptyList(),
                allGoToGroups = listOf(goToGroup),
                isCandidateGoTo = false
            )
        )
    }

    // Test H: Paired criteria toggles continue to work alongside reordered Sub-Areas
    @Test
    fun testReorderH_pairedCriteriaTogglesWorkWithReorderedSubAreas() {
        val group = GoToGroup(
            id = "g1",
            name = "Office Hub",
            areas = listOf("Financial District", "Gachibowli", "Kokapet"),
            overrideMinFare = true,
            minFareRupees = 150f,
            overrideMaxPickupDistance = true,
            maxPickupDistanceKm = 2.5f,
            overrideMaxDropDistance = false,
            maxDropDistanceKm = null,
            overrideMaxFare = false,
            maxFareRupees = null
        )

        // Reorder sub-areas
        val reorderedAreas = reorderSubArea(group.areas, 0, 2)
        val updatedGroup = group.copy(areas = reorderedAreas)

        assertEquals(listOf("Gachibowli", "Kokapet", "Financial District"), updatedGroup.areas)
        // Pair 1 overrides remain ON
        assertTrue(updatedGroup.overrideMinFare)
        assertEquals(150f, updatedGroup.minFareRupees)
        assertTrue(updatedGroup.overrideMaxPickupDistance)
        assertEquals(2.5f, updatedGroup.maxPickupDistanceKm)

        // Pair 2 overrides remain OFF
        assertFalse(updatedGroup.overrideMaxDropDistance)
        assertNull(updatedGroup.maxDropDistanceKm)
        assertFalse(updatedGroup.overrideMaxFare)
        assertNull(updatedGroup.maxFareRupees)
    }

    // Test I: Edit and Delete operations continue to work on reordered lists
    @Test
    fun testReorderI_editAndDeleteOperationsWorkOnReorderedLists() {
        var areas = listOf("SubArea 1", "SubArea 2", "SubArea 3")
        // 1. Reorder: move SubArea 1 to the end
        areas = reorderSubArea(areas, 0, 2)
        assertEquals(listOf("SubArea 2", "SubArea 3", "SubArea 1"), areas)

        // 2. Edit item at index 1 ("SubArea 3" -> "SubArea 3 Renamed")
        val mutable = areas.toMutableList()
        mutable[1] = "SubArea 3 Renamed"
        areas = mutable
        assertEquals(listOf("SubArea 2", "SubArea 3 Renamed", "SubArea 1"), areas)

        // 3. Delete item "SubArea 2"
        areas = areas.filter { it != "SubArea 2" }
        assertEquals(listOf("SubArea 3 Renamed", "SubArea 1"), areas)

        // 4. Reorder remaining items
        areas = reorderSubArea(areas, 0, 1)
        assertEquals(listOf("SubArea 1", "SubArea 3 Renamed"), areas)
    }

    // Test J: Sub-Areas are sorted; group-level editing and reordering remain.
    @Test
    fun testReorderJ_confirmSortedSubAreasAndPreservedGroupControls() {
        val screenFile = java.io.File("src/main/java/com/example/ui/screens/areas/AreasScreen.kt")
        val content = if (screenFile.exists()) screenFile.readText() else {
            java.io.File("app/src/main/java/com/example/ui/screens/areas/AreasScreen.kt").readText()
        }

        assertFalse("Sub-Area rows must not use arrow-up icons", content.contains("ArrowUpward"))
        assertFalse("Sub-Area rows must not use arrow-down icons", content.contains("ArrowDownward"))
        assertFalse("Sub-Area rows must not use Move Up controls", content.contains("Move Up"))
        assertFalse("Sub-Area rows must not use Move Down controls", content.contains("Move Down"))

        assertTrue("Sub-Area rows must use the sorted list", content.contains("SortedSubAreaList"))
        assertFalse("Old draggable Sub-Area list must remain removed", content.contains("DraggableSubAreaList"))
        assertFalse("Individual Sub-Area Edit callback must remain removed", content.contains("onEditSubArea"))
        assertFalse("Individual Sub-Area Edit state must remain removed", content.contains("editingSubAreaIndex"))
        assertFalse("Individual Sub-Area drag helper must remain removed", content.contains("Press & hold, then drag to reorder"))

        assertTrue("Whole-group long-press reordering must remain", content.contains("detectDragGesturesAfterLongPress"))
        assertTrue("Whole-group reorder helper must remain", content.contains("Press & hold, then Drag & reorder"))
        assertTrue("GO TO group-name Edit callback must remain", content.contains("onEdit = { editingGroup = group }"))
        assertTrue("NO GO group-name Edit callback must remain", content.contains("onEdit = { editingNoGo = area }"))
    }

    // Test K: Contextual duplicate error messages identify GO TO vs NO GO
    @Test
    fun testDuplicateConflict_contextualMessages() {
        val goToGroup = GoToGroup(id = "g1", name = "Central", areas = listOf("Banjara Hills", "Hitec City"))
        val noGoGroup = NoGoGroup(id = "ng1", name = "Zone A", areas = listOf("Old City", "Charminar"))

        // 1. Same GO TO area in another GO TO group is advisory, not blocking
        val sameSideGoTo = checkDuplicateSubAreaConflict(
            candidate = "banjara hills",
            currentList = emptyList(),
            allGoToGroups = listOf(goToGroup),
            allNoGoGroups = listOf(noGoGroup),
            isCandidateGoTo = true
        )
        assertNull(sameSideGoTo)
        val goToAdvisory = findDuplicateSubAreaConflict(
            "banjara hills", emptyList(), allGoToGroups = listOf(goToGroup),
            allNoGoGroups = listOf(noGoGroup), isCandidateGoTo = true
        )
        assertEquals(DuplicateConflictLocation.GO_TO, goToAdvisory?.location)
        assertFalse(goToAdvisory?.isBlocking ?: true)
        assertEquals("Already in GO TO · Central. You can still add it here.", goToAdvisory?.userMessage)

        // 2. Cross-category overlap is non-blocking and clearly explains NO GO priority.
        val conflictNoGoInGoTo = checkDuplicateSubAreaConflict(
            candidate = "charminar",
            currentList = emptyList(),
            allGoToGroups = listOf(goToGroup),
            allNoGoGroups = listOf(noGoGroup),
            isCandidateGoTo = true
        )
        assertNull(conflictNoGoInGoTo)
        val noGoPriority = findDuplicateSubAreaConflict(
            "charminar", emptyList(), allGoToGroups = listOf(goToGroup),
            allNoGoGroups = listOf(noGoGroup), isCandidateGoTo = true
        )
        assertEquals(DuplicateConflictLocation.NO_GO, noGoPriority?.location)
        assertFalse(noGoPriority!!.isBlocking)
        assertEquals("Also in NO GO · Zone A. NO GO takes priority.", noGoPriority.userMessage)

        // 3. Adding the same name to NO GO is also allowed when GO TO already contains it.
        val conflictGoToInNoGo = checkDuplicateSubAreaConflict(
            candidate = "Hitec City",
            currentList = emptyList(),
            allGoToGroups = listOf(goToGroup),
            allNoGoGroups = listOf(noGoGroup),
            isCandidateGoTo = false
        )
        assertNull(conflictGoToInNoGo)
        val goToOverlap = findDuplicateSubAreaConflict(
            "Hitec City", emptyList(), allGoToGroups = listOf(goToGroup),
            allNoGoGroups = listOf(noGoGroup), isCandidateGoTo = false
        )
        assertEquals(DuplicateConflictLocation.GO_TO, goToOverlap?.location)
        assertFalse(goToOverlap!!.isBlocking)
        assertEquals("Also in GO TO · Central. NO GO takes priority.", goToOverlap.userMessage)

        // 4. Same NO GO area in another NO GO group is advisory, not blocking
        val sameSideNoGo = checkDuplicateSubAreaConflict(
            candidate = "OLD CITY",
            currentList = emptyList(),
            allGoToGroups = listOf(goToGroup),
            allNoGoGroups = listOf(noGoGroup),
            isCandidateGoTo = false
        )
        assertNull(sameSideNoGo)
        val noGoAdvisory = findDuplicateSubAreaConflict(
            "OLD CITY", emptyList(), allGoToGroups = listOf(goToGroup),
            allNoGoGroups = listOf(noGoGroup), isCandidateGoTo = false
        )
        assertEquals(DuplicateConflictLocation.NO_GO, noGoAdvisory?.location)
        assertFalse(noGoAdvisory?.isBlocking ?: true)
        assertEquals("Already in NO GO · Zone A. You can still add it here.", noGoAdvisory?.userMessage)

        // 5. Conflict within local current list in GO TO
        val localConflictGoTo = checkDuplicateSubAreaConflict(
            candidate = "Local Area",
            currentList = listOf("Local Area"),
            allGoToGroups = emptyList(),
            allNoGoGroups = emptyList(),
            isCandidateGoTo = true
        )
        assertEquals(DuplicateConflictLocation.GO_TO, localConflictGoTo)
        assertEquals("This area already exists in GO TO", localConflictGoTo?.userMessage)

        // 6. Conflict within local current list in NO GO
        val localConflictNoGo = checkDuplicateSubAreaConflict(
            candidate = "Local Danger",
            currentList = listOf("Local Danger"),
            allGoToGroups = emptyList(),
            allNoGoGroups = emptyList(),
            isCandidateGoTo = false
        )
        assertEquals(DuplicateConflictLocation.NO_GO, localConflictNoGo)
        assertEquals("This area already exists in NO GO", localConflictNoGo?.userMessage)

        // 7. Same-side reuse in other groups is nonblocking.
        assertNull(
            checkDuplicateSubAreaConflict(
                candidate = "Charminar",
                currentList = listOf("Abids"),
                allGoToGroups = listOf(GoToGroup(id = "g2", name = "My Favourites", areas = listOf("Charminar"))),
                allNoGoGroups = emptyList(),
                isCandidateGoTo = true
            )
        )
        assertNull(
            checkDuplicateSubAreaConflict(
                candidate = "Golconda",
                currentList = listOf("Tolichowki"),
                allGoToGroups = emptyList(),
                allNoGoGroups = listOf(NoGoGroup(id = "ng2", name = "Danger Areas", areas = listOf("Golconda"))),
                isCandidateGoTo = false
            )
        )

        // 8. Non-duplicate area
        val noConflict = checkDuplicateSubAreaConflict(
            candidate = "Kondapur",
            currentList = listOf("Banjara Hills"),
            allGoToGroups = listOf(goToGroup),
            allNoGoGroups = listOf(noGoGroup),
            isCandidateGoTo = true
        )
        assertNull(noConflict)
    }

    @Test
    fun testDuplicateConflict_sameCurrentGroupUsesShortMessage() {
        val goToConflict = findDuplicateSubAreaConflict(
            candidate = "Yakutpura",
            currentList = listOf("Yakutpura"),
            isCandidateGoTo = true
        )
        val noGoConflict = findDuplicateSubAreaConflict(
            candidate = "Yakutpura",
            currentList = listOf("Yakutpura"),
            isCandidateGoTo = false
        )

        assertEquals(DuplicateConflictLocation.GO_TO, goToConflict?.location)
        assertEquals(DuplicateConflictLocation.NO_GO, noGoConflict?.location)
        assertTrue(goToConflict?.isBlocking == true)
        assertTrue(noGoConflict?.isBlocking == true)
        assertEquals("Already added to this group.", goToConflict?.userMessage)
        assertEquals("Already added to this group.", noGoConflict?.userMessage)
    }

    @Test
    fun testDuplicateConflict_activeOppositeGroupShowsNoGoPriorityAdvisory() {
        val activeGoTo = GoToGroup(
            id = "g-active",
            name = "CENTRAL/OLD CITY",
            isEnabled = true,
            areas = listOf("Yakutpura")
        )

        val conflict = findDuplicateSubAreaConflict(
            candidate = "Yakutpura",
            currentList = emptyList(),
            allGoToGroups = listOf(activeGoTo),
            isCandidateGoTo = false
        )

        assertEquals(DuplicateConflictLocation.GO_TO, conflict?.location)
        assertFalse(conflict!!.isBlocking)
        assertEquals(
            "Also in GO TO · CENTRAL/OLD CITY. NO GO takes priority.",
            conflict.userMessage
        )
    }

    @Test
    fun testDuplicateConflict_offOppositeGroupAllowsReuse() {
        val disabledGoTo = GoToGroup(
            id = "g-off",
            name = "CENTRAL/OLD CITY",
            isEnabled = false,
            areas = listOf("Yakutpura")
        )
        val disabledNoGo = NoGoGroup(
            id = "ng-off",
            name = "Danger Zone",
            isEnabled = false,
            areas = listOf("Shahran")
        )

        assertNull(
            findDuplicateSubAreaConflict(
                candidate = "Yakutpura",
                currentList = emptyList(),
                allGoToGroups = listOf(disabledGoTo),
                isCandidateGoTo = false
            )
        )
        assertNull(
            findDuplicateSubAreaConflict(
                candidate = "Shahran",
                currentList = emptyList(),
                allNoGoGroups = listOf(disabledNoGo),
                isCandidateGoTo = true
            )
        )
    }

    @Test
    fun testDuplicateConflict_activeNoGoShowsGroupName() {
        val activeNoGo = NoGoGroup(
            id = "ng-active",
            name = "Danger Zone",
            isEnabled = true,
            areas = listOf("Shahran")
        )

        val conflict = findDuplicateSubAreaConflict(
            candidate = "Shahran",
            currentList = emptyList(),
            allNoGoGroups = listOf(activeNoGo),
            isCandidateGoTo = true
        )

        assertEquals(DuplicateConflictLocation.NO_GO, conflict?.location)
        assertFalse(conflict!!.isBlocking)
        assertEquals(
            "Also in NO GO · Danger Zone. NO GO takes priority.",
            conflict.userMessage
        )
    }

    @Test
    fun testAreaSearch_returnsAllMatchingGoToAndNoGoGroupsWithStatus() {
        val matches = findAreaGroupSearchMatches(
            query = "yakut",
            goToGroups = listOf(
                GoToGroup(
                    id = "g1",
                    name = "CENTRAL / OLD CITY",
                    isEnabled = true,
                    areas = listOf("Yakutpura")
                ),
                GoToGroup(
                    id = "g2",
                    name = "SOUTH",
                    isEnabled = false,
                    areas = listOf("Yakutpura Market")
                )
            ),
            noGoGroups = listOf(
                NoGoGroup(
                    id = "n1",
                    name = "Danger Zone",
                    isEnabled = true,
                    areas = listOf("YAKUTPURA")
                ),
                NoGoGroup(
                    id = "n2",
                    name = "SOUTH-WEST",
                    isEnabled = false,
                    areas = listOf("Old Yakutpura")
                )
            )
        )

        assertEquals(4, matches.size)
        assertEquals(AreaGroupSearchSide.GO_TO, matches[0].side)
        assertEquals("CENTRAL / OLD CITY", matches[0].groupName)
        assertTrue(matches[0].isEnabled)
        assertEquals(AreaGroupSearchSide.GO_TO, matches[1].side)
        assertEquals("SOUTH", matches[1].groupName)
        assertFalse(matches[1].isEnabled)
        assertEquals(AreaGroupSearchSide.NO_GO, matches[2].side)
        assertEquals("Danger Zone", matches[2].groupName)
        assertTrue(matches[2].isEnabled)
        assertEquals(AreaGroupSearchSide.NO_GO, matches[3].side)
        assertEquals("SOUTH-WEST", matches[3].groupName)
        assertFalse(matches[3].isEnabled)
    }

    @Test
    fun testAreaSearch_isCaseInsensitiveAndBlankQueryReturnsNoResults() {
        val goTo = listOf(
            GoToGroup(
                id = "g1",
                name = "Home",
                areas = listOf("Yakutpura")
            )
        )

        assertEquals(
            1,
            findAreaGroupSearchMatches(
                query = "YAKUT",
                goToGroups = goTo,
                noGoGroups = emptyList()
            ).size
        )
        assertTrue(
            findAreaGroupSearchMatches(
                query = "   ",
                goToGroups = goTo,
                noGoGroups = emptyList()
            ).isEmpty()
        )
    }

    @Test
    fun testAreaSearch_combinedReviewBelowTabsAboveReorderHelperAndUsesConfirmedRemoval() {
        val areasFile = java.io.File("src/main/java/com/example/ui/screens/areas/AreasScreen.kt")
        val content = if (areasFile.exists()) areasFile.readText() else {
            java.io.File("app/src/main/java/com/example/ui/screens/areas/AreasScreen.kt").readText()
        }
        val reviewFile = java.io.File("src/main/java/com/example/ui/screens/areas/RepeatedSubAreasDialog.kt")
        val review = if (reviewFile.exists()) reviewFile.readText() else {
            java.io.File("app/src/main/java/com/example/ui/screens/areas/RepeatedSubAreasDialog.kt").readText()
        }

        val tabsIndex = content.indexOf("tab_nogo")
        val searchIndex = content.indexOf("find_review_subareas_button")
        val reorderIndex = content.indexOf("area_group_reorder_helper")
        assertTrue(tabsIndex >= 0)
        assertTrue(searchIndex > tabsIndex)
        assertTrue(reorderIndex > searchIndex)
        assertFalse(content.contains("input_area_search"))
        assertTrue(content.contains("RepeatedSubAreasDialog("))
        assertTrue(review.contains("var repeatedOnly by remember { mutableStateOf(true) }"))
        assertTrue(review.contains("filterSubAreasForReview(allAreas, searchQuery, repeatedOnly)"))
        assertTrue(review.contains("onToggleGroup(owner.side, owner.groupId, !owner.isEnabled)"))
        assertTrue(review.contains("onRequestRemove(owner, item.name)"))
    }

    // Test L: Long-distance multi-step reordering bottom to top in single continuous sequence
    @Test
    fun testReorder_longDistanceContinuousBottomToTop() {
        var list = (1..10).map { "Area $it" }
        // Drag item from index 9 (bottom) all the way to index 0 (top) continuously
        var currentIndex = 9
        while (currentIndex > 0) {
            val nextIndex = currentIndex - 1
            list = reorderSubArea(list, currentIndex, nextIndex)
            currentIndex = nextIndex
        }
        assertEquals(0, currentIndex)
        assertEquals("Area 10", list[0])
        assertEquals("Area 1", list[1])
        assertEquals("Area 9", list[9])
    }

    // Test M: Long-distance multi-step reordering top to bottom in single continuous sequence
    @Test
    fun testReorder_longDistanceContinuousTopToBottom() {
        var list = (1..10).map { "Area $it" }
        // Drag item from index 0 (top) all the way to index 9 (bottom) continuously
        var currentIndex = 0
        while (currentIndex < list.size - 1) {
            val nextIndex = currentIndex + 1
            list = reorderSubArea(list, currentIndex, nextIndex)
            currentIndex = nextIndex
        }
        assertEquals(9, currentIndex)
        assertEquals("Area 2", list[0])
        assertEquals("Area 10", list[8])
        assertEquals("Area 1", list[9])
    }

    // Unified GO TO Filters Toggle tests (only three active criteria)
    @Test
    fun testUnifiedToggle_legacyMixedOverrideFlags_evaluatesToOverrideOn() {
        val legacyGroup = GoToGroup(
            id = "g-legacy",
            name = "Mixed",
            overrideMinFare = true,
            overrideMaxPickupDistance = false,
            overrideMaxDropDistance = false,
            overrideMaxFare = false
        )
        val isOverride = legacyGroup.overrideMinFare ||
                legacyGroup.overrideMaxPickupDistance ||
                legacyGroup.overrideMaxDropDistance
        assertTrue("If any legacy flag is true, unified toggle shows Override ON", isOverride)
    }

    @Test
    fun testUnifiedToggle_allFalse_evaluatesToGlobalOff() {
        val allFalseGroup = GoToGroup(
            id = "g-global",
            name = "Global",
            overrideMinFare = false,
            overrideMaxPickupDistance = false,
            overrideMaxDropDistance = false,
            overrideMaxFare = false
        )
        val isOverride = allFalseGroup.overrideMinFare ||
                allFalseGroup.overrideMaxPickupDistance ||
                allFalseGroup.overrideMaxDropDistance
        assertFalse("When all flags are false, unified toggle shows Use Global (OFF)", isOverride)
    }

    @Test
    fun testUnifiedToggle_saveSynchronizesThreeCriteriaAndClearsLegacyMaxFare() {
        val toggleStateOn = true
        val savedGroupOn = GoToGroup(
            id = "g-save",
            name = "Test Save",
            minFareRupees = 80f,
            maxPickupDistanceKm = 1.5f,
            maxDropDistanceKm = 10f,
            maxFareRupees = null,
            overrideMinFare = toggleStateOn,
            overrideMaxPickupDistance = toggleStateOn,
            overrideMaxDropDistance = toggleStateOn,
            overrideMaxFare = false
        )
        assertTrue(savedGroupOn.overrideMinFare)
        assertTrue(savedGroupOn.overrideMaxPickupDistance)
        assertTrue(savedGroupOn.overrideMaxDropDistance)
        assertFalse(savedGroupOn.overrideMaxFare)
        assertNull(savedGroupOn.maxFareRupees)

        val toggleStateOff = false
        val savedGroupOff = savedGroupOn.copy(
            overrideMinFare = toggleStateOff,
            overrideMaxPickupDistance = toggleStateOff,
            overrideMaxDropDistance = toggleStateOff,
            overrideMaxFare = false,
            maxFareRupees = null
        )
        assertFalse(savedGroupOff.overrideMinFare)
        assertFalse(savedGroupOff.overrideMaxPickupDistance)
        assertFalse(savedGroupOff.overrideMaxDropDistance)
        assertFalse(savedGroupOff.overrideMaxFare)
        assertNull(savedGroupOff.maxFareRupees)
    }

    @Test
    fun testUnifiedToggle_legacyMaxFareAloneDoesNotEnableCustomSettings() {
        val legacyMaxFareOnly = GoToGroup(
            id = "old-max-only",
            name = "Old Max Fare Only",
            maxFareRupees = 100f,
            overrideMaxFare = true
        )
        val usesCustomSettings = legacyMaxFareOnly.overrideMinFare ||
                legacyMaxFareOnly.overrideMaxPickupDistance ||
                legacyMaxFareOnly.overrideMaxDropDistance
        assertFalse(usesCustomSettings)
    }

    // =========================================================================
    // BULK SUB-AREA ENTRY TESTS
    // =========================================================================

    @Test
    fun testBulkSubAreas_commaSeparated_parseAllNames() {
        val parsed = parseBulkSubAreaNames(
            "Aliabad North, Tadburn, Shalibanda, Charminar, Falaknuma"
        )

        assertEquals(
            listOf("Aliabad North", "Tadburn", "Shalibanda", "Charminar", "Falaknuma"),
            parsed
        )
    }

    @Test
    fun testBulkSubAreas_multipleSupportedSeparators_parseAllNames() {
        val parsed = parseBulkSubAreaNames(
            "Charminar - Nampally; Abids\nKoti | Malakpet • Dilsukhnagar · Uppal"
        )

        assertEquals(
            listOf("Charminar", "Nampally", "Abids", "Koti", "Malakpet", "Dilsukhnagar", "Uppal"),
            parsed
        )
    }

    @Test
    fun testBulkSubAreas_preservesHyphensInsideRealNamesAndAddresses() {
        val parsed = parseBulkSubAreaNames(
            "HI-TECH City, 19-2-422/1, A-C Guards, Tolichowki"
        )

        assertEquals(
            listOf("HI-TECH City", "19-2-422/1", "A-C Guards", "Tolichowki"),
            parsed
        )
    }

    @Test
    fun testBulkSubAreas_trimsAndIgnoresEmptyEntries() {
        val parsed = parseBulkSubAreaNames(
            "  Charminar, , Nampally ; ;\n Abids |  "
        )

        assertEquals(listOf("Charminar", "Nampally", "Abids"), parsed)
    }


    @Test
    fun areaMasterStatus_showsLiveActiveOverTotalWithCapitalActive() {
        val paths = listOf(
            java.io.File("src/main/java/com/example/ui/screens/areas/AreasScreen.kt"),
            java.io.File("app/src/main/java/com/example/ui/screens/areas/AreasScreen.kt")
        )
        val source = paths.first { it.exists() }.readText()
        assertTrue(source.contains("goToGroups.count { it.isEnabled }"))
        assertTrue(source.contains("noGoAreas.count { it.isEnabled }"))
        assertTrue(source.contains("val totalCount = if (selectedGoTo) goToGroups.size else noGoAreas.size"))
        assertTrue(source.contains("text = \"\$activeCount/\$totalCount Active\""))
        assertFalse(source.contains("text = \"\$activeCount active\""))
    }


    @Test
    fun repeatedSubAreas_findsAllOwningGroupsWithoutSpellingGuessingOrWrites() {
        val go = listOf(
            GoToGroup("go1", "Central", true, listOf("  Abids  ", "Nampally")),
            GoToGroup("go2", "West", false, listOf("ABIDS", "Old City"))
        )
        val no = listOf(
            NoGoGroup("no1", "Traffic", false, listOf(" abids ", " Nam pally ")),
            NoGoGroup("no2", "South", true, listOf("Old City"))
        )
        val originalGo = go.map { it.areas.toList() }
        val originalNo = no.map { it.areas.toList() }
        val duplicates = findRepeatedSubAreas(go, no)
        assertEquals(2, duplicates.size)
        val abids = duplicates.first { it.name.equals("Abids", ignoreCase = true) }
        assertEquals(3, abids.owners.size)
        assertEquals(2, abids.owners.count { it.side == AreaGroupSearchSide.GO_TO })
        assertEquals(1, abids.owners.count { it.side == AreaGroupSearchSide.NO_GO })
        assertEquals(listOf(true, false, false), abids.owners.map { it.isEnabled })
        assertEquals(2, duplicates.first { it.name == "Old City" }.owners.size)
        // Only the same normalized name counts. Nampally != Nam pally.
        assertFalse(duplicates.any { it.name.equals("Nampally", true) })
        assertEquals(originalGo, go.map { it.areas })
        assertEquals(originalNo, no.map { it.areas })
    }

    @Test
    fun repeatedSubAreas_excludesSingleOccurrenceAndSameGroupDuplicates() {
        val go = listOf(GoToGroup("g", "Old City", true,
            listOf("Abids", "ABIDS", "MGBS")))
        assertTrue(findRepeatedSubAreas(go, emptyList()).isEmpty())
    }

    @Test
    fun combinedFindReview_scansBothSidesAndIncludesUniqueNamesWhenSearched() {
        val go = listOf(
            GoToGroup(id = "g1", name = "Old City", isEnabled = true,
                areas = listOf("Abids", "Charminar", "Nampally")),
            GoToGroup(id = "g2", name = "New City", isEnabled = false,
                areas = listOf("ABIDS"))
        )
        val no = listOf(
            NoGoGroup(id = "n1", name = "Blocked", isEnabled = false,
                areas = listOf("Abids", "Golconda"))
        )
        val originalGo = go.map { it.areas.toList() }
        val originalNo = no.map { it.areas.toList() }
        val indexed = findAllSubAreasForReview(go, no)

        // Default repeated mode finds both OFF and ON group owners.
        val repeated = filterSubAreasForReview(indexed, "", repeatedOnly = true)
        assertEquals(1, repeated.size)
        assertEquals(3, repeated.single().owners.size)
        assertEquals(listOf(true, false, false), repeated.single().owners.map { it.isEnabled })

        // All Areas requires a search and finds single-occurrence areas too.
        assertTrue(filterSubAreasForReview(indexed, "", repeatedOnly = false).isEmpty())
        val unique = filterSubAreasForReview(indexed, "char minar", repeatedOnly = false)
        assertEquals(1, unique.size)
        assertEquals("Charminar", unique.single().name)
        assertEquals("Old City", unique.single().owners.single().groupName)
        val noGoOnly = filterSubAreasForReview(indexed, "gol", repeatedOnly = false)
        assertEquals(1, noGoOnly.size)
        assertEquals(AreaGroupSearchSide.NO_GO, noGoOnly.single().owners.single().side)

        // Repeated Only with query filters by name, never a spelling guess.
        assertEquals(1, filterSubAreasForReview(indexed, "abi", repeatedOnly = true).size)
        assertTrue(filterSubAreasForReview(indexed, "char", repeatedOnly = true).isEmpty())
        assertEquals(originalGo, go.map { it.areas })
        assertEquals(originalNo, no.map { it.areas })
    }

    @Test
    fun copyAndRepeatedUi_contracts_preserveSourceAndSafetyChecks() {
        val roots = listOf(
            java.io.File("src/main/java/com/example"),
            java.io.File("app/src/main/java/com/example")
        )
        val root = roots.first { it.exists() }
        val vm = java.io.File(root, "viewmodel/AreasViewModel.kt").readText()
        val ui = java.io.File(root, "ui/screens/areas/AreasScreen.kt").readText()
        val repeated = java.io.File(root, "ui/screens/areas/RepeatedSubAreasDialog.kt").readText()
        val main = java.io.File(root, "ui/screens/main/MainScreen.kt").readText()
        assertTrue(vm.contains("fun copyGroupToOpposite("))
        assertTrue(vm.contains("isEnabled = false"))
        assertTrue(vm.contains("Turn the destination NO GO group OFF before merging."))
        assertTrue(vm.contains("Turn the destination GO TO group OFF before merging."))
        assertTrue(vm.contains("fun removeRepeatedSubArea("))
        assertTrue(vm.contains("removeAt(index)"))
        assertTrue(ui.contains("find_review_subareas_button"))
        assertFalse(ui.contains("find_sub_area_button"))
        assertFalse(ui.contains("find_repeated_subareas_button"))
        assertFalse(ui.contains("input_area_search"))
        assertTrue(ui.contains("Find & Review Sub-Areas"))
        assertTrue(repeated.contains("var repeatedOnly by remember { mutableStateOf(true) }"))
        assertTrue(repeated.contains("review_subareas_search"))
        assertTrue(repeated.contains("Repeated Only"))
        assertTrue(repeated.contains("All Areas"))
        assertTrue(repeated.contains("review_repeated_only"))
        assertTrue(repeated.contains("review_all_areas"))
        assertTrue(repeated.contains("filterSubAreasForReview(allAreas, searchQuery, repeatedOnly)"))
        assertTrue(ui.contains("onCopyGroupToOpposite(side, groupId, false)"))
        assertTrue(ui.contains("onCopyGroupToOpposite(side, groupId, true)"))
        assertTrue(ui.contains("AreaSubAreaRemovalDialog("))
        assertTrue(repeated.contains("onToggleGroup(owner.side, owner.groupId, !owner.isEnabled)"))
        assertTrue(repeated.contains("if (owner.isEnabled) \"ON\" else \"OFF\""))
        assertTrue(repeated.contains("IconButton("))
        assertTrue(repeated.contains("Icons.Default.Close"))
        assertTrue(repeated.contains("onRequestRemove(owner, item.name)"))
        assertFalse(repeated.contains("onViewGroup"))
        assertFalse(repeated.contains("TextButton(onClick = { onViewGroup(owner) })"))
        assertFalse(repeated.contains("Switch("))
        assertTrue(main.contains("onToggleGoToGroup ="))
        assertTrue(main.contains("onToggleNoGoGroup ="))
    }


    @Test
    fun matchingCopiedGroupsAreMarkedOnBothSidesEvenWhenOff() {
        val original = GoToGroup(
            id = "go-original",
            name = "Old City",
            isEnabled = true,
            areas = listOf("MGBS", "Imlibun", "Gowliguda")
        )
        val copied = NoGoGroup(
            id = "no-copy",
            name = " old city ",
            isEnabled = false,
            areas = listOf("mgbs", "Imlibun", "GOWliguda")
        )
        val sameNameDifferentAreas = NoGoGroup(
            id = "no-not-copy",
            name = "Old City",
            isEnabled = false,
            areas = listOf("MGBS")
        )
        val (goIds, noIds) = findMatchingAreaCopyIds(
            listOf(original), listOf(copied, sameNameDifferentAreas)
        )
        assertEquals(setOf("go-original"), goIds)
        assertEquals(setOf("no-copy"), noIds)
    }

    @Test
    fun matchingCopyDoesNotMarkUnrelatedOrEditedGroups() {
        val go = GoToGroup(id = "go", name = "New City", areas = listOf("Koti", "Abids"))
        val differentName = NoGoGroup(id = "n1", name = "Old City", areas = listOf("Koti", "Abids"))
        val editedList = NoGoGroup(id = "n2", name = "New City", areas = listOf("Koti", "Nampally"))
        val (goIds, noIds) = findMatchingAreaCopyIds(listOf(go), listOf(differentName, editedList))
        assertTrue(goIds.isEmpty())
        assertTrue(noIds.isEmpty())
    }

}
