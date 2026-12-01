package com.leafdoc.app.di

import android.content.Context
import com.google.gson.Gson
import com.leafdoc.app.data.local.LeafDocDatabase
import com.leafdoc.app.data.local.LeafSegmentDao
import com.leafdoc.app.data.local.LeafSessionDao
import com.leafdoc.app.data.preferences.UserPreferencesManager
import com.leafdoc.app.data.repository.DiagnosisRepository
import com.leafdoc.app.data.repository.LeafSessionRepository
import com.leafdoc.app.data.repository.ImageRepository
import com.leafdoc.app.util.LocationManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideUserPreferencesManager(@ApplicationContext context: Context): UserPreferencesManager {
        return UserPreferencesManager(context)
    }

    @Provides
    @Singleton
    fun provideLeafSessionRepository(
        database: LeafDocDatabase,
        sessionDao: LeafSessionDao,
        segmentDao: LeafSegmentDao
    ): LeafSessionRepository {
        return LeafSessionRepository(database, sessionDao, segmentDao)
    }

    @Provides
    @Singleton
    fun provideImageRepository(@ApplicationContext context: Context): ImageRepository {
        return ImageRepository(context)
    }

    @Provides
    @Singleton
    fun provideDiagnosisRepository(
        @ApplicationContext context: Context,
        @ApplicationScope applicationScope: CoroutineScope,
        aiProviderFactory: com.leafdoc.app.data.remote.ai.AiProviderFactory,
        preferencesManager: UserPreferencesManager,
        sessionDao: LeafSessionDao,
        gson: Gson
    ): DiagnosisRepository {
        return DiagnosisRepository(
            context, applicationScope, aiProviderFactory, preferencesManager, sessionDao, gson
        )
    }

    @Provides
    @Singleton
    fun provideLocationManager(@ApplicationContext context: Context): LocationManager {
        return LocationManager(context)
    }
}
