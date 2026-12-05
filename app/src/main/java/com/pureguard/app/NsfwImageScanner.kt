package com.pureguard.app

import android.content.Context
import android.graphics.Bitmap
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.tensorflow.lite.Interpreter

/**
 * Runs the five-class NSFW classifier locally from app/src/main/assets/moderation/nsfw.tflite.
 * Expected model input: [1, 224, 224, 3] float32 RGB in [0,1].
 * Expected output: [1, 5] in drawings, hentai, neutral, porn, sexy order.
 */
class NsfwImageScanner(context: Context) {
    data class Result(
        val drawings: Float,
        val hentai: Float,
        val neutral: Float,
        val porn: Float,
        val sexy: Float
    ) {
        val explicitScore: Float get() = hentai + porn + sexy
        val flagged: Boolean get() = explicitScore >= FLAG_THRESHOLD
        val strongestClass: String
            get() {
                val values = listOf(
                    "drawings" to drawings, "hentai" to hentai, "neutral" to neutral,
                    "porn" to porn, "sexy" to sexy
                )
                return values.maxByOrNull { it.second }?.first ?: "unknown"
            }
        companion object { const val FLAG_THRESHOLD = 0.70f }
    }

    private val interpreter: Interpreter

    init {
        val modelBytes = context.assets.open("moderation/nsfw.tflite").use { it.readBytes() }
        val modelBuffer = ByteBuffer.allocateDirect(modelBytes.size).order(ByteOrder.nativeOrder())
        modelBuffer.put(modelBytes)
        modelBuffer.rewind()
        interpreter = Interpreter(modelBuffer)
    }

    fun scan(bitmap: Bitmap): Result {
        val scaled = Bitmap.createScaledBitmap(bitmap, INPUT_SIZE, INPUT_SIZE, true)
        val input = ByteBuffer.allocateDirect(4 * INPUT_SIZE * INPUT_SIZE * 3)
            .order(ByteOrder.nativeOrder())
        val pixels = IntArray(INPUT_SIZE * INPUT_SIZE)
        scaled.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
        for (pixel in pixels) {
            input.putFloat(((pixel shr 16) and 0xFF) / 255f)
            input.putFloat(((pixel shr 8) and 0xFF) / 255f)
            input.putFloat((pixel and 0xFF) / 255f)
        }
        input.rewind()
        val output = Array(1) { FloatArray(5) }
        interpreter.run(input, output)
        if (scaled !== bitmap) scaled.recycle()
        val scores = output[0]
        return Result(scores[0], scores[1], scores[2], scores[3], scores[4])
    }

    fun close() = interpreter.close()

    companion object { private const val INPUT_SIZE = 224 }
}
