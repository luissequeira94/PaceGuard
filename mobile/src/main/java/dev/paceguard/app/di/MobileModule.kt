package dev.paceguard.app.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.paceguard.app.data.local.FootwearDao
import dev.paceguard.app.data.local.PaceGuardDatabase
import dev.paceguard.app.data.local.PendingSidecarLogDao
import dev.paceguard.app.data.local.RunSessionDao
import dev.paceguard.app.data.local.WorkoutDao
import dev.paceguard.app.intervals.HttpIntervalsIcuApiClient
import dev.paceguard.app.intervals.IntervalsIcuApiClient
import kotlinx.serialization.json.Json
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object MobileModule {

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = true
        isLenient = true
    }

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): PaceGuardDatabase =
        Room.databaseBuilder(
            context,
            PaceGuardDatabase::class.java,
            "paceguard_mobile.db"
        )
            .addMigrations(
                PaceGuardDatabase.MIGRATION_1_2,
                PaceGuardDatabase.MIGRATION_2_3,
                PaceGuardDatabase.MIGRATION_3_4
            )
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()

    @Provides
    fun provideWorkoutDao(db: PaceGuardDatabase): WorkoutDao = db.workoutDao()

    @Provides
    fun provideFootwearDao(db: PaceGuardDatabase): FootwearDao = db.footwearDao()

    @Provides
    fun provideRunSessionDao(db: PaceGuardDatabase): RunSessionDao = db.runSessionDao()

    @Provides
    fun providePendingSidecarLogDao(db: PaceGuardDatabase): PendingSidecarLogDao = db.pendingSidecarLogDao()

    @Provides
    @Singleton
    fun provideIntervalsIcuApiClient(json: Json): IntervalsIcuApiClient =
        HttpIntervalsIcuApiClient(json)
}
