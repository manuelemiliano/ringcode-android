package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "call_logs")
data class CallLogEntity(
    @PrimaryKey val callUuid: String,
    val doorbellUuid: String,
    val doorbellName: String,
    val unitLabel: String? = null,
    val status: String, // answered | missed | rejected | cancelled
    val startedAt: String,
    val endedAt: String? = null,
    val durationSeconds: Int = 0,
    val answeredByName: String? = null,
    val remoteSnapshotUrl: String? = null,
    val localSnapshotPath: String? = null,
    val localRecordingPath: String? = null,
    val recordingSizeBytes: Long = 0L,
    val callerId: String? = null,
    val callerLabel: String? = null,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "blocked_callers")
data class BlockedCallerEntity(
    @PrimaryKey val callerId: String,
    val label: String,
    val doorbellName: String,
    val blockedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "doorbells_cache")
data class DoorbellCacheEntity(
    @PrimaryKey val uuid: String,
    val name: String,
    val type: String,
    val assetCategory: String,
    val role: String,
    val qrHash: String,
    val qrUrl: String,
    val geofenceEnabled: Boolean,
    val lat: Double?,
    val lng: Double?,
    val radiusMeters: Int,
    val isPaused: Boolean,
    val pausedUntil: String?,
    val pauseMessage: String?,
    val membersCount: Int,
    val unitsCount: Int,
    val qrStyleJson: String?
)

@Dao
interface CallLogDao {
    @Query("SELECT * FROM call_logs ORDER BY updatedAtMillis DESC, startedAt DESC")
    fun observeAllLogs(): Flow<List<CallLogEntity>>

    @Query("SELECT * FROM call_logs WHERE doorbellUuid = :doorbellUuid ORDER BY updatedAtMillis DESC, startedAt DESC")
    fun observeLogsForDoorbell(doorbellUuid: String): Flow<List<CallLogEntity>>

    @Query("SELECT * FROM call_logs WHERE callUuid = :callUuid LIMIT 1")
    suspend fun getByUuid(callUuid: String): CallLogEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(log: CallLogEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(logs: List<CallLogEntity>)

    @Query("UPDATE call_logs SET localSnapshotPath = :path WHERE callUuid = :callUuid")
    suspend fun updateLocalSnapshotPath(callUuid: String, path: String)

    @Query("UPDATE call_logs SET localRecordingPath = :path, recordingSizeBytes = :sizeBytes, durationSeconds = :durationSeconds, status = 'answered' WHERE callUuid = :callUuid")
    suspend fun updateLocalRecording(callUuid: String, path: String, sizeBytes: Long, durationSeconds: Int)

    @Query("DELETE FROM call_logs WHERE callUuid = :callUuid")
    suspend fun deleteByUuid(callUuid: String)
}

@Dao
interface DoorbellCacheDao {
    @Query("SELECT * FROM doorbells_cache ORDER BY name ASC")
    fun observeAll(): Flow<List<DoorbellCacheEntity>>

    @Query("SELECT * FROM doorbells_cache WHERE uuid = :uuid LIMIT 1")
    suspend fun getByUuid(uuid: String): DoorbellCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(doorbell: DoorbellCacheEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(doorbells: List<DoorbellCacheEntity>)

    @Query("DELETE FROM doorbells_cache WHERE uuid = :uuid")
    suspend fun deleteByUuid(uuid: String)

    @Query("DELETE FROM doorbells_cache")
    suspend fun clearAll()
}

@Dao
interface BlockedCallerDao {
    @Query("SELECT * FROM blocked_callers ORDER BY blockedAtMillis DESC")
    fun observeAll(): Flow<List<BlockedCallerEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM blocked_callers WHERE callerId = :callerId)")
    suspend fun isBlocked(callerId: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(caller: BlockedCallerEntity)

    @Query("DELETE FROM blocked_callers WHERE callerId = :callerId")
    suspend fun deleteById(callerId: String)
}

@Database(
    entities = [CallLogEntity::class, DoorbellCacheEntity::class, BlockedCallerEntity::class],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun callLogDao(): CallLogDao
    abstract fun doorbellCacheDao(): DoorbellCacheDao
    abstract fun blockedCallerDao(): BlockedCallerDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "timbreqr_local.db"
                ).fallbackToDestructiveMigration(dropAllTables = true).build().also {
                    INSTANCE = it
                }
            }
        }
    }
}
