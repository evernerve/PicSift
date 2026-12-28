package com.evernerve.picsift

import android.app.Application
import android.content.Context
import androidx.room.Room
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.video.VideoFrameDecoder
import com.evernerve.picsift.core.prefs.AppPrefs
import com.evernerve.picsift.core.session.SessionSettings
import com.evernerve.picsift.data.FrameExtractor
import com.evernerve.picsift.data.TrashManager
import com.evernerve.picsift.data.db.PicSiftDatabase
import com.evernerve.picsift.data.repository.DailyRepository
import com.evernerve.picsift.data.repository.DecisionRepository
import com.evernerve.picsift.data.repository.InsightsRepository
import com.evernerve.picsift.data.repository.MediaRepository
import com.evernerve.picsift.work.ShrinkJobs
import com.evernerve.picsift.work.TrimExportWorker
import kotlinx.coroutines.flow.Flow

/**
 * Hand-rolled dependency container, deliberately instead of Hilt.
 *
 * The plan originally called for Hilt because the reference project uses it. On reflection
 * that is the wrong call for an app this size: there are three injectable objects, one
 * process, and no build variants that need different graphs. Hilt would add an annotation
 * processor, a Gradle plugin, generated components, and a second class of build failure --
 * in exchange for wiring that fits in fifteen lines. If this ever grows a second module or
 * needs swappable test graphs, adding Hilt then is a contained change.
 *
 * Everything is lazy so nothing touches the disk on the launch path.
 */
class AppContainer(private val context: Context) {

    private val database: PicSiftDatabase by lazy {
        Room.databaseBuilder(context, PicSiftDatabase::class.java, PicSiftDatabase.NAME)
            // No destructive fallback anywhere in this builder, deliberately. If a migration is ever
            // missing, crashing loudly in development is far better than wiping the user's entire
            // decision history in the field to make the schema fit.
            .addMigrations(PicSiftDatabase.MIGRATION_1_2, PicSiftDatabase.MIGRATION_2_3)
            .build()
    }

    val media: MediaRepository by lazy { MediaRepository(context.contentResolver) }

    val decisions: DecisionRepository by lazy { DecisionRepository(database.decisionDao()) }

    val insights: InsightsRepository by lazy {
        InsightsRepository(context, database.traitsDao(), media, decisions)
    }

    val shrinkJobs: Flow<ShrinkJobs> by lazy { TrimExportWorker.shrinkJobs(context) }

    val trash: TrashManager by lazy { TrashManager(context.contentResolver) }

    val frames: FrameExtractor by lazy { FrameExtractor(context.contentResolver) }

    /** Shared so the month grid and the sweep screen can never disagree about what is in scope. */
    val session: SessionSettings = SessionSettings()

    val prefs: AppPrefs by lazy { AppPrefs(context) }

    val daily: DailyRepository by lazy { DailyRepository(prefs, media, decisions) }
}

class PicSiftApp : Application(), SingletonImageLoader.Factory {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    /**
     * A single shared ImageLoader for the whole app.
     *
     * VideoFrameDecoder is what lets a video render a still thumbnail without spinning up a
     * player -- essential for the month grid and the filmstrip, where a dozen videos may be
     * on screen at once and instantiating a player for each would be ruinous.
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(VideoFrameDecoder.Factory()) }
            .build()
}
