package eu.indukto.zoombox.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import kotlin.math.abs

/**
 * On-device AI Best-Shot Sharpness Selector (v4.2.0).
 * Evaluates rapid burst captures using real Laplacian focus-variance sharpness
 * on the central subject region (<15ms per frame), keeps the sharpest frame,
 * and deletes the blurry candidate immediately so storage stays clean.
 */
object AiBestShotSelector {

    fun scoreFileSharpness(file: File): Double {
        if (!file.exists() || file.length() <= 0L) return -1.0
        val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
        val bmp = runCatching { BitmapFactory.decodeFile(file.absolutePath, opts) }.getOrNull()
            ?: return -1.0
        return try {
            computeLaplacianVariance(bmp)
        } finally {
            bmp.recycle()
        }
    }

    private fun computeLaplacianVariance(bmp: Bitmap): Double {
        val w = bmp.width
        val h = bmp.height
        if (w < 8 || h < 8) return 0.0
        val x0 = (w * 0.20f).toInt().coerceAtLeast(1)
        val x1 = (w * 0.80f).toInt().coerceAtMost(w - 2)
        val y0 = (h * 0.20f).toInt().coerceAtLeast(1)
        val y1 = (h * 0.80f).toInt().coerceAtMost(h - 2)
        val step = ((x1 - x0) / 90).coerceAtLeast(1)

        fun luma(x: Int, y: Int): Double {
            val px = bmp.getPixel(x, y)
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            return 0.299 * r + 0.587 * g + 0.114 * b
        }

        var sum = 0.0
        var sumSq = 0.0
        var count = 0
        var y = y0
        while (y <= y1) {
            var x = x0
            while (x <= x1) {
                val c = luma(x, y)
                val lap = abs(4.0 * c - luma(x - 1, y) - luma(x + 1, y) - luma(x, y - 1) - luma(x, y + 1))
                sum += lap
                sumSq += lap * lap
                count++
                x += step
            }
            y += step
        }
        if (count <= 1) return 0.0
        val mean = sum / count
        return (sumSq / count) - (mean * mean)
    }

    fun pickSharpestAndClean(candidates: List<File>): File {
        if (candidates.size <= 1) return candidates.first()
        var bestFile = candidates.first()
        var bestScore = scoreFileSharpness(bestFile)
        for (i in 1 until candidates.size) {
            val f = candidates[i]
            val sc = scoreFileSharpness(f)
            if (sc > bestScore) {
                runCatching { bestFile.delete() }
                bestFile = f
                bestScore = sc
            } else {
                runCatching { f.delete() }
            }
        }
        return bestFile
    }
}
