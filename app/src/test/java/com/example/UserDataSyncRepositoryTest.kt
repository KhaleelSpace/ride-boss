package com.example

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import com.example.database.GoToDao
import com.example.database.GoToGroupEntity
import com.example.database.NoGoDao
import com.example.database.NoGoGroupEntity
import com.example.model.AreaAction
import com.example.model.DistanceFilterConfig
import com.example.model.DynamicFilterRule
import com.example.model.KmEarningsSet
import com.example.model.FareFilterConfig
import com.example.model.GoToGroup
import com.example.model.NoGoGroup
import com.example.model.RideFilterConfig
import com.example.model.TimeBasedOrderFilter
import com.example.network.SessionManager
import com.example.network.NetworkClient
import com.example.network.UserDataApi
import com.example.network.model.ApiResponse
import com.example.network.model.UserDataBackupDto
import com.example.network.model.UserDataBackupRequestDto
import com.example.network.model.UserDataPayloadDto
import com.example.network.model.UserSettingsBackupDto
import com.example.repository.AreaRepository
import com.example.repository.RidePreferencesRepository
import com.example.repository.UserDataSyncOutcome
import com.example.repository.UserDataSyncRepository
import com.example.repository.dataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody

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
        context.dataStore.edit { it.clear() }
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
            email = "webkaleem@gmail.com"
        )

        preferencesRepository = RidePreferencesRepository(context)
        // Leave DataStore empty: defaults must come from the real fresh-install path.
        goToDao = FakeGoToDao()
        noGoDao = FakeNoGoDao()
        areaRepository = AreaRepository(goToDao, noGoDao)
        api = FakeUserDataApi(sessionManager)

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
                distanceFilterConfig = DistanceFilterConfig(
                    maxPickupDistanceKm = 0.6f,
                    maxDropDistanceKm = 5.5f
                ),
                isFastestModeEnabled = true,
                fastestModeMaxPickupDistanceKm = 1.2f,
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
                ),
                isFilter4Enabled = true,
                filter4FareFilterConfig = FareFilterConfig(
                    minFareRupees = 177f,
                    maxFareRupees = null
                ),
                filter4DistanceFilterConfig = DistanceFilterConfig(
                    maxPickupDistanceKm = 1.4f,
                    maxDropDistanceKm = 12f
                ),
                isFilter5Enabled = false,
                filter5FareFilterConfig = FareFilterConfig(
                    minFareRupees = 188f,
                    maxFareRupees = null
                ),
                filter5DistanceFilterConfig = DistanceFilterConfig(
                    maxPickupDistanceKm = 1.5f,
                    maxDropDistanceKm = 13f
                ),
                isFilter6Enabled = true,
                filter6FareFilterConfig = FareFilterConfig(
                    minFareRupees = 199f,
                    maxFareRupees = null
                ),
                filter6DistanceFilterConfig = DistanceFilterConfig(
                    maxPickupDistanceKm = 1.6f,
                    maxDropDistanceKm = 14f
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

        // Existing, unclaimed settings and areas require an explicit Keep Device choice.
        val firstLogin = repository.restoreOrSeedCurrentUser()
        assertEquals(UserDataSyncOutcome.CONFLICT, firstLogin.getOrThrow())
        assertEquals(0, api.saveAttempts.size)
        assertNull(repository.conflictState.value?.localOwnerUserId)
        assertFalse(preferencesRepository.soundAlertsEnabled.first())
        assertEquals("South West", areaRepository.goToGroups.first().single().name)

        assertEquals(
            UserDataSyncOutcome.UPLOADED_LOCAL_CHANGES,
            repository.keepDeviceVersionConfirmed().getOrThrow()
        )
        assertEquals(1, api.saveAttempts.size)
        assertEquals("user_backup_1", api.saveAttempts.single().authenticatedUserId)

        val seeded = api.lastSavedRequest
        assertNotNull(seeded)
        assertEquals(123f, seeded!!.payload.settings.minFareRupees)
        assertEquals(0.6f, seeded.payload.settings.maxPickupDistanceKm)
        assertEquals(true, seeded.payload.settings.fastestModeEnabled)
        assertEquals(1.2f, seeded.payload.settings.fastestModeMaxPickupDistanceKm)
        assertEquals(false, seeded.payload.settings.mainFilterEnabled)
        assertEquals(true, seeded.payload.settings.filter2Enabled)
        assertEquals(155f, seeded.payload.settings.filter2MinFareRupees)
        assertEquals(1.1f, seeded.payload.settings.filter2MaxPickupDistanceKm)
        assertEquals(9f, seeded.payload.settings.filter2MaxDropDistanceKm)
        assertEquals(true, seeded.payload.settings.filter3Enabled)
        assertEquals(166f, seeded.payload.settings.filter3MinFareRupees)
        assertEquals(1.3f, seeded.payload.settings.filter3MaxPickupDistanceKm)
        assertEquals(11f, seeded.payload.settings.filter3MaxDropDistanceKm)
        assertEquals(true, seeded.payload.settings.filter4Enabled)
        assertEquals(177f, seeded.payload.settings.filter4MinFareRupees)
        assertEquals(1.4f, seeded.payload.settings.filter4MaxPickupDistanceKm)
        assertEquals(12f, seeded.payload.settings.filter4MaxDropDistanceKm)
        assertEquals(false, seeded.payload.settings.filter5Enabled)
        assertEquals(188f, seeded.payload.settings.filter5MinFareRupees)
        assertEquals(1.5f, seeded.payload.settings.filter5MaxPickupDistanceKm)
        assertEquals(13f, seeded.payload.settings.filter5MaxDropDistanceKm)
        assertEquals(true, seeded.payload.settings.filter6Enabled)
        assertEquals(199f, seeded.payload.settings.filter6MinFareRupees)
        assertEquals(1.6f, seeded.payload.settings.filter6MaxPickupDistanceKm)
        assertEquals(14f, seeded.payload.settings.filter6MaxDropDistanceKm)
        assertFalse(seeded.payload.settings.soundAlertsEnabled)
        assertEquals(listOf("Mecca Masjid", "Birla Mandir"), seeded.payload.goToGroups.single().areas)
        assertEquals(false, seeded.payload.noGoGroups.single().isEnabled)

        // Simulate uninstall/reinstall local-data loss. Authentication is re-established
        // before restore, so keep the signed-in user identity but clear user-scoped data
        // and sync metadata.
        preferencesRepository.setRideBossRunning(true)
        context.dataStore.edit { it.clear() }
        areaRepository.replaceAllAreas(emptyList(), emptyList())
        context.getSharedPreferences("ride_boss_area_group_order", Context.MODE_PRIVATE)
            .edit().clear().commit()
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
        assertEquals(0.6f, restoredConfig.distanceFilterConfig.maxPickupDistanceKm)
        assertEquals(true, restoredConfig.isFastestModeEnabled)
        assertEquals(1.2f, restoredConfig.fastestModeMaxPickupDistanceKm)
        assertEquals(true, restoredConfig.isBundleOrdersEnabled)
        assertEquals(true, restoredConfig.isFilter2Enabled)
        assertEquals(155f, restoredConfig.filter2FareFilterConfig.minFareRupees)
        assertEquals(1.1f, restoredConfig.filter2DistanceFilterConfig.maxPickupDistanceKm)
        assertEquals(9f, restoredConfig.filter2DistanceFilterConfig.maxDropDistanceKm)
        assertEquals(true, restoredConfig.isFilter3Enabled)
        assertEquals(166f, restoredConfig.filter3FareFilterConfig.minFareRupees)
        assertEquals(1.3f, restoredConfig.filter3DistanceFilterConfig.maxPickupDistanceKm)
        assertEquals(11f, restoredConfig.filter3DistanceFilterConfig.maxDropDistanceKm)
        assertEquals(true, restoredConfig.isFilter4Enabled)
        assertEquals(177f, restoredConfig.filter4FareFilterConfig.minFareRupees)
        assertEquals(1.4f, restoredConfig.filter4DistanceFilterConfig.maxPickupDistanceKm)
        assertEquals(12f, restoredConfig.filter4DistanceFilterConfig.maxDropDistanceKm)
        assertEquals(false, restoredConfig.isFilter5Enabled)
        assertEquals(188f, restoredConfig.filter5FareFilterConfig.minFareRupees)
        assertEquals(1.5f, restoredConfig.filter5DistanceFilterConfig.maxPickupDistanceKm)
        assertEquals(13f, restoredConfig.filter5DistanceFilterConfig.maxDropDistanceKm)
        assertEquals(true, restoredConfig.isFilter6Enabled)
        assertEquals(199f, restoredConfig.filter6FareFilterConfig.minFareRupees)
        assertEquals(1.6f, restoredConfig.filter6DistanceFilterConfig.maxPickupDistanceKm)
        assertEquals(14f, restoredConfig.filter6DistanceFilterConfig.maxDropDistanceKm)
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
    fun `six filter values and on off states persist across repository recreation`() = runBlocking {
        val saved = RideFilterConfig(
            isMainFilterEnabled = true,
            fareFilterConfig = FareFilterConfig(minFareRupees = 91f, maxFareRupees = null),
            distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 0.9f, maxDropDistanceKm = 7f),
            isFilter2Enabled = false,
            filter2FareFilterConfig = FareFilterConfig(minFareRupees = 111f, maxFareRupees = null),
            filter2DistanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 1.1f, maxDropDistanceKm = 8f),
            isFilter3Enabled = true,
            filter3FareFilterConfig = FareFilterConfig(minFareRupees = 131f, maxFareRupees = null),
            filter3DistanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 1.3f, maxDropDistanceKm = 9f),
            isFilter4Enabled = false,
            filter4FareFilterConfig = FareFilterConfig(minFareRupees = 141f, maxFareRupees = null),
            filter4DistanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 1.4f, maxDropDistanceKm = 10f),
            isFilter5Enabled = true,
            filter5FareFilterConfig = FareFilterConfig(minFareRupees = 151f, maxFareRupees = null),
            filter5DistanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 1.5f, maxDropDistanceKm = 11f),
            isFilter6Enabled = true,
            filter6FareFilterConfig = FareFilterConfig(minFareRupees = 161f, maxFareRupees = null),
            filter6DistanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 1.6f, maxDropDistanceKm = 12f)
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

        assertEquals(false, restored.isFilter4Enabled)
        assertEquals(141f, restored.filter4FareFilterConfig.minFareRupees)
        assertEquals(1.4f, restored.filter4DistanceFilterConfig.maxPickupDistanceKm)
        assertEquals(10f, restored.filter4DistanceFilterConfig.maxDropDistanceKm)

        assertEquals(true, restored.isFilter5Enabled)
        assertEquals(151f, restored.filter5FareFilterConfig.minFareRupees)
        assertEquals(1.5f, restored.filter5DistanceFilterConfig.maxPickupDistanceKm)
        assertEquals(11f, restored.filter5DistanceFilterConfig.maxDropDistanceKm)

        assertEquals(true, restored.isFilter6Enabled)
        assertEquals(161f, restored.filter6FareFilterConfig.minFareRupees)
        assertEquals(1.6f, restored.filter6DistanceFilterConfig.maxPickupDistanceKm)
        assertEquals(12f, restored.filter6DistanceFilterConfig.maxDropDistanceKm)
    }

    @Test
    fun `SmartDrivo extended filter settings survive backup snapshot restore`() = runBlocking {
        val saved = UserSettingsBackupDto(
            additionalNormalFilters = listOf(
                DynamicFilterRule("smart-normal-1", enabled = true, minimumRupees = 275f, maxPickupKm = 0.8f, maxDropKm = 6.5f)
            ),
            extraAmountFilters = listOf(
                DynamicFilterRule("smart-extra-1", enabled = true, minimumRupees = 350f)
            ),
            exclusiveSmartFilterMode = "KM_EARNINGS",
            kmEarningsSets = listOf(
                KmEarningsSet("earnings-set-1", enabled = true, maxPickupKm = 1.2f, minDropKm = 2.3f, minRupeesPerDropKm = 25f)
            ),
            minHourlyRupeesPerHour = 160f,
            minHourlyMaxPickupKm = 2.1f,
            fareMatchMinFareRupees = 125f,
            fareMatchMaxFareRupees = 525f,
            distanceMatchMaxPickupKm = 1.4f,
            distanceMatchMaxDropKm = 7.2f,
            timeBasedFiltersMasterEnabled = true,
            timeBasedFilters = listOf(
                TimeBasedOrderFilter(
                    id = "backup-time-based-row",
                    enabled = true,
                    minFareRupees = 140f,
                    maxPickupKm = 0.9f,
                    maxDropTimeMinutes = 32f
                )
            ),
            activeRideFilterFamilyMode = "TIME_BASED"
        )

        preferencesRepository.restoreBackupSnapshot(saved)
        val recreated = RidePreferencesRepository(context)
        val restored = recreated.createBackupSnapshot()

        assertEquals(saved.additionalNormalFilters, restored.additionalNormalFilters)
        assertEquals(saved.extraAmountFilters, restored.extraAmountFilters)
        assertEquals(saved.exclusiveSmartFilterMode, restored.exclusiveSmartFilterMode)
        assertEquals(saved.kmEarningsSets, restored.kmEarningsSets)
        assertEquals(saved.minHourlyRupeesPerHour, restored.minHourlyRupeesPerHour)
        assertEquals(saved.minHourlyMaxPickupKm, restored.minHourlyMaxPickupKm)
        assertEquals(saved.fareMatchMinFareRupees, restored.fareMatchMinFareRupees)
        assertEquals(saved.fareMatchMaxFareRupees, restored.fareMatchMaxFareRupees)
        assertEquals(saved.distanceMatchMaxPickupKm, restored.distanceMatchMaxPickupKm)
        assertEquals(saved.distanceMatchMaxDropKm, restored.distanceMatchMaxDropKm)
        assertEquals(saved.timeBasedFiltersMasterEnabled, restored.timeBasedFiltersMasterEnabled)
        assertEquals(saved.timeBasedFilters, restored.timeBasedFilters)
        assertEquals(saved.activeRideFilterFamilyMode, restored.activeRideFilterFamilyMode)
    }

    @Test
    fun `ordinary customer account switch archives previous settings and restores the new account`() = runBlocking {
        repository.restoreOrSeedCurrentUser().getOrThrow()
        preferencesRepository.restoreBackupSnapshot(
            UserSettingsBackupDto(
                exclusiveSmartFilterMode = "KM_EARNINGS",
                kmEarningsSets = listOf(
                    KmEarningsSet("account-switch-earnings", true, 1.1f, 2.2f, 24f)
                )
            )
        )

        sessionManager.saveTokens(
            accessToken = "access-user-2",
            refreshToken = "refresh-user-2",
            userId = "user_backup_2",
            email = "second@example.com"
        )
        api.remoteBackup = null
        api.serverRevision = 0

        assertEquals(UserDataSyncOutcome.RESTORED, repository.restoreOrSeedCurrentUser().getOrThrow())
        assertNull(repository.conflictState.value)
        assertEquals(
            "user_backup_2",
            context.getSharedPreferences("ride_boss_user_data_sync", Context.MODE_PRIVATE)
                .getString("local_owner_user_id", null)
        )
        val activeSettings = preferencesRepository.createBackupSnapshot()
        assertEquals("STANDARD", activeSettings.exclusiveSmartFilterMode)
        assertTrue(activeSettings.kmEarningsSets.isEmpty())

        val syncPrefs = context.getSharedPreferences("ride_boss_user_data_sync", Context.MODE_PRIVATE)
        val archiveJson = syncPrefs.all.entries
            .first { it.key.startsWith("preserved_local_snapshot_user_backup_1_") }
            .value as String
        val archived = NetworkClient.moshi.adapter(UserDataBackupDto::class.java).fromJson(archiveJson)
        assertEquals("KM_EARNINGS", archived?.payload?.settings?.exclusiveSmartFilterMode)
        assertEquals("account-switch-earnings", archived?.payload?.settings?.kmEarningsSets?.single()?.id)
    }

    @Test
    fun `legacy Main Filter pickup value remains the Fastest Mode fallback when explicitly saved`() = runBlocking {
        context.dataStore.edit {
            it[androidx.datastore.preferences.core.stringPreferencesKey("max_pickup_km_val")] = "1.4"
        }

        assertEquals(
            1.4f,
            preferencesRepository.filterConfig.first().fastestModeMaxPickupDistanceKm!!,
            0.001f
        )
    }

    @Test
    fun `fresh installation restores existing account data without a false conflict`() = runBlocking {
        // This scenario represents an ordinary customer, not an approved pilot account.
        sessionManager.saveTokens(
            accessToken = "access",
            refreshToken = "refresh",
            userId = "user_backup_1",
            email = "customer@example.com"
        )
        assertTrue(context.dataStore.data.first().asMap().isEmpty())
        val cleanSettings = preferencesRepository.createBackupSnapshot()
        val normalizedCleanSettings = cleanSettings.copy(
            additionalNormalFilters = cleanSettings.additionalNormalFilters?.takeIf { it.isNotEmpty() },
            multipleFiltersMasterEnabled =
                !cleanSettings.additionalNormalFilters.isNullOrEmpty() && cleanSettings.multipleFiltersMasterEnabled,
            extraFiltersMasterEnabled =
                cleanSettings.extraAmountFilters.isNotEmpty() && cleanSettings.extraFiltersMasterEnabled
        )
        val expectedCleanDefaults = UserSettingsBackupDto().copy(
            multipleFiltersMasterEnabled = false,
            extraFiltersMasterEnabled = false,
            activeRideFilterFamilyMode = "STANDARD"
        )
        assertEquals(
            "Fresh-install settings must normalize to the repository's clean defaults",
            expectedCleanDefaults,
            normalizedCleanSettings
        )
        assertFalse(cleanSettings.multipleFiltersMasterEnabled)
        assertFalse(cleanSettings.extraFiltersMasterEnabled)
        assertEquals(3.0f, cleanSettings.fastestModeMaxPickupDistanceKm!!, 0.001f)
        assertEquals(3.0f, preferencesRepository.filterConfig.first().fastestModeMaxPickupDistanceKm!!, 0.001f)
        assertEquals(3.0f, RideFilterConfig().fastestModeMaxPickupDistanceKm!!, 0.001f)
        api.serverRevision = 4
        api.remoteBackup = UserDataBackupDto(
            schemaVersion = 1,
            payload = UserDataPayloadDto(
                settings = UserSettingsBackupDto(tutorialCompleted = true, minFareRupees = 275f)
            ),
            revision = 4,
            versionedSyncEnabled = true
        )

        val result = repository.restoreOrSeedCurrentUser()

        assertEquals(UserDataSyncOutcome.RESTORED, result.getOrThrow())
        assertEquals(true, preferencesRepository.isTutorialCompleted.first())
        assertEquals(275f, preferencesRepository.filterConfig.first().fareFilterConfig.minFareRupees)
        assertNull(repository.conflictState.value)
        assertEquals(
            "user_backup_1",
            context.getSharedPreferences("ride_boss_user_data_sync", Context.MODE_PRIVATE)
                .getString("local_owner_user_id", null)
        )
        assertTrue(
            context.getSharedPreferences("ride_boss_user_data_sync", Context.MODE_PRIVATE)
                .all.keys.none { it.startsWith("preserved_local_snapshot_") }
        )
    }

    @Test
    fun `unclaimed non-empty new phone data conflicts instead of being silently replaced by server data`() = runBlocking {
        api.serverRevision = 6
        api.remoteBackup = UserDataBackupDto(
            schemaVersion = 1,
            payload = UserDataPayloadDto(
                settings = UserSettingsBackupDto(tutorialCompleted = true, minFareRupees = 300f)
            ),
            revision = 6,
            versionedSyncEnabled = true
        )
        preferencesRepository.setSoundAlertsEnabled(false)
        areaRepository.addGoToGroup(
            GoToGroup(
                id = "new-phone-local-go",
                name = "Local phone areas",
                isEnabled = true,
                areas = listOf("Ameerpet", "Madhapur"),
                createdAt = 444L
            )
        )

        val result = repository.restoreOrSeedCurrentUser()

        assertEquals(UserDataSyncOutcome.CONFLICT, result.getOrThrow())
        assertEquals(false, preferencesRepository.soundAlertsEnabled.first())
        assertEquals("Local phone areas", areaRepository.goToGroups.first().single().name)
        assertEquals(300f, repository.conflictState.value?.remoteSnapshot?.payload?.settings?.minFareRupees)
        assertEquals(null, repository.conflictState.value?.localOwnerUserId)
        assertNull(api.lastSavedRequest)

        // Cancel means doing nothing: no server upload and no local replacement.
        assertEquals(false, preferencesRepository.soundAlertsEnabled.first())
        assertEquals("Local phone areas", areaRepository.goToGroups.first().single().name)

        // Explicitly selecting the account's website copy first archives this phone's data.
        assertTrue(repository.useWebsiteVersion().isSuccess)
        assertEquals(true, preferencesRepository.isTutorialCompleted.first())
        assertEquals(300f, preferencesRepository.filterConfig.first().fareFilterConfig.minFareRupees)
        assertTrue(areaRepository.goToGroups.first().isEmpty())

        val syncPrefs = context.getSharedPreferences("ride_boss_user_data_sync", Context.MODE_PRIVATE)
        val archiveEntry = syncPrefs.all.entries
            .first { it.key.startsWith("preserved_local_snapshot_unclaimed_for_user_backup_1_") }
        val archiveKey = archiveEntry.key
        val archiveJson = archiveEntry.value as String
        val archived = NetworkClient.moshi.adapter(UserDataBackupDto::class.java).fromJson(archiveJson)
        assertEquals(false, archived?.payload?.settings?.soundAlertsEnabled)
        assertEquals("Local phone areas", archived?.payload?.goToGroups?.single()?.name)

        // A later conflict for this account must retain the exact archive reference
        // and make the unclaimed snapshot recoverable through this account's UI flow.
        api.serverRevision += 1
        api.remoteBackup = api.remoteBackup!!.copy(revision = api.serverRevision)
        preferencesRepository.setSoundAlertsEnabled(true)
        assertTrue(repository.markDirtyAndBackup().isSuccess)
        val recoveryConflict = repository.conflictState.value
        assertNotNull(recoveryConflict)
        assertEquals(archiveKey, recoveryConflict?.localArchiveKey)
        assertTrue(recoveryConflict?.hasSavedLocalArchive == true)

        assertEquals(
            UserDataSyncOutcome.CONFLICT,
            repository.restoreSavedLocalSnapshotForCurrentAccount().getOrThrow()
        )
        assertEquals(false, preferencesRepository.soundAlertsEnabled.first())
        assertEquals("Local phone areas", areaRepository.goToGroups.first().single().name)
        assertNull(api.lastSavedRequest)

        // A second account must not discover the first account's unclaimed archive.
        sessionManager.saveTokens(
            accessToken = "other-access",
            refreshToken = "other-refresh",
            userId = "user_backup_2",
            email = "other@example.com"
        )
        api.remoteBackup = null
        api.serverRevision = 0
        assertEquals(UserDataSyncOutcome.RESTORED, repository.restoreOrSeedCurrentUser().getOrThrow())
        assertNull(repository.conflictState.value)
        assertEquals("user_backup_2", context.getSharedPreferences(
            "ride_boss_user_data_sync", Context.MODE_PRIVATE
        ).getString("local_owner_user_id", null))
        assertTrue(areaRepository.goToGroups.first().isEmpty())
        assertTrue(preferencesRepository.soundAlertsEnabled.first())
    }


    @Test
    fun `preserved local archives are capped per account and keep the newest recovery reference`() = runBlocking {
        api.serverRevision = 1
        api.remoteBackup = UserDataBackupDto(
            schemaVersion = 1,
            payload = UserDataPayloadDto(
                settings = UserSettingsBackupDto(tutorialCompleted = true, minFareRupees = 275f)
            ),
            revision = 1,
            versionedSyncEnabled = true
        )
        assertEquals(UserDataSyncOutcome.RESTORED, repository.restoreOrSeedCurrentUser().getOrThrow())

        repeat(6) { index ->
            preferencesRepository.setSoundAlertsEnabled(index % 2 == 0)
            api.serverRevision += 1
            api.remoteBackup = api.remoteBackup!!.copy(revision = api.serverRevision)
            assertTrue(repository.markDirtyAndBackup().isSuccess)
            assertNotNull(repository.conflictState.value)
            assertTrue(repository.useWebsiteVersion().isSuccess)
        }

        val syncPrefs = context.getSharedPreferences("ride_boss_user_data_sync", Context.MODE_PRIVATE)
        val accountArchives = syncPrefs.all.keys.filter {
            it.startsWith("preserved_local_snapshot_user_backup_1_") ||
                it.startsWith("preserved_local_snapshot_unclaimed_for_user_backup_1_")
        }
        assertEquals(5, accountArchives.size)
        val indexedKey = syncPrefs.getString("saved_local_archive_key_user_backup_1", null)
        assertNotNull(indexedKey)
        assertTrue(accountArchives.contains(indexedKey))
    }

    @Test
    fun `different local account owner is preserved and cannot be uploaded to current account`() = runBlocking {
        // This path verifies ordinary-customer auto-restore; pilot accounts use manual review.
        sessionManager.saveTokens(
            accessToken = "access",
            refreshToken = "refresh",
            userId = "user_backup_1",
            email = "customer@example.com"
        )
        val syncPrefs = context.getSharedPreferences("ride_boss_user_data_sync", Context.MODE_PRIVATE)
        syncPrefs.edit()
            .putString("local_owner_user_id", "user_backup_previous")
            .putBoolean("dirty", false)
            .commit()
        api.serverRevision = 3
        api.remoteBackup = UserDataBackupDto(
            schemaVersion = 1,
            payload = UserDataPayloadDto(
                settings = UserSettingsBackupDto(tutorialCompleted = true, minFareRupees = 350f)
            ),
            revision = 3,
            versionedSyncEnabled = true
        )
        preferencesRepository.setSoundAlertsEnabled(false)
        areaRepository.addNoGoGroup(
            NoGoGroup(
                id = "previous-account-no-go",
                name = "Previous account list",
                isEnabled = true,
                areas = listOf("Old area"),
                preferredAction = AreaAction.REJECT,
                createdAt = 555L
            )
        )

        assertEquals(UserDataSyncOutcome.RESTORED, repository.restoreOrSeedCurrentUser().getOrThrow())
        assertNull(repository.conflictState.value)
        assertEquals("user_backup_1", syncPrefs.getString("local_owner_user_id", null))
        assertEquals(true, preferencesRepository.isTutorialCompleted.first())
        assertEquals(350f, preferencesRepository.filterConfig.first().fareFilterConfig.minFareRupees)
        assertTrue(areaRepository.noGoAreas.first().isEmpty())

        val archiveJson = syncPrefs.all.entries
            .first { it.key.startsWith("preserved_local_snapshot_user_backup_previous_") }
            .value as String
        val archived = NetworkClient.moshi.adapter(UserDataBackupDto::class.java).fromJson(archiveJson)
        assertEquals("Previous account list", archived?.payload?.noGoGroups?.single()?.name)
        assertEquals(listOf("Old area"), archived?.payload?.noGoGroups?.single()?.areas)

        // Sign back into the original account. Its archived local snapshot is offered
        // separately from the current phone/account data and is restored only on choice.
        sessionManager.saveTokens(
            accessToken = "previous-account-access",
            refreshToken = "previous-account-refresh",
            userId = "user_backup_previous",
            email = "previous@example.com"
        )
        api.serverRevision = 5
        api.remoteBackup = UserDataBackupDto(
            schemaVersion = 1,
            payload = UserDataPayloadDto(
                settings = UserSettingsBackupDto(tutorialCompleted = false, minFareRupees = 500f)
            ),
            revision = 5,
            versionedSyncEnabled = true
        )

        // Ordinary customers automatically restore the website copy on account switch.
        // The previous account's device snapshot remains archived and can still be restored
        // explicitly without uploading one account's data to another account.
        assertEquals(UserDataSyncOutcome.RESTORED, repository.restoreOrSeedCurrentUser().getOrThrow())
        assertNull(repository.conflictState.value)
        assertEquals("user_backup_previous", syncPrefs.getString("local_owner_user_id", null))
        assertEquals(false, preferencesRepository.isTutorialCompleted.first())
        assertEquals(500f, preferencesRepository.filterConfig.first().fareFilterConfig.minFareRupees)
        assertTrue(areaRepository.noGoAreas.first().isEmpty())
        assertTrue(syncPrefs.all.keys.any { it.startsWith("preserved_local_snapshot_user_backup_previous_") })

        assertEquals(
            UserDataSyncOutcome.UPLOADED_LOCAL_CHANGES,
            repository.restoreSavedLocalSnapshotForCurrentAccount().getOrThrow()
        )
        assertEquals("user_backup_previous", syncPrefs.getString("local_owner_user_id", null))
        assertEquals("Previous account list", areaRepository.noGoAreas.first().single().name)
        assertEquals(listOf("Old area"), areaRepository.noGoAreas.first().single().areas)
        assertEquals(false, preferencesRepository.soundAlertsEnabled.first())
        assertNull(repository.conflictState.value)
        assertEquals("Previous account list", api.remoteBackup?.payload?.noGoGroups?.single()?.name)
        assertEquals("user_backup_previous", api.saveAttempts.last().authenticatedUserId)
    }

    @Test
    fun `unclaimed local data is not silently seeded when the new account has no server backup`() = runBlocking {
        preferencesRepository.setSoundAlertsEnabled(false)
        areaRepository.addGoToGroup(
            GoToGroup(
                id = "unclaimed-no-server",
                name = "Unclaimed local list",
                isEnabled = true,
                areas = listOf("Banjara Hills"),
                createdAt = 666L
            )
        )

        assertEquals(UserDataSyncOutcome.CONFLICT, repository.restoreOrSeedCurrentUser().getOrThrow())
        assertEquals(false, preferencesRepository.soundAlertsEnabled.first())
        assertEquals("Unclaimed local list", areaRepository.goToGroups.first().single().name)
        assertNull(api.lastSavedRequest)
        assertEquals(null, context.getSharedPreferences("ride_boss_user_data_sync", Context.MODE_PRIVATE)
            .getString("local_owner_user_id", null))
    }

    @Test
    fun `downloads a newer website snapshot during foreground sync`() = runBlocking {
        repository.restoreOrSeedCurrentUser().getOrThrow()
        val saved = api.remoteBackup!!
        api.serverRevision += 1
        api.remoteBackup = saved.copy(
            revision = api.serverRevision,
            payload = saved.payload.copy(settings = saved.payload.settings.copy(tutorialCompleted = true))
        )

        assertEquals(UserDataSyncOutcome.RESTORED, repository.restoreOrSeedCurrentUser().getOrThrow())
        assertEquals(true, preferencesRepository.createBackupSnapshot().tutorialCompleted)
    }

    @Test
    fun `uploads local edits with the acknowledged server revision`() = runBlocking {
        repository.restoreOrSeedCurrentUser().getOrThrow()
        preferencesRepository.setSoundAlertsEnabled(false)

        assertTrue(repository.markDirtyAndBackup().isSuccess)
        assertEquals(1, api.lastSavedRequest?.expectedRevision)
        assertEquals(2, api.remoteBackup?.revision)
        assertFalse(context.getSharedPreferences("ride_boss_user_data_sync", Context.MODE_PRIVATE)
            .getBoolean("dirty", true))
    }

    @Test
    fun `ordinary customer conflicts use latest website snapshot and archive device changes`() = runBlocking {
        sessionManager.saveTokens(
            accessToken = "customer-access",
            refreshToken = "customer-refresh",
            userId = "user_backup_1",
            email = "customer@example.com"
        )
        assertEquals(UserDataSyncOutcome.SEEDED, repository.restoreOrSeedCurrentUser().getOrThrow())
        val saved = api.remoteBackup!!
        api.serverRevision += 1
        api.remoteBackup = saved.copy(
            revision = api.serverRevision,
            payload = saved.payload.copy(
                settings = saved.payload.settings.copy(tutorialCompleted = true, minFareRupees = 333f)
            )
        )
        preferencesRepository.setSoundAlertsEnabled(false)

        assertTrue(repository.markDirtyAndBackup().isSuccess)

        assertNull("Ordinary customers must not receive the manual conflict state", repository.conflictState.value)
        assertTrue(preferencesRepository.isTutorialCompleted.first())
        assertEquals(333f, preferencesRepository.filterConfig.first().fareFilterConfig.minFareRupees)
        assertTrue("Latest website snapshot is active", preferencesRepository.soundAlertsEnabled.first())
        assertFalse(context.getSharedPreferences("ride_boss_user_data_sync", Context.MODE_PRIVATE)
            .getBoolean("dirty", true))

        val syncPrefs = context.getSharedPreferences("ride_boss_user_data_sync", Context.MODE_PRIVATE)
        val archiveJson = syncPrefs.all.entries
            .first { it.key.startsWith("preserved_local_snapshot_user_backup_1_") }
            .value as String
        val archived = NetworkClient.moshi.adapter(UserDataBackupDto::class.java).fromJson(archiveJson)
        assertEquals("The local-only edit remains recoverable", false, archived?.payload?.settings?.soundAlertsEnabled)
        assertEquals(api.serverRevision, syncPrefs.getInt("server_revision_user_backup_1", 0))
    }

    @Test
    fun `manual sync conflict review is reserved for admins and approved pilot accounts`() {
        assertTrue(UserDataSyncRepository.requiresManualConflictResolution("ridebossofficial@gmail.com", null))
        assertTrue(UserDataSyncRepository.requiresManualConflictResolution("khaleelspace@gmail.com", null))
        assertTrue(UserDataSyncRepository.requiresManualConflictResolution("webkaleem@gmail.com", null))
        assertTrue(UserDataSyncRepository.requiresManualConflictResolution("admin@example.com", "ADMIN"))
        assertTrue(UserDataSyncRepository.requiresManualConflictResolution("root@example.com", "SUPER_ADMIN"))
        assertFalse(UserDataSyncRepository.requiresManualConflictResolution("customer@example.com", null))
        assertFalse(UserDataSyncRepository.requiresManualConflictResolution("support@example.com", "SUPPORT"))
    }

    @Test
    fun `preserves dirty local state and both snapshots when website revision advances`() = runBlocking {
        repository.restoreOrSeedCurrentUser().getOrThrow()
        val saved = api.remoteBackup!!
        api.serverRevision += 1
        api.remoteBackup = saved.copy(revision = api.serverRevision)
        preferencesRepository.setSoundAlertsEnabled(false)

        assertTrue(repository.markDirtyAndBackup().isSuccess)
        val conflict = repository.conflictState.value
        assertNotNull(conflict)
        assertEquals(2, conflict!!.serverRevision)
        assertEquals(false, conflict.localSnapshot.payload.settings.soundAlertsEnabled)
        assertNotNull(conflict.remoteSnapshot)
        assertTrue(context.getSharedPreferences("ride_boss_user_data_sync", Context.MODE_PRIVATE)
            .getBoolean("dirty", false))

        val resumed = UserDataSyncRepository(
            context, api, sessionManager, preferencesRepository, areaRepository
        )
        assertEquals(UserDataSyncOutcome.CONFLICT, resumed.restoreOrSeedCurrentUser().getOrThrow())
        assertNotNull(resumed.conflictState.value)
    }

    @Test
    fun `stale compare-and-swap response persists both latest snapshots`() = runBlocking {
        repository.restoreOrSeedCurrentUser().getOrThrow()
        preferencesRepository.setSoundAlertsEnabled(false)
        api.beforeSave = {
            api.serverRevision += 1
            api.remoteBackup = api.remoteBackup!!.copy(revision = api.serverRevision)
        }

        assertTrue(repository.markDirtyAndBackup().isSuccess)
        val conflict = repository.conflictState.value
        assertNotNull(conflict)
        assertEquals(2, conflict!!.serverRevision)
        assertEquals(false, conflict.localSnapshot.payload.settings.soundAlertsEnabled)
        assertNotNull(conflict.remoteSnapshot)
        assertTrue(context.getSharedPreferences("ride_boss_user_data_sync", Context.MODE_PRIVATE)
            .getBoolean("dirty", false))
    }

    @Test
    fun `use website resolution applies the remote snapshot and clears dirty state`() = runBlocking {
        repository.restoreOrSeedCurrentUser().getOrThrow()
        val saved = api.remoteBackup!!
        api.serverRevision += 1
        api.remoteBackup = saved.copy(
            revision = api.serverRevision,
            payload = saved.payload.copy(settings = saved.payload.settings.copy(tutorialCompleted = true))
        )
        preferencesRepository.setSoundAlertsEnabled(false)
        assertTrue(repository.markDirtyAndBackup().isSuccess)
        assertNotNull(repository.conflictState.value)

        assertTrue(repository.useWebsiteVersion().isSuccess)
        assertEquals(true, preferencesRepository.createBackupSnapshot().tutorialCompleted)
        assertFalse(context.getSharedPreferences("ride_boss_user_data_sync", Context.MODE_PRIVATE)
            .getBoolean("dirty", true))
        assertNull(repository.conflictState.value)
    }

    @Test
    fun `saved device copy can be restored after website conflict was already resolved`() = runBlocking {
        repository.restoreOrSeedCurrentUser().getOrThrow()
        val saved = api.remoteBackup!!
        api.serverRevision += 1
        api.remoteBackup = saved.copy(
            revision = api.serverRevision,
            payload = saved.payload.copy(settings = saved.payload.settings.copy(tutorialCompleted = true))
        )
        preferencesRepository.setSoundAlertsEnabled(false)
        assertTrue(repository.markDirtyAndBackup().isSuccess)
        assertNotNull(repository.conflictState.value)

        assertTrue(repository.useWebsiteVersion().isSuccess)
        assertNull(repository.conflictState.value)
        assertTrue(repository.hasSavedLocalSnapshot.value)
        assertEquals(true, preferencesRepository.createBackupSnapshot().tutorialCompleted)

        val restored = repository.restoreSavedLocalSnapshotForCurrentAccount()
        assertTrue(restored.isSuccess)
        assertEquals(false, preferencesRepository.createBackupSnapshot().soundAlertsEnabled)
        assertNotNull(repository.conflictState.value)
    }

    @Test
    fun `confirmed keep-device resolution uploads against the latest revision`() = runBlocking {
        repository.restoreOrSeedCurrentUser().getOrThrow()
        val saved = api.remoteBackup!!
        api.serverRevision += 1
        api.remoteBackup = saved.copy(revision = api.serverRevision)
        preferencesRepository.setSoundAlertsEnabled(false)
        assertTrue(repository.markDirtyAndBackup().isSuccess)
        assertNotNull(repository.conflictState.value)

        assertEquals(
            UserDataSyncOutcome.UPLOADED_LOCAL_CHANGES,
            repository.keepDeviceVersionConfirmed().getOrThrow()
        )
        assertEquals(3, api.remoteBackup?.revision)
        assertEquals(false, api.remoteBackup?.payload?.settings?.soundAlertsEnabled)
        assertNull(repository.conflictState.value)
    }

    @Test
    fun `keep-device resolution retains conflict if website changes again`() = runBlocking {
        repository.restoreOrSeedCurrentUser().getOrThrow()
        api.serverRevision += 1
        api.remoteBackup = api.remoteBackup!!.copy(revision = api.serverRevision)
        preferencesRepository.setSoundAlertsEnabled(false)
        assertTrue(repository.markDirtyAndBackup().isSuccess)
        assertEquals(2, repository.conflictState.value?.serverRevision)

        api.beforeGet = {
            api.serverRevision += 1
            api.remoteBackup = api.remoteBackup!!.copy(revision = api.serverRevision)
        }
        assertEquals(
            UserDataSyncOutcome.CONFLICT,
            repository.keepDeviceVersionConfirmed().getOrThrow()
        )
        assertEquals(3, repository.conflictState.value?.serverRevision)
        assertEquals(0, api.lastSavedRequest?.expectedRevision)
    }

    @Test
    fun `failed upload retains local dirty state`() = runBlocking {
        api.failUploads = true
        preferencesRepository.setSoundAlertsEnabled(false)

        assertTrue(repository.markDirtyAndBackup().isFailure)
        assertTrue(context.getSharedPreferences("ride_boss_user_data_sync", Context.MODE_PRIVATE)
            .getBoolean("dirty", false))
    }

    @Test
    fun `account switching never uploads the previous account snapshot to the next account`() = runBlocking {
        // Establish an owner on a clean installation before adding account-specific data.
        assertEquals(UserDataSyncOutcome.SEEDED, repository.restoreOrSeedCurrentUser().getOrThrow())
        assertEquals(1, api.saveAttempts.size)
        assertEquals("user_backup_1", api.saveAttempts.single().authenticatedUserId)

        preferencesRepository.setSoundAlertsEnabled(false)
        assertTrue(repository.markDirtyAndBackup().isSuccess)
        assertEquals(2, api.saveAttempts.size)
        assertEquals("user_backup_1", api.saveAttempts.last().authenticatedUserId)
        assertEquals(false, api.remoteBackup?.payload?.settings?.soundAlertsEnabled)
        val attemptsBeforeSwitch = api.saveAttempts.size

        sessionManager.saveTokens(
            accessToken = "other-access",
            refreshToken = "other-refresh",
            userId = "user_backup_2",
            email = "other@example.com"
        )
        api.remoteBackup = null
        api.serverRevision = 0

        assertEquals(UserDataSyncOutcome.RESTORED, repository.restoreOrSeedCurrentUser().getOrThrow())
        assertNull(repository.conflictState.value)
        assertTrue("Previous account settings are not uploaded to the next account", api.saveAttempts.size == attemptsBeforeSwitch)
        assertTrue(api.saveAttempts.all { it.authenticatedUserId == "user_backup_1" })
        assertEquals(true, preferencesRepository.soundAlertsEnabled.first())
        val syncPrefs = context.getSharedPreferences("ride_boss_user_data_sync", Context.MODE_PRIVATE)
        assertEquals("user_backup_2", syncPrefs.getString("local_owner_user_id", null))
        val archiveJson = syncPrefs.all.entries
            .first { it.key.startsWith("preserved_local_snapshot_user_backup_1_") }
            .value as String
        val archived = NetworkClient.moshi.adapter(UserDataBackupDto::class.java).fromJson(archiveJson)
        assertEquals(false, archived?.payload?.settings?.soundAlertsEnabled)
        assertEquals(attemptsBeforeSwitch, api.saveAttempts.size)
        assertEquals("user_backup_2", syncPrefs.getString("local_owner_user_id", null))
        assertTrue(api.saveAttempts.all { it.authenticatedUserId == "user_backup_1" })
    }
    @Test
    fun `older upload response cannot clear newer local dirty state`() = runBlocking {
        api.beforeSave = {
            context.getSharedPreferences("ride_boss_user_data_sync", Context.MODE_PRIVATE)
                .edit().putLong("local_change_revision", 999L).apply()
        }
        preferencesRepository.setSoundAlertsEnabled(false)

        assertTrue(repository.markDirtyAndBackup().isSuccess)
        assertTrue(context.getSharedPreferences("ride_boss_user_data_sync", Context.MODE_PRIVATE)
            .getBoolean("dirty", false))
        assertEquals(1, context.getSharedPreferences("ride_boss_user_data_sync", Context.MODE_PRIVATE)
            .getInt("server_revision_user_backup_1", 0))
    }

    private data class FakeSaveAttempt(
        val authenticatedUserId: String?,
        val request: UserDataBackupRequestDto
    )

    private class FakeUserDataApi(
        private val sessionManager: SessionManager
    ) : UserDataApi {
        val saveAttempts = mutableListOf<FakeSaveAttempt>()
        var remoteBackup: UserDataBackupDto? = null
        var lastSavedRequest: UserDataBackupRequestDto? = null
        var serverRevision: Int = 0
        var failUploads: Boolean = false
        var beforeSave: (() -> Unit)? = null
        var beforeGet: (() -> Unit)? = null

        override suspend fun getUserData(): Response<ApiResponse<UserDataBackupDto>> {
            beforeGet?.also {
                beforeGet = null
                it()
            }
            return Response.success(
                ApiResponse(
                    success = true,
                    data = remoteBackup,
                    revision = serverRevision,
                    versionedSyncEnabled = remoteBackup?.versionedSyncEnabled ?: false
                )
            )
        }

        override suspend fun saveUserData(
            request: UserDataBackupRequestDto
        ): Response<ApiResponse<UserDataBackupDto>> {
            saveAttempts += FakeSaveAttempt(
                authenticatedUserId = sessionManager.getUserId(),
                request = request
            )
            lastSavedRequest = request
            if (failUploads) return Response.error(
                500,
                """{"success":false}""".toResponseBody("application/json".toMediaType())
            )
            beforeSave?.invoke()
            val expectedRevision = request.expectedRevision
            if (expectedRevision != null && expectedRevision != serverRevision) {
                val latest = remoteBackup?.let {
                    NetworkClient.moshi.adapter(UserDataBackupDto::class.java).toJson(it)
                } ?: "null"
                return Response.error(
                    409,
                    """{"success":false,"data":$latest,"revision":$serverRevision}"""
                        .toResponseBody("application/json".toMediaType())
                )
            }
            serverRevision += 1
            remoteBackup = UserDataBackupDto(
                schemaVersion = request.schemaVersion,
                payload = request.payload,
                updatedAt = "2026-10-06T00:00:00.000Z",
                revision = serverRevision,
                versionedSyncEnabled = true
            )
            return Response.success(
                ApiResponse(
                    success = true,
                    data = remoteBackup,
                    revision = serverRevision,
                    versionedSyncEnabled = true
                )
            )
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

        override suspend fun setAllGroupsEnabled(isEnabled: Boolean) {
            rows.value = rows.value.map { it.copy(isEnabled = isEnabled) }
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

        override suspend fun setAllNoGoGroupsEnabled(isEnabled: Boolean) {
            rows.value = rows.value.map { it.copy(isEnabled = isEnabled) }
        }
    }
}
