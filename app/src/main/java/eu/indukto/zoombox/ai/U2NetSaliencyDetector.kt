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
import kotlin.math.max
import kotlin.math.min

/**
 * On-Device U2-Net-P Salient Object Segmentation Detector powered by Google LiteRT (v5.0.0).
 *
 * Bundled model: `assets/u2netp.tflite` (4.36 MB, Apache-2.0).
 * Input: [1, 320, 320, 3] FLOAT32 NHWC (max-scaled + ImageNet mean/std normalized RGB).
 * Output: 7 side-output saliency masks [1, 320, 320, 1]; dynamically binds the fused `d0`
 * (`:0`) output tensor to extract a clean foreground hero bounding box while ignoring walls/floors.
 */
object U2NetSaliencyDetector {
    private const val MODEL_ASSET = "u2netp.tflite"
    private const val INPUT_SIZE = 320

    @Volatile
    private var interpreter: Interpreter? = null
    @Volatile
    private var disabled: Boolean = false

    private var fusedOutputIdx: Int = 0
    private var inputBuffer: ByteBuffer? = null
    private var outputBuffers: MutableMap<Int, ByteBuffer>? = null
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
            val outCount = interp.outputTensorCount
            var bestIdx = 0
            val outMap = HashMap<Int, ByteBuffer>(outCount)
            for (i in 0 until outCount) {
                val t = interp.getOutputTensor(i)
                if (t.name().endsWith(":0")) bestIdx = i
                outMap[i] = ByteBuffer.allocateDirect(t.numBytes()).order(ByteOrder.nativeOrder())
            }
            fusedOutputIdx = bestIdx
            outputBuffers = outMap
            inputBuffer = ByteBuffer.allocateDirect(1 * INPUT_SIZE * INPUT_SIZE * 3 * 4)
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

    /**
     * Runs U2-Net-P saliency inference and returns `(AiNormalizedBox, confidence)` for the
     * primary salient foreground hero, or null if the mask covers almost the entire frame or
     * only the bottom floor strip.
     */
    @Synchronized
    fun detectSalientHeroBox(context: Context?, bitmap: Bitmap): Pair<AiNormalizedBox, Float>? {
        if (context == null || bitmap.isRecycled || bitmap.width < 48 || bitmap.height < 48) return null
        val interp = ensureInitialized(context) ?: return null
        val inBuf = inputBuffer ?: return null
        val outMap = outputBuffers ?: return null
        val px = argbPixels ?: return null
        val scaled = runCatching { Bitmap.createScaledBitmap(bitmap, INPUT_SIZE, INPUT_SIZE, true) }.getOrNull()
            ?: return null
        return try {
            scaled.getPixels(px, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
            var maxVal = 1f
            for (c in px) {
                val r = Color.red(c).toFloat()
                val g = Color.green(c).toFloat()
                val b = Color.blue(c).toFloat()
                if (r > maxVal) maxVal = r
                if (g > maxVal) maxVal = g
                if (b > maxVal) maxVal = b
            }
            inBuf.rewind()
            for (c in px) {
                val rn = Color.red(c) / maxVal
                val gn = Color.green(c) / maxVal
                val bn = Color.blue(c) / maxVal
                inBuf.putFloat((rn - 0.485f) / 0.229f)
                inBuf.putFloat((gn - 0.456f) / 0.224f)
                inBuf.putFloat((bn - 0.406f) / 0.225f)
            }
            inBuf.rewind()
            for (buf in outMap.values) buf.rewind()

            val outputs = HashMap<Int, Any>(outMap.size)
            for ((k, v) in outMap) outputs[k] = v
            interp.runForMultipleInputsOutputs(arrayOf(inBuf), outputs)

            val fused = outMap[fusedOutputIdx] ?: return null
            fused.rewind()
            val total = INPUT_SIZE * INPUT_SIZE
            val mask = FloatArray(total)
            var mMin = Float.MAX_VALUE
            var mMax = -Float.MAX_VALUE
            for (i in 0 until total) {
                val v = fused.float
                mask[i] = v
                if (v < mMin) mMin = v
                if (v > mMax) mMax = v
            }
            val span = mMax - mMin
            if (span < 0.22f) return null

            var minX = INPUT_SIZE
            var maxX = 0
            var minY = INPUT_SIZE
            var maxY = 0
            var activeCount = 0
            var sumSal = 0f
            // Sample every 2px for speed
            var y = 0
            while (y < INPUT_SIZE) {
                val row = y * INPUT_SIZE
                var x = 0
                while (x < INPUT_SIZE) {
                    val norm = (mask[row + x] - mMin) / span
                    if (norm >= 0.50f) {
                        if (x < minX) minX = x
                        if (x > maxX) maxX = x
                        if (y < minY) minY = y
                        if (y > maxY) maxY = y
                        activeCount++
                        sumSal += norm
                    }
                    x += 2
                }
                y += 2
            }
            if (activeCount < 35) return null

            val left = (minX.toFloat() / INPUT_SIZE).coerceIn(0.02f, 0.92f)
            val right = (maxX.toFloat() / INPUT_SIZE).coerceIn(left + 0.08f, 0.98f)
            val top = (minY.toFloat() / INPUT_SIZE).coerceIn(0.02f, 0.90f)
            val bottom = (maxY.toFloat() / INPUT_SIZE).coerceIn(top + 0.08f, 0.98f)
            val box = AiNormalizedBox(top = top, left = left, bottom = bottom, right = right).clamped()
            val area = box.width * box.height
            // Reject full-frame haze (>68%) or bottom foreground floor/bed-only blobs
            if (area < 0.03f || area > 0.68f || box.centerY > 0.76f) return null

            val conf = (0.62f + (sumSal / activeCount - 0.50f) * 0.60f).coerceIn(0.62f, 0.90f)
            box to conf
        } catch (_: Throwable) {
            null
        } finally {
            if (scaled !== bitmap) runCatching { scaled.recycle() }
        }
    }
}
