package eu.indukto.zoombox.ai

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * High-accuracy real-time on-device visual subject tracker (v3.4.2).
 *
 * Downscales each live preview frame to 96x128 once (<1.5ms), reads pixels in a single bulk
 * `getPixels` call, and tracks the subject using a hybrid descriptor:
 *   - 8x8 spatial RGB patch (48%) + 16-bin HSV hue/luma color histogram (52%)
 * Searches in 3 stages:
 *   1. Local coarse search (+/-26% around last position)
 *   2. Global full-frame re-acquisition if local match is weak (fast pan / temporary exit)
 *   3. Fine sub-2% refinement (+/-4.5% around best candidate)
 */
class AiSubjectTracker {
    private var templateR: FloatArray? = null
    private var templateG: FloatArray? = null
    private var templateB: FloatArray? = null
    private var templateHist: FloatArray? = null
    private var boxW: Float = 0.22f
    private var boxH: Float = 0.28f
    private var lastX: Float = 0.5f
    private var lastY: Float = 0.5f

    companion object {
        private const val SMALL_W = 96
        private const val SMALL_H = 128
        private const val GRID = 8
        private const val SAMPLE_COUNT = GRID * GRID
        private const val HIST_BINS = 16
    }

    private fun toSmallPixels(frame: Bitmap): IntArray? {
        if (frame.isRecycled || frame.width < 16 || frame.height < 16) return null
        val small = try {
            Bitmap.createScaledBitmap(frame, SMALL_W, SMALL_H, false)
        } catch (_: Exception) {
            return null
        }
        val pixels = IntArray(SMALL_W * SMALL_H)
        small.getPixels(pixels, 0, SMALL_W, 0, 0, SMALL_W, SMALL_H)
        if (small !== frame) small.recycle()
        return pixels
    }

    fun initialize(frame: Bitmap, box: AiNormalizedBox) {
        val pixels = toSmallPixels(frame) ?: return
        val clamped = box.clamped()
        boxW = clamped.width.coerceIn(0.14f, 0.58f)
        boxH = clamped.height.coerceIn(0.14f, 0.62f)
        lastX = clamped.centerX
        lastY = clamped.centerY

        val rArr = FloatArray(SAMPLE_COUNT)
        val gArr = FloatArray(SAMPLE_COUNT)
        val bArr = FloatArray(SAMPLE_COUNT)
        val hist = FloatArray(HIST_BINS)
        extractDescriptor(pixels, lastX, lastY, boxW, boxH, rArr, gArr, bArr, hist)
        templateR = rArr
        templateG = gArr
        templateB = bArr
        templateHist = hist
    }

    fun reset() {
        templateR = null
        templateG = null
        templateB = null
        templateHist = null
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
        val tH = templateHist ?: return null
        val pixels = toSmallPixels(frame) ?: return null

        val candR = FloatArray(SAMPLE_COUNT)
        val candG = FloatArray(SAMPLE_COUNT)
        val candB = FloatArray(SAMPLE_COUNT)
        val candH = FloatArray(HIST_BINS)

        val minX = (boxW * 0.40f).coerceIn(0.06f, 0.45f)
        val maxX = (1f - minX).coerceAtLeast(minX + 0.05f)
        val minY = (boxH * 0.40f).coerceIn(0.06f, 0.45f)
        val maxY = (1f - minY).coerceAtLeast(minY + 0.05f)

        var bestX = lastX
        var bestY = lastY
        var bestErr = Float.MAX_VALUE

        // Stage 1: Wide local coarse search (+/-26% of frame)
        val coarseStep = 0.065f
        for (dy in -4..4) {
            val cy = (lastY + dy * coarseStep).coerceIn(minY, maxY)
            for (dx in -4..4) {
                val cx = (lastX + dx * coarseStep).coerceIn(minX, maxX)
                extractDescriptor(pixels, cx, cy, boxW, boxH, candR, candG, candB, candH)
                val err = descriptorDist(tR, tG, tB, tH, candR, candG, candB, candH)
                val prior = (abs(dx) + abs(dy)) * 0.0028f
                if (err + prior < bestErr) {
                    bestErr = err + prior
                    bestX = cx
                    bestY = cy
                }
            }
        }

        // Stage 2: Global full-frame re-acquisition when subject moved fast or left local window
        if (bestErr > 0.18f) {
            for (gy in 0..7) {
                val cy = (0.12f + gy * 0.11f).coerceIn(minY, maxY)
                for (gx in 0..7) {
                    val cx = (0.12f + gx * 0.11f).coerceIn(minX, maxX)
                    extractDescriptor(pixels, cx, cy, boxW, boxH, candR, candG, candB, candH)
                    val err = descriptorDist(tR, tG, tB, tH, candR, candG, candB, candH)
                    if (err < bestErr - 0.02f) {
                        bestErr = err
                        bestX = cx
                        bestY = cy
                    }
                }
            }
        }

        // Stage 3: Fine refinement (+/-4.5% around best candidate)
        var fineX = bestX
        var fineY = bestY
        val fineStep = 0.015f
        for (dy in -3..3) {
            val cy = (bestY + dy * fineStep).coerceIn(minY, maxY)
            for (dx in -3..3) {
                val cx = (bestX + dx * fineStep).coerceIn(minX, maxX)
                extractDescriptor(pixels, cx, cy, boxW, boxH, candR, candG, candB, candH)
                val err = descriptorDist(tR, tG, tB, tH, candR, candG, candB, candH)
                if (err < bestErr) {
                    bestErr = err
                    fineX = cx
                    fineY = cy
                }
            }
        }

        val confidence = (1f - bestErr * 2.2f).coerceIn(0f, 1f)
        if (confidence < 0.44f) return null

        val smoothAlpha = 0.68f
        lastX = (lastX + (fineX - lastX) * smoothAlpha).coerceIn(0.06f, 0.94f)
        lastY = (lastY + (fineY - lastY) * smoothAlpha).coerceIn(0.06f, 0.94f)

        // Gentle adaptive blend only on very high-confidence lock so template never drifts onto background
        if (confidence >= 0.78f) {
            extractDescriptor(pixels, lastX, lastY, boxW, boxH, candR, candG, candB, candH)
            for (i in 0 until SAMPLE_COUNT) {
                tR[i] = tR[i] * 0.94f + candR[i] * 0.06f
                tG[i] = tG[i] * 0.94f + candG[i] * 0.06f
                tB[i] = tB[i] * 0.94f + candB[i] * 0.06f
            }
            for (i in 0 until HIST_BINS) {
                tH[i] = tH[i] * 0.94f + candH[i] * 0.06f
            }
        }

        return TrackResult(lastX, lastY, confidence)
    }

