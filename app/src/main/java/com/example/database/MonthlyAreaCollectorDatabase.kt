package com.example.database

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "monthly_area_records",
    primaryKeys = ["monthKey", "canonicalName"],
    indices = [Index(value = ["monthKey"])]
)
data class MonthlyAreaRecord(
    val monthKey: String,
    val canonicalName: String,
    val displayName: String,
    val pickupSeen: Boolean,
    val dropSeen: Boolean,
    val firstPickupAt: Long?,
    val firstDropAt: Long?,
    val lastSeenAt: Long
)

@Entity(tableName = "imported_area_records")
data class ImportedAreaRecord(
    @PrimaryKey val canonicalName: String,
    val displayName: String,
    val importedAt: Long
)

/** Stable lifetime-list position. Existing rows are frozen in their baseline order;
 * genuinely new localities are ordered only within the new-locality section. */
@Entity(tableName = "lifetime_area_order")
data class LifetimeAreaOrderRecord(
    @PrimaryKey val canonicalName: String,
    val sequence: Long,
    val isBaseline: Boolean,
    val baselinePosition: Long,
    /** Immutable timestamp when this locality first entered the new-locality section. */
    @ColumnInfo(defaultValue = "0")
    val addedAt: Long = 0L
)

@Entity(tableName = "lifetime_area_order_state")
data class LifetimeAreaOrderState(
    @PrimaryKey val id: Int = 1,
    val initializedAt: Long
)

@Dao
interface MonthlyAreaCollectorDao {
    @Query("SELECT * FROM monthly_area_records WHERE monthKey = :monthKey ORDER BY displayName COLLATE NOCASE ASC")
    fun observeMonth(monthKey: String): Flow<List<MonthlyAreaRecord>>

    @Query("SELECT * FROM monthly_area_records ORDER BY canonicalName COLLATE NOCASE ASC, monthKey ASC")
    fun observeAllRecords(): Flow<List<MonthlyAreaRecord>>

    @Query("SELECT DISTINCT monthKey FROM monthly_area_records ORDER BY monthKey DESC")
    fun observeMonths(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(record: MonthlyAreaRecord)

    @Query("UPDATE monthly_area_records SET pickupSeen = 1, firstPickupAt = COALESCE(firstPickupAt, :seenAt), lastSeenAt = :seenAt WHERE monthKey = :monthKey AND canonicalName = :canonicalName")
    suspend fun markPickup(monthKey: String, canonicalName: String, seenAt: Long)

    @Query("UPDATE monthly_area_records SET dropSeen = 1, firstDropAt = COALESCE(firstDropAt, :seenAt), lastSeenAt = :seenAt WHERE monthKey = :monthKey AND canonicalName = :canonicalName")
    suspend fun markDrop(monthKey: String, canonicalName: String, seenAt: Long)

    @Query("SELECT * FROM imported_area_records ORDER BY displayName COLLATE NOCASE ASC")
    fun observeImportedAreas(): Flow<List<ImportedAreaRecord>>

    @Query("SELECT canonicalName FROM monthly_area_records")
    suspend fun getMonthlyCanonicalNames(): List<String>

    @Query("SELECT canonicalName FROM imported_area_records")
    suspend fun getImportedCanonicalNames(): List<String>

    @Query("SELECT * FROM monthly_area_records ORDER BY canonicalName COLLATE NOCASE ASC, monthKey ASC")
    suspend fun getAllMonthlyRecords(): List<MonthlyAreaRecord>

    @Query("SELECT * FROM imported_area_records ORDER BY displayName COLLATE NOCASE ASC")
    suspend fun getAllImportedAreaRecords(): List<ImportedAreaRecord>

    @Query("SELECT * FROM lifetime_area_order")
    fun observeLifetimeOrder(): Flow<List<LifetimeAreaOrderRecord>>

    @Query("SELECT * FROM lifetime_area_order WHERE canonicalName = :canonicalName LIMIT 1")
    suspend fun getLifetimeAreaOrder(canonicalName: String): LifetimeAreaOrderRecord?

    @Query("SELECT COALESCE(MAX(sequence), -1) FROM lifetime_area_order")
    suspend fun getMaxLifetimeOrderSequence(): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertLifetimeAreaOrder(record: LifetimeAreaOrderRecord)

    @Query("SELECT * FROM lifetime_area_order_state WHERE id = 1 LIMIT 1")
    suspend fun getLifetimeAreaOrderState(): LifetimeAreaOrderState?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertLifetimeAreaOrderState(state: LifetimeAreaOrderState)

    @Query("DELETE FROM lifetime_area_order WHERE canonicalName = :canonicalName")
    suspend fun deleteLifetimeAreaOrder(canonicalName: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertImportedIfMissing(record: ImportedAreaRecord)

    @Query("DELETE FROM monthly_area_records WHERE canonicalName = :canonicalName")
    suspend fun deleteMonthlyByCanonicalName(canonicalName: String)

    @Query("DELETE FROM imported_area_records WHERE canonicalName = :canonicalName")
    suspend fun deleteImportedByCanonicalName(canonicalName: String)
}

@Database(
    entities = [
        MonthlyAreaRecord::class,
        ImportedAreaRecord::class,
        LifetimeAreaOrderRecord::class,
        LifetimeAreaOrderState::class
    ],
    version = 4,
    exportSchema = false
)
abstract class MonthlyAreaCollectorDatabase : RoomDatabase() {
    abstract fun monthlyAreaCollectorDao(): MonthlyAreaCollectorDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS `imported_area_records` (" +
                        "`canonicalName` TEXT NOT NULL, " +
                        "`displayName` TEXT NOT NULL, " +
                        "`importedAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`canonicalName`))"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS `lifetime_area_order` (" +
                        "`canonicalName` TEXT NOT NULL, " +
                        "`sequence` INTEGER NOT NULL, " +
                        "`isBaseline` INTEGER NOT NULL, " +
                        "`baselinePosition` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`canonicalName`))"
                )
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS `lifetime_area_order_state` (" +
                        "`id` INTEGER NOT NULL, " +
                        "`initializedAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`))"
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "ALTER TABLE `lifetime_area_order` " +
                        "ADD COLUMN `addedAt` INTEGER NOT NULL DEFAULT 0"
                )
            }
        }
        @Volatile private var INSTANCE: MonthlyAreaCollectorDatabase? = null

        fun getInstance(context: Context): MonthlyAreaCollectorDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(
                context.applicationContext,
                MonthlyAreaCollectorDatabase::class.java,
                "monthly_area_collector.db"
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build().also { INSTANCE = it }
        }
    }
}
