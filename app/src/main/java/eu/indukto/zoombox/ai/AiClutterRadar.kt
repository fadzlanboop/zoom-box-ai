package eu.indukto.zoombox.ai

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs

/**
 * Real-time edge clutter & pole-behind-head alert (TerasFrame v4.3.0).
 */
data class AiClutterAlert(
    val leftEdge: Boolean = false,
    val rightEdge: Boolean = false,
    val topEdge: Boolean = false,
    val bottomEdge: Boolean = false,
    val poleBehindHead: Boolean = false,
    val messageId: String = "",
    val messageEn: String = ""
) {
    val hasAlert: Boolean
        get() = leftEdge || rightEdge || topEdge || bottomEdge || poleBehindHead
}

/**
 * Fast (<6ms) on-device edge clutter & background pole radar.
 * Scans the outer 12% margins of a 64x64 preview frame for high-contrast clipped objects
 * (poles, trash bins, half-cut bystanders) and checks directly above Portrait subjects
 * for vertical pole/wire distractions touching the head.
 */
object AiClutterRadar {

    fun analyzeFrame(
        bitmap: Bitmap,
        activeBox: AiNormalizedBox?,
        sceneCategory: SceneCategory?,
        isIndonesian: Boolean
    ): AiClutterAlert {
        if (bitmap.isRecycled || bitmap.width < 32 || bitmap.height < 32) return AiClutterAlert()
        val gw = 64
        val gh = 64
        val scaled = runCatching { Bitmap.createScaledBitmap(bitmap, gw, gh, true) }.getOrNull()
            ?: return AiClutterAlert()
        try {
            val pixels = IntArray(gw * gh)
            scaled.getPixels(pixels, 0, gw, 0, 0, gw, gh)
            val luma = FloatArray(gw * gh)
            for (i in pixels.indices) {
                val p = pixels[i]
                luma[i] = (0.299f * Color.red(p) + 0.587f * Color.green(p) + 0.114f * Color.blue(p)) / 255f
            }

            val edge = FloatArray(gw * gh)
            val vertEdge = FloatArray(gw * gh)
            for (y in 1 until gh - 1) {
                for (x in 1 until gw - 1) {
                    val idx = y * gw + x
                    val gx = abs(luma[idx + 1] - luma[idx - 1])
                    val gy = abs(luma[(y + 1) * gw + x] - luma[(y - 1) * gw + x])
                    edge[idx] = (gx + gy).coerceAtMost(1f)
                    vertEdge[idx] = gx.coerceAtMost(1f)
                }
            }

            fun bandEnergy(x0: Int, y0: Int, x1: Int, y1: Int): Float {
                var sum = 0f
                var strongCnt = 0
                var cnt = 0
                for (y in y0 until y1) {
                    for (x in x0 until x1) {
                        val e = edge[y * gw + x]
                        sum += e
                        if (e > 0.24f) strongCnt++
                        cnt++
                    }
                }
                if (cnt == 0) return 0f
                return (sum / cnt) * 0.65f + (strongCnt.toFloat() / cnt) * 0.35f
            }

            // Central baseline energy so naturally busy scenes (e.g. dense forest) don't false-alarm
            val centerEnergy = bandEnergy(14, 14, 50, 50).coerceAtLeast(0.08f)
            val leftE = bandEnergy(1, 10, 8, 54)
            val rightE = bandEnergy(56, 10, 63, 54)
            val topE = bandEnergy(10, 1, 54, 8)
            val bottomE = bandEnergy(10, 56, 54, 63)

            // Trigger only when an edge has genuinely higher distracting clutter than the center
            val thresh = (centerEnergy * 1.38f).coerceIn(0.24f, 0.44f)
            val leftAlert = leftE > thresh && (activeBox == null || activeBox.left > 0.14f)
            val rightAlert = rightE > thresh && (activeBox == null || activeBox.right < 0.86f)
            val topAlert = topE > (thresh * 1.06f) && (activeBox == null || activeBox.top > 0.14f)
            val bottomAlert = bottomE > (thresh * 1.08f) && (activeBox == null || activeBox.bottom < 0.86f)

            // Pole/wire behind head check for Portraits
            var poleBehindHead = false
            if (sceneCategory == SceneCategory.PORTRAIT && activeBox != null && activeBox.top > 0.10f) {
                val hx0 = ((activeBox.centerX - activeBox.width * 0.25f) * gw).toInt().coerceIn(2, gw - 3)
                val hx1 = ((activeBox.centerX + activeBox.width * 0.25f) * gw).toInt().coerceIn(hx0 + 1, gw - 2)
                val hy0 = ((activeBox.top - 0.14f).coerceAtLeast(0.02f) * gh).toInt().coerceIn(1, gh - 3)
                val hy1 = (activeBox.top * gh).toInt().coerceIn(hy0 + 1, gh - 2)
                var vSum = 0f
                var vCnt = 0
                for (y in hy0 until hy1) {
                    for (x in hx0 until hx1) {
                        vSum += vertEdge[y * gw + x]
                        vCnt++
                    }
                }
                if (vCnt > 0 && (vSum / vCnt) > 0.23f) {
                    poleBehindHead = true
                }
            }

            val msgId = when {
                poleBehindHead -> "⚠ Tiang/garis di atas kepala — geser 1 langkah"
                leftAlert && rightAlert -> "⚠ Objek terpotong di kiri & kanan — sedikit zoom/geser"
                leftAlert -> "⚠ Pengganggu di tepi kiri — geser kamera sedikit ke kanan"
                rightAlert -> "⚠ Pengganggu di tepi kanan — geser kamera sedikit ke kiri"
                topAlert -> "⚠ Tepi atas terpotong — turunkan sedikit angle"
                bottomAlert -> "⚠ Pengganggu di tepi bawah — naikkan sedikit angle"
                else -> ""
            }
            val msgEn = when {
                poleBehindHead -> "⚠ Pole/line above head — step slightly aside"
                leftAlert && rightAlert -> "⚠ Clutter on left & right edges — tighten frame"
                leftAlert -> "⚠ Distraction on left edge — pan slightly right"
                rightAlert -> "⚠ Distraction on right edge — pan slightly left"
                topAlert -> "⚠ Clutter at top edge — tilt slightly down"
                bottomAlert -> "⚠ Clutter at bottom edge — tilt slightly up"
                else -> ""
            }
            return AiClutterAlert(
                leftEdge = leftAlert,
                rightEdge = rightAlert,
                topEdge = topAlert,
                bottomEdge = bottomAlert,
                poleBehindHead = poleBehindHead,
                messageId = msgId,
                messageEn = msgEn
            )
        } finally {
            if (scaled !== bitmap) runCatching { scaled.recycle() }
        }
    }
}
