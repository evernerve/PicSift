package com.evernerve.picsift.data.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import com.evernerve.picsift.domain.ClipTokenizer
import org.tensorflow.lite.Interpreter
import java.io.Closeable
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.hypot

/*
 * The models that look at photos. They ship inside the app and run on the phone's processor.
 * Where they come from: tools/models/convert_tinyclip.py. Licences: docs/CREDITS.md.
 */

/** Two of the phone's cores: quick enough, and the screen stays smooth while the scan runs. */
private fun Context.loadModel(name: String): Interpreter =
    assets.openFd("models/$name").use { file ->
        FileInputStream(file.fileDescriptor).channel.use {
            // Mapped, not read: the system can drop the pages again when it needs the memory.
            val model = it.map(FileChannel.MapMode.READ_ONLY, file.startOffset, file.declaredLength)
            Interpreter(model, Interpreter.Options().setNumThreads(2))
        }
    }

private fun floats(count: Int): ByteBuffer = ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder())

/** Red, green and blue of every pixel, moved to the range the model expects. */
private fun ByteBuffer.putPixels(bitmap: Bitmap, pixels: IntArray, scale: Float, offset: Float) {
    rewind()
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    pixels.forEach {
        putFloat((it shr 16 and 0xFF) * scale + offset)
        putFloat((it shr 8 and 0xFF) * scale + offset)
        putFloat((it and 0xFF) * scale + offset)
    }
    rewind()
}

/** Turns a picture into its meaning: a direction in 512 dimensions, shared with [WordModel]. */
class PictureModel(context: Context) : Closeable {
    private val model = context.loadModel("tinyclip_picture.tflite")
    private val input = floats(SIDE * SIDE * 3)
    private val pixels = IntArray(SIDE * SIDE)
    private val output = Array(1) { FloatArray(512) }

    fun meaningOf(picture: Bitmap): FloatArray {
        // The whole picture squeezed into a square, so nothing at the edges is missed. In two steps,
        // because one large step skips pixels and the model notices.
        val half = Bitmap.createScaledBitmap(picture, SIDE * 2, SIDE * 2, true)
        input.putPixels(Bitmap.createScaledBitmap(half, SIDE, SIDE, true), pixels, 1f / 255f, 0f)
        model.run(input, output)
        return output[0].copyOf()
    }

    override fun close() = model.close()

    private companion object {
        const val SIDE = 224
    }
}

/** Turns a phrase into its meaning, in the same space as the pictures. */
class WordModel(context: Context) : Closeable {
    private val model = context.loadModel("tinyclip_words.tflite")
    private val tokenizer = ClipTokenizer(context.assets.open("models/tinyclip_merges.txt").bufferedReader().readLines())

    fun meaningOf(phrase: String): FloatArray {
        val pieces = tokenizer.encode(phrase, LENGTH)
        val end = FloatArray(LENGTH).also { it[pieces.lastIndex] = 1f }
        val output = Array(1) { FloatArray(512) }
        model.runForMultipleInputsOutputs(
            arrayOf(arrayOf(pieces.copyOf(LENGTH)), arrayOf(end)),
            mapOf<Int, Any>(0 to output),
        )
        return output[0]
    }

    override fun close() = model.close()

    private companion object {
        const val LENGTH = 77
    }
}

/** Finds faces and tells whether their eyes are closed. */
class FaceModel(context: Context) : Closeable {
    private class Face(
        val x: Float,
        val y: Float,
        /** Of the longer side. */
        val size: Float,
        /** How far the head is tilted, in radians. */
        val tilt: Float,
        val score: Float,
    )

    private val detector = context.loadModel("face_detector.tflite")
    private val landmarks = context.loadModel("face_landmarks.tflite")
    private val detectorInput = floats(DETECT * DETECT * 3)
    private val detectorPixels = IntArray(DETECT * DETECT)
    private val boxes = Array(1) { Array(896) { FloatArray(16) } }
    private val scores = Array(1) { Array(896) { FloatArray(1) } }
    private val landmarksInput = floats(CROP * CROP * 3)
    private val landmarksPixels = IntArray(CROP * CROP)
    private val points = Array(1) { Array(1) { Array(1) { FloatArray(1434) } } }
    private val presence = Array(1) { Array(1) { Array(1) { FloatArray(1) } } }
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    fun closedEyes(picture: Bitmap): Int = eyes(picture).count { it < CLOSED }

    /** For every face that is large enough, how far the wider of its eyes is open. */
    fun eyes(picture: Bitmap): List<Float> =
        find(picture).filter { it.size >= SMALLEST }.mapNotNull { widerEye(picture, it) }

