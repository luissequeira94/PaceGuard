package dev.paceguard.app.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "workouts")
data class WorkoutEntity(
    @PrimaryKey val id: String,
    val name: String,
    val planJson: String,
    val updatedAtEpochMs: Long,
    val isStarterTemplate: Boolean = false,
    val scheduledDateIso: String? = null,
    val externalSource: String? = null,
    val externalId: String? = null
)

@Entity(tableName = "footwear")
data class FootwearEntity(
    @PrimaryKey val id: String,
    val modelName: String,
    val stackHeightMm: Int,
    val heelDropMm: Int,
    val torsionalFeel: String,
    val initialKm: Double,
    val loggedKm: Double,
    val maxKm: Double = 600.0,
    val isRetired: Boolean,
    val createdAtEpochMs: Long
)

@Entity(tableName = "run_sessions")
data class RunSessionEntity(
    @PrimaryKey val id: String,
    val healthConnectId: String? = null,
    val sidecarSessionId: String? = null,
    val sourceAppLabel: String,
    val runMode: String,
    val workoutName: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val distanceMeters: Double,
    val avgPaceSecPerKm: Int? = null,
    val avgHrBpm: Int? = null,
    val maxHrBpm: Int? = null,
    val avgCadenceSpm: Int? = null,
    val efficiencyFactor: Double? = null,
    val cardiacDriftPct: Double? = null,
    val estimatedStrideMeters: Double? = null,
    val zoneSlicesJson: String = "[]",
    val hrSeriesJson: String = "[]",
    val speedSeriesJson: String = "[]",
    val splitsJson: String = "[]",
    val alertsJson: String = "[]",
    val painTagsCsv: String = "",
    val rpe: Int? = null,
    val footwearId: String? = null,
    val notes: String = "",
    val isSyncedToHealthConnect: Boolean = false,
    val activeDurationSec: Long = 0L,
    val sourcePackage: String = "",
    val linkedHcIdsCsv: String = ""
)

@Entity(tableName = "pending_sidecar_logs")
data class PendingSidecarLogEntity(
    @PrimaryKey val sessionId: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val logJson: String,
    val mergedRunId: String? = null
)

@Dao
interface WorkoutDao {
    @Query("SELECT * FROM workouts ORDER BY updatedAtEpochMs DESC")
    fun observeAll(): Flow<List<WorkoutEntity>>

    @Query("SELECT * FROM workouts ORDER BY updatedAtEpochMs DESC")
    suspend fun getAll(): List<WorkoutEntity>

    @Query("SELECT * FROM workouts WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): WorkoutEntity?

    @Query("SELECT COUNT(*) FROM workouts")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: WorkoutEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<WorkoutEntity>)

    @Query("SELECT * FROM workouts WHERE externalSource = :source")
    suspend fun getByExternalSource(source: String): List<WorkoutEntity>

    @Query("DELETE FROM workouts WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface FootwearDao {
    @Query("SELECT * FROM footwear ORDER BY isRetired ASC, createdAtEpochMs DESC")
    fun observeAll(): Flow<List<FootwearEntity>>

    @Query("SELECT * FROM footwear")
    suspend fun getAll(): List<FootwearEntity>

    @Query("SELECT * FROM footwear WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): FootwearEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: FootwearEntity)

    @Query("DELETE FROM footwear WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface RunSessionDao {
    @Query("SELECT * FROM run_sessions ORDER BY startEpochMs DESC")
    fun observeAll(): Flow<List<RunSessionEntity>>

    @Query("SELECT * FROM run_sessions ORDER BY startEpochMs DESC")
    suspend fun getAll(): List<RunSessionEntity>

    @Query("SELECT * FROM run_sessions WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<RunSessionEntity?>

    @Query("SELECT * FROM run_sessions WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): RunSessionEntity?

    @Query("SELECT * FROM run_sessions WHERE healthConnectId = :hcId LIMIT 1")
    suspend fun getByHealthConnectId(hcId: String): RunSessionEntity?

    @Query("SELECT COALESCE(SUM(distanceMeters), 0.0) FROM run_sessions WHERE footwearId = :footwearId")
    suspend fun sumDistanceForFootwear(footwearId: String): Double

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: RunSessionEntity)

    @Query("DELETE FROM run_sessions WHERE healthConnectId = :hcId")
    suspend fun deleteByHealthConnectId(hcId: String)

    @Query("DELETE FROM run_sessions WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface PendingSidecarLogDao {
    @Query("SELECT * FROM pending_sidecar_logs WHERE mergedRunId IS NULL ORDER BY startEpochMs DESC")
    suspend fun getUnmerged(): List<PendingSidecarLogEntity>

    @Query("SELECT * FROM pending_sidecar_logs WHERE sessionId = :sessionId LIMIT 1")
    suspend fun getById(sessionId: String): PendingSidecarLogEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PendingSidecarLogEntity)

    @Query("UPDATE pending_sidecar_logs SET mergedRunId = :runId WHERE sessionId = :sessionId")
    suspend fun markMerged(sessionId: String, runId: String)
}

@Database(
    entities = [
        WorkoutEntity::class,
        FootwearEntity::class,
        RunSessionEntity::class,
        PendingSidecarLogEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class PaceGuardDatabase : RoomDatabase() {
    abstract fun workoutDao(): WorkoutDao
    abstract fun footwearDao(): FootwearDao
    abstract fun runSessionDao(): RunSessionDao
    abstract fun pendingSidecarLogDao(): PendingSidecarLogDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE run_sessions ADD COLUMN activeDurationSec INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE run_sessions ADD COLUMN sourcePackage TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE run_sessions ADD COLUMN linkedHcIdsCsv TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE workouts ADD COLUMN scheduledDateIso TEXT")
                db.execSQL("ALTER TABLE workouts ADD COLUMN externalSource TEXT")
                db.execSQL("ALTER TABLE workouts ADD COLUMN externalId TEXT")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE footwear ADD COLUMN maxKm REAL NOT NULL DEFAULT 600.0")
            }
        }
    }
}
