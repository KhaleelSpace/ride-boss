package com.example.database

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface GoToDao {
    @Query("SELECT * FROM goto_groups ORDER BY createdAt DESC")
    fun getAllGroups(): Flow<List<GoToGroupEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroup(group: GoToGroupEntity)

    @Update
    suspend fun updateGroup(group: GoToGroupEntity)

    @Query("DELETE FROM goto_groups WHERE id = :groupId")
    suspend fun deleteGroupById(groupId: String)

    @Query("UPDATE goto_groups SET isEnabled = :isEnabled WHERE id = :groupId")
    suspend fun toggleGroup(groupId: String, isEnabled: Boolean)
}

@Dao
interface NoGoDao {
    @Query("SELECT * FROM nogo_areas ORDER BY createdAt DESC")
    fun getAllNoGoAreas(): Flow<List<NoGoAreaEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNoGoArea(area: NoGoAreaEntity)

    @Update
    suspend fun updateNoGoArea(area: NoGoAreaEntity)

    @Query("DELETE FROM nogo_areas WHERE id = :areaId")
    suspend fun deleteNoGoAreaById(areaId: String)

    @Query("UPDATE nogo_areas SET isEnabled = :isEnabled WHERE id = :areaId")
    suspend fun toggleNoGoArea(areaId: String, isEnabled: Boolean)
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
        NoGoAreaEntity::class,
        RideHistoryEntity::class,
        PaymentRecordEntity::class
    ],
    version = 1,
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

        fun getInstance(context: android.content.Context): RideBossDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = androidx.room.Room.databaseBuilder(
                    context.applicationContext,
                    RideBossDatabase::class.java,
                    "ride_boss_db"
                ).build()
                INSTANCE = instance
                instance
            }
        }
    }
}
