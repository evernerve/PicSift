package com.evernerve.picsift

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.graphics.BitmapFactory
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.evernerve.picsift.data.db.PicSiftDatabase
import com.evernerve.picsift.data.vision.FaceModel
import com.evernerve.picsift.data.vision.PictureModel
import com.evernerve.picsift.data.vision.WordModel
import com.evernerve.picsift.domain.Meaning
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** What only a real Android can answer: the native models, and the database of an older version. */
@RunWith(AndroidJUnit4::class)
class OnDeviceTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext

    /** A portrait of an astronaut in front of a flag and a model of the Space Shuttle. */
    private val portrait = instrumentation.context.assets.open("astronaut.jpg").use(BitmapFactory::decodeStream)

    /** The expected values were worked out with the same models in Python. */
    @Test
    fun picturesAndWordsMeet() {
        val picture = PictureModel(context).use { Meaning.pack(it.meaningOf(portrait)) }
        WordModel(context).use { words ->
            fun likeness(phrase: String) = Meaning.likeness(picture, Meaning.pack(words.meaningOf(phrase)))
            assertEquals(0.315f, likeness("a photo of a person"), 0.02f)
            assertEquals(0.370f, likeness("a photo of a rocket"), 0.02f)
            assertEquals(0.226f, likeness("a photo of a receipt"), 0.02f)
        }
    }

    @Test
    fun openEyesAreSeenAsOpen() = FaceModel(context).use { faces ->
        val eyes = faces.eyes(portrait)
        assertEquals(1, eyes.size)
        assertEquals(0.318f, eyes.single(), 0.04f)
        assertEquals(0, faces.closedEyes(portrait))
    }

    /** Every decision ever made has to survive the update from version 1.2. */
    @Test
    fun decisionsSurviveTheUpdate() {
        val name = "update-test.db"
        context.deleteDatabase(name)
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name).apply { parentFile?.mkdirs() }, null).use {
            it.execSQL(
                "CREATE TABLE `decisions` (`mediaId` INTEGER NOT NULL, `yearMonth` TEXT NOT NULL, " +
                    "`decision` TEXT NOT NULL, `sizeBytes` INTEGER NOT NULL, `decidedAtMs` INTEGER NOT NULL, " +
                    "`committed` INTEGER NOT NULL, `editTag` TEXT, PRIMARY KEY(`mediaId`))"
            )
            it.execSQL("CREATE INDEX `index_decisions_yearMonth` ON `decisions` (`yearMonth`)")
            it.execSQL("INSERT INTO decisions VALUES (7, '2026-05', 'KEEP', 100, 1000, 0, NULL)")
            it.execSQL("INSERT INTO decisions VALUES (8, '2026-05', 'DELETE', 200, 2000, 1, 'TRIM')")
            it.version = 2
        }
        val database = Room.databaseBuilder(context, PicSiftDatabase::class.java, name)
            .addMigrations(PicSiftDatabase.MIGRATION_1_2, PicSiftDatabase.MIGRATION_2_3)
            .build()
        runBlocking {
            assertEquals(listOf(8L to "DELETE", 7L to "KEEP"), database.decisionDao().latest(10).map { it.mediaId to it.decision })
            assertEquals(0, database.traitsDao().all().size)
        }
        database.close()
        context.deleteDatabase(name)
    }
}
