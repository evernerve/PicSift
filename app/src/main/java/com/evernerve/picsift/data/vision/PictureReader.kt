package com.evernerve.picsift.data.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.util.Size
import com.evernerve.picsift.data.MediaScanner
import com.evernerve.picsift.data.db.TraitsEntity
import com.evernerve.picsift.domain.Meaning
import com.evernerve.picsift.domain.Sharpness
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.domain.model.MediaType
import java.io.Closeable
import java.io.IOException
import java.security.MessageDigest
import kotlin.math.exp
import kotlin.math.roundToInt

/** Looks at one item at a time and writes down everything the app wants to know about it. */
class PictureReader(private val context: Context) : Closeable {

    private val pictures = PictureModel(context)
    private val faces = FaceModel(context)

    /** The kinds of picture to tell apart, as meanings. Everyday photos are there to lose to. */
    private val kinds: List<Pair<Kind, ByteArray>> = WordModel(context).use { words ->
        Kind.entries.flatMap { kind -> kind.phrases.map { kind to Meaning.pack(words.meaningOf(it)) } }
    }

    fun read(item: MediaItem): TraitsEntity {
        val picture = small(item) ?: return row(item, null)
        val meaning = Meaning.pack(pictures.meaningOf(picture))

        val pixels = IntArray(picture.width * picture.height)
        picture.getPixels(pixels, 0, picture.width, 0, 0, picture.width, picture.height)
        for (i in pixels.indices) {
            val p = pixels[i]
            pixels[i] = ((p shr 16 and 0xFF) * 299 + (p shr 8 and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
        }

        // How much better each phrase fits than all the others.
        val fits = kinds.map { (kind, phrase) -> kind to exp(100f * (Meaning.likeness(meaning, phrase) - 0.4f)) }
        val total = fits.sumOf { it.second.toDouble() }
        fun share(kind: Kind) = (fits.sumOf { if (it.first == kind) it.second.toDouble() else 0.0 } / total).toFloat()

        return row(
            item,
            meaning,
            sharpness = Sharpness.of(pixels, picture.width, picture.height),
            highlights = Sharpness.highlights(pixels),
            closedEyes = if (item.type == MediaType.IMAGE) faces.closedEyes(picture) else 0,
            receipt = share(Kind.PAPER),
            meme = share(Kind.MEME),
        )
    }

    private fun row(
        item: MediaItem,
        meaning: ByteArray?,
        sharpness: Float = 0f,
        highlights: Int = 0,
        closedEyes: Int = 0,
        receipt: Float = 0f,
        meme: Float = 0f,
    ) = TraitsEntity(
        mediaId = item.id,
        sizeBytes = item.sizeBytes,
        modifiedSec = item.dateModifiedSec ?: 0L,
        meaning = meaning,
        sharpness = sharpness,
        highlights = highlights,
        closedEyes = closedEyes,
        receipt = receipt,
        meme = meme,
    )

    /** Null for a file the phone itself cannot show. */
    private fun small(item: MediaItem): Bitmap? = try {
        if (item.type == MediaType.VIDEO) {
            context.contentResolver.loadThumbnail(MediaScanner.uriFor(item), Size(SIDE, SIDE), null)
                .let { if (it.config == Bitmap.Config.ARGB_8888) it else it.copy(Bitmap.Config.ARGB_8888, false) }
        } else {
            smallPhoto(item)
        }
    } catch (_: IOException) {
        null
    }

    /**
     * Not the system's thumbnail: that one is made by leaving pixels out, which turns the grain of a
     * blurry photo into what looks like fine detail. Here neighbouring pixels are averaged.
     */
    private fun smallPhoto(item: MediaItem): Bitmap {
        val source = ImageDecoder.createSource(context.contentResolver, MediaScanner.uriFor(item))
        var picture = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val longest = maxOf(info.size.width, info.size.height)
            // A JPEG can be read at a fraction of its size, properly averaged. Other formats leave
            // pixels out here as well, so they are only cut down when they would fill the memory.
            val enough = if (info.mimeType == "image/jpeg") SIDE else LARGEST
            var sample = 1
            while (sample < 8 && longest / (sample * 2) >= enough) sample *= 2
            decoder.setTargetSampleSize(sample)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
        }
        while (maxOf(picture.width, picture.height) > SIDE) {
            val scale = maxOf(0.5f, SIDE.toFloat() / maxOf(picture.width, picture.height))
            picture = Bitmap.createScaledBitmap(
                picture,
                (picture.width * scale).roundToInt().coerceAtLeast(1),
                (picture.height * scale).roundToInt().coerceAtLeast(1),
                true,
            )
        }
        return picture
    }

    override fun close() {
        pictures.close()
        faces.close()
    }

    private enum class Kind(vararg val phrases: String) {
        PAPER(
            "a photo of a receipt", "a paper bill from a shop", "a printed ticket", "an invoice",
            "a scanned document with text",
        ),
        MEME(
            // Not "image macro": to the model, that is a flower from very close.
            "a meme", "a funny meme with text", "a comic with captions", "a picture with a funny caption",
            "a cartoon with speech bubbles",
        ),
        PHOTO(
            "a photo of a person", "a photo of friends", "a photo of food", "a landscape photo",
            "a photo of an animal", "a photo of a room", "a photo of a street", "a photo of a car", "a selfie",
            "a photo of an object", "a photo of a building", "a photo of sports", "a photo of a sign",
            "a photo of a laptop", "a photo of a flower", "a photo of a plant", "a close-up photo",
        ),
    }

    companion object {
        /** Large enough to judge sharpness on, small enough to go through thousands. */
        private const val SIDE = 512

        /** Nothing is cut down below this, so an ordinary 12 megapixel photo is still read in full. */
        private const val LARGEST = 2_048

        /** A fingerprint of the whole file, so two files with the same one are the same. */
        fun fingerprint(context: Context, item: MediaItem): String? = try {
            context.contentResolver.openInputStream(MediaScanner.uriFor(item))?.use { file ->
                val digest = MessageDigest.getInstance("SHA-256")
                val buffer = ByteArray(1 shl 16)
                while (true) {
                    val read = file.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
                digest.digest().joinToString("") { "%02x".format(it) }
            }
        } catch (_: IOException) {
            null
        }
    }
}
