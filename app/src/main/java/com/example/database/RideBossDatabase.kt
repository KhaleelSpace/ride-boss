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
    suspend fun clearAllGroups()

    @Update
    suspend fun updateGroup(group: GoToGroupEntity)

    @Query("DELETE FROM goto_groups WHERE id = :groupId")
    suspend fun deleteGroupById(groupId: String)

    @Query("UPDATE goto_groups SET isEnabled = :isEnabled WHERE id = :groupId")
    suspend fun toggleGroup(groupId: String, isEnabled: Boolean)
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
    suspend fun clearAllNoGoGroups()

    @Update
    suspend fun updateNoGoGroup(group: NoGoGroupEntity)

    @Query("DELETE FROM nogo_groups WHERE id = :groupId")
    suspend fun deleteNoGoGroupById(groupId: String)

    @Query("UPDATE nogo_groups SET isEnabled = :isEnabled WHERE id = :groupId")
    suspend fun toggleNoGoGroup(groupId: String, isEnabled: Boolean)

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

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRides(rides: List<RideHistoryEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRidesIfMissing(rides: List<RideHistoryEntity>)

    @Query("SELECT * FROM ride_history ORDER BY timestamp DESC")
    suspend fun getAllHistoryOnce(): List<RideHistoryEntity>

    @Query("DELETE FROM ride_history WHERE timestamp < :cutoffTimestamp")
    suspend fun deleteOlderThan(cutoffTimestamp: Long): Int

    @Query("SELECT * FROM ride_history WHERE timestamp < :cutoffTimestamp")
    suspend fun getRecordsOlderThan(cutoffTimestamp: Long): List<RideHistoryEntity>

    @Query("DELETE FROM ride_history")
    suspend fun clearAllHistory()
}

@Dao
interface PaymentHistoryDao {
    @Query("SELECT * FROM payment_records ORDER BY timestamp DESC")
    fun getAllPayments(): Flow<List<PaymentRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPayment(record: PaymentRecordEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPayments(records: List<PaymentRecordEntity>)

    @Update
    suspend fun updatePayment(record: PaymentRecordEntity)

    @Query("DELETE FROM payment_records")
    suspend fun clearAllPayments()

    @androidx.room.Transaction
    suspend fun replaceAllPayments(records: List<PaymentRecordEntity>) {
        clearAllPayments()
        if (records.isNotEmpty()) insertPayments(records)
    }
}

@Database(
    entities = [
        GoToGroupEntity::class,
        NoGoGroupEntity::class,
        RideHistoryEntity::class,
        PaymentRecordEntity::class
    ],
    version = 2,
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

        fun getInstance(context: android.content.Context): RideBossDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = androidx.room.Room.databaseBuilder(
                    context.applicationContext,
                    RideBossDatabase::class.java,
                    "ride_boss_db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
