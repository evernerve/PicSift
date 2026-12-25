package com.evernerve.picsift.domain

import com.evernerve.picsift.domain.model.MediaFilter
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FiltersTest {

    private fun item(id: Long, type: MediaType) = MediaItem(
        id = id,
        type = type,
        sizeBytes = 100L,
        dateTakenMs = 1_784_116_800_000L,
        dateModifiedSec = null,
        durationMs = null,
        displayName = "item_$id",
    )

    private val photo = item(1L, MediaType.IMAGE)
    private val video = item(2L, MediaType.VIDEO)

    @Test
    fun `ALL accepts everything`() {
        assertTrue(MediaFilter.ALL.accepts(photo))
        assertTrue(MediaFilter.ALL.accepts(video))
    }

    @Test
    fun `PHOTOS accepts only images`() {
        assertTrue(MediaFilter.PHOTOS.accepts(photo))
        assertFalse(MediaFilter.PHOTOS.accepts(video))
    }

    @Test
    fun `VIDEOS accepts only videos`() {
        assertTrue(MediaFilter.VIDEOS.accepts(video))
        assertFalse(MediaFilter.VIDEOS.accepts(photo))
    }

    @Test
    fun `every filter has a label and the set is exhaustive`() {
        // Guards the segmented control: it renders MediaFilter.entries directly, so a new value
        // added without a label would surface as a blank chip rather than a compile error.
        assertEquals(3, MediaFilter.entries.size)
        assertTrue(MediaFilter.entries.all { it.label.isNotBlank() })
    }

    @Test
    fun `filters partition a mixed list without losing anything`() {
        val items = listOf(photo, video, item(3L, MediaType.IMAGE))
        val photos = items.filter(MediaFilter.PHOTOS::accepts)
        val videos = items.filter(MediaFilter.VIDEOS::accepts)

        assertEquals(2, photos.size)
        assertEquals(1, videos.size)
        assertEquals(items.size, photos.size + videos.size)
    }
}
