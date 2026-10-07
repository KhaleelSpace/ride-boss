package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.database.GoToDao
import com.example.database.GoToGroupEntity
import com.example.database.NoGoDao
import com.example.database.NoGoGroupEntity
import com.example.model.AreaAction
import com.example.model.DistanceFilterConfig
import com.example.model.FareFilterConfig
import com.example.model.GoToGroup
import com.example.model.NoGoGroup
import com.example.model.RideFilterConfig
import com.example.network.SessionManager
import com.example.network.UserDataApi
import com.example.network.model.ApiResponse
import com.example.network.model.UserDataBackupDto
import com.example.network.model.UserDataBackupRequestDto
import com.example.network.model.UserSettingsBackupDto
import com.example.repository.AreaRepository
import com.example.repository.RidePreferencesRepository
import com.example.repository.UserDataSyncOutcome
import com.example.repository.UserDataSyncRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UserDataSyncRepositoryTest {

    private lateinit var context: Context
    private lateinit var sessionManager: SessionManager
    private lateinit var preferencesRepository: RidePreferencesRepository
    private lateinit var goToDao: FakeGoToDao
    private lateinit var noGoDao: FakeNoGoDao
    private lateinit var areaRepository: AreaRepository
    private lateinit var api: FakeUserDataApi
    private lateinit var repository: UserDataSyncRepository

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("ride_boss_user_data_sync", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("ride_boss_area_group_order", Context.MODE_PRIVATE)
            .edit().clear().commit()

        sessionManager = SessionManager(context)
        sessionManager.clearSession()
        sessionManager.saveTokens(
            accessToken = "access",
            refreshToken = "refresh",
            userId = "user_backup_1",
            email = "backup@example.com"
        )

        preferencesRepository = RidePreferencesRepository(context)
        preferencesRepository.restoreBackupSnapshot(UserSettingsBackupDto())
        goToDao = FakeGoToDao()
        noGoDao = FakeNoGoDao()
        areaRepository = AreaRepository(goToDao, noGoDao)
        api = FakeUserDataApi()

        repository = UserDataSyncRepository(
            context = context,
            api = api,
            sessionManager = sessionManager,
            preferencesRepository = preferencesRepository,
            areaRepository = areaRepository
        )
    }

    @Test
    fun `existing install seeds settings and areas then reinstall restores them`() = runBlocking {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                isMainFilterEnabled = false,
                fareFilterConfig = FareFilterConfig(
                    minFareRupees = 123f,
                    maxFareRupees = 456f
                ),
                isFastestModeEnabled = true,
                isBundleOrdersEnabled = true,
                isFilter2Enabled = true,
                filter2FareFilterConfig = FareFilterConfig(
                    minFareRupees = 155f,
                    maxFareRupees = null
                ),
                filter2DistanceFilterConfig = DistanceFilterConfig(
                    maxPickupDistanceKm = 1.1f,
                    maxDropDistanceKm = 9f
                ),
                isFilter3Enabled = true,
                filter3FareFilterConfig = FareFilterConfig(
                    minFareRupees = 166f,
                    maxFareRupees = null
                ),
                filter3DistanceFilterConfig = DistanceFilterConfig(
                    maxPickupDistanceKm = 1.3f,
                    maxDropDistanceKm = 11f
                )
            )
        )
        preferencesRepository.setSoundAlertsEnabled(false)

        areaRepository.addGoToGroup(
            GoToGroup(
                id = "go-1",
                name = "South West",
                isEnabled = true,
                areas = listOf("Mecca Masjid", "Birla Mandir"),
                maxPickupDistanceKm = 1.5f,
                createdAt = 100L
            )
        )
        areaRepository.addNoGoGroup(
            NoGoGroup(
                id = "no-1",
                name = "West",
                isEnabled = false,
                areas = listOf("Bandhpet", "Seemaguda"),
                preferredAction = AreaAction.REJECT,
                createdAt = 200L
            )
        )

        val seedResult = repository.restoreOrSeedCurrentUser()
        assertEquals(UserDataSyncOutcome.SEEDED, seedResult.getOrThrow())
        val seeded = api.lastSavedRequest
        assertNotNull(seeded)
        assertEquals(123f, seeded!!.payload.settings.minFareRupees)
        assertEquals(false, seeded.payload.settings.mainFilterEnabled)
        assertEquals(true, seeded.payload.settings.filter2Enabled)
        assertEquals(155f, seeded.payload.settings.filter2MinFareRupees)
        assertEquals(1.1f, seeded.payload.settings.filter2MaxPickupDistanceKm)
        assertEquals(9f, seeded.payload.settings.filter2MaxDropDistanceKm)
        assertEquals(true, seeded.payload.settings.filter3Enabled)
        assertEquals(166f, seeded.payload.settings.filter3MinFareRupees)
        assertEquals(1.3f, seeded.payload.settings.filter3MaxPickupDistanceKm)
        assertEquals(11f, seeded.payload.settings.filter3MaxDropDistanceKm)
        assertFalse(seeded.payload.settings.soundAlertsEnabled)
        assertEquals(listOf("Mecca Masjid", "Birla Mandir"), seeded.payload.goToGroups.single().areas)
        assertEquals(false, seeded.payload.noGoGroups.single().isEnabled)

        // Simulate uninstall/reinstall local-data loss. Authentication is re-established
        // before restore, so keep the signed-in user identity but clear user-scoped data
        // and sync metadata.
        preferencesRepository.restoreBackupSnapshot(UserSettingsBackupDto())
        preferencesRepository.setRideBossRunning(true)
        areaRepository.replaceAllAreas(emptyList(), emptyList())
        context.getSharedPreferences("ride_boss_user_data_sync", Context.MODE_PRIVATE)
            .edit().clear().commit()

        val restoredRepository = UserDataSyncRepository(
            context = context,
            api = api,
            sessionManager = sessionManager,
            preferencesRepository = preferencesRepository,
            areaRepository = areaRepository
        )

        val restoreResult = restoredRepository.restoreOrSeedCurrentUser()
        assertEquals(UserDataSyncOutcome.RESTORED, restoreResult.getOrThrow())

        val restoredConfig = preferencesRepository.filterConfig.first()
        assertEquals(false, restoredConfig.isMainFilterEnabled)
        assertEquals(123f, restoredConfig.fareFilterConfig.minFareRupees)
        assertEquals(456f, restoredConfig.fareFilterConfig.maxFareRupees)
        assertEquals(true, restoredConfig.isFastestModeEnabled)
        assertEquals(true, restoredConfig.isBundleOrdersEnabled)
        assertEquals(true, restoredConfig.isFilter2Enabled)
        assertEquals(155f, restoredConfig.filter2FareFilterConfig.minFareRupees)
        assertEquals(1.1f, restoredConfig.filter2DistanceFilterConfig.maxPickupDistanceKm)
        assertEquals(9f, restoredConfig.filter2DistanceFilterConfig.maxDropDistanceKm)
        assertEquals(true, restoredConfig.isFilter3Enabled)
        assertEquals(166f, restoredConfig.filter3FareFilterConfig.minFareRupees)
        assertEquals(1.3f, restoredConfig.filter3DistanceFilterConfig.maxPickupDistanceKm)
        assertEquals(11f, restoredConfig.filter3DistanceFilterConfig.maxDropDistanceKm)
        assertFalse(preferencesRepository.soundAlertsEnabled.first())
        assertFalse(preferencesRepository.isRideBossRunning.first())

        val restoredGoTo = areaRepository.goToGroups.first().single()
        assertEquals("South West", restoredGoTo.name)
        assertEquals(listOf("Mecca Masjid", "Birla Mandir"), restoredGoTo.areas)

        val restoredNoGo = areaRepository.noGoAreas.first().single()
        assertEquals("West", restoredNoGo.name)
        assertFalse(restoredNoGo.isEnabled)
        assertEquals(listOf("Bandhpet", "Seemaguda"), restoredNoGo.areas)
    }


    @Test
    fun `three filter values and on off states persist across repository recreation`() = runBlocking {
        val saved = RideFilterConfig(
            isMainFilterEnabled = true,
            fareFilterConfig = FareFilterConfig(minFareRupees = 91f, maxFareRupees = null),
            distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 0.9f, maxDropDistanceKm = 7f),
            isFilter2Enabled = false,
            filter2FareFilterConfig = FareFilterConfig(minFareRupees = 111f, maxFareRupees = null),
            filter2DistanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 1.1f, maxDropDistanceKm = 8f),
            isFilter3Enabled = true,
            filter3FareFilterConfig = FareFilterConfig(minFareRupees = 131f, maxFareRupees = null),
            filter3DistanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 1.3f, maxDropDistanceKm = 9f)
        )

        preferencesRepository.updateFilterConfig(saved)

        val recreated = RidePreferencesRepository(context)
        val restored = recreated.filterConfig.first()

        assertEquals(true, restored.isMainFilterEnabled)
        assertEquals(91f, restored.fareFilterConfig.minFareRupees)
        assertEquals(0.9f, restored.distanceFilterConfig.maxPickupDistanceKm)
        assertEquals(7f, restored.distanceFilterConfig.maxDropDistanceKm)

        assertEquals(false, restored.isFilter2Enabled)
        assertEquals(111f, restored.filter2FareFilterConfig.minFareRupees)
        assertEquals(1.1f, restored.filter2DistanceFilterConfig.maxPickupDistanceKm)
        assertEquals(8f, restored.filter2DistanceFilterConfig.maxDropDistanceKm)

        assertEquals(true, restored.isFilter3Enabled)
        assertEquals(131f, restored.filter3FareFilterConfig.minFareRupees)
        assertEquals(1.3f, restored.filter3DistanceFilterConfig.maxPickupDistanceKm)
        assertEquals(9f, restored.filter3DistanceFilterConfig.maxDropDistanceKm)
    }

    private class FakeUserDataApi : UserDataApi {
        var remoteBackup: UserDataBackupDto? = null
        var lastSavedRequest: UserDataBackupRequestDto? = null

        override suspend fun getUserData(): Response<ApiResponse<UserDataBackupDto>> {
            return Response.success(ApiResponse(success = true, data = remoteBackup))
        }

        override suspend fun saveUserData(
            request: UserDataBackupRequestDto
        ): Response<ApiResponse<UserDataBackupDto>> {
            lastSavedRequest = request
            remoteBackup = UserDataBackupDto(
                schemaVersion = request.schemaVersion,
                payload = request.payload,
                updatedAt = "2026-10-06T00:00:00.000Z"
            )
            return Response.success(ApiResponse(success = true, data = remoteBackup))
        }
    }

    private class FakeGoToDao : GoToDao {
        private val rows = MutableStateFlow<List<GoToGroupEntity>>(emptyList())

        override fun getAllGroups(): Flow<List<GoToGroupEntity>> = rows

        override suspend fun insertGroup(group: GoToGroupEntity) {
            rows.value = rows.value.filterNot { it.id == group.id } + group
        }

        override suspend fun insertGroups(groups: List<GoToGroupEntity>) {
            rows.value = groups
        }

        override suspend fun deleteAllGroups() {
            rows.value = emptyList()
        }

        override suspend fun updateGroup(group: GoToGroupEntity) {
            rows.value = rows.value.map { if (it.id == group.id) group else it }
        }

        override suspend fun deleteGroupById(groupId: String) {
            rows.value = rows.value.filterNot { it.id == groupId }
        }

        override suspend fun toggleGroup(groupId: String, isEnabled: Boolean) {
            rows.value = rows.value.map {
                if (it.id == groupId) it.copy(isEnabled = isEnabled) else it
            }
        }
    }

    private class FakeNoGoDao : NoGoDao {
        private val rows = MutableStateFlow<List<NoGoGroupEntity>>(emptyList())

        override fun getAllNoGoGroups(): Flow<List<NoGoGroupEntity>> = rows

        override suspend fun insertNoGoGroup(group: NoGoGroupEntity) {
            rows.value = rows.value.filterNot { it.id == group.id } + group
        }

        override suspend fun insertNoGoGroups(groups: List<NoGoGroupEntity>) {
            rows.value = groups
        }

        override suspend fun deleteAllNoGoGroups() {
            rows.value = emptyList()
        }

        override suspend fun updateNoGoGroup(group: NoGoGroupEntity) {
            rows.value = rows.value.map { if (it.id == group.id) group else it }
        }

        override suspend fun deleteNoGoGroupById(groupId: String) {
            rows.value = rows.value.filterNot { it.id == groupId }
        }

        override suspend fun toggleNoGoGroup(groupId: String, isEnabled: Boolean) {
            rows.value = rows.value.map {
                if (it.id == groupId) it.copy(isEnabled = isEnabled) else it
            }
        }
    }
}
