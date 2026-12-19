package dev.flux.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import dev.flux.engine.bench.BenchmarkRecord
import dev.flux.engine.learn.LearnedProfile
import dev.flux.engine.learn.LearnedProfileKey
import dev.flux.engine.learn.ProfileStore
import dev.flux.engine.model.DownloadTask
import dev.flux.engine.recovery.DownloadRepository

@Database(
    entities = [
        DownloadTaskEntity::class,
        BenchmarkEntity::class,
        LearnedProfileEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class FluxDatabase : RoomDatabase() {
    abstract fun downloadDao(): DownloadDao

    companion object {
        fun build(context: Context): FluxDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                FluxDatabase::class.java,
                "flux_engine.db"
            ).build()
    }
}

class RoomDownloadRepository(
    private val dao: DownloadDao
) : DownloadRepository {
    override suspend fun loadAll(): List<DownloadTask> = dao.getAllTasks().map { it.toDomain() }
    override suspend fun upsert(task: DownloadTask) = dao.upsertTask(DownloadTaskEntity.fromDomain(task))
    override suspend fun delete(taskId: String) = dao.deleteTask(taskId)
    override suspend fun saveBenchmark(record: BenchmarkRecord) = dao.insertBenchmark(BenchmarkEntity.fromDomain(record))
    override suspend fun loadBenchmarks(limit: Int): List<BenchmarkRecord> = dao.getRecentBenchmarks(limit).map { it.toDomain() }
}

class RoomProfileStore(
    private val dao: DownloadDao
) : ProfileStore {
    override suspend fun get(key: LearnedProfileKey): LearnedProfile? =
        dao.getProfile(key.storageKey())?.toDomain()

    override suspend fun upsert(profile: LearnedProfile) {
        val key = LearnedProfileKey(profile.host, profile.network, profile.sizeCategory, profile.transport)
        dao.upsertProfile(LearnedProfileEntity.fromDomain(key.storageKey(), profile))
    }

    override suspend fun clearAll() = dao.clearProfiles()
}
