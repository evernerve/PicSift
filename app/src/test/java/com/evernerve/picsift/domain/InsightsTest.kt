package com.evernerve.picsift.domain

import com.evernerve.picsift.domain.model.Decision
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private const val NOW = 1_800_000_000_000L
private const val START = 1_700_000_000_000L

/** Taken [second] seconds after the first one. */
private fun photo(
    id: Long,
    second: Int = id.toInt(),
    name: String = "IMG_$id.jpg",
    folder: String = "DCIM/Camera/",
    favorite: Boolean = false,
    type: MediaType = MediaType.IMAGE,
    bytes: Long = 1_000,
) = MediaItem(
    id = id,
    type = type,
    sizeBytes = bytes,
    dateTakenMs = START + second * 1000L,
    dateModifiedSec = null,
    durationMs = null,
    displayName = name,
    folder = folder,
    isFavorite = favorite,
)

/** A direction [degrees] away from the first axis. Likeness is the cosine of the angle between two. */
private fun direction(degrees: Double): ByteArray {
    val angle = Math.toRadians(degrees)
    return Meaning.pack(floatArrayOf(cos(angle).toFloat(), sin(angle).toFloat(), 0f, 0f))
}

private fun traits(
    degrees: Double = 0.0,
    sharpness: Float = 0.9f,
    highlights: Int = 200,
    closedEyes: Int = 0,
    receipt: Float = 0f,
    meme: Float = 0f,
) = Traits(direction(degrees), sharpness, highlights, closedEyes, receipt, meme)

class MeaningTest {
    @Test
    fun `packing keeps the angle`() {
        assertEquals(1f, Meaning.likeness(direction(20.0), direction(20.0)), 0.001f)
        assertEquals(0.866f, Meaning.likeness(direction(0.0), direction(30.0)), 0.01f)
        assertEquals(0f, Meaning.likeness(direction(0.0), direction(90.0)), 0.01f)
    }

    @Test
    fun `nothing is like an empty picture`() {
        assertEquals(0f, Meaning.likeness(ByteArray(4), direction(0.0)), 0f)
    }
}

class SharpnessTest {
    private val side = 160

    /** Random blocks: hard edges everywhere. */
    private fun blocks(): IntArray {
        val random = Random(3)
        val cells = IntArray(40 * 40) { random.nextInt(256) }
        return IntArray(side * side) { cells[it / side / 4 * 40 + it % side / 4] }
    }

    private fun blur(grey: IntArray, times: Int): IntArray {
        var from = grey
        repeat(times) {
            val source = from
            from = IntArray(source.size) { at ->
                val x = at % side
                val y = at / side
                var sum = 0
                var count = 0
                for (dy in -1..1) for (dx in -1..1) {
                    if (x + dx in 0 until side && y + dy in 0 until side) {
                        sum += source[(y + dy) * side + x + dx]
                        count++
                    }
                }
                sum / count
            }
        }
        return from
    }

    @Test
    fun `blur lowers it step by step`() {
        val values = listOf(0, 1, 3, 6).map { Sharpness.of(blur(blocks(), it), side, side) }
        assertEquals(values.sortedDescending(), values)
        assertTrue("sharp: $values", values.first() > Sharpness.BLURRY)
        assertTrue("blurred: $values", values.last() < Sharpness.BLURRY)
    }

    @Test
    fun `grain does not hide blur`() {
        val random = Random(9)
        val grainy = blur(blocks(), 6).map { (it + random.nextInt(-1, 2)).coerceIn(0, 255) }.toIntArray()
        assertTrue(Sharpness.of(grainy, side, side) < Sharpness.BLURRY)
    }

    @Test
    fun `one sharp corner is enough`() {
        val soft = blur(blocks(), 6)
        val crisp = blocks()
        val mixed = IntArray(side * side) { if (it % side < side / 2 && it / side < side / 2) crisp[it] else soft[it] }
        assertTrue(Sharpness.of(mixed, side, side) > Sharpness.BLURRY)
    }

    @Test
    fun `a clear sky is not blurry`() {
        assertEquals(1f, Sharpness.of(IntArray(side * side) { 120 + it / side / 8 }, side, side), 0f)
    }

    @Test
    fun `highlights ignore a few bright pixels`() {
        assertEquals(10, Sharpness.highlights(IntArray(1000) { if (it < 5) 255 else 10 }))
        assertEquals(255, Sharpness.highlights(IntArray(1000) { if (it < 20) 255 else 10 }))
    }
}

class SimilarShotsTest {
    private fun find(items: List<MediaItem>, traits: Map<Long, Traits>) =
        SimilarShots.find(items, traits, NOW).map { group -> group.map { it.id } }

