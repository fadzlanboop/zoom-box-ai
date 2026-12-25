package eu.indukto.zoombox.ai

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Lightweight, zero-dependency on-device visual subject tracker (v3.3.0).
 *
 * Samples a compact 10x10 normalized RGB+luma patch from the initially detected subject box,
 * then tracks that patch across live viewfinder frames in a local search window (+/-18%)
 * so moving people or objects stay framed smoothly alongside gyroscope anchoring.
 */
class AiSubjectTracker {
    private var templateR: FloatArray? = null
    private var templateG: FloatArray? = null
    private var templateB: FloatArray? = null
    private var boxW: Float = 0.25f
    private var boxH: Float = 0.30f
    private var lastX: Float = 0.5f
    private var lastY: Float = 0.5f

    companion object {
        private const val GRID = 8
        private const val SAMPLE_COUNT = GRID * GRID
    }

    fun initialize(frame: Bitmap, box: AiNormalizedBox) {
        if (frame.isRecycled || frame.width < 16 || frame.height < 16) return
        val clamped = box.clamped()
        boxW = clamped.width.coerceIn(0.12f, 0.65f)
        boxH = clamped.height.coerceIn(0.12f, 0.70f)
        lastX = clamped.centerX
        lastY = clamped.centerY

        val rArr = FloatArray(SAMPLE_COUNT)
        val gArr = FloatArray(SAMPLE_COUNT)
        val bArr = FloatArray(SAMPLE_COUNT)
        extractPatch(frame, lastX, lastY, boxW, boxH, rArr, gArr, bArr)
        templateR = rArr
        templateG = gArr
        templateB = bArr
    }

    fun reset() {
        templateR = null
        templateG = null
        templateB = null
    }

    data class TrackResult(
        val centerX: Float,
        val centerY: Float,
        val confidence: Float
    )

    fun track(frame: Bitmap): TrackResult? {
        val tR = templateR ?: return null
        val tG = templateG ?: return null
        val tB = templateB ?: return null
        if (frame.isRecycled || frame.width < 16 || frame.height < 16) return null

        val candR = FloatArray(SAMPLE_COUNT)
        val candG = FloatArray(SAMPLE_COUNT)
        val candB = FloatArray(SAMPLE_COUNT)

        var bestX = lastX
        var bestY = lastY
        var bestErr = Float.MAX_VALUE

        // Coarse-to-fine 2D window search around last known subject center
        val steps = intArrayOf(-3, -2, -1, 0, 1, 2, 3)
        val stepSize = 0.045f
        for (dy in steps) {
            val cy = (lastY + dy * stepSize).coerceIn(boxH * 0.45f, 1f - boxH * 0.45f)
            for (dx in steps) {
                val cx = (lastX + dx * stepSize).coerceIn(boxW * 0.45f, 1f - boxW * 0.45f)
                extractPatch(frame, cx, cy, boxW, boxH, candR, candG, candB)
                val err = patchSad(tR, tG, tB, candR, candG, candB)
                // Slight center prior to prevent jumping to identical background texture
                val prior = (abs(dx) + abs(dy)) * 0.004f
                if (err + prior < bestErr) {
                    bestErr = err + prior
                    bestX = cx
                    bestY = cy
                }
            }
        }

        // Convert mean absolute RGB error (0..1) to confidence (0..1)
        val confidence = (1f - bestErr * 2.2f).coerceIn(0f, 1f)
        if (confidence < 0.48f) return null

        // Smooth update of tracked center & slow adaptive template blend
        val smoothAlpha = 0.42f
        lastX = (lastX + (bestX - lastX) * smoothAlpha).coerceIn(0.08f, 0.92f)
        lastY = (lastY + (bestY - lastY) * smoothAlpha).coerceIn(0.08f, 0.92f)

        if (confidence >= 0.72f) {
            extractPatch(frame, lastX, lastY, boxW, boxH, candR, candG, candB)
            for (i in 0 until SAMPLE_COUNT) {
                tR[i] = tR[i] * 0.90f + candR[i] * 0.10f
                tG[i] = tG[i] * 0.90f + candG[i] * 0.10f
                tB[i] = tB[i] * 0.90f + candB[i] * 0.10f
            }
        }

        return TrackResult(lastX, lastY, confidence)
    }

    private fun extractPatch(
        bmp: Bitmap,
        cx: Float,
        cy: Float,
        wNorm: Float,
        hNorm: Float,
        outR: FloatArray,
        outG: FloatArray,
        outB: FloatArray
    ) {
        val bw = bmp.width
        val bh = bmp.height
        val left = (cx - wNorm * 0.5f).coerceIn(0f, 0.95f)
        val top = (cy - hNorm * 0.5f).coerceIn(0f, 0.95f)
        var idx = 0
        for (gy in 0 until GRID) {
            val py = ((top + ((gy + 0.5f) / GRID) * hNorm) * (bh - 1)).toInt().coerceIn(0, bh - 1)
            for (gx in 0 until GRID) {
                val px = ((left + ((gx + 0.5f) / GRID) * wNorm) * (bw - 1)).toInt().coerceIn(0, bw - 1)
                val pixel = bmp.getPixel(px, py)
                outR[idx] = Color.red(pixel) / 255f
                outG[idx] = Color.green(pixel) / 255f
                outB[idx] = Color.blue(pixel) / 255f
                idx++
            }
        }
    }

    private fun patchSad(
        aR: FloatArray,
        aG: FloatArray,
        aB: FloatArray,
        bR: FloatArray,
        bG: FloatArray,
        bB: FloatArray
    ): Float {
        var sum = 0f
        for (i in 0 until SAMPLE_COUNT) {
            sum += abs(aR[i] - bR[i]) + abs(aG[i] - bG[i]) + abs(aB[i] - bB[i])
        }
        return sum / (SAMPLE_COUNT * 3f)
    }
}