    private fun find(picture: Bitmap): List<Face> {
        val longest = maxOf(picture.width, picture.height).toFloat()
        val left = (longest - picture.width) / 2f
        val top = (longest - picture.height) / 2f
        val square = draw(picture, DETECT) {
            postTranslate(left, top)
            postScale(DETECT / longest, DETECT / longest)
        }
        detectorInput.putPixels(square, detectorPixels, 1f / 127.5f, -1f)
        detector.runForMultipleInputsOutputs(
            arrayOf(detectorInput),
            mapOf<Int, Any>(
                detector.getOutputIndex("regressors") to boxes,
                detector.getOutputIndex("classificators") to scores,
            ),
        )

        val found = mutableListOf<Face>()
        scores[0].indices
            .filter { sigmoid(scores[0][it][0]) >= FACE }
            .sortedByDescending { scores[0][it][0] }
            .forEach { index ->
                val box = boxes[0][index]
                val (anchorX, anchorY) = ANCHORS[index]
                fun x(at: Int) = (box[at] / DETECT + anchorX) * longest - left
                fun y(at: Int) = (box[at] / DETECT + anchorY) * longest - top
                val face = Face(
                    x = x(0),
                    y = y(1),
                    size = maxOf(box[2], box[3]) / DETECT * longest,
                    // From one eye to the other.
                    tilt = atan2(y(7) - y(5), x(6) - x(4)),
                    score = scores[0][index][0],
                )
                // The detector reports every face several times.
                val isNew = found.none { maxOf(abs(it.x - face.x), abs(it.y - face.y)) < maxOf(it.size, face.size) / 2 }
                if (isNew && found.size < MOST_FACES) found += face
            }
        return found
    }

    private fun widerEye(picture: Bitmap, face: Face): Float? {
        val scale = CROP / (face.size * 1.5f)
        val upright = draw(picture, CROP) {
            postTranslate(-face.x, -face.y)
            postRotate(Math.toDegrees(-face.tilt.toDouble()).toFloat())
            postScale(scale, scale)
            postTranslate(CROP / 2f, CROP / 2f)
        }
        landmarksInput.putPixels(upright, landmarksPixels, 1f / 255f, 0f)
        landmarks.runForMultipleInputsOutputs(
            arrayOf(landmarksInput),
            mapOf<Int, Any>(
                landmarks.getOutputIndex("Identity") to points,
                landmarks.getOutputIndex("Identity_1") to presence,
            ),
        )
        // The second look: horses and backpacks get past the detector, but not past this one.
        if (presence[0][0][0][0] < 0f) return null
        return EYES.maxOf { openness(it) }
    }

    /** The height of an eye compared with its width. */
    private fun openness(eye: IntArray): Float {
        val p = points[0][0][0]
        fun distance(a: Int, b: Int) = hypot(p[eye[a] * 3] - p[eye[b] * 3], p[eye[a] * 3 + 1] - p[eye[b] * 3 + 1])
        return (distance(1, 5) + distance(2, 4)) / (2f * distance(0, 3)).coerceAtLeast(1e-3f)
    }

    private fun draw(picture: Bitmap, side: Int, place: Matrix.() -> Unit): Bitmap {
        val target = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        Canvas(target).apply {
            drawColor(android.graphics.Color.BLACK)
            drawBitmap(picture, Matrix().apply(place), paint)
        }
        return target
    }

    private fun sigmoid(x: Float) = 1f / (1f + exp(-x))

    override fun close() {
        detector.close()
        landmarks.close()
    }

    private companion object {
        const val DETECT = 128
        const val CROP = 256
        const val FACE = 0.6f
        const val MOST_FACES = 6

        /** In pixels. In a smaller face the eyes are only a smudge. */
        const val SMALLEST = 48f

        /** Tested on 400 faces: about 9 in 10 closed pairs are below this, and none of the open ones. */
        const val CLOSED = 0.20f

        /** Corner, two on the upper lid, corner, two on the lower lid. */
        val EYES = listOf(
            intArrayOf(33, 160, 158, 133, 153, 144),
            intArrayOf(362, 385, 387, 263, 373, 380),
        )

        /** Where the detector looks: two places in each cell of a 16 by 16 grid, six in an 8 by 8 one. */
        val ANCHORS: List<Pair<Float, Float>> = listOf(16 to 2, 8 to 6).flatMap { (cells, places) ->
            (0 until cells * cells * places).map {
                val cell = it / places
                (cell % cells + 0.5f) / cells to (cell / cells + 0.5f) / cells
            }
        }
    }
}
