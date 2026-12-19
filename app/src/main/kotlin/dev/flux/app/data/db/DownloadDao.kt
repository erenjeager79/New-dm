package dev.flux.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface DownloadDao {
    @Query("SELECT * FROM download_tasks ORDER BY createdAtMs DESC")
    suspend fun getAllTasks(): List<DownloadTaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTask(entity: DownloadTaskEntity)

    @Query("DELETE FROM download_tasks WHERE id = :taskId")
    suspend fun deleteTask(taskId: String)

    @Insert
    suspend fun insertBenchmark(entity: BenchmarkEntity)

    @Query("SELECT * FROM benchmarks ORDER BY timestampMs DESC LIMIT :limit")
    suspend fun getRecentBenchmarks(limit: Int): List<BenchmarkEntity>

    @Query("SELECT * FROM learned_profiles WHERE profileKey = :key LIMIT 1")
    suspend fun getProfile(key: String): LearnedProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(entity: LearnedProfileEntity)

    @Query("DELETE FROM learned_profiles")
    suspend fun clearProfiles()
}
