package com.example.database

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface GoToDao {
    @Query("SELECT * FROM goto_groups ORDER BY createdAt DESC")
    fun getAllGroups(): Flow<List<GoToGroupEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroup(group: GoToGroupEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroups(groups: List<GoToGroupEntity>)

    @Query("DELETE FROM goto_groups")
    suspend fun deleteAllGroups()

    @Update
    suspend fun updateGroup(group: GoToGroupEntity)

    @Query("DELETE FROM goto_groups WHERE id = :groupId")
    suspend fun deleteGroupById(groupId: String)

    @Query("UPDATE goto_groups SET isEnabled = :isEnabled WHERE id = :groupId")
    suspend fun toggleGroup(groupId: String, isEnabled: Boolean)

    /** One SQLite update atomically changes every GO TO group state. */
    @Query("UPDATE goto_groups SET isEnabled = :isEnabled")
    suspend fun setAllGroupsEnabled(isEnabled: Boolean)
}

@Dao
interface NoGoDao {
    @Query("SELECT * FROM nogo_groups ORDER BY createdAt DESC")
    fun getAllNoGoGroups(): Flow<List<NoGoGroupEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNoGoGroup(group: NoGoGroupEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNoGoGroups(groups: List<NoGoGroupEntity>)

    @Query("DELETE FROM nogo_groups")
    suspend fun deleteAllNoGoGroups()

    @Update
    suspend fun updateNoGoGroup(group: NoGoGroupEntity)

    @Query("DELETE FROM nogo_groups WHERE id = :groupId")
    suspend fun deleteNoGoGroupById(groupId: String)

    @Query("UPDATE nogo_groups SET isEnabled = :isEnabled WHERE id = :groupId")
    suspend fun toggleNoGoGroup(groupId: String, isEnabled: Boolean)

    /** One SQLite update atomically changes every NO GO group state. */
    @Query("UPDATE nogo_groups SET isEnabled = :isEnabled")
    suspend fun setAllNoGoGroupsEnabled(isEnabled: Boolean)

    // Backward compatibility aliases
    fun getAllNoGoAreas(): Flow<List<NoGoGroupEntity>> = getAllNoGoGroups()
    suspend fun insertNoGoArea(area: NoGoGroupEntity) = insertNoGoGroup(area)
    suspend fun updateNoGoArea(area: NoGoGroupEntity) = updateNoGoGroup(area)
    suspend fun deleteNoGoAreaById(areaId: String) = deleteNoGoGroupById(areaId)
    suspend fun toggleNoGoArea(areaId: String, isEnabled: Boolean) = toggleNoGoGroup(areaId, isEnabled)
}

@Dao
interface RideHistoryDao {
    @Query("SELECT * FROM ride_history ORDER BY timestamp DESC")
    fun getAllHistory(): Flow<List<RideHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRide(ride: RideHistoryEntity)

    @Query("DELETE FROM ride_history WHERE timestamp < :cutoffTimestamp")
    suspend fun deleteOlderThan(cutoffTimestamp: Long): Int

    @Query("SELECT * FROM ride_history WHERE timestamp < :cutoffTimestamp")
    suspend fun getRecordsOlderThan(cutoffTimestamp: Long): List<RideHistoryEntity>

    @Query("DELETE FROM ride_history")
    suspend fun clearAllHistory()

    @Query("SELECT * FROM ride_history WHERE accountUserId = :accountUserId ORDER BY timestamp DESC")
    fun getHistoryForAccount(accountUserId: String): Flow<List<RideHistoryEntity>>

    @Query("UPDATE ride_history SET accountUserId = :accountUserId WHERE accountUserId = ''")
    suspend fun claimUnownedHistoryForAccount(accountUserId: String): Int

    @Query("SELECT * FROM ride_history WHERE accountUserId = :accountUserId AND timestamp < :cutoffTimestamp")
    suspend fun getRecordsOlderThanForAccount(cutoffTimestamp: Long, accountUserId: String): List<RideHistoryEntity>

    @Query("DELETE FROM ride_history WHERE accountUserId = :accountUserId AND timestamp < :cutoffTimestamp")
    suspend fun deleteOlderThanForAccount(cutoffTimestamp: Long, accountUserId: String): Int

    @Query("DELETE FROM ride_history WHERE accountUserId = :accountUserId")
    suspend fun clearHistoryForAccount(accountUserId: String): Int
}

@Dao
interface PaymentHistoryDao {
    @Query("SELECT * FROM payment_records ORDER BY timestamp DESC")
    fun getAllPayments(): Flow<List<PaymentRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPayment(record: PaymentRecordEntity)

    @Update
    suspend fun updatePayment(record: PaymentRecordEntity)
}

@Database(
    entities = [
        GoToGroupEntity::class,
        NoGoGroupEntity::class,
        RideHistoryEntity::class,
        PaymentRecordEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class RideBossDatabase : RoomDatabase() {
    abstract fun goToDao(): GoToDao
    abstract fun noGoDao(): NoGoDao
    abstract fun rideHistoryDao(): RideHistoryDao
    abstract fun paymentHistoryDao(): PaymentHistoryDao

    companion object {
        @Volatile
        private var INSTANCE: RideBossDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 1. Recreate goto_groups table with version 2 schema
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `goto_groups_new` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `isEnabled` INTEGER NOT NULL,
                        `areasCsv` TEXT NOT NULL,
                        `minPickupDistanceKm` REAL NOT NULL,
                        `maxPickupDistanceKm` REAL,
                        `minDropDistanceKm` REAL NOT NULL,
                        `maxDropDistanceKm` REAL,
                        `minFareRupees` REAL,
                        `maxFareRupees` REAL,
                        `overrideMaxPickupDistance` INTEGER NOT NULL,
                        `overrideMaxDropDistance` INTEGER NOT NULL,
                        `overrideMinFare` INTEGER NOT NULL,
                        `overrideMaxFare` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                """.trimIndent())

                val cursorGoTo = db.query("SELECT name FROM sqlite_master WHERE type='table' AND name='goto_groups'")
                val goToExists = cursorGoTo.count > 0
                cursorGoTo.close()

                if (goToExists) {
                    db.execSQL("""
                        INSERT INTO `goto_groups_new` (
                            `id`, `name`, `isEnabled`, `areasCsv`,
                            `minPickupDistanceKm`, `maxPickupDistanceKm`,
                            `minDropDistanceKm`, `maxDropDistanceKm`,
                            `minFareRupees`, `maxFareRupees`,
                            `overrideMaxPickupDistance`, `overrideMaxDropDistance`,
                            `overrideMinFare`, `overrideMaxFare`,
                            `createdAt`
                        )
                        SELECT
                            `id`, `name`, `isEnabled`, `areasCsv`,
                            `minPickupDistanceKm`, `maxPickupDistanceKm`,
                            `minDropDistanceKm`, `maxDropDistanceKm`,
                            NULL, NULL,
                            0, 0,
                            0, 0,
                            `createdAt`
                        FROM `goto_groups`
                    """.trimIndent())

                    db.execSQL("DROP TABLE `goto_groups`")
                }
                db.execSQL("ALTER TABLE `goto_groups_new` RENAME TO `goto_groups`")

                // 2. Create nogo_groups table with version 2 schema
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `nogo_groups` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `isEnabled` INTEGER NOT NULL,
                        `areasCsv` TEXT NOT NULL,
                        `actionName` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                """.trimIndent())

                // 3. Migrate legacy nogo_areas rows into nogo_groups if nogo_areas table exists
                val cursorNoGo = db.query("SELECT name FROM sqlite_master WHERE type='table' AND name='nogo_areas'")
                val nogoAreasExists = cursorNoGo.count > 0
                cursorNoGo.close()

                if (nogoAreasExists) {
                    db.execSQL("""
                        INSERT INTO `nogo_groups` (`id`, `name`, `isEnabled`, `areasCsv`, `actionName`, `createdAt`)
                        SELECT `id`, `name`, `isEnabled`, `name`, `actionName`, `createdAt`
                        FROM `nogo_areas`
                    """.trimIndent())
                    db.execSQL("DROP TABLE `nogo_areas`")
                }
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Rebuild ride_history with a composite key so the same ride ID
                // can exist independently for two accounts using one phone.
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `ride_history_new` (
                        `id` TEXT NOT NULL,
                        `accountUserId` TEXT NOT NULL,
                        `platform` TEXT NOT NULL,
                        `dateString` TEXT NOT NULL,
                        `timeString` TEXT NOT NULL,
                        `fare` REAL NOT NULL,
                        `pickupDistance` REAL NOT NULL,
                        `pickupArea` TEXT NOT NULL,
                        `dropDistance` REAL NOT NULL,
                        `dropArea` TEXT NOT NULL,
                        `decision` TEXT NOT NULL,
                        `decisionReason` TEXT NOT NULL,
                        `processingTimeMs` INTEGER NOT NULL,
                        `screenshotRef` TEXT,
                        `timestamp` INTEGER NOT NULL,
                        PRIMARY KEY(`id`, `accountUserId`)
                    )
                """.trimIndent())

                // Legacy rows have no reliable account owner. Leave them in the
                // local-only empty partition until an already-signed-in account
                // claims them; another account must never see unowned legacy rows.
                db.execSQL("""
                    INSERT INTO `ride_history_new` (
                        `id`, `accountUserId`, `platform`, `dateString`, `timeString`,
                        `fare`, `pickupDistance`, `pickupArea`, `dropDistance`, `dropArea`,
                        `decision`, `decisionReason`, `processingTimeMs`, `screenshotRef`, `timestamp`
                    )
                    SELECT
                        `id`, '', `platform`, `dateString`, `timeString`,
                        `fare`, `pickupDistance`, `pickupArea`, `dropDistance`, `dropArea`,
                        `decision`, `decisionReason`, `processingTimeMs`, `screenshotRef`, `timestamp`
                    FROM `ride_history`
                """.trimIndent())

                db.execSQL("DROP TABLE `ride_history`")
                db.execSQL("ALTER TABLE `ride_history_new` RENAME TO `ride_history`")
            }
        }

        fun getInstance(context: android.content.Context): RideBossDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = androidx.room.Room.databaseBuilder(
                    context.applicationContext,
                    RideBossDatabase::class.java,
                    "ride_boss_db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
