package com.example.repository

import android.content.Context
import com.example.model.AreaAction
import com.example.model.GoToGroup
import com.example.model.NoGoGroup
import com.example.network.NetworkClient
import com.example.network.SessionManager
import com.example.network.UserDataApi
import com.example.network.model.ApiResponse
import com.example.network.model.UserDataBackupDto
import com.example.network.model.GoToGroupBackupDto
import com.example.network.model.NoGoGroupBackupDto
import com.example.network.model.UserDataBackupRequestDto
import com.example.network.model.UserDataPayloadDto
import com.example.network.model.UserSettingsBackupDto
import com.squareup.moshi.Types
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.ResponseBody

enum class UserDataSyncOutcome {
    RESTORED,
    SEEDED,
    UPLOADED_LOCAL_CHANGES,
    ALREADY_SYNCED,
    CONFLICT,
    NO_SESSION
}

@com.squareup.moshi.JsonClass(generateAdapter = true)
data class UserDataConflictState(
    val userId: String,
    val localSnapshot: UserDataBackupDto,
    val remoteSnapshot: UserDataBackupDto?,
    val serverRevision: Int,
    val localOwnerUserId: String? = null,
    val requiresLocalArchive: Boolean = false,
    val localRevision: Long = 0L,
    val hasSavedLocalArchive: Boolean = false,
    val localArchiveKey: String? = null
)