    @Test
    fun `groups what looks alike and was taken together`() {
        val items = listOf(photo(1), photo(2), photo(3), photo(4), photo(5, second = 900))
        val traits = mapOf(
            1L to traits(0.0), 2L to traits(8.0), 3L to traits(60.0), 4L to traits(4.0), 5L to traits(0.0),
        )
        // 3 shows something else and 5 was taken a quarter of an hour later.
        assertEquals(listOf(listOf(1L, 2L, 4L)), find(items, traits))
    }

    @Test
    fun `a slow drift does not chain everything together`() {
        val items = (1L..6L).map { photo(it) }
        val traits = items.associate { it.id to traits((it.id - 1) * 20.0) }
        // Each is close to the one before it, but the third is already far from the first.
        assertEquals(listOf(listOf(1L, 2L), listOf(3L, 4L), listOf(5L, 6L)), find(items, traits))
    }

    @Test
    fun `screenshots, receipts and videos never form a group`() {
        val items = listOf(
            photo(1, folder = "Pictures/Screenshots/"), photo(2, folder = "Pictures/Screenshots/"),
            photo(3), photo(4),
            photo(5, type = MediaType.VIDEO), photo(6, type = MediaType.VIDEO),
        )
        val traits = items.associate { it.id to traits(receipt = if (it.id in 3..4) 0.9f else 0f) }
        assertEquals(emptyList<List<Long>>(), find(items, traits))
    }

    @Test
    fun `the sharpest is best unless eyes are closed`() {
        val items = listOf(photo(1), photo(2), photo(3))
        val sharpest = SimilarShots.rank(
            items,
            mapOf(1L to traits(sharpness = 0.6f), 2L to traits(sharpness = 0.9f), 3L to traits(sharpness = 0.7f)),
        )
        assertEquals(2L, sharpest.best.id)
        assertEquals("Sharpest of the group", sharpest.reason)

        val awake = SimilarShots.rank(
            items,
            mapOf(
                1L to traits(sharpness = 0.6f),
                2L to traits(sharpness = 0.9f, closedEyes = 1),
                3L to traits(sharpness = 0.5f),
            ),
        )
        assertEquals(1L, awake.best.id)
        assertEquals("Eyes open", awake.reason)
    }

    @Test
    fun `favourites always stay`() {
        val items = listOf(photo(1), photo(2, favorite = true), photo(3, favorite = true), photo(4))
        val group = SimilarShots.rank(items, items.associate { it.id to traits(sharpness = 1f - it.id / 10f) })
        assertEquals(setOf(2L, 3L), group.keep.map { it.id }.toSet())
        assertEquals(setOf(1L, 4L), group.bin.map { it.id }.toSet())
    }
}

class GroupInSweepTest {
    private val items = (1L..5L).map { photo(it) }
    private val group = ShotGroup(listOf(items[2], items[1], items[3]), "Sharpest of the group")

    private fun state(vararg decided: Pair<Long, Decision>, focused: Long? = null) =
        SweepState(items, decided.toMap(), focused, groups = listOf(group))

    @Test
    fun `a group is one card, shown as its best photo`() {
        val start = state()
        assertEquals(1L, start.card?.id)
        assertNull(start.group)
        assertEquals(listOf(3L, 5L), start.upcoming(3).map { it.id })

        val atGroup = state(1L to Decision.KEEP)
        assertEquals(3L, atGroup.card?.id)
        assertEquals(group, atGroup.group)
        assertEquals(listOf(5L), atGroup.upcoming(3).map { it.id })
    }

    @Test
    fun `what is left of a group is still a group until one is left`() {
        val two = state(1L to Decision.KEEP, 3L to Decision.DELETE)
        assertEquals(listOf(2L, 4L), two.group?.photos?.map { it.id })
        val one = state(1L to Decision.KEEP, 3L to Decision.DELETE, 2L to Decision.KEEP)
        assertNull(one.group)
        assertEquals(4L, one.card?.id)
    }

    @Test
    fun `going back to a decided photo shows just that photo`() {
        val state = state(2L to Decision.DELETE, 3L to Decision.KEEP, 4L to Decision.DELETE, focused = 4L)
        assertNull(state.group)
        assertEquals(4L, state.card?.id)
    }

    @Test
    fun `taking a group back counts from its first photo, whichever is in focus`() {
        assertEquals(2, state(1L to Decision.KEEP).currentPosition)
        assertEquals(2, state(1L to Decision.KEEP, focused = 4L).currentPosition)
    }

