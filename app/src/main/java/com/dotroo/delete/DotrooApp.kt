package com.dotroo.delete

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.video.VideoFrameDecoder
import com.dotroo.delete.data.AppDatabase
import com.dotroo.delete.data.DeletionRepository
import com.dotroo.delete.data.LibraryStore
import com.dotroo.delete.data.MediaRepository
import com.dotroo.delete.data.SettingsRepository
import com.dotroo.delete.domain.SimilarityAnalyzer
import com.dotroo.delete.work.Notifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Hand-wired dependencies; small enough that a DI framework would only add build time. */
class AppContainer(context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val db: AppDatabase = AppDatabase.create(context)
    val media = MediaRepository(context)
    val deletion = DeletionRepository(context)
    val settings = SettingsRepository(context)
    val similarity = SimilarityAnalyzer(context, db.hashes())
    val library = LibraryStore(media, db, similarity, appScope)
}

class DotrooApp : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Notifier.createChannels(this)
        Notifier.scheduleDaily(this)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(VideoFrameDecoder.Factory()) }
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.15).build() }
            .build()
}
