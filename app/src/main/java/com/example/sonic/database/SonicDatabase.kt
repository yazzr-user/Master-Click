package com.example.sonic.database

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface ProfileDao {
  @Query("SELECT * FROM automation_profiles ORDER BY isTemplate ASC, updatedAt DESC")
  fun observeAll(): Flow<List<ProfileEntity>>

  @Query("SELECT * FROM automation_profiles")
  suspend fun getAllOnce(): List<ProfileEntity>

  @Query("SELECT * FROM automation_profiles WHERE id = :id LIMIT 1")
  suspend fun getById(id: String): ProfileEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(entity: ProfileEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertAll(entities: List<ProfileEntity>)

  @Query("DELETE FROM automation_profiles WHERE id = :id")
  suspend fun deleteById(id: String)

  @Query("SELECT COUNT(*) FROM automation_profiles")
  suspend fun count(): Int
}

@Dao
interface ActivityLogDao {
  @Query("SELECT * FROM activity_logs ORDER BY timestamp DESC LIMIT 500")
  fun observeRecent(): Flow<List<ActivityLogEntity>>

  @Query("SELECT * FROM activity_logs ORDER BY timestamp DESC LIMIT 1000")
  suspend fun getAllOnce(): List<ActivityLogEntity>

  @Insert
  suspend fun insert(log: ActivityLogEntity)

  @Query("DELETE FROM activity_logs")
  suspend fun clearAll()

  @Query("DELETE FROM activity_logs WHERE timestamp < :cutoffTimestamp")
  suspend fun deleteOlderThan(cutoffTimestamp: Long)
}

@Dao
interface BenchmarkDao {
  @Query("SELECT * FROM benchmark_results ORDER BY timestamp DESC")
  fun observeAll(): Flow<List<BenchmarkResultEntity>>

  @Query("SELECT * FROM benchmark_results ORDER BY timestamp DESC LIMIT 30")
  suspend fun getRecentOnce(): List<BenchmarkResultEntity>

  @Insert
  suspend fun insert(result: BenchmarkResultEntity)

  @Query("DELETE FROM benchmark_results")
  suspend fun clearAll()
}

@Dao
interface ThemePresetDao {
  @Query("SELECT * FROM theme_presets ORDER BY updatedAt DESC")
  fun observeAll(): Flow<List<ThemePresetEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(preset: ThemePresetEntity)

  @Query("DELETE FROM theme_presets WHERE id = :id")
  suspend fun deleteById(id: String)
}

@Database(
  entities = [
    ProfileEntity::class,
    ActivityLogEntity::class,
    BenchmarkResultEntity::class,
    ThemePresetEntity::class
  ],
  version = 1,
  exportSchema = false
)
abstract class SonicDatabase : RoomDatabase() {
  abstract fun profileDao(): ProfileDao
  abstract fun activityLogDao(): ActivityLogDao
  abstract fun benchmarkDao(): BenchmarkDao
  abstract fun themePresetDao(): ThemePresetDao

  companion object {
    @Volatile
    private var INSTANCE: SonicDatabase? = null

    fun getInstance(context: Context): SonicDatabase {
      return INSTANCE ?: synchronized(this) {
        INSTANCE ?: Room.databaseBuilder(
          context.applicationContext,
          SonicDatabase::class.java,
          "sonic_autoclicker_max.db"
        ).build().also { INSTANCE = it }
      }
    }
  }
}
