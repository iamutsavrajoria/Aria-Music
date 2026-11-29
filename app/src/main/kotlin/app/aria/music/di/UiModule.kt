// SPDX-License-Identifier: GPL-3.0-only
package app.aria.music.di

import android.content.Context
import app.aria.music.player.ServiceLauncher
import app.aria.playback.AriaPlaybackService
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object UiModule {
    @Provides @Singleton @ApplicationScope
    fun applicationScope(): CoroutineScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + scopeExceptionHandler { android.util.Log.e(LOG_TAG, it) })

    @Provides @Singleton
    fun serviceLauncher(@ApplicationContext c: Context): ServiceLauncher = ServiceLauncher { AriaPlaybackService.start(c) }

    @Provides @Singleton
    fun imageLoader(@ApplicationContext c: Context): coil3.ImageLoader = app.aria.music.image.AriaImageLoader.shared(c)
}

private const val LOG_TAG = "AriaScope"

/** Logs only the exception class name: a message or cause could carry a URL, a query or a token. The scope's SupervisorJob keeps the other children running. */
internal fun scopeExceptionHandler(log: (String) -> Unit): CoroutineExceptionHandler =
    CoroutineExceptionHandler { _, e -> log("Uncaught in application scope: ${e.javaClass.name}") }