    @Test
    fun `a group put off for later comes back as a group`() {
        val state = state(
            1L to Decision.KEEP, 5L to Decision.KEEP,
            2L to Decision.SKIP, 3L to Decision.SKIP, 4L to Decision.SKIP,
        )
        assertEquals(SweepPhase.SKIPS, state.phase)
        assertEquals(group, state.group)
    }

    @Test
    fun `one put off by itself is not judged with the others`() {
        val rest = state(1L to Decision.KEEP, 4L to Decision.SKIP)
        assertEquals(listOf(3L, 2L), rest.group?.photos?.map { it.id })
        val back = state(1L to Decision.KEEP, 5L to Decision.KEEP, 2L to Decision.DELETE, 3L to Decision.KEEP, 4L to Decision.SKIP)
        assertNull(back.group)
        assertEquals(4L, back.card?.id)
    }
}

class SimilarGroupsTest {
    private val first = ShotGroup(listOf(photo(1), photo(2), photo(3)), "")
    private val second = ShotGroup(listOf(photo(4), photo(5)), "")
    private val everything = (1L..9L).toSet()

    @Test
    fun `a decided group keeps its place, new ones go to the end`() {
        // What has been decided is no longer found.
        val third = ShotGroup(listOf(photo(6), photo(7)), "")
        assertEquals(
            listOf(first, second, third),
            SimilarGroups.refresh(listOf(first, second), listOf(third, second), everything),
        )
    }

    @Test
    fun `what is left of a group that was begun does not show up twice`() {
        val left = ShotGroup(listOf(photo(2), photo(3)), "")
        assertEquals(listOf(first), SimilarGroups.refresh(listOf(first), listOf(left), everything))
    }

    @Test
    fun `a group goes with its photos`() {
        assertEquals(
            listOf(listOf(1L, 3L)),
            SimilarGroups.refresh(listOf(first, second), emptyList(), setOf(1L, 3L, 4L)).map { g -> g.photos.map { it.id } },
        )
    }

    @Test
    fun `a group is done when nothing in it is open or put off`() {
        assertFalse(GroupChoice(first, mapOf(1L to Decision.KEEP, 2L to Decision.DELETE)).done)
        assertFalse(GroupChoice(first, mapOf(1L to Decision.KEEP, 2L to Decision.DELETE, 3L to Decision.SKIP)).done)
        val done = GroupChoice(first, mapOf(1L to Decision.KEEP, 2L to Decision.DELETE, 3L to Decision.KEEP))
        assertTrue(done.done)
        assertEquals(2, done.kept)
        assertEquals(listOf(2L), done.toDelete.map { it.id })
    }
}

class QuickPilesTest {
    private fun sort(
        items: List<MediaItem>,
        traits: Map<Long, Traits> = emptyMap(),
        hashes: Map<Long, String> = emptyMap(),
        decisions: Map<Long, Decision> = emptyMap(),
    ) = QuickPiles.sort(items, traits, hashes, decisions).mapValues { (_, pile) -> pile.map { it.id } }

    @Test
    fun `each item lands in one pile`() {
        val items = listOf(
            photo(1, folder = "DCIM/Screenshots/"),
            photo(2, folder = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/"),
            photo(3), photo(4), photo(5), photo(6), photo(7),
        )
        val traits = mapOf(
            1L to traits(meme = 0.9f, sharpness = 0.1f),
            2L to traits(),
            3L to traits(sharpness = 0.2f),
            4L to traits(highlights = 20),
            5L to traits(receipt = 0.95f),
            6L to traits(meme = 0.8f),
            7L to traits(),
        )
        assertEquals(
            mapOf(
                Pile.SCREENSHOTS to listOf(1L),
                Pile.CHATS to listOf(2L),
                Pile.BLURRY to listOf(3L, 4L),
                Pile.RECEIPTS to listOf(5L),
                Pile.MEMES to listOf(6L),
            ),
            sort(items, traits),
        )
    }

    @Test
    fun `favourites and kept photos are left alone, marked ones stay`() {
        val shots = listOf(
            photo(1, name = "Screenshot_1.png", favorite = true),
            photo(2, name = "Screenshot_2.png"),
            photo(3, name = "Screenshot_3.png"),
        )
        val piles = sort(shots, decisions = mapOf(2L to Decision.KEEP, 3L to Decision.DELETE))
        assertEquals(mapOf(Pile.SCREENSHOTS to listOf(3L)), piles)
    }

    @Test
    fun `one of every set of copies stays, whatever has been marked`() {
        val items = (1L..4L).map { photo(it) }
        val hashes = mapOf(1L to "a", 2L to "a", 3L to "a", 4L to "b")
        assertEquals(setOf(2L, 3L), QuickPiles.spareCopies(items, hashes, emptyMap()))
        assertEquals(setOf(1L, 3L), QuickPiles.spareCopies(items, hashes, mapOf(1L to Decision.DELETE)))
        assertEquals(
            setOf(1L, 2L),
            QuickPiles.spareCopies(items, hashes, mapOf(3L to Decision.KEEP)),
        )
    }

    @Test
    fun `marking the spare copies does not change which one stays`() {
        val items = (1L..3L).map { photo(it) }
        val hashes = items.associate { it.id to "same" }
        val marked = QuickPiles.spareCopies(items, hashes, emptyMap()).associateWith { Decision.DELETE }
        assertEquals(marked.keys, QuickPiles.spareCopies(items, hashes, marked))
    }
}

class TasteTest {
    private val random = Random(5)