    private fun extractDescriptor(
        pixels: IntArray,
        cx: Float,
        cy: Float,
        wNorm: Float,
        hNorm: Float,
        outR: FloatArray,
        outG: FloatArray,
        outB: FloatArray,
        outHist: FloatArray
    ) {
        outHist.fill(0f)
        val left = (cx - wNorm * 0.5f).coerceIn(0f, 0.95f)
        val top = (cy - hNorm * 0.5f).coerceIn(0f, 0.95f)
        var idx = 0
        for (gy in 0 until GRID) {
            val py = ((top + ((gy + 0.5f) / GRID) * hNorm) * (SMALL_H - 1)).toInt().coerceIn(0, SMALL_H - 1)
            val rowOff = py * SMALL_W
            for (gx in 0 until GRID) {
                val px = ((left + ((gx + 0.5f) / GRID) * wNorm) * (SMALL_W - 1)).toInt().coerceIn(0, SMALL_W - 1)
                val pixel = pixels[rowOff + px]
                val rf = ((pixel shr 16) and 0xFF) / 255f
                val gf = ((pixel shr 8) and 0xFF) / 255f
                val bf = (pixel and 0xFF) / 255f
                outR[idx] = rf
                outG[idx] = gf
                outB[idx] = bf
                idx++

                val mx = max(rf, max(gf, bf))
                val mn = min(rf, min(gf, bf))
                val d = mx - mn
                if (d < 0.12f || mx < 0.12f) {
                    val bin = 12 + (mx * 4f).toInt().coerceIn(0, 3)
                    outHist[bin] += 1f
                } else {
                    var hVal = when (mx) {
                        rf -> ((gf - bf) / d) % 6f
                        gf -> (bf - rf) / d + 2f
                        else -> (rf - gf) / d + 4f
                    }
                    if (hVal < 0f) hVal += 6f
                    val bin = (hVal * 2f).toInt().coerceIn(0, 11)
                    outHist[bin] += 1f
                }
            }
        }
        val inv = 1f / SAMPLE_COUNT.toFloat()
        for (i in 0 until HIST_BINS) outHist[i] *= inv
    }

    private fun descriptorDist(
        aR: FloatArray, aG: FloatArray, aB: FloatArray, aH: FloatArray,
        bR: FloatArray, bG: FloatArray, bB: FloatArray, bH: FloatArray
    ): Float {
        var rgbSum = 0f
        for (i in 0 until SAMPLE_COUNT) {
            rgbSum += abs(aR[i] - bR[i]) + abs(aG[i] - bG[i]) + abs(aB[i] - bB[i])
        }
        val rgbErr = rgbSum / (SAMPLE_COUNT * 3f)
        var histSum = 0f
        for (i in 0 until HIST_BINS) {
            histSum += abs(aH[i] - bH[i])
        }
        val histErr = histSum * 0.5f
        return rgbErr * 0.48f + histErr * 0.52f
    }
}