class UserDataSyncRepository(
    context: Context,
    private val api: UserDataApi,
    private val sessionManager: SessionManager,
    private val preferencesRepository: RidePreferencesRepository,
    private val areaRepository: AreaRepository
) {
    private val appContext = context.applicationContext
    private val syncPrefs = appContext.getSharedPreferences(
        SYNC_PREFS_NAME,
        Context.MODE_PRIVATE
    )
    private val areaOrderPrefs = appContext.getSharedPreferences(
        AREA_ORDER_PREFS_NAME,
        Context.MODE_PRIVATE
    )
    private val uploadMutex = Mutex()
    private val conflictAdapter =
        NetworkClient.moshi.adapter<ApiResponse<UserDataBackupDto>>(
        Types.newParameterizedType(
            ApiResponse::class.java,
            UserDataBackupDto::class.java
        )
    )
    private val savedConflictAdapter = NetworkClient.moshi.adapter(UserDataConflictState::class.java)
    private val backupAdapter = NetworkClient.moshi.adapter(UserDataBackupDto::class.java)
    private val payloadAdapter = NetworkClient.moshi.adapter(UserDataPayloadDto::class.java)
    private val payloadJsonAdapter = NetworkClient.moshi.adapter(Any::class.java)
    private val _conflictState = MutableStateFlow<UserDataConflictState?>(null)
    val conflictState: StateFlow<UserDataConflictState?> = _conflictState.asStateFlow()
    private val _hasSavedLocalSnapshot = MutableStateFlow(false)
    val hasSavedLocalSnapshot: StateFlow<Boolean> = _hasSavedLocalSnapshot.asStateFlow()

    suspend fun restoreOrSeedCurrentUser(): Result<UserDataSyncOutcome> = withContext(Dispatchers.IO) {
        val userId = sessionManager.getUserId()
            ?: run {
                _hasSavedLocalSnapshot.value = false
                return@withContext Result.success(UserDataSyncOutcome.NO_SESSION)
            }
        refreshSavedLocalSnapshotAvailability(userId)

        uploadMutex.withLock {
            val result = synchronizeCurrentUser(userId)
            refreshSavedLocalSnapshotAvailability(sessionManager.getUserId())
            result
        }
    }

    suspend fun exportLocalBackupJson(): String = withContext(Dispatchers.IO) {
        val userId = sessionManager.getUserId()
            ?: throw IllegalStateException("Sign in before exporting your Ride Boss backup.")

        val localOwner = syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null)
        if (localOwner != userId) {
            throw IllegalStateException(
                "Ride Boss is still verifying this account's saved settings. Try again after account sync completes."
            )
        }

        val timestamp = java.text.SimpleDateFormat(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            java.util.Locale.US
        ).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }.format(java.util.Date())

        val payload = capturePayload()
        // Re-check ownership after the asynchronous local database/DataStore reads.
        if (sessionManager.getUserId() != userId ||
            syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null) != userId
        ) {
            throw IllegalStateException(
                "The signed-in account changed while preparing this backup. Please retry."
            )
        }

        val snapshot = UserDataBackupDto(
            schemaVersion = SUPPORTED_SCHEMA_VERSION,
            payload = payload,
            updatedAt = timestamp,
            revision = getServerRevision(userId),
            versionedSyncEnabled = false
        )
        NetworkClient.moshi.adapter(UserDataBackupDto::class.java)
            .indent("  ")
            .toJson(snapshot)
    }

    suspend fun markDirtyAndBackup(): Result<Unit> = withContext(Dispatchers.IO) {
        val userId = sessionManager.getUserId()
            ?: return@withContext Result.failure(IllegalStateException("No signed-in Ride Boss user."))

        val localOwner = syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null)
        if (localOwner != null && localOwner != userId) {
            // Cross-account safety for the trusted Admin Test Device: never upload
            // settings that still belong to the previously signed-in account.
            return@withContext Result.failure(
                IllegalStateException("User data restore must finish before backup.")
            )
        }

        synchronized(syncPrefs) {
            syncPrefs.edit()
                .putString(KEY_LOCAL_OWNER_USER_ID, userId)
                .putBoolean(KEY_DIRTY, true)
                .putLong(KEY_LOCAL_REVISION, syncPrefs.getLong(KEY_LOCAL_REVISION, 0L) + 1L)
                .apply()
        }

        uploadMutex.withLock { synchronizeCurrentUser(userId) }.map { Unit }
    }

    suspend fun backupNow(): Result<Unit> = withContext(Dispatchers.IO) {
        val userId = sessionManager.getUserId()
            ?: return@withContext Result.failure(IllegalStateException("No signed-in Ride Boss user."))

        val localOwner = syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null)
        if (localOwner != null && localOwner != userId) {
            return@withContext Result.failure(
                IllegalStateException("Refusing cross-account Ride Boss data backup.")
            )
        }

        synchronized(syncPrefs) {
            syncPrefs.edit()
                .putString(KEY_LOCAL_OWNER_USER_ID, userId)
                .putBoolean(KEY_DIRTY, true)
                .putLong(KEY_LOCAL_REVISION, syncPrefs.getLong(KEY_LOCAL_REVISION, 0L) + 1L)
                .apply()
        }

        uploadMutex.withLock { synchronizeCurrentUser(userId) }.map { Unit }
    }

    private suspend fun synchronizeCurrentUser(userId: String): Result<UserDataSyncOutcome> {
        if (sessionManager.getUserId() != userId) {
            return Result.failure(IllegalStateException("Account changed during settings synchronization."))
        }
        val localOwner = syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null)
        val localRevisionBeforeFetch = syncPrefs.getLong(KEY_LOCAL_REVISION, 0L)
        val savedConflict = readConflict(userId)
        _conflictState.value = savedConflict
        if (savedConflict != null) {
            return if (requiresManualConflictResolution(userId)) {
                Result.success(UserDataSyncOutcome.CONFLICT)
            } else {
                resolveCustomerConflictAutomatically(savedConflict)
            }
        }

        val remoteResponse = try {
            api.getUserData()
        } catch (error: Exception) {
            return Result.failure(error)
        }
        if (!remoteResponse.isSuccessful || remoteResponse.body()?.success != true) {
            return Result.failure(IllegalStateException("Ride Boss data backup service is unavailable."))
        }
        if (sessionManager.getUserId() != userId ||
            syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null) != localOwner
        ) {
            return Result.failure(IllegalStateException("Account or settings owner changed during synchronization."))
        }

        val responseBody = remoteResponse.body()!!
        val remote = responseBody.data
        val serverRevision = remote?.revision ?: responseBody.revision ?: 0
        val dirty = localOwner == userId && syncPrefs.getBoolean(KEY_DIRTY, false)
        val acknowledgedRevision = getServerRevision(userId)

        if (dirty) {
            if (serverRevision != acknowledgedRevision) {
                return recordConflict(userId, remote, serverRevision)
            }
            return uploadSnapshot(userId, serverRevision, syncPrefs.getLong(KEY_LOCAL_REVISION, 0L))
                .map { outcome ->
                    if (outcome == UserDataSyncOutcome.CONFLICT) outcome
                    else UserDataSyncOutcome.UPLOADED_LOCAL_CHANGES
                }
        }

        if (remote != null && remote.schemaVersion != SUPPORTED_SCHEMA_VERSION) {
            return Result.failure(IllegalStateException("Unsupported Ride Boss backup format."))
        }
        if (remote != null && localOwner != userId) {
            // A missing/different sync-owner marker is not proof that this phone is empty.
            // Detect meaningful local user data before restoring an existing account snapshot.
            val localPayload = capturePayload()
            if (hasMeaningfulLocalData(localPayload)) {
                return recordConflict(
                    userId = userId,
                    remote = remote,
                    serverRevision = serverRevision,
                    localSnapshot = UserDataBackupDto(
                        schemaVersion = SUPPORTED_SCHEMA_VERSION,
                        payload = localPayload,
                        revision = acknowledgedRevision
                    ),
                    localOwnerUserId = localOwner,
                    requiresLocalArchive = true
                )
            }

            // Only genuinely default/empty local data may be silently initialized from
            // the authenticated account's established server snapshot.
            applyPayload(remote.payload)
            markSyncedOwner(userId, serverRevision)
            clearConflict(userId)
            return Result.success(UserDataSyncOutcome.RESTORED)
        }

        if (remote != null && serverRevision != acknowledgedRevision) {
            if (localOwner == userId && (
                    syncPrefs.getBoolean(KEY_DIRTY, false) ||
                        syncPrefs.getLong(KEY_LOCAL_REVISION, 0L) != localRevisionBeforeFetch
                    )
            ) {
                return recordConflict(userId, remote, serverRevision)
            }
            applyPayload(remote.payload)
            if (sessionManager.getUserId() != userId ||
                syncPrefs.getLong(KEY_LOCAL_REVISION, 0L) != localRevisionBeforeFetch
            ) {
                return recordConflict(userId, remote, serverRevision)
            }
            markSyncedOwner(userId, serverRevision)
            clearConflict(userId)
            return Result.success(UserDataSyncOutcome.RESTORED)
        }

        if (remote == null && localOwner != userId) {
            val localPayload = capturePayload()
            if (hasMeaningfulLocalData(localPayload)) {
                // Even unclaimed data may be useful: never seed it to a new account or
                // replace it with an empty server state without explicit conflict resolution.
                return recordConflict(
                    userId = userId,
                    remote = null,
                    serverRevision = 0,
                    localSnapshot = UserDataBackupDto(
                        schemaVersion = SUPPORTED_SCHEMA_VERSION,
                        payload = localPayload,
                        revision = getServerRevision(localOwner ?: userId)
                    ),
                    localOwnerUserId = localOwner,
                    requiresLocalArchive = true
                )
            }
            if (localOwner != null) resetLocalUserScopedData()
            syncPrefs.edit()
                .putString(KEY_LOCAL_OWNER_USER_ID, userId)
                .putBoolean(KEY_DIRTY, true)
                .putLong(KEY_LOCAL_REVISION, syncPrefs.getLong(KEY_LOCAL_REVISION, 0L) + 1L)
                .apply()
            return uploadSnapshot(userId, 0, syncPrefs.getLong(KEY_LOCAL_REVISION, 0L))
                .map { if (it == UserDataSyncOutcome.CONFLICT) it else UserDataSyncOutcome.SEEDED }
        }
        if (localOwner != userId) markSyncedOwner(userId, serverRevision)
        return Result.success(UserDataSyncOutcome.ALREADY_SYNCED)
    }

    private fun hasMeaningfulLocalData(payload: UserDataPayloadDto): Boolean {
        // createBackupSnapshot() serializes empty dynamic-normal rules as an empty list,
        // while the DTO's factory default is null. Normalize that representation before
        // comparing with factory defaults so a genuinely fresh install restores silently.
        val hasNormalRules = !payload.settings.additionalNormalFilters.isNullOrEmpty()
        val hasExtraRules = payload.settings.extraAmountFilters.isNotEmpty()
        val normalizedSettings = payload.settings.copy(
            additionalNormalFilters = payload.settings.additionalNormalFilters?.takeIf { it.isNotEmpty() },
            // The preferences repository reports an empty rule set's master switch as OFF.
            // Normalize the incoming snapshot and the clean baseline to the same derived value.
            multipleFiltersMasterEnabled = hasNormalRules && payload.settings.multipleFiltersMasterEnabled,
            extraFiltersMasterEnabled = hasExtraRules && payload.settings.extraFiltersMasterEnabled,
            // Old backups have no family field. Retain their previous Time-Based master intent.
            activeRideFilterFamilyMode = payload.settings.activeRideFilterFamilyMode
                ?: if (payload.settings.timeBasedFiltersMasterEnabled) "TIME_BASED" else "STANDARD"
        )
        val cleanDefaults = UserSettingsBackupDto().copy(
            multipleFiltersMasterEnabled = false,
            extraFiltersMasterEnabled = false,
            activeRideFilterFamilyMode = "STANDARD"
        )
        return normalizedSettings != cleanDefaults ||
            payload.goToGroups.isNotEmpty() ||
            payload.noGoGroups.isNotEmpty() ||
            payload.goToOrder.isNotEmpty() ||
            payload.noGoOrder.isNotEmpty()
    }

    private fun archiveLocalSnapshot(
        localOwnerUserId: String?,
        snapshot: UserDataBackupDto,
        recoveryUserId: String
    ): String? {
        if (recoveryUserId.isBlank()) return null

        // A known local owner can recover their own snapshot. Truly unclaimed data
        // is scoped to the account that explicitly confirmed preserving/replacing it.
        // Never publish an unclaimed archive under a global key shared by accounts.
        val sourceOwnerId = localOwnerUserId?.takeIf { it.isNotBlank() }
        val archiveAccessUserId = sourceOwnerId ?: recoveryUserId
        val ownerKey = sourceOwnerId ?: "unclaimed_for_${recoveryUserId}"
        val archiveKey = "${PRESERVED_LOCAL_SNAPSHOT_PREFIX}${ownerKey}_${System.currentTimeMillis()}_${syncPrefs.getLong(KEY_LOCAL_REVISION, 0L)}"
        // Keep the original local payload only; payloadJson may also contain a conflict merge.
        val archivedJson = backupAdapter.toJson(snapshot.copy(payloadJson = null))
        val committed = syncPrefs.edit()
            .putString(archiveKey, archivedJson)
            .putString(archiveReferenceKey(archiveAccessUserId), archiveKey)
            .commit()
        if (!committed) return null
        if (!prunePreservedLocalSnapshots(archiveAccessUserId)) return null
        refreshSavedLocalSnapshotAvailability(sessionManager.getUserId())
        return archiveKey
    }

    private suspend fun uploadSnapshot(
        userId: String,
        expectedRevision: Int,
        localRevision: Long
    ): Result<UserDataSyncOutcome> {
        val localPayload = capturePayload()
        val localSnapshot = UserDataBackupDto(
            schemaVersion = SUPPORTED_SCHEMA_VERSION,
            payload = localPayload,
            revision = expectedRevision
        )
        if (sessionManager.getUserId() != userId) {
            return Result.failure(IllegalStateException("Account changed before settings upload."))
        }
        val response = try {
            api.saveUserData(
                UserDataBackupRequestDto(
                    schemaVersion = SUPPORTED_SCHEMA_VERSION,
                    payload = localPayload,
                    expectedRevision = expectedRevision
                )
            )
        } catch (error: Exception) {
            return Result.failure(error)
        }
        if (response.code() == 409) {
            val conflictBody = try {
                parseConflictBody(response.errorBody())
            } catch (error: Exception) {
                return Result.failure(error)
            }
            val latest = conflictBody?.data
            val revision = latest?.revision ?: conflictBody?.revision
                ?: return Result.failure(IllegalStateException("Conflict response omitted the latest revision."))
            return recordConflict(userId, latest, revision, localSnapshot)
        }
        if (!response.isSuccessful || response.body()?.success != true) {
            return Result.failure(IllegalStateException("Could not save Ride Boss settings backup."))
        }
        if (sessionManager.getUserId() != userId) {
            return Result.failure(IllegalStateException("Account changed during settings upload."))
        }
        val saved = response.body()!!
        val acknowledged = saved.data?.revision ?: saved.revision ?: expectedRevision + 1
        synchronized(syncPrefs) {
            if (sessionManager.getUserId() == userId) {
                setServerRevision(userId, acknowledged)
                if (syncPrefs.getLong(KEY_LOCAL_REVISION, 0L) == localRevision) {
                    markSyncedOwner(userId, acknowledged)
                }
            }
        }
        clearConflict(userId)
        return Result.success(UserDataSyncOutcome.UPLOADED_LOCAL_CHANGES)
    }

    private fun parseConflictBody(errorBody: ResponseBody?): ApiResponse<UserDataBackupDto> {
        if (errorBody == null) {
            throw IllegalStateException("Conflict response omitted the latest server snapshot.")
        }
        return conflictAdapter.fromJson(errorBody.string())
            ?: throw IllegalStateException("Conflict response could not be decoded.")
    }

    private suspend fun recordConflict(
        userId: String,
        remote: UserDataBackupDto?,
        serverRevision: Int,
        localSnapshot: UserDataBackupDto? = null,
        localOwnerUserId: String? = syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null),
        requiresLocalArchive: Boolean = false,
        localRevision: Long = syncPrefs.getLong(KEY_LOCAL_REVISION, 0L)
    ): Result<UserDataSyncOutcome> {
        val snapshot = localSnapshot ?: UserDataBackupDto(
            schemaVersion = SUPPORTED_SCHEMA_VERSION,
            payload = capturePayload(),
            revision = getServerRevision(userId)
        )
        val local = snapshot.copy(
            payloadJson = mergePayloadJson(remote?.payloadJson, snapshot.payload)
        )
        val savedArchive = latestPreservedLocalSnapshot(userId)
        val conflict = UserDataConflictState(
            userId = userId,
            localSnapshot = local,
            remoteSnapshot = remote,
            serverRevision = serverRevision,
            localOwnerUserId = localOwnerUserId,
            requiresLocalArchive = requiresLocalArchive,
            localRevision = localRevision,
            hasSavedLocalArchive = savedArchive != null,
            localArchiveKey = savedArchive?.first
        )
        val editor = syncPrefs.edit()
            .putString(conflictKey(userId), savedConflictAdapter.toJson(conflict))
        // Same-account dirty conflicts remain associated with this account. When local
        // data belongs to another account, retain its original owner marker until the
        // account-safe automatic website restore or an approved manual choice completes.
        if (!requiresLocalArchive) {
            editor.putString(KEY_LOCAL_OWNER_USER_ID, userId)
                .putBoolean(KEY_DIRTY, true)
        }
        if (!editor.commit()) {
            return Result.failure(IllegalStateException("Could not safely save the Ride Boss data conflict. No local data was replaced."))
        }
        _conflictState.value = conflict
        return if (requiresManualConflictResolution(userId)) {
            Result.success(UserDataSyncOutcome.CONFLICT)
        } else {
            resolveCustomerConflictAutomatically(conflict)
        }
    }

    /**
     * Ordinary customers do not need to choose between full snapshots.
     * Keep the website revision authoritative, but archive the current device snapshot
     * under its original account before restoring the website copy.
     */
    private suspend fun resolveCustomerConflictAutomatically(
        conflict: UserDataConflictState
    ): Result<UserDataSyncOutcome> {
        val userId = conflict.userId
        if (requiresManualConflictResolution(userId)) {
            return Result.success(UserDataSyncOutcome.CONFLICT)
        }
        if (sessionManager.getUserId() != userId) {
            return Result.failure(IllegalStateException("Account changed during automatic settings synchronization."))
        }

        val latestResponse = try {
            api.getUserData()
        } catch (error: Exception) {
            return Result.failure(error)
        }
        if (!latestResponse.isSuccessful || latestResponse.body()?.success != true) {
            return Result.failure(IllegalStateException("Could not verify the latest website snapshot. Device data remains unchanged."))
        }
        val latest = latestResponse.body()!!
        val latestRevision = latest.data?.revision ?: latest.revision ?: 0
        if (latest.data != null && latest.data.schemaVersion != SUPPORTED_SCHEMA_VERSION) {
            return Result.failure(IllegalStateException("Unsupported Ride Boss backup format. Device data remains unchanged."))
        }

        val localOwnerBefore = syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null)
        val localRevisionBefore = syncPrefs.getLong(KEY_LOCAL_REVISION, 0L)
        if (sessionManager.getUserId() != userId) {
            return Result.failure(IllegalStateException("Account changed before automatic settings restore."))
        }

        // Re-capture when a newer local edit arrived after the conflict was first saved.
        val snapshotToArchive = if (
            localOwnerBefore == conflict.localOwnerUserId &&
            localRevisionBefore == conflict.localRevision
        ) {
            conflict.localSnapshot
        } else {
            UserDataBackupDto(
                schemaVersion = SUPPORTED_SCHEMA_VERSION,
                payload = capturePayload(),
                revision = getServerRevision(localOwnerBefore ?: userId)
            )
        }
        if (syncPrefs.getLong(KEY_LOCAL_REVISION, 0L) != localRevisionBefore ||
            syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null) != localOwnerBefore
        ) {
            return Result.failure(IllegalStateException("Device settings changed while preparing automatic sync. Retry synchronization."))
        }

        // Archive first. A regular customer never loses the device snapshot, even though
        // the most recent website version becomes active automatically.
        if (archiveLocalSnapshot(localOwnerBefore, snapshotToArchive, userId) == null) {
            return Result.failure(IllegalStateException("Could not preserve the device snapshot. No website settings were applied."))
        }
        if (sessionManager.getUserId() != userId ||
            syncPrefs.getLong(KEY_LOCAL_REVISION, 0L) != localRevisionBefore ||
            syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null) != localOwnerBefore
        ) {
            return Result.failure(IllegalStateException("Account or device settings changed before automatic restore. The device snapshot was archived."))
        }

        try {
            if (latest.data == null) resetLocalUserScopedData()
            else applyPayload(latest.data.payload)
        } catch (error: Exception) {
            return Result.failure(IllegalStateException("Device snapshot was archived, but the website version could not be applied: ${error.message}"))
        }

        if (sessionManager.getUserId() != userId ||
            syncPrefs.getLong(KEY_LOCAL_REVISION, 0L) != localRevisionBefore ||
            syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null) != localOwnerBefore
        ) {
            return Result.failure(IllegalStateException("Settings changed during automatic restore. The archived device snapshot remains available; synchronization will retry."))
        }

        markSyncedOwner(userId, latestRevision)
        clearConflict(userId)
        return Result.success(UserDataSyncOutcome.RESTORED)
    }

    private fun requiresManualConflictResolution(userId: String): Boolean {
        if (sessionManager.getUserId() != userId) return true
        val profile = sessionManager.getCachedUserProfile()?.takeIf { it.userId == userId }
        return requiresManualConflictResolution(
            email = sessionManager.getUserEmail() ?: profile?.email,
            adminRole = profile?.adminRole
        )
    }

    suspend fun useWebsiteVersion(): Result<Unit> = withContext(Dispatchers.IO) {
        val userId = sessionManager.getUserId()
            ?: return@withContext Result.failure(IllegalStateException("No signed-in Ride Boss user."))
        uploadMutex.withLock {
            val conflict = _conflictState.value?.takeIf { it.userId == userId }
                ?: readConflict(userId)
                ?: return@withLock Result.failure(IllegalStateException("No synchronization conflict to resolve."))
            val localRevisionBeforeApply = syncPrefs.getLong(KEY_LOCAL_REVISION, 0L)
            try {
                val latestResponse = api.getUserData()
                if (!latestResponse.isSuccessful || latestResponse.body()?.success != true) {
                    return@withLock Result.failure(
                        IllegalStateException("Could not verify the latest website snapshot.")
                    )
                }
                val latest = latestResponse.body()!!
                val latestRevision = latest.data?.revision ?: latest.revision ?: 0
                if (sessionManager.getUserId() != userId) {
                    return@withLock Result.failure(
                        IllegalStateException("Account changed during conflict resolution.")
                    )
                }
                if (latestRevision != conflict.serverRevision ||
                    syncPrefs.getLong(KEY_LOCAL_REVISION, 0L) != conflict.localRevision
                ) {
                    return@withLock recordConflict(
                        userId,
                        latest.data,
                        latestRevision,
                        UserDataBackupDto(
                            schemaVersion = SUPPORTED_SCHEMA_VERSION,
                            payload = capturePayload(),
                            revision = conflict.localSnapshot.revision
                        ),
                        localOwnerUserId = syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null),
                        requiresLocalArchive = conflict.requiresLocalArchive
                    ).map { Unit }
                }
                if (syncPrefs.getLong(KEY_LOCAL_REVISION, 0L) != conflict.localRevision) {
                    return@withLock recordConflict(
                        userId,
                        latest.data,
                        latestRevision,
                        UserDataBackupDto(
                            schemaVersion = SUPPORTED_SCHEMA_VERSION,
                            payload = capturePayload(),
                            revision = conflict.localSnapshot.revision
                        ),
                        localOwnerUserId = syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null),
                        requiresLocalArchive = conflict.requiresLocalArchive
                    ).map { Unit }
                }
                // Every explicit "Use Website Version" choice replaces the local
                // account-level settings/areas snapshot. Archive first, even for a
                // same-account conflict, so unsynchronized edits remain recoverable.
                if (archiveLocalSnapshot(conflict.localOwnerUserId, conflict.localSnapshot, userId) == null) {
                    return@withLock Result.failure(
                        IllegalStateException("Could not preserve the current device data backup. Nothing was replaced.")
                    )
                }
                if (conflict.remoteSnapshot == null) resetLocalUserScopedData()
                else applyPayload(conflict.remoteSnapshot.payload)
                if (sessionManager.getUserId() != userId) {
                    return@withLock Result.failure(
                        IllegalStateException("Account changed during conflict resolution.")
                    )
                }
                if (syncPrefs.getLong(KEY_LOCAL_REVISION, 0L) != localRevisionBeforeApply) {
                    return@withLock recordConflict(
                        userId,
                        conflict.remoteSnapshot,
                        conflict.serverRevision
                    ).map { Unit }
                }
                markSyncedOwner(userId, conflict.serverRevision)
                clearConflict(userId)
                Result.success(Unit)
            } catch (error: Exception) {
                Result.failure(error)
            }
        }
    }

    /**
     * Restore the latest local snapshot previously archived for this account.
     * The currently displayed phone data is archived first and the server is fetched
     * again. Approved manual-review accounts receive a conflict choice; ordinary
     * customers upload the explicitly restored archive against the latest revision.
     */
    suspend fun restoreSavedLocalSnapshotForCurrentAccount(): Result<UserDataSyncOutcome> =
        withContext(Dispatchers.IO) {
            val userId = sessionManager.getUserId()
                ?: return@withContext Result.failure(IllegalStateException("No signed-in Ride Boss user."))
            uploadMutex.withLock {
                val conflict = _conflictState.value?.takeIf { it.userId == userId }
                    ?: readConflict(userId)
                val savedArchive = conflict?.localArchiveKey
                    ?.let { readPreservedLocalSnapshot(userId, it) }
                    ?: latestPreservedLocalSnapshot(userId)
                    ?: return@withLock Result.failure(IllegalStateException("No saved local copy exists for this Ride Boss account."))

                val latestResponse = try {
                    api.getUserData()
                } catch (error: Exception) {
                    return@withLock Result.failure(error)
                }
                if (!latestResponse.isSuccessful || latestResponse.body()?.success != true) {
                    return@withLock Result.failure(IllegalStateException("Could not verify the latest website snapshot."))
                }
                if (sessionManager.getUserId() != userId) {
                    return@withLock Result.failure(IllegalStateException("Account changed while restoring the saved local copy."))
                }

                val latest = latestResponse.body()!!
                val latestRevision = latest.data?.revision ?: latest.revision ?: 0
                val localRevisionBeforeRestore = syncPrefs.getLong(KEY_LOCAL_REVISION, 0L)
                val localOwner = syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null)
                val currentPayload = capturePayload()
                if (syncPrefs.getLong(KEY_LOCAL_REVISION, 0L) != localRevisionBeforeRestore ||
                    syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null) != localOwner
                ) {
                    return@withLock Result.failure(
                        IllegalStateException("This phone's settings changed during backup recovery. No data was replaced; retry the restore.")
                    )
                }

                if (hasMeaningfulLocalData(currentPayload)) {
                    val currentSnapshot = UserDataBackupDto(
                        schemaVersion = SUPPORTED_SCHEMA_VERSION,
                        payload = currentPayload,
                        revision = getServerRevision(localOwner ?: userId)
                    )
                    if (archiveLocalSnapshot(localOwner, currentSnapshot, userId) == null) {
                        return@withLock Result.failure(
                            IllegalStateException("Could not preserve the current phone data. Nothing was replaced.")
                        )
                    }
                }

                try {
                    applyPayload(savedArchive.second.payload)
                } catch (error: Exception) {
                    return@withLock Result.failure(
                        IllegalStateException("Saved copy was preserved, but could not be fully restored: ${error.message}")
                    )
                }
                if (sessionManager.getUserId() != userId ||
                    syncPrefs.getLong(KEY_LOCAL_REVISION, 0L) != localRevisionBeforeRestore ||
                    syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null) != localOwner
                ) {
                    return@withLock Result.failure(
                        IllegalStateException("Account or settings changed during backup recovery. The saved copy remains archived.")
                    )
                }

                val restoredLocalRevision = localRevisionBeforeRestore + 1L
                val committed = synchronized(syncPrefs) {
                    if (sessionManager.getUserId() != userId ||
                        syncPrefs.getLong(KEY_LOCAL_REVISION, 0L) != localRevisionBeforeRestore ||
                        syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null) != localOwner
                    ) {
                        false
                    } else {
                        syncPrefs.edit()
                            .putString(KEY_LOCAL_OWNER_USER_ID, userId)
                            .putBoolean(KEY_DIRTY, true)
                            .putLong(KEY_LOCAL_REVISION, restoredLocalRevision)
                            .commit()
                    }
                }
                if (!committed) {
                    return@withLock Result.failure(
                        IllegalStateException("Could not safely commit the restored local snapshot. The backup remains archived.")
                    )
                }

                if (requiresManualConflictResolution(userId)) {
                    val restoredPayload = capturePayload()
                    recordConflict(
                        userId = userId,
                        remote = latest.data,
                        serverRevision = latestRevision,
                        localSnapshot = UserDataBackupDto(
                            schemaVersion = SUPPORTED_SCHEMA_VERSION,
                            payload = restoredPayload,
                            revision = savedArchive.second.revision
                        ),
                        localOwnerUserId = userId,
                        requiresLocalArchive = false,
                        localRevision = restoredLocalRevision
                    )
                } else {
                    // Restore is an explicit user action: upload the selected archive
                    // against the latest server revision rather than routing it back
                    // through the ordinary customer website-wins conflict policy.
                    uploadSnapshot(userId, latestRevision, restoredLocalRevision)
                }
            }
        }

    suspend fun keepDeviceVersionConfirmed(): Result<UserDataSyncOutcome> = withContext(Dispatchers.IO) {
        val userId = sessionManager.getUserId()
            ?: return@withContext Result.failure(IllegalStateException("No signed-in Ride Boss user."))
        uploadMutex.withLock {
            val conflict = _conflictState.value?.takeIf { it.userId == userId }
                ?: readConflict(userId)
                ?: return@withLock Result.failure(IllegalStateException("No synchronization conflict to resolve."))
            if (conflict.localOwnerUserId != null && conflict.localOwnerUserId != userId) {
                return@withLock Result.failure(
                    IllegalStateException("These local settings belong to another Ride Boss account. They cannot be uploaded to the currently signed-in account.")
                )
            }
            val current = try {
                api.getUserData()
            } catch (error: Exception) {
                return@withLock Result.failure(error)
            }
            if (!current.isSuccessful || current.body()?.success != true) {
                return@withLock Result.failure(IllegalStateException("Could not verify the latest website snapshot."))
            }
            val latest = current.body()!!
            val latestRevision = latest.data?.revision ?: latest.revision ?: 0
            if (sessionManager.getUserId() != userId) {
                return@withLock Result.failure(
                    IllegalStateException("Account changed during conflict resolution.")
                )
            }
            if (latestRevision != conflict.serverRevision) {
                return@withLock recordConflict(
                    userId,
                    latest.data,
                    latestRevision,
                    UserDataBackupDto(
                        schemaVersion = SUPPORTED_SCHEMA_VERSION,
                        payload = capturePayload(),
                        revision = conflict.localSnapshot.revision
                    )
                )
            }
            val localRevision = syncPrefs.getLong(KEY_LOCAL_REVISION, 0L)
            val result = uploadSnapshot(userId, latestRevision, localRevision)
            if (result.isSuccess && result.getOrNull() != UserDataSyncOutcome.CONFLICT) {
                clearConflict(userId)
            }
            result
        }
    }

    private suspend fun capturePayload(): UserDataPayloadDto {
        val goToGroups = areaRepository.goToGroups.first()
        val noGoGroups = areaRepository.noGoAreas.first()

        return UserDataPayloadDto(
            settings = preferencesRepository.createBackupSnapshot(),
            goToGroups = goToGroups.map { group ->
                GoToGroupBackupDto(
                    id = group.id,
                    name = group.name,
                    isEnabled = group.isEnabled,
                    areas = group.areas,
                    minPickupDistanceKm = group.minPickupDistanceKm,
                    maxPickupDistanceKm = group.maxPickupDistanceKm,
                    minDropDistanceKm = group.minDropDistanceKm,
                    maxDropDistanceKm = group.maxDropDistanceKm,
                    minFareRupees = group.minFareRupees,
                    maxFareRupees = group.maxFareRupees,
                    overrideMaxPickupDistance = group.overrideMaxPickupDistance,
                    overrideMaxDropDistance = group.overrideMaxDropDistance,
                    overrideMinFare = group.overrideMinFare,
                    overrideMaxFare = group.overrideMaxFare,
                    createdAt = group.createdAt
                )
            },
            noGoGroups = noGoGroups.map { group ->
                NoGoGroupBackupDto(
                    id = group.id,
                    name = group.name,
                    isEnabled = group.isEnabled,
                    areas = group.areas,
                    preferredAction = AreaAction.REJECT.name,
                    createdAt = group.createdAt
                )
            },
            goToOrder = readOrder(GO_TO_ORDER_KEY),
            noGoOrder = readOrder(NO_GO_ORDER_KEY)
        )
    }

    private fun mergePayloadJson(existingJson: String?, payload: UserDataPayloadDto): String {
        val existing = existingJson?.let { payloadJsonAdapter.fromJson(it) }
            ?: emptyMap<String, Any?>()
        val incoming = payloadAdapter.toJsonValue(payload) as? Map<String, Any?>
            ?: return payloadAdapter.toJson(payload)
        return payloadJsonAdapter.toJson(mergeJsonValues(existing, incoming))
    }

    private fun mergeJsonValues(existing: Any?, incoming: Any?, key: String? = null): Any? {
        if (key == "goToGroups" || key == "noGoGroups") {
            val oldGroups = (existing as? List<*>)?.filterIsInstance<Map<*, *>>()
                ?.mapNotNull { item -> (item["id"] as? String)?.let { it to item } }
                ?.toMap()
                .orEmpty()
            val newGroups = incoming as? List<*> ?: return incoming
            return newGroups.map { group ->
                val item = group as? Map<*, *> ?: return@map group
                val id = item["id"] as? String ?: return@map group
                val prior = oldGroups[id] ?: return@map group
                mergeJsonValues(prior, item)
            }
        }
        val oldObject = existing as? Map<*, *> ?: return incoming
        val newObject = incoming as? Map<*, *> ?: return incoming
        val merged = mutableMapOf<String, Any?>()
        oldObject.forEach { (keyValue, value) ->
            val childKey = keyValue as? String ?: return@forEach
            merged[childKey] = value
        }
        newObject.forEach { (keyValue, value) ->
            val childKey = keyValue as? String ?: return@forEach
            merged[childKey] = mergeJsonValues(oldObject[childKey], value, childKey)
        }
        return merged
    }

    private suspend fun applyPayload(payload: UserDataPayloadDto) {
        preferencesRepository.restoreBackupSnapshot(payload.settings)

        val goToGroups = payload.goToGroups.map { item ->
            GoToGroup(
                id = item.id,
                name = item.name,
                isEnabled = item.isEnabled,
                areas = item.areas,
                minPickupDistanceKm = item.minPickupDistanceKm,
                maxPickupDistanceKm = item.maxPickupDistanceKm,
                minDropDistanceKm = item.minDropDistanceKm,
                maxDropDistanceKm = item.maxDropDistanceKm,
                minFareRupees = item.minFareRupees,
                maxFareRupees = item.maxFareRupees,
                overrideMaxPickupDistance = item.overrideMaxPickupDistance,
                overrideMaxDropDistance = item.overrideMaxDropDistance,
                overrideMinFare = item.overrideMinFare,
                overrideMaxFare = item.overrideMaxFare,
                createdAt = item.createdAt
            )
        }

        val noGoGroups = payload.noGoGroups.map { item ->

            NoGoGroup(
                id = item.id,
                name = item.name,
                isEnabled = item.isEnabled,
                areas = item.areas,
                preferredAction = AreaAction.REJECT,
                createdAt = item.createdAt
            )
        }

        areaRepository.replaceAllAreas(goToGroups, noGoGroups)
        writeOrder(GO_TO_ORDER_KEY, payload.goToOrder)
        writeOrder(NO_GO_ORDER_KEY, payload.noGoOrder)
    }

    private suspend fun resetLocalUserScopedData() {
        preferencesRepository.resetUserScopedSettingsToDefaults()
        areaRepository.replaceAllAreas(emptyList(), emptyList())
        writeOrder(GO_TO_ORDER_KEY, emptyList())
        writeOrder(NO_GO_ORDER_KEY, emptyList())
    }

    private fun readOrder(key: String): List<String> {
        return areaOrderPrefs.getString(key, null)
            ?.split(ORDER_SEPARATOR)
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
    }

    private fun writeOrder(key: String, ids: List<String>) {
        val normalized = ids
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

        if (normalized.isEmpty()) {
            areaOrderPrefs.edit().remove(key).apply()
        } else {
            areaOrderPrefs.edit()
                .putString(key, normalized.joinToString(ORDER_SEPARATOR))
                .apply()
        }
    }

    private fun markSyncedOwner(userId: String, serverRevision: Int) {
        syncPrefs.edit()
            .putString(KEY_LOCAL_OWNER_USER_ID, userId)
            .putBoolean(KEY_DIRTY, false)
            .putLong(KEY_LAST_SYNC_AT, System.currentTimeMillis())
            .putInt(serverRevisionKey(userId), serverRevision)
            .apply()
    }

    private fun getServerRevision(userId: String): Int =
        syncPrefs.getInt(serverRevisionKey(userId), 0)

    private fun setServerRevision(userId: String, revision: Int) {
        syncPrefs.edit().putInt(serverRevisionKey(userId), revision).apply()
    }

    private fun readConflict(userId: String): UserDataConflictState? {
        val raw = syncPrefs.getString(conflictKey(userId), null) ?: return null
        val conflict = savedConflictAdapter.fromJson(raw)
            ?: throw IllegalStateException("Saved synchronization conflict is invalid.")
        if (conflict.userId != userId) {
            throw IllegalStateException("Saved synchronization conflict belongs to another account.")
        }
        val savedArchive = conflict.localArchiveKey
            ?.let { readPreservedLocalSnapshot(userId, it) }
            ?: latestPreservedLocalSnapshot(userId)
        return conflict.copy(
            hasSavedLocalArchive = savedArchive != null,
            localArchiveKey = savedArchive?.first
        )
    }

    private fun refreshSavedLocalSnapshotAvailability(userId: String?) {
        _hasSavedLocalSnapshot.value =
            !userId.isNullOrBlank() && latestPreservedLocalSnapshot(userId) != null
    }

    private fun archivePrefixesForAccount(userId: String): List<String> = listOf(
        "${PRESERVED_LOCAL_SNAPSHOT_PREFIX}${userId}_",
        "${PRESERVED_LOCAL_SNAPSHOT_PREFIX}unclaimed_for_${userId}_"
    )

    private fun archiveReferenceKey(userId: String) = "saved_local_archive_key_${userId}"

    private fun isArchiveKeyForAccount(userId: String, archiveKey: String): Boolean =
        userId.isNotBlank() && archivePrefixesForAccount(userId).any(archiveKey::startsWith)

    private fun readPreservedLocalSnapshot(
        userId: String,
        archiveKey: String
    ): Pair<String, UserDataBackupDto>? {
        // Validate the key against this account's allowed prefixes before reading it.
        // This prevents a conflict reference from exposing another account's archive.
        if (!isArchiveKeyForAccount(userId, archiveKey)) return null
        val raw = syncPrefs.getString(archiveKey, null) ?: return null
        val snapshot = backupAdapter.fromJson(raw) ?: return null
        return archiveKey to snapshot
    }

    private fun archiveTimestamp(archiveKey: String): Long {
        val parts = archiveKey.split('_')
        return parts.getOrNull(parts.size - 2)?.toLongOrNull() ?: 0L
    }

    private fun prunePreservedLocalSnapshots(userId: String): Boolean {
        val prefixes = archivePrefixesForAccount(userId)
        val candidates = syncPrefs.all.keys
            .filter { key -> prefixes.any(key::startsWith) }
            .sortedWith(
                compareByDescending<String> { archiveTimestamp(it) }
                    .thenByDescending { it }
            )
        val stale = candidates.drop(MAX_PRESERVED_SNAPSHOTS_PER_ACCOUNT)
        if (stale.isEmpty()) return true

        val retainedLatest = candidates.firstOrNull { it !in stale }
        val editor = syncPrefs.edit()
        stale.forEach(editor::remove)
        if (retainedLatest == null) editor.remove(archiveReferenceKey(userId))
        else editor.putString(archiveReferenceKey(userId), retainedLatest)
        return editor.commit()
    }

    private fun latestPreservedLocalSnapshot(userId: String): Pair<String, UserDataBackupDto>? {
        if (userId.isBlank()) return null
        val indexedKey = syncPrefs.getString(archiveReferenceKey(userId), null)
        val indexed = indexedKey?.let { readPreservedLocalSnapshot(userId, it) }
        if (indexed != null) return indexed

        // The fallback scan is still strictly account-scoped. Legacy global
        // "unclaimed" keys are deliberately not exposed because their owner is unknown.
        val prefixes = archivePrefixesForAccount(userId)
        val entry = syncPrefs.all.entries
            .filter { candidate -> prefixes.any(candidate.key::startsWith) }
            .maxByOrNull { archiveTimestamp(it.key) }
            ?: return null
        val raw = entry.value as? String ?: return null
        val snapshot = backupAdapter.fromJson(raw) ?: return null
        syncPrefs.edit().putString(archiveReferenceKey(userId), entry.key).commit()
        return entry.key to snapshot
    }

    private fun hasPreservedLocalSnapshot(userId: String): Boolean =
        latestPreservedLocalSnapshot(userId) != null

    private fun clearConflict(userId: String) {
        syncPrefs.edit().remove(conflictKey(userId)).apply()
        if (_conflictState.value?.userId == userId) _conflictState.value = null
    }

    private fun serverRevisionKey(userId: String) = "server_revision_$userId"
    private fun conflictKey(userId: String) = "conflict_$userId"

    companion object {
        const val SUPPORTED_SCHEMA_VERSION = 1
        private const val MAX_PRESERVED_SNAPSHOTS_PER_ACCOUNT = 5
        private val MANUAL_CONFLICT_REVIEW_EMAILS = setOf(
            "ridebossofficial@gmail.com",
            "khaleelspace@gmail.com",
            "webkaleem@gmail.com"
        )

        fun requiresManualConflictResolution(email: String?, adminRole: String?): Boolean {
            val normalizedEmail = email?.trim()?.lowercase(java.util.Locale.ROOT)
            val normalizedRole = adminRole?.trim()?.uppercase(java.util.Locale.ROOT)
            return normalizedRole in setOf("ADMIN", "SUPER_ADMIN") ||
                normalizedEmail in MANUAL_CONFLICT_REVIEW_EMAILS
        }

        private const val SYNC_PREFS_NAME = "ride_boss_user_data_sync"
        private const val KEY_LOCAL_OWNER_USER_ID = "local_owner_user_id"
        private const val KEY_DIRTY = "dirty"
        private const val KEY_LAST_SYNC_AT = "last_sync_at"
        private const val KEY_LOCAL_REVISION = "local_change_revision"
        private const val PRESERVED_LOCAL_SNAPSHOT_PREFIX = "preserved_local_snapshot_"

        private const val AREA_ORDER_PREFS_NAME = "ride_boss_area_group_order"
        private const val GO_TO_ORDER_KEY = "go_to_group_order"
        private const val NO_GO_ORDER_KEY = "no_go_group_order"
        private const val ORDER_SEPARATOR = "|"
    }
}
