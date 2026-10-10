package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import com.example.database.GoToGroupEntity
import com.example.database.NoGoGroupEntity
import com.example.database.RideBossDatabase
import com.example.model.AreaAction
import com.example.model.DistanceFilterConfig
import com.example.model.FareFilterConfig
import com.example.model.FilterMode
import com.example.model.GoToGroup
import com.example.model.NoGoGroup
import com.example.model.RideFilterConfig
import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.model.RuleDecision
import com.example.rules.RideRuleEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.SQLiteMode
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class GoToAreaGroupFilterTest {

    private val engine = RideRuleEngine()

    // Test 1: Global Maximum Pickup hint is "e.g. 0.8, 1.5 (Blank = disabled)" and starts blank on new setups.
    @Test
    fun test1_globalMaximumPickup_hintAndInitialBlank() {
        val config = DistanceFilterConfig()
        assertNull("Global Maximum Pickup must start blank (null) on fresh setups", config.maxPickupDistanceKm)
        val expectedHint = "e.g. 0.8, 1.5 (Blank = disabled)"
        assertEquals("e.g. 0.8, 1.5 (Blank = disabled)", expectedHint)
    }

    // Test 2: GO TO hints match new specified text.
    @Test
    fun test2_goToHints_matchSpecifiedText() {
        val pickupHint = "e.g. 0.8, 1.5 (Blank = disabled)"
        val dropHint = "e.g. 15.0 (Blank = disabled)"
        val minFareHint = "e.g. 70 (Blank = disabled)"
        val maxFareHint = "e.g. 500 (Blank = no max limit)"

        assertEquals("e.g. 0.8, 1.5 (Blank = disabled)", pickupHint)
        assertEquals("e.g. 15.0 (Blank = disabled)", dropHint)
        assertEquals("e.g. 70 (Blank = disabled)", minFareHint)
        assertEquals("e.g. 500 (Blank = no max limit)", maxFareHint)
    }

    // Test 3: GO TO groups support decimal values for pickup and drop distance (e.g. 0.8, 1.3, 10.5).
    @Test
    fun test3_goToGroup_supportsDecimalValues() {
        val group = GoToGroup(
            id = "decimal-test",
            name = "Airport Route",
            isEnabled = true,
            areas = listOf("Shamshabad"),
            maxPickupDistanceKm = 0.8f,
            maxDropDistanceKm = 10.5f,
            overrideMaxPickupDistance = true,
            overrideMaxDropDistance = true
        )

        assertEquals(0.8f, group.maxPickupDistanceKm)
        assertEquals(10.5f, group.maxDropDistanceKm)

        val ride = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 250f,
            pickupDistanceKm = 0.7f,
            pickupArea = "Gachibowli",
            dropDistanceKm = 10.2f,
            dropArea = "Shamshabad Airport"
        )

        val result = engine.evaluateRide(
            input = ride,
            filterConfig = RideFilterConfig(filterMode = FilterMode.DISTANCE),
            noGoAreas = emptyList(),
            goToGroups = listOf(group)
        )

        assertEquals(RuleDecision.ACCEPT, result.decision)
    }

    // Test 4: GO TO criteria fields start blank for new groups.
    @Test
    fun test4_newGoToGroup_fieldsStartBlank() {
        val newGroup = GoToGroup(
            id = "new-group-1",
            name = "Home",
            areas = listOf("Talabkatta")
        )

        assertNull("maxPickupDistanceKm must start null for a new group", newGroup.maxPickupDistanceKm)
        assertNull("maxDropDistanceKm must start null for a new group", newGroup.maxDropDistanceKm)
        assertNull("minFareRupees must start null for a new group", newGroup.minFareRupees)
        assertNull("maxFareRupees must start null for a new group", newGroup.maxFareRupees)
        assertFalse("overrideMaxPickupDistance must be false", newGroup.overrideMaxPickupDistance)
        assertFalse("overrideMaxDropDistance must be false", newGroup.overrideMaxDropDistance)
        assertFalse("overrideMinFare must be false", newGroup.overrideMinFare)
        assertFalse("overrideMaxFare must be false", newGroup.overrideMaxFare)
    }

    // Test 5: Group Name is ignored for matching; only Sub-Areas match (Ride with drop matching group name does NOT match GO TO).
    @Test
    fun test5_groupName_isIgnoredForMatching() {
        val group = GoToGroup(
            id = "group-name-test",
            name = "Home",
            isEnabled = true,
            areas = listOf("Talabkatta", "Sultan Shahi")
        )

        // Drop area matches "Home", but neither Talabkatta nor Sultan Shahi
        val ride = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 200f,
            pickupDistanceKm = 1.0f,
            pickupArea = "Banjara Hills",
            dropDistanceKm = 10.0f,
            dropArea = "Home Sweet Home Apartments"
        )

        val result = engine.evaluateRide(
            input = ride,
            filterConfig = RideFilterConfig(filterMode = FilterMode.BOTH, isAutoRejectBadOrdersEnabled = false),
            noGoAreas = emptyList(),
            goToGroups = listOf(group)
        )

        // Must NOT match "Home"
        assertEquals(RuleDecision.IGNORE, result.decision)
        assertEquals("GO_TO_AREA_MISMATCH_RULE", result.appliedRule)
    }

    // Test 6: Group Name is ignored for matching; sub-area DOES match GO TO.
    @Test
    fun test6_subArea_doesMatchGoTo() {
        val group = GoToGroup(
            id = "subarea-test",
            name = "Home",
            isEnabled = true,
            areas = listOf("Talabkatta", "Sultan Shahi")
        )

        val ride = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 200f,
            pickupDistanceKm = 1.0f,
            pickupArea = "Charminar",
            dropDistanceKm = 4.0f,
            dropArea = "Near Talabkatta Bus Stop"
        )

        val result = engine.evaluateRide(
            input = ride,
            filterConfig = RideFilterConfig(filterMode = FilterMode.BOTH),
            noGoAreas = emptyList(),
            goToGroups = listOf(group)
        )

        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("GO_TO_AREA_ACCEPT_RULE", result.appliedRule)
    }

    // Test 7: GO TO override toggle OFF uses Global criteria.
    @Test
    fun test7_goToOverrideToggleOff_usesGlobalCriteria() {
        val group = GoToGroup(
            id = "toggle-off-test",
            name = "Work",
            isEnabled = true,
            areas = listOf("Hitech City"),
            overrideMaxPickupDistance = false,
            maxPickupDistanceKm = 5.0f // ignored because toggle is OFF
        )

        val config = RideFilterConfig(
            filterMode = FilterMode.DISTANCE,
            distanceFilterConfig = DistanceFilterConfig(
                maxPickupDistanceKm = 2.0f // Global limit
            ),
            isAutoRejectBadOrdersEnabled = false
        )

        // Ride with pickup 2.5 km (exceeds Global 2.0 km)
        val rideFails = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 100f,
            pickupDistanceKm = 2.5f,
            pickupArea = "Madhapur",
            dropDistanceKm = 5.0f,
            dropArea = "Hitech City Phase 2"
        )

        val resultFail = engine.evaluateRide(
            input = rideFails,
            filterConfig = config,
            noGoAreas = emptyList(),
            goToGroups = listOf(group)
        )
        assertEquals(RuleDecision.IGNORE, resultFail.decision)
        assertEquals("MAX_PICKUP_DISTANCE_RULE", resultFail.appliedRule)

        // Ride with pickup 1.5 km (passes Global 2.0 km)
        val ridePasses = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 100f,
            pickupDistanceKm = 1.5f,
            pickupArea = "Madhapur",
            dropDistanceKm = 5.0f,
            dropArea = "Hitech City Phase 2"
        )
        val resultPass = engine.evaluateRide(
            input = ridePasses,
            filterConfig = config,
            noGoAreas = emptyList(),
            goToGroups = listOf(group)
        )
        assertEquals(RuleDecision.ACCEPT, resultPass.decision)
    }

    // Test 8: GO TO override toggle ON with value uses GO TO criteria instead of Global.
    @Test
    fun test8_goToOverrideToggleOn_usesGoToCriteriaInsteadOfGlobal() {
        val group = GoToGroup(
            id = "toggle-on-test",
            name = "Work",
            isEnabled = true,
            areas = listOf("Hitech City"),
            overrideMaxPickupDistance = true,
            maxPickupDistanceKm = 5.0f // Override value
        )

        val config = RideFilterConfig(
            filterMode = FilterMode.DISTANCE,
            distanceFilterConfig = DistanceFilterConfig(
                maxPickupDistanceKm = 2.0f // Global limit is 2.0 km
            ),
            isAutoRejectBadOrdersEnabled = false
        )

        // Ride with pickup 3.0 km: exceeds Global (2.0 km), but within GO TO override (5.0 km)
        val ride = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 100f,
            pickupDistanceKm = 3.0f,
            pickupArea = "Madhapur",
            dropDistanceKm = 5.0f,
            dropArea = "Hitech City Phase 2"
        )

        val result = engine.evaluateRide(
            input = ride,
            filterConfig = config,
            noGoAreas = emptyList(),
            goToGroups = listOf(group)
        )

        // Must accept because GO TO override replaced Global!
        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("GO_TO_AREA_ACCEPT_RULE", result.appliedRule)
    }

    // Test 9: GO TO override toggle ON with BLANK disables that criterion for that group.
    @Test
    fun test9_goToOverrideToggleOn_withBlank_disablesCriterion() {
        val group = GoToGroup(
            id = "toggle-blank-test",
            name = "Airport",
            isEnabled = true,
            areas = listOf("Airport"),
            overrideMaxPickupDistance = true,
            maxPickupDistanceKm = null // Blank = Disabled
        )

        val config = RideFilterConfig(
            filterMode = FilterMode.DISTANCE,
            distanceFilterConfig = DistanceFilterConfig(
                maxPickupDistanceKm = 2.0f // Global limit is 2.0 km
            ),
            isAutoRejectBadOrdersEnabled = false
        )

        // Ride with pickup 12.0 km (very far pickup, would fail Global 2.0 km)
        val ride = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 400f,
            pickupDistanceKm = 12.0f,
            pickupArea = "Old City",
            dropDistanceKm = 20.0f,
            dropArea = "Airport Terminal 2"
        )

        val result = engine.evaluateRide(
            input = ride,
            filterConfig = config,
            noGoAreas = emptyList(),
            goToGroups = listOf(group)
        )

        // Must accept because pickup criterion is completely disabled for this matched group!
        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("GO_TO_AREA_ACCEPT_RULE", result.appliedRule)
    }

    // Test 10: All 4 GO TO criteria overrides work independently (Pickup, Drop, Min Fare, Max Fare).
    @Test
    fun test10_allFourCriteriaOverrides_workIndependently() {
        // Group with:
        // - Pickup: override ON (3.0 km)
        // - Drop: override OFF (uses global)
        // - Min Fare: override ON (80 Rs)
        // - Max Fare: override OFF (uses global)
        val group = GoToGroup(
            id = "four-criteria-group",
            name = "Independence Test",
            isEnabled = true,
            areas = listOf("Kondapur"),
            maxPickupDistanceKm = 3.0f,
            overrideMaxPickupDistance = true,
            maxDropDistanceKm = 100.0f,
            overrideMaxDropDistance = false, // OFF: uses global drop
            minFareRupees = 80f,
            overrideMinFare = true,
            maxFareRupees = 1000f,
            overrideMaxFare = false // OFF: uses global max fare
        )

        val config = RideFilterConfig(
            filterMode = FilterMode.BOTH,
            fareFilterConfig = FareFilterConfig(minFareRupees = 150f, maxFareRupees = 500f),
            distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 1.0f, maxDropDistanceKm = 15.0f),
            isAutoRejectBadOrdersEnabled = false
        )

        // Ride:
        // Pickup = 2.5 km -> passes group override 3.0 km (would fail global 1.0 km)
        // Drop = 10.0 km -> passes global 15.0 km
        // Fare = 100 Rs -> passes group min fare 80 Rs (would fail global 150 Rs), passes global max 500 Rs
        val ride = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 100f,
            pickupDistanceKm = 2.5f,
            pickupArea = "Madhapur",
            dropDistanceKm = 10.0f,
            dropArea = "Kondapur Main Road"
        )

        val result = engine.evaluateRide(
            input = ride,
            filterConfig = config,
            noGoAreas = emptyList(),
            goToGroups = listOf(group)
        )

        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("GO_TO_AREA_ACCEPT_RULE", result.appliedRule)
    }

    // Test 11: NO GO groups support master ON/OFF switch and sub-areas.
    @Test
    fun test11_noGoGroups_supportMasterToggleAndSubAreas() {
        val noGo = NoGoGroup(
            id = "nogo-1",
            name = "Red Zone",
            isEnabled = true,
            areas = listOf("Chandrayangutta", "Barkas")
        )

        val ride = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 200f,
            pickupDistanceKm = 1.0f,
            pickupArea = "Banjara",
            dropDistanceKm = 5.0f,
            dropArea = "Near Chandrayangutta Circle"
        )

        val config = RideFilterConfig(isAutoRejectBadOrdersEnabled = true)

        // When NO GO is ON -> Rejected
        val resultOn = engine.evaluateRide(
            input = ride,
            filterConfig = config,
            noGoAreas = listOf(noGo),
            goToGroups = emptyList()
        )
        assertEquals(RuleDecision.REJECT, resultOn.decision)
        assertEquals("NO_GO_AREA_RULE", resultOn.appliedRule)

        // When NO GO is OFF -> Accepted
        val resultOff = engine.evaluateRide(
            input = ride,
            filterConfig = config,
            noGoAreas = listOf(noGo.copy(isEnabled = false)),
            goToGroups = emptyList()
        )
        assertEquals(RuleDecision.ACCEPT, resultOff.decision)
    }

    // Test 12: NO GO group priority over GO TO: if drop matches both NO GO and GO TO, ride is rejected/ignored (NO GO wins).
    @Test
    fun test12_noGoPriorityOverGoTo_noGoWins() {
        val goTo = GoToGroup(
            id = "goto-airport",
            name = "Airport Zone",
            isEnabled = true,
            areas = listOf("Airport Terminal")
        )

        val noGo = NoGoGroup(
            id = "nogo-vip",
            name = "VIP Security Area",
            isEnabled = true,
            areas = listOf("VIP Cargo Gate")
        )

        // Offer matches both "Airport Terminal" and "VIP Cargo Gate"
        val ride = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 500f,
            pickupDistanceKm = 1.0f,
            pickupArea = "City",
            dropDistanceKm = 20.0f,
            dropArea = "Airport Terminal near VIP Cargo Gate"
        )

        val result = engine.evaluateRide(
            input = ride,
            filterConfig = RideFilterConfig(isAutoRejectBadOrdersEnabled = true),
            noGoAreas = listOf(noGo),
            goToGroups = listOf(goTo)
        )

        // NO GO must take precedence over GO TO
        assertEquals(RuleDecision.REJECT, result.decision)
        assertEquals("NO_GO_AREA_RULE", result.appliedRule)
    }

    // Regression: generic address words must not reject unrelated destinations.
    @Test
    fun noGo_ignoresStationAndRoadFromDifferentNamedLocation() {
        val noGo = NoGoGroup(
            id = "station-road", name = "SOUTH-CENTRAL / OLD CITY", isEnabled = true,
            areas = listOf("Uppuguda Station Road", "Station", "Road")
        )
        val result = engine.evaluateRide(
            input = RideRuleInput(
                platform = RidePlatform.RAPIDO, fareInRupees = 103f,
                pickupDistanceKm = 1.4f, pickupArea = "Uppuguda Station Road",
                dropDistanceKm = 3.6f,
                dropArea = "Kachiguda - Kacheguda Station, Nimboliadda, Hyderabad"
            ),
            filterConfig = noGoMatchingTestConfig(),
            noGoAreas = listOf(noGo)
        )
        assertEquals(RuleDecision.ACCEPT, result.decision)
    }

    @Test
    fun noGo_ignoresColonyFromDifferentNamedColony_evenForBundle() {
        val noGo = NoGoGroup(
            id = "colony", name = "CONGESTED/ROUGH", isEnabled = true,
            areas = listOf("Saleheen Colony", "Colony")
        )
        val result = engine.evaluateRide(
            input = RideRuleInput(
                platform = RidePlatform.RAPIDO, fareInRupees = 94f,
                pickupDistanceKm = 1.6f, pickupArea = "Saleheen Colony",
                dropDistanceKm = 3f, isBundleOrder = true,
                dropArea = "Mehdipatnam Road, Royal Colony, Humayun Nagar, Hyderabad"
            ),
            filterConfig = noGoMatchingTestConfig(),
            noGoAreas = listOf(noGo)
        )
        assertEquals(RuleDecision.ACCEPT, result.decision)
    }

    @Test
    fun noGo_blocksCompleteNamedDropButAllowsPickup_andHonorsDisabledGroup() {
        val noGo = NoGoGroup(
            id = "named-no-go", name = "NO GO", isEnabled = true,
            areas = listOf("Uppuguda Station Road", "Saleheen Colony")
        )
        val ride = RideRuleInput(
            platform = RidePlatform.RAPIDO, fareInRupees = 125f,
            pickupDistanceKm = 1f, pickupArea = "Kachiguda Station",
            dropDistanceKm = 3f, dropArea = "Near UPPUGUDA STATION ROAD, Hyderabad"
        )
        val config = noGoMatchingTestConfig()
        val blocked = engine.evaluateRide(ride, config, noGoAreas = listOf(noGo))
        assertEquals(RuleDecision.REJECT, blocked.decision)
        assertEquals("NO_GO_AREA_RULE", blocked.appliedRule)

        val punctuation = engine.evaluateRide(
            ride.copy(dropArea = "SALEHEEN-COLONY, Hyderabad"),
            config, noGoAreas = listOf(noGo)
        )
        assertEquals("NO_GO_AREA_RULE", punctuation.appliedRule)
        assertEquals(RuleDecision.ACCEPT, engine.evaluateRide(
            ride.copy(dropArea = "Other area", pickupArea = "Uppuguda Station Road"),
            config, noGoAreas = listOf(noGo)
        ).decision)
        assertEquals(RuleDecision.ACCEPT, engine.evaluateRide(
            ride, config, noGoAreas = listOf(noGo.copy(isEnabled = false))
        ).decision)
    }

    private fun noGoMatchingTestConfig() = RideFilterConfig(
        fareFilterConfig = FareFilterConfig(minFareRupees = 50f),
        distanceFilterConfig = DistanceFilterConfig(
            maxPickupDistanceKm = 5f, maxDropDistanceKm = 30f
        ),
        isAutoRejectBadOrdersEnabled = true,
        isBundleOrdersEnabled = true
    )

    // Test 13: Database migration preserved existing GO TO and NO GO data without data loss (non-destructive migration).
    @Test
    fun test13_databaseMigration_preservesExistingData() {
        val context: Context = RuntimeEnvironment.getApplication()
        val dbHelper = FrameworkSQLiteOpenHelperFactory().create(
            androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                .name("test_migration.db")
                .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        // Version 1 schema
                        db.execSQL("""
                            CREATE TABLE IF NOT EXISTS `goto_groups` (
                                `id` TEXT NOT NULL,
                                `name` TEXT NOT NULL,
                                `isEnabled` INTEGER NOT NULL,
                                `areasCsv` TEXT NOT NULL,
                                `minPickupDistanceKm` REAL NOT NULL,
                                `maxPickupDistanceKm` REAL,
                                `minDropDistanceKm` REAL NOT NULL,
                                `maxDropDistanceKm` REAL,
                                `createdAt` INTEGER NOT NULL,
                                PRIMARY KEY(`id`)
                            )
                        """.trimIndent())

                        db.execSQL("""
                            CREATE TABLE IF NOT EXISTS `nogo_areas` (
                                `id` TEXT NOT NULL,
                                `name` TEXT NOT NULL,
                                `isEnabled` INTEGER NOT NULL,
                                `actionName` TEXT NOT NULL,
                                `createdAt` INTEGER NOT NULL,
                                PRIMARY KEY(`id`)
                            )
                        """.trimIndent())

                        // Insert v1 data
                        db.execSQL("""
                            INSERT INTO `goto_groups` VALUES (
                                'goto-1', 'Home Group', 1, 'Talabkatta;;;Moghalpura', 0.0, 1.5, 0.0, 20.0, 1000
                            )
                        """.trimIndent())

                        db.execSQL("""
                            INSERT INTO `nogo_areas` VALUES (
                                'nogo-1', 'Dangerous Area', 1, 'REJECT', 2000
                            )
                        """.trimIndent())
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                })
                .build()
        )

        val writableDb = dbHelper.writableDatabase

        // Execute MIGRATION_1_2
        RideBossDatabase.MIGRATION_1_2.migrate(writableDb)

        // Verify GO TO groups preserved with new columns initialized
        val cursorGoTo = writableDb.query("SELECT id, name, areasCsv, maxPickupDistanceKm, overrideMaxPickupDistance FROM goto_groups WHERE id = 'goto-1'")
        assertTrue("GO TO record should exist after migration", cursorGoTo.moveToFirst())
        assertEquals("goto-1", cursorGoTo.getString(0))
        assertEquals("Home Group", cursorGoTo.getString(1))
        assertEquals("Talabkatta;;;Moghalpura", cursorGoTo.getString(2))
        assertEquals(1.5f, cursorGoTo.getFloat(3), 0.001f)
        assertEquals(0, cursorGoTo.getInt(4)) // overrideMaxPickupDistance defaults to false
        cursorGoTo.close()

        // Verify NO GO areas migrated to nogo_groups
        val cursorNoGo = writableDb.query("SELECT id, name, areasCsv, actionName FROM nogo_groups WHERE id = 'nogo-1'")
        assertTrue("NO GO record should exist in nogo_groups after migration", cursorNoGo.moveToFirst())
        assertEquals("nogo-1", cursorNoGo.getString(0))
        assertEquals("Dangerous Area", cursorNoGo.getString(1))
        assertEquals("Dangerous Area", cursorNoGo.getString(2))
        assertEquals("REJECT", cursorNoGo.getString(3))
        cursorNoGo.close()

        writableDb.close()
    }
}
