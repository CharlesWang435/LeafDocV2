package com.leafdoc.app.di

import com.google.gson.Gson
import com.leafdoc.app.BuildConfig
import com.leafdoc.app.data.remote.ai.AiProvider
import com.leafdoc.app.data.remote.ai.GeminiAiProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import javax.inject.Singleton

/**
 * The evaluation build uses one provider and one model for every diagnosis.
 */
@Module
@InstallIn(SingletonComponent::class)
object AiModule {

    @Provides
    @Singleton
    fun provideAiProvider(gson: Gson, okHttpClient: OkHttpClient): AiProvider =
        GeminiAiProvider(
            gson = gson,
            okHttpClient = okHttpClient,
            apiKey = BuildConfig.GEMINI_API_KEY
        )
}
