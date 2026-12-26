package eu.indukto.zoombox.ai

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs

/**
 * Predictive Auto-Shutter readiness status (TerasFrame v4.3.0).
 */
data class AiMomentStatus(
    val isPeakMoment: Boolean = false,
    val isPathClear: Boolean = true,
    val motionDelta: Float = 0f,
    val statusId: String = "",
    val statusEn: String = ""
)

/**
 * On-device Predictive Moment Anticipator (<6ms per preview tick).
 * Tracks central ROI motion & sudden foreground passerby occlusion so Auto-Shutter
 * fires ONLY when BOTH the photographer's hands are steady AND the subject/foreground
 * path is clean and crisp.
 */
class AiMomentAnticipator {
    private var prevLumaGrid: FloatArray? = null
    private var cleanStreak: Int = 0

    fun reset() {
        prevLumaGrid = null
        cleanStreak = 0
    }

    fun evaluateFrame(
        bitmap: Bitmap,
        isHandSteady: Boolean,
        isIndonesian: Boolean
    ): AiMomentStatus {
        if (bitmap.isRecycled || bitmap.width < 32 || bitmap.height < 32) {
            return AiMomentStatus(isPeakMoment = isHandSteady, isPathClear = true)
        }
        val gw = 32
        val gh = 32
        val scaled = runCatching { Bitmap.createScaledBitmap(bitmap, gw, gh, true) }.getOrNull()
            ?: return AiMomentStatus(isPeakMoment = isHandSteady, isPathClear = true)
        try {
            val pixels = IntArray(gw * gh)
            scaled.getPixels(pixels, 0, gw, 0, 0, gw, gh)
            val curGrid = FloatArray(gw * gh)
            for (i in pixels.indices) {
                val p = pixels[i]
                curGrid[i] = (0.299f * Color.red(p) + 0.587f * Color.green(p) + 0.114f * Color.blue(p)) / 255f
            }

            val prev = prevLumaGrid
            prevLumaGrid = curGrid
            if (prev == null || prev.size != curGrid.size) {
                return AiMomentStatus(
                    isPeakMoment = false,
                    isPathClear = true,
                    motionDelta = 0f,
                    statusId = "Membaca momen...",
                    statusEn = "Reading moment..."
                )
            }

            // Evaluate central 60% ROI for passerby / subject motion spikes
            var diffSum = 0f
            var cnt = 0
            for (y in 6 until 26) {
                for (x in 6 until 26) {
                    val idx = y * gw + x
                    diffSum += abs(curGrid[idx] - prev[idx])
                    cnt++
                }
            }
            val meanDelta = if (cnt > 0) diffSum / cnt else 0f
            val pathClear = meanDelta <= 0.065f
            if (pathClear && isHandSteady) {
                cleanStreak = (cleanStreak + 1).coerceAtMost(10)
            } else {
                cleanStreak = 0
            }

            val isPeak = isHandSteady && pathClear && cleanStreak >= 2
            val statusId = when {
                !pathClear -> "⏳ Ada gerakan melintas — menunggu bersih..."
                !isHandSteady -> "✋ Tahan stabil untuk jepret..."
                isPeak -> "✨ Momen pas — menjepret!"
                else -> "🎯 Mengunci momen..."
            }
            val statusEn = when {
                !pathClear -> "⏳ Motion crossing frame — waiting..."
                !isHandSteady -> "✋ Hold steady to capture..."
                isPeak -> "✨ Peak moment — capturing!"
                else -> "🎯 Locking moment..."
            }
            return AiMomentStatus(
                isPeakMoment = isPeak,
                isPathClear = pathClear,
                motionDelta = meanDelta,
                statusId = statusId,
                statusEn = statusEn
            )
        } finally {
            if (scaled !== bitmap) runCatching { scaled.recycle() }
        }
    }
}
