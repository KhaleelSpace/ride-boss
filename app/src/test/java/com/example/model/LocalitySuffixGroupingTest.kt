package com.example.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalitySuffixGroupingTest {
    @Test
    fun extractsLastTwoLettersIgnoringSpacesHyphensAndPunctuation() {
        assertEquals("DA", LocalitySuffixGrouping.suffixFor("Somajiguda"))
        assertEquals("DA", LocalitySuffixGrouping.suffixFor("Yellamma Banda"))
        assertEquals("GI", LocalitySuffixGrouping.suffixFor("Attapur -SR Digi"))
        assertEquals("RO", LocalitySuffixGrouping.suffixFor("LB Nagar Metro"))
        assertEquals("RO", LocalitySuffixGrouping.suffixFor("LBNagar Metro"))
        assertEquals("DA", LocalitySuffixGrouping.suffixFor("!!somajiguda?!"))
    }

    @Test
    fun emptyAndShortNamesUseOtherGroup() {
        assertEquals("OTHER", LocalitySuffixGrouping.suffixFor(""))
        assertEquals("OTHER", LocalitySuffixGrouping.suffixFor("A"))
        assertEquals("OTHER", LocalitySuffixGrouping.suffixFor("A-1"))
        assertEquals("OTHER", LocalitySuffixGrouping.suffixFor("---"))
    }

    @Test
    fun suffixGroupsAreOrderedAlphabeticallyAndOtherIsLast() {
        val groups = LocalitySuffixGrouping.groupBySuffix(
            listOf("NameZZ", "NameBA", "NameAB", "NameAA", "A", "")
        ) { it }
        assertEquals(listOf("AA", "AB", "BA", "ZZ", "OTHER"), groups.map { it.suffix })
    }

    @Test
    fun namesSortAlphabeticallyAndDuplicatesRemain() {
        val names = listOf("Yousufguda", "Somajiguda", "Kachiguda", "Kachiguda", "Yellamma Banda")
        val group = LocalitySuffixGrouping.groupBySuffix(names) { it }.single()
        assertEquals("DA", group.suffix)
        assertEquals(
            listOf("Kachiguda", "Kachiguda", "Somajiguda", "Yellamma Banda", "Yousufguda"),
            group.items
        )
        assertEquals(2, group.items.count { it == "Kachiguda" })
    }

    @Test
    fun formattedCopyContainsOnlySortedLocalityNamesWithoutSuffixHeadings() {
        val formatted = LocalitySuffixGrouping.formatSorted(
            listOf("Somajiguda", "Attapur -SR Digi", "Yellamma Banda",
                "Kachiguda", "Yousufguda", "LB Nagar Metro", "LBNagar Metro")
        )
        assertEquals(
            "Kachiguda\nSomajiguda\nYellamma Banda\nYousufguda\n" +
                "Attapur -SR Digi\nLB Nagar Metro\nLBNagar Metro",
            formatted
        )
        assertFalse(formatted.contains("DA"))
        assertFalse(formatted.contains("GI"))
        assertFalse(formatted.contains("RO"))
    }

    @Test
    fun sortingDoesNotChangeSavedGoToNoGoListsOrSwitches() {
        val saved = listOf("Yousufguda", "Kachiguda", "Attapur -SR Digi")
        val goTo = GoToGroup(id = "go-1", name = "Home", isEnabled = false, areas = saved)
        val noGo = NoGoGroup(id = "no-1", name = "Restricted", isEnabled = true, areas = saved)

        LocalitySuffixGrouping.groupBySuffix(goTo.areas) { it }
        LocalitySuffixGrouping.groupBySuffix(noGo.areas) { it }

        assertEquals(saved, goTo.areas)
        assertEquals(saved, noGo.areas)
        assertFalse(goTo.isEnabled)
        assertTrue(noGo.isEnabled)
    }
}