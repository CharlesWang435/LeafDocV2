package com.leafdoc.app.di

import com.google.gson.Gson
import com.leafdoc.app.BuildConfig
import com.leafdoc.app.data.remote.ai.AiProvider
import com.leafdoc.app.data.remote.ai.OpenAiProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import javax.inject.Singleton

/**
 * The evaluation build uses one provider and one model for every diagnosis. Since 2026-12-03 that
 * is OpenAI ([OpenAiProvider.MODEL_ID]); GeminiAiProvider is kept for reference but not used.
 */
@Module
@InstallIn(SingletonComponent::class)
object AiModule {

    @Provides
    @Singleton
    fun provideAiProvider(gson: Gson, okHttpClient: OkHttpClient): AiProvider =
        OpenAiProvider(
            gson = gson,
            okHttpClient = okHttpClient,
            apiKey = BuildConfig.CHATGPT_API_KEY
        )
}