    /** Two kinds of photo, each with some variety. */
    private fun example(kind: Int): Traits {
        val raw = FloatArray(32) { random.nextFloat() - 0.5f }
        raw[kind] += 2f
        return Traits(Meaning.pack(raw), 0.9f, 200, 0, 0f, 0f)
    }

    @Test
    fun `learns which kind usually goes`() {
        val traits = (0L until 400L).associateWith { example((it % 2).toInt()) }
        val decisions = traits.keys.map { it to if (it % 2 == 0L) Decision.DELETE else Decision.KEEP }
        val taste = Taste.learn(decisions, traits)
        assertNotNull(taste)
        assertTrue(taste!!.chanceOfDelete(example(0)) > Taste.USUALLY)
        assertTrue(taste.chanceOfDelete(example(1)) < 0.3f)
    }

    @Test
    fun `says nothing when there is no pattern`() {
        val traits = (0L until 600L).associateWith { example(random.nextInt(2)) }
        val decisions = traits.keys.map { it to if (random.nextBoolean()) Decision.DELETE else Decision.KEEP }
        assertNull(Taste.learn(decisions, traits))
    }

    @Test
    fun `says nothing after a few swipes`() {
        val traits = (0L until 60L).associateWith { example((it % 2).toInt()) }
        val decisions = traits.keys.map { it to if (it % 2 == 0L) Decision.DELETE else Decision.KEEP }
        assertNull(Taste.learn(decisions, traits))
    }
}

class PictureSearchTest {
    @Test
    fun `closest first, and nothing that does not fit`() {
        val items = listOf(photo(1), photo(2), photo(3), photo(4))
        val traits = mapOf(1L to traits(50.0), 2L to traits(10.0), 3L to traits(85.0))
        assertEquals(listOf(2L, 1L), PictureSearch.rank(direction(0.0), items, traits).map { it.id })
    }
}

class VideoShrinkTest {
    private fun video(width: Int, height: Int, seconds: Long, bytes: Long, turned: Boolean = false) = MediaItem(
        id = 1,
        type = MediaType.VIDEO,
        sizeBytes = bytes,
        dateTakenMs = null,
        dateModifiedSec = null,
        durationMs = seconds * 1000,
        displayName = "VID.mp4",
        width = width,
        height = height,
        orientationDegrees = if (turned) 90 else 0,
    )

    @Test
    fun `a large 4K video gets two choices`() {
        val options = VideoShrink.options(video(3840, 2160, seconds = 100, bytes = 600_000_000), hevc = true)
        assertEquals(listOf("Smaller", "Smallest"), options.map { it.label })
        assertEquals(listOf(1080, 720), options.map { it.shortSide })
        assertEquals(listOf<Int?>(1080, 720), options.map { it.targetHeight })
        // 6 Mbit/s of picture and 0.192 of sound, for 100 seconds.
        assertEquals(77_400_000L, options.first().estimatedBytes)
    }

    @Test
    fun `a portrait video stored on its side keeps its shape`() {
        val options = VideoShrink.options(video(3840, 2160, 100, 600_000_000, turned = true), hevc = true)
        assertEquals(listOf<Int?>(1920, 1280), options.map { it.targetHeight })
    }

    @Test
    fun `a full HD video can stay full HD`() {
        val first = VideoShrink.options(video(1920, 1080, 100, 250_000_000), hevc = true).first()
        assertEquals(1080, first.shortSide)
        assertNull(first.targetHeight)
    }

    @Test
    fun `nothing is offered for a video that is small already`() {
        assertTrue(VideoShrink.options(video(1280, 720, 100, 20_000_000), hevc = true).none { it.shortSide >= 720 })
        assertFalse(VideoShrink.options(video(1920, 1080, 100, 20_000_000), hevc = true).any { it.estimatedBytes > 14_000_000 })
        assertTrue(VideoShrink.options(video(0, 0, 100, 600_000_000), hevc = true).isEmpty())
    }
}
