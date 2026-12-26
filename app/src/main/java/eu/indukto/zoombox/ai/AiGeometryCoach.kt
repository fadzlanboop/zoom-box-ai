package eu.indukto.zoombox.ai

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Result of <4ms 64x84 Leading-Lines, Vanishing Point & 3D Elevation analysis (TerasFrame v4.5.0).
 */
data class AiPerspectiveHint(
    val hasLeadingLines: Boolean = false,
    val vanishingX: Float = 0.5f,
    val vanishingY: Float = 0.45f,
    val concentration: Float = 1.0f,
    val promptCue: String = "",
    val elevationTipId: String = "",
    val elevationTipEn: String = ""
)

object AiGeometryCoach {

    /**
     * Analyzes converging diagonal edges on a 64x84 luma grid (<4ms CPU) to find dominant
     * leading lines & vanishing point (hallways, streets, doorways, bridges, railings),
     * plus pitch-based 3D elevation advice.
     */
    fun analyze(bitmap: Bitmap, pitchDegrees: Float): AiPerspectiveHint {
        if (bitmap.isRecycled || bitmap.width < 48 || bitmap.height < 48) return AiPerspectiveHint()
        val gw = 64
        val gh = 84
        val small = runCatching { Bitmap.createScaledBitmap(bitmap, gw, gh, true) }.getOrNull()
            ?: return AiPerspectiveHint()
        return try {
            val px = IntArray(gw * gh)
            small.getPixels(px, 0, gw, 0, 0, gw, gh)
            val luma = FloatArray(gw * gh)
            for (i in px.indices) {
                val c = px[i]
                luma[i] = (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f
            }

            val votes = FloatArray(64) // 8x8 vanishing-point grid
            var diagEdges = 0
            var totalVotes = 0f

            var y = 2
            while (y < gh - 2) {
                var x = 2
                while (x < gw - 2) {
                    val idx = y * gw + x
                    val gx = luma[idx + 1] - luma[idx - 1]
                    val gy = luma[idx + gw] - luma[idx - gw]
                    val mag = hypot(gx, gy)
                    if (mag >= 0.08f) {
                        val tx = -gy / mag
                        val ty = gx / mag
                        val angDeg = abs(Math.toDegrees(atan2(ty.toDouble(), tx.toDouble()))).toFloat()
                        if (angDeg in 15f..75f || angDeg in 105f..165f) {
                            diagEdges++
                            for (sign in -1..1 step 2) {
                                for (step in intArrayOf(10, 20, 30, 42)) {
                                    val vx = x + sign * tx * step
                                    val vy = y + sign * ty * step
                                    if (vx >= 0f && vx < gw && vy >= 0f && vy < gh) {
                                        val gxi = (vx * 8f / gw).toInt().coerceIn(0, 7)
                                        val gyi = (vy * 8f / gh).toInt().coerceIn(0, 7)
                                        votes[gyi * 8 + gxi] += mag
                                        totalVotes += mag
                                    }
                                }
                            }
                        }
                    }
                    x += 2
                }
                y += 2
            }

            var bestV = 0f
            var bestIdx = 28
            for (i in votes.indices) {
                if (votes[i] > bestV) {
                    bestV = votes[i]
                    bestIdx = i
                }
            }
            val avgV = (totalVotes / 64f).coerceAtLeast(1e-5f)
            val concentration = bestV / avgV
            val hasLines = diagEdges >= 45 && concentration >= 2.6f
            val vpX = ((bestIdx % 8) + 0.5f) / 8f
            val vpY = ((bestIdx / 8) + 0.5f) / 8f

            val elevId: String
            val elevEn: String
            when {
                pitchDegrees < -16f -> {
                    elevId = "Turunkan HP ~20 cm agar sudut sejajar & lebih dramatis"
                    elevEn = "Lower phone ~20cm for a cleaner eye-level / low-angle shot"
                }
                hasLines -> {
                    elevId = "Garis perspektif kuat — arahkan ke titik hilang"
                    elevEn = "Strong leading lines — align toward the vanishing point"
                }
                else -> {
                    elevId = ""
                    elevEn = ""
                }
            }

            val cue = buildString {
                if (hasLines) {
                    append("LEADING_LINES_DETECTED(vp=")
                    append(String.format("%.2f,%.2f", vpX, vpY))
                    append(",strength=")
                    append(String.format("%.1fx", concentration))
                    append("). ")
                }
                if (pitchDegrees < -16f) {
                    append("CAMERA_HIGH_DOWNWARD_TILT(pitch=${pitchDegrees.toInt()}deg): suggest lowering camera height if a low-angle improves subject dominance.")
                }
            }

            AiPerspectiveHint(
                hasLeadingLines = hasLines,
                vanishingX = vpX,
                vanishingY = vpY,
                concentration = concentration,
                promptCue = cue.trim(),
                elevationTipId = elevId,
                elevationTipEn = elevEn
            )
        } finally {
            if (small !== bitmap) runCatching { small.recycle() }
        }
    }
}
