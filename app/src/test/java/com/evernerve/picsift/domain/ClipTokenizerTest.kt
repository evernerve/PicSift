package com.evernerve.picsift.domain

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** The expected numbers come from the tokenizer that was published with the model. */
class ClipTokenizerTest {

    private val tokenizer = ClipTokenizer(File("src/main/assets/models/tinyclip_merges.txt").readLines())

    private fun check(text: String, vararg expected: Int) =
        assertArrayEquals(text, expected, tokenizer.encode(text, limit = 77))

    @Test
    fun `a plain phrase`() =
        check("a photo of a sunset by the sea", 49406, 320, 1125, 539, 320, 3424, 638, 518, 2102, 49407)

    @Test
    fun `capitals, digits and punctuation`() =
        check("Grandma's 80th birthday!", 49406, 10525, 568, 279, 271, 640, 1166, 256, 49407)

    @Test
    fun `accents and extra spaces`() =
        check("café   in Zürich", 49406, 15304, 530, 89, 6522, 4021, 49407)

    @Test
    fun `other scripts and emoji`() =
        check("日本 🎂", 49406, 39121, 19277, 361, 10392, 49407)

    @Test
    fun `a long text is cut off but still ends properly`() {
        val ids = tokenizer.encode("very ".repeat(200), limit = 77)
        assertEquals(77, ids.size)
        assertEquals(49407, ids.last())
    }
}
