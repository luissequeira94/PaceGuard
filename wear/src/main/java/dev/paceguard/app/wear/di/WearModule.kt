package dev.paceguard.app.wear.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.paceguard.app.wear.data.PendingUploadDao
import dev.paceguard.app.wear.data.SyncedWorkoutDao
import dev.paceguard.app.wear.data.WearConfigDao
import dev.paceguard.app.wear.data.WearDatabase
import kotlinx.serialization.json.Json
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object WearModule {

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    @Provides
    @Singleton
    fun provideWearDatabase(@ApplicationContext context: Context): WearDatabase =
        Room.databaseBuilder(
            context,
            WearDatabase::class.java,
            "paceguard_wear.db"
        ).fallbackToDestructiveMigration(dropAllTables = true).build()

    @Provides
    fun provideSyncedWorkoutDao(db: WearDatabase): SyncedWorkoutDao = db.syncedWorkoutDao()

    @Provides
    fun provideWearConfigDao(db: WearDatabase): WearConfigDao = db.wearConfigDao()

    @Provides
    fun providePendingUploadDao(db: WearDatabase): PendingUploadDao = db.pendingUploadDao()
}
