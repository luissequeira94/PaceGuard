package dev.paceguard.app.wear.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import dev.paceguard.shared.model.RunMode
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "synced_workouts")
data class SyncedWorkoutEntity(
    @PrimaryKey val id: String,
    val name: String,
    val planJson: String,
    val updatedAtEpochMs: Long
)

@Entity(tableName = "wear_config")
data class WearConfigEntity(
    @PrimaryKey val id: Int = 1,
    val profileJson: String,
    val zonesJson: String,
    val alertRulesJson: String,
    val lastSyncedEpochMs: Long,
    val selectedRunMode: String = RunMode.SIDECAR.name
)

@Entity(tableName = "pending_uploads")
data class PendingUploadEntity(
    @PrimaryKey val sessionId: String,
    val runMode: String,
    val envelopeJson: String,
    val createdAtEpochMs: Long,
    val isUploaded: Boolean = false
)

@Dao
interface SyncedWorkoutDao {
    @Query("SELECT * FROM synced_workouts ORDER BY updatedAtEpochMs DESC")
    fun observeAll(): Flow<List<SyncedWorkoutEntity>>

    @Query("SELECT * FROM synced_workouts WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): SyncedWorkoutEntity?

    @Query("DELETE FROM synced_workouts")
    suspend fun clearAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<SyncedWorkoutEntity>)

    @Transaction
    suspend fun replaceAll(items: List<SyncedWorkoutEntity>) {
        clearAll()
        insertAll(items)
    }
}

@Dao
interface WearConfigDao {
    @Query("SELECT * FROM wear_config WHERE id = 1 LIMIT 1")
    fun observe(): Flow<WearConfigEntity?>

    @Query("SELECT * FROM wear_config WHERE id = 1 LIMIT 1")
    suspend fun get(): WearConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: WearConfigEntity)
}

@Dao
interface PendingUploadDao {
    @Query("SELECT * FROM pending_uploads WHERE isUploaded = 0 ORDER BY createdAtEpochMs ASC")
    suspend fun getPending(): List<PendingUploadEntity>

    @Query("SELECT COUNT(*) FROM pending_uploads WHERE isUploaded = 0")
    fun observePendingCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PendingUploadEntity)

    @Query("UPDATE pending_uploads SET isUploaded = 1 WHERE sessionId = :sessionId")
    suspend fun markUploaded(sessionId: String)
}

@Database(
    entities = [
        SyncedWorkoutEntity::class,
        WearConfigEntity::class,
        PendingUploadEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class WearDatabase : RoomDatabase() {
    abstract fun syncedWorkoutDao(): SyncedWorkoutDao
    abstract fun wearConfigDao(): WearConfigDao
    abstract fun pendingUploadDao(): PendingUploadDao
}
