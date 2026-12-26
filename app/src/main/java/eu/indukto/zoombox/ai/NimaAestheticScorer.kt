package eu.indukto.zoombox.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

/**
 * On-Device Neural Image Assessment (NIMA) Aesthetic Scorer powered by Google LiteRT (v5.0.0).
 *
 * Bundled model: `assets/nima_aesthetic_fp16.tflite` (6.15 MB, Apache-2.0, litert-community).
 * Input: [1, 224, 224, 3] FLOAT32 NHWC normalized to [-1, 1] (`v / 127.5f - 1f`).
 * Output: [1, 10] FLOAT32 softmax rating distribution -> expected aesthetic score in [1.0..10.0].
 * Runs in ~10ms on CPU (XNNPACK) and is used to neurally rerank candidate framing crops.
 */
object NimaAestheticScorer {
    private const val MODEL_ASSET = "nima_aesthetic_fp16.tflite"
    private const val INPUT_SIZE = 224

    @Volatile
    private var interpreter: Interpreter? = null
    @Volatile
    private var disabled: Boolean = false

    private var inputBuffer: ByteBuffer? = null
    private var outputBuffer: ByteBuffer? = null
    private var argbPixels: IntArray? = null

    @Synchronized
    private fun ensureInitialized(context: Context): Interpreter? {
        if (disabled) return null
        interpreter?.let { return it }
        return try {
            val modelBuf = loadModelMapped(context.applicationContext, MODEL_ASSET)
            val opts = Interpreter.Options().apply {
                setNumThreads(4)
                setUseXNNPACK(true)
            }
            val interp = Interpreter(modelBuf, opts)
            inputBuffer = ByteBuffer.allocateDirect(1 * INPUT_SIZE * INPUT_SIZE * 3 * 4)
                .order(ByteOrder.nativeOrder())
            outputBuffer = ByteBuffer.allocateDirect(1 * 10 * 4)
                .order(ByteOrder.nativeOrder())
            argbPixels = IntArray(INPUT_SIZE * INPUT_SIZE)
            interpreter = interp
            interp
        } catch (_: Throwable) {
            disabled = true
            null
        }
    }

    private fun loadModelMapped(context: Context, assetName: String): MappedByteBuffer {
        val afd = context.assets.openFd(assetName)
        FileInputStream(afd.fileDescriptor).use { fis ->
            return fis.channel.map(FileChannel.MapMode.READ_ONLY, afd.startOffset, afd.declaredLength)
        }
    }

    @Synchronized
    fun scoreBitmap(context: Context?, bitmap: Bitmap): Float? {
        if (context == null || bitmap.isRecycled || bitmap.width < 24 || bitmap.height < 24) return null
        val interp = ensureInitialized(context) ?: return null
        val inBuf = inputBuffer ?: return null
        val outBuf = outputBuffer ?: return null
        val px = argbPixels ?: return null
        val scaled = runCatching { Bitmap.createScaledBitmap(bitmap, INPUT_SIZE, INPUT_SIZE, true) }.getOrNull()
            ?: return null
        return try {
            scaled.getPixels(px, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
            inBuf.rewind()
            for (i in px.indices) {
                val c = px[i]
                inBuf.putFloat(Color.red(c) / 127.5f - 1.0f)
                inBuf.putFloat(Color.green(c) / 127.5f - 1.0f)
                inBuf.putFloat(Color.blue(c) / 127.5f - 1.0f)
            }
            inBuf.rewind()
            outBuf.rewind()
            interp.run(inBuf, outBuf)
            outBuf.rewind()
            var score = 0f
            for (i in 1..10) {
                score += i * outBuf.float
            }
            score.coerceIn(1f, 10f)
        } catch (_: Throwable) {
            null
        } finally {
            if (scaled !== bitmap) runCatching { scaled.recycle() }
        }
    }

    fun scoreCrop(context: Context?, bitmap: Bitmap, box: AiNormalizedBox): Float? {
        if (context == null || bitmap.isRecycled || bitmap.width < 48 || bitmap.height < 48) return null
        val x0 = (box.left * bitmap.width).toInt().coerceIn(0, bitmap.width - 16)
        val y0 = (box.top * bitmap.height).toInt().coerceIn(0, bitmap.height - 16)
        val cw = (box.width * bitmap.width).toInt().coerceIn(16, bitmap.width - x0)
        val ch = (box.height * bitmap.height).toInt().coerceIn(16, bitmap.height - y0)
        val crop = runCatching { Bitmap.createBitmap(bitmap, x0, y0, cw, ch) }.getOrNull() ?: return null
        return try {
            scoreBitmap(context, crop)
        } finally {
            if (crop !== bitmap) runCatching { crop.recycle() }
        }
    }
}
