package com.leafdoc.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.memory.MemoryCache
import com.leafdoc.app.data.repository.LeafSessionRepository
import com.leafdoc.app.di.ApplicationScope
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

@HiltAndroidApp
class LeafDocApplication : Application(), ImageLoaderFactory {

    @Inject
    lateinit var sessionRepository: LeafSessionRepository

    @Inject
    @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    override fun onCreate() {
        super.onCreate()
        initializeLogging()

        // An analysis interrupted by process death would otherwise show "Analyzing…" forever.
        applicationScope.launch {
            runCatching { sessionRepository.resetInterruptedDiagnoses() }
                .onFailure { Timber.w(it, "Failed to reset interrupted diagnoses") }
        }
    }

    /**
     * App-wide Coil loader: crossfade by default and a bounded memory cache. All images are
     * local files, so no network/disk-cache configuration is needed.
     */
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .crossfade(true)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.20)
                    .build()
            }
            .build()

    private fun initializeLogging() {
        if (BuildConfig.DEBUG) {
            // Debug builds: full logging with class/method info
            Timber.plant(Timber.DebugTree())
        } else {
            // Release builds: log only errors and warnings
            Timber.plant(ReleaseTree())
        }
    }

    /**
     * A custom Timber tree for release builds that only logs errors and warnings.
     */
    private class ReleaseTree : Timber.Tree() {
        override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
            if (priority == android.util.Log.WARN || priority == android.util.Log.ERROR) {
                android.util.Log.println(priority, tag ?: "LeafDoc", message)
            }
        }
    }
}
