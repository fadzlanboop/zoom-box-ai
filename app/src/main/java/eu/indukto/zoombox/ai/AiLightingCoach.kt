package eu.indukto.zoombox.ai

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs

enum class LightingDirection {
    SIDE_LEFT_DRAMATIC,
    SIDE_RIGHT_DRAMATIC,
    HARSH_BACKLIGHT,
    SOFT_GOLDEN,
    FLAT_FRONT,
    OVERHEAD_HARSH,
    LOW_LIGHT_AMBIENT,
    BALANCED
}

data class AiLightingCoachTip(
    val direction: LightingDirection = LightingDirection.BALANCED,
    val tipId: String = "",
    val tipEn: String = "",
    val suggestedEvNudge: Float = 0f
) {
    val hasCoachTip: Boolean get() = tipId.isNotBlank() || tipEn.isNotBlank()
}

/**
 * Real-time 3x3 Spatial Lighting Direction Coach (<3ms on 36x36 downsampled frame, v4.3.0).
 * Reads directional light gradients (side-light, harsh backlight, overhead noon glare,
 * golden warmth, or low-light ambient) and provides 1 concrete photographer move.
 */
object AiLightingCoach {

    fun evaluate(bitmap: Bitmap, isIndonesian: Boolean): AiLightingCoachTip {
        if (bitmap.isRecycled || bitmap.width < 24 || bitmap.height < 24) return AiLightingCoachTip()
        val gw = 36
        val gh = 36
        val scaled = runCatching { Bitmap.createScaledBitmap(bitmap, gw, gh, true) }.getOrNull()
            ?: return AiLightingCoachTip()
        try {
            val pixels = IntArray(gw * gh)
            scaled.getPixels(pixels, 0, gw, 0, 0, gw, gh)

            var leftL = 0f; var leftN = 0
            var rightL = 0f; var rightN = 0
            var topL = 0f; var topN = 0
            var centerL = 0f; var centerN = 0
            var totalL = 0f
            var warmthSum = 0f

            for (y in 0 until gh) {
                for (x in 0 until gw) {
                    val p = pixels[y * gw + x]
                    val r = Color.red(p) / 255f
                    val g = Color.green(p) / 255f
                    val b = Color.blue(p) / 255f
                    val lu = 0.299f * r + 0.587f * g + 0.114f * b
                    totalL += lu
                    warmthSum += (r - b)
                    if (x < gw / 3) { leftL += lu; leftN++ }
                    else if (x >= (gw * 2) / 3) { rightL += lu; rightN++ }
                    if (y < gh / 3) { topL += lu; topN++ }
                    if (x in (gw / 3) until (gw * 2) / 3 && y in (gh / 3) until (gh * 2) / 3) {
                        centerL += lu; centerN++
                    }
                }
            }
            val nAll = (gw * gh).toFloat()
            val meanL = totalL / nAll
            val meanWarm = warmthSum / nAll
            val mLeft = leftL / leftN.coerceAtLeast(1)
            val mRight = rightL / rightN.coerceAtLeast(1)
            val mTop = topL / topN.coerceAtLeast(1)
            val mCenter = centerL / centerN.coerceAtLeast(1)
            val sideDiff = mLeft - mRight

            return when {
                meanL < 0.21f -> AiLightingCoachTip(
                    direction = LightingDirection.LOW_LIGHT_AMBIENT,
                    tipId = "🌙 Cahaya redup • Fusion Malam aktif, tahan stabil",
                    tipEn = "🌙 Low light • Night Fusion armed, hold steady",
                    suggestedEvNudge = 0f
                )
                mTop > 0.72f && (mTop - mCenter) > 0.28f -> AiLightingCoachTip(
                    direction = LightingDirection.HARSH_BACKLIGHT,
                    tipId = "☀ Backlight kuat • Geser 30° atau turunkan EV utk siluet",
                    tipEn = "☀ Strong backlight • Shift 30° or lower EV for silhouette",
                    suggestedEvNudge = -0.6f
                )
                sideDiff > 0.17f -> AiLightingCoachTip(
                    direction = LightingDirection.SIDE_LEFT_DRAMATIC,
                    tipId = "✨ Side-light kiri dramatis • Dimensi cahaya bagus!",
                    tipEn = "✨ Dramatic left side-light • Great depth!",
                    suggestedEvNudge = 0f
                )
                sideDiff < -0.17f -> AiLightingCoachTip(
                    direction = LightingDirection.SIDE_RIGHT_DRAMATIC,
                    tipId = "✨ Side-light kanan dramatis • Dimensi cahaya bagus!",
                    tipEn = "✨ Dramatic right side-light • Great depth!",
                    suggestedEvNudge = 0f
                )
                meanWarm > 0.14f && meanL in 0.30f..0.74f -> AiLightingCoachTip(
                    direction = LightingDirection.SOFT_GOLDEN,
                    tipId = "🌅 Cahaya hangat keemasan • Pertahankan sudut ini",
                    tipEn = "🌅 Warm golden light • Ideal angle!",
                    suggestedEvNudge = 0f
                )
                mTop > 0.78f && mCenter > 0.65f && abs(sideDiff) < 0.06f -> AiLightingCoachTip(
                    direction = LightingDirection.OVERHEAD_HARSH,
                    tipId = "☀ Cahaya atas keras • Cari bayangan tipis atau turunkan EV",
                    tipEn = "☀ Harsh overhead light • Step into shade or lower EV",
                    suggestedEvNudge = -0.3f
                )
                else -> AiLightingCoachTip(direction = LightingDirection.BALANCED)
            }
        } finally {
            if (scaled !== bitmap) runCatching { scaled.recycle() }
        }
    }
}
