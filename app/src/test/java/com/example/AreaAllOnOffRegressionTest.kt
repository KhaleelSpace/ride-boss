package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.database.RideBossDatabase
import com.example.model.AreaGroupSearchSide
import com.example.model.GoToGroup
import com.example.model.NoGoGroup
import com.example.model.RideFilterConfig
import com.example.model.findAllGroupsEnableConflict
import com.example.model.masterResumeConflictMessage
import com.example.repository.AreaRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AreaAllOnOffRegressionTest {
    private val go = listOf(
        GoToGroup(id = "g1", name = "North", isEnabled = true, areas = listOf("Abids")),
        GoToGroup(id = "g2", name = "South", isEnabled = false, areas = listOf("Yakutpura")),
        GoToGroup(id = "g3", name = "West", isEnabled = false, areas = listOf("Jubilee Hills"))
    )
    private val no = listOf(
        NoGoGroup(id = "n1", name = "Traffic", isEnabled = true, areas = listOf("Koti")),
        NoGoGroup(id = "n2", name = "Rough", isEnabled = false, areas = listOf("Balapur")),
        NoGoGroup(id = "n3", name = "Narrow", isEnabled = false, areas = listOf("Chatrinaka"))
    )

    private suspend fun withDiskRepository(
        block: suspend (AreaRepository, () -> AreaRepository) -> Unit
    ) {
        val ctx: Context = ApplicationProvider.getApplicationContext()
        val filename = "bulk-area-test-" + UUID.randomUUID().toString()
        var db = Room.databaseBuilder(ctx, RideBossDatabase::class.java, filename).build()
        try {
            val current = AreaRepository(db.goToDao(), db.noGoDao())
            block(current) {
                // Reopen the SAME on-disk database as an app/repository restart.
                db.close()
                db = Room.databaseBuilder(ctx, RideBossDatabase::class.java, filename).build()
                AreaRepository(db.goToDao(), db.noGoDao())
            }
        } finally {
            db.close()
            ctx.deleteDatabase(filename)
        }
    }

    @Test fun goToAllOffThenAllOnUpdatesEverySwitchAndSurvivesReload() = runBlocking {
        withDiskRepository { current, reopen ->
            go.forEach { current.addGoToGroup(it) }
            current.setAllGoToGroupsEnabled(false)
            val off = current.goToGroups.first()
            assertEquals(0, off.count { it.isEnabled })
            assertTrue(off.none { it.isEnabled })
            val reloaded = reopen()
            assertTrue(reloaded.goToGroups.first().none { it.isEnabled })
            reloaded.setAllGoToGroupsEnabled(true)
            val on = reloaded.goToGroups.first()
            assertEquals(3, on.count { it.isEnabled })
            assertTrue(on.all { it.isEnabled })
            assertEquals(go.associate { it.id to it.name }, on.associate { it.id to it.name })
            assertEquals(go.associate { it.id to it.areas }, on.associate { it.id to it.areas })
        }
    }

    @Test fun noGoAllOffThenAllOnUpdatesEverySwitchAndSurvivesReload() = runBlocking {
        withDiskRepository { current, reopen ->
            no.forEach { current.addNoGoGroup(it) }
            current.setAllNoGoGroupsEnabled(false)
            assertEquals(0, current.noGoAreas.first().count { it.isEnabled })
            val reloaded = reopen()
            assertTrue(reloaded.noGoAreas.first().none { it.isEnabled })
            reloaded.setAllNoGoGroupsEnabled(true)
            val on = reloaded.noGoAreas.first()
            assertEquals(3, on.count { it.isEnabled })
            assertTrue(on.all { it.isEnabled })
            assertEquals(no.associate { it.id to it.name }, on.associate { it.id to it.name })
            assertEquals(no.associate { it.id to it.areas }, on.associate { it.id to it.areas })
        }
    }

    @Test fun individualMixedStatesMeanMasterOffWhileActiveCountIsCorrect() {
        assertFalse(go.all { it.isEnabled })
        assertFalse(no.all { it.isEnabled })
        assertEquals(1, go.count { it.isEnabled })
        assertEquals(1, no.count { it.isEnabled })
        assertTrue(go.map { it.copy(isEnabled = true) }.all { it.isEnabled })
        assertTrue(no.map { it.copy(isEnabled = true) }.all { it.isEnabled })
    }

    @Test fun goToAllOnIsNotBlockedByCrossSideOverlapAndSurvivesReload() = runBlocking {
        val other = listOf(NoGoGroup(id = "n", name = "Blocked", isEnabled = true,
            areas = listOf("YAKUTPURA")))
        withDiskRepository { repo, reopen ->
            go.forEach { repo.addGoToGroup(it) }
            other.forEach { repo.addNoGoGroup(it) }
            repo.setAllGoToGroupsEnabled(true)
            assertTrue(repo.goToGroups.first().all { it.isEnabled })
            assertEquals(other, repo.noGoAreas.first())

            val reloaded = reopen()
            assertTrue(reloaded.goToGroups.first().all { it.isEnabled })
            assertEquals(other, reloaded.noGoAreas.first())
        }
    }

    @Test fun noGoAllOnIsNotBlockedByCrossSideOverlapAndSurvivesReload() = runBlocking {
        val other = listOf(GoToGroup(id = "g", name = "Allowed", isEnabled = true,
            areas = listOf("Balapur")))
        withDiskRepository { repo, reopen ->
            no.forEach { repo.addNoGoGroup(it) }
            other.forEach { repo.addGoToGroup(it) }
            repo.setAllNoGoGroupsEnabled(true)
            assertTrue(repo.noGoAreas.first().all { it.isEnabled })
            assertEquals(other, repo.goToGroups.first())

            val reloaded = reopen()
            assertTrue(reloaded.noGoAreas.first().all { it.isEnabled })
            assertEquals(other, reloaded.goToGroups.first())
        }
    }

    @Test fun crossSideOverlapCanBeEnabledOnBothSides() = runBlocking {
        val sharedGo = GoToGroup(id = "shared-go", name = "Preferred", areas = listOf("Yakutpura"))
        val sharedNo = NoGoGroup(id = "shared-no", name = "Blocked", areas = listOf("Yakutpura"))
        withDiskRepository { repo, _ ->
            repo.addGoToGroup(sharedGo)
            repo.addNoGoGroup(sharedNo)
            repo.setAllGoToGroupsEnabled(true)
            repo.setAllNoGoGroupsEnabled(true)
            assertTrue(repo.goToGroups.first().single().isEnabled)
            assertTrue(repo.noGoAreas.first().single().isEnabled)
        }
    }

    @Test fun uiWiringKeepsAllOnMasterAndOneBulkUpdatePerSide() {
        fun source(relative: String): String {
            val path = "src/main/java/com/example/" + relative
            return listOf(File(path), File("app/" + path)).first { it.isFile }.readText()
        }
        val screen = source("ui/screens/areas/AreasScreen.kt")
        val vm = source("viewmodel/AreasViewModel.kt")
        val main = source("ui/screens/main/MainScreen.kt")
        val dao = source("database/RideBossDatabase.kt")
        assertTrue(screen.contains("Turn all GO TO groups ON or OFF."))
        assertTrue(screen.contains("Turn all NO GO groups ON or OFF."))
        assertTrue(screen.contains("states.isNotEmpty() && states.all { it }"))
        assertTrue(screen.contains("text = \"\$activeCount/\$totalCount Active\""))
        assertTrue(screen.contains("val totalCount = if (selectedGoTo) goToGroups.size else noGoAreas.size"))
        assertTrue(main.contains("onToggleGoToMaster = areasViewModel::toggleAllGoToGroups"))
        assertTrue(main.contains("onToggleNoGoMaster = areasViewModel::toggleAllNoGoGroups"))
        assertFalse(vm.contains("findAllGroupsEnableConflict(side, go, no, config)"))
        assertFalse(vm.contains("findMasterResumeConflict("))
        assertTrue(vm.contains("areaRepository.setAllGoToGroupsEnabled(enabled)"))
        assertTrue(vm.contains("areaRepository.setAllNoGoGroupsEnabled(enabled)"))
        assertTrue(vm.contains("syncGoToGate()") && vm.contains("syncNoGoGate()"))
        assertTrue(dao.contains("UPDATE goto_groups SET isEnabled = :isEnabled"))
        assertTrue(dao.contains("UPDATE nogo_groups SET isEnabled = :isEnabled"))
    }
}
