package eu.indukto.zoombox.color

import android.graphics.Bitmap
import android.graphics.Color
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * AI Color-DNA to Live 3D LUT (.cube) Generator (TerasFrame v4.3.0).
 * Analyzes any user-picked reference photo (shadows/midtones/highlights RGB tint,
 * contrast S-curve, black-point lift, and saturation signature) and synthesizes
 * a standard 17x17x17 Adobe .cube 3D LUT ready for real-time OpenGL ES 3.0 rendering.
 */
object AiColorDnaLutGenerator {

    fun generateCubeLutFromBitmap(
        source: Bitmap,
        title: String = "TerasFrame DNA"
    ): String {
        val gw = 48
        val gh = 48
        val scaled = runCatching { Bitmap.createScaledBitmap(source, gw, gh, true) }.getOrNull() ?: source
        var shR = 0f; var shG = 0f; var shB = 0f; var shN = 0
        var mdR = 0f; var mdG = 0f; var mdB = 0f; var mdN = 0
        var hiR = 0f; var hiG = 0f; var hiB = 0f; var hiN = 0
        var satSum = 0f
        var lumaSum = 0f
        var lumaSqSum = 0f
        var minLuma = 1f
        var cnt = 0
        try {
            val pixels = IntArray(scaled.width * scaled.height)
            scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
            for (p in pixels) {
                val r = Color.red(p) / 255f
                val g = Color.green(p) / 255f
                val b = Color.blue(p) / 255f
                val lu = 0.299f * r + 0.587f * g + 0.114f * b
                val mx = max(r, max(g, b))
                val mn = min(r, min(g, b))
                val s = if (mx > 0.02f) (mx - mn) / mx else 0f
                satSum += s
                lumaSum += lu
                lumaSqSum += lu * lu
                if (lu < minLuma) minLuma = lu
                when {
                    lu < 0.32f -> { shR += (r - lu); shG += (g - lu); shB += (b - lu); shN++ }
                    lu > 0.68f -> { hiR += (r - lu); hiG += (g - lu); hiB += (b - lu); hiN++ }
                    else -> { mdR += (r - lu); mdG += (g - lu); mdB += (b - lu); mdN++ }
                }
                cnt++
            }
        } finally {
            if (scaled !== source) runCatching { scaled.recycle() }
        }

        val n = cnt.coerceAtLeast(1).toFloat()
        val meanL = lumaSum / n
        val stdL = kotlin.math.sqrt((lumaSqSum / n - meanL * meanL).coerceAtLeast(0f))
        val meanSat = satSum / n

        // Normalized zone RGB tint shifts (clamped so skin tones stay natural and never clip)
        val sGain = 0.62f
        val dShR = if (shN > 8) (shR / shN * sGain).coerceIn(-0.08f, 0.08f) else 0f
        val dShG = if (shN > 8) (shG / shN * sGain).coerceIn(-0.08f, 0.08f) else 0f
        val dShB = if (shN > 8) (shB / shN * sGain).coerceIn(-0.08f, 0.08f) else 0f

        val mGain = 0.55f
        val dMdR = if (mdN > 8) (mdR / mdN * mGain).coerceIn(-0.07f, 0.07f) else 0f
        val dMdG = if (mdN > 8) (mdG / mdN * mGain).coerceIn(-0.07f, 0.07f) else 0f
        val dMdB = if (mdN > 8) (mdB / mdN * mGain).coerceIn(-0.07f, 0.07f) else 0f

        val hGain = 0.58f
        val dHiR = if (hiN > 8) (hiR / hiN * hGain).coerceIn(-0.08f, 0.08f) else 0f
        val dHiG = if (hiN > 8) (hiG / hiN * hGain).coerceIn(-0.08f, 0.08f) else 0f
        val dHiB = if (hiN > 8) (hiB / hiN * hGain).coerceIn(-0.08f, 0.08f) else 0f

        val contrastFactor = (0.90f + stdL * 0.95f).coerceIn(0.88f, 1.24f)
        val satFactor = (0.72f + meanSat * 0.92f).coerceIn(0.68f, 1.28f)
        val fadeLift = if (minLuma > 0.06f) (minLuma * 0.45f).coerceAtMost(0.055f) else 0f
        val gammaPow = (1.0f + (0.48f - meanL) * 0.35f).coerceIn(0.86f, 1.16f)

        val size = 17
        val safeTitle = title.replace("\"", "").trim().ifBlank { "TerasFrame DNA" }
        val sb = StringBuilder(size * size * size * 24 + 128)
        sb.append("TITLE \"").append(safeTitle).append("\"\n")
        sb.append("LUT_3D_SIZE ").append(size).append('\n')
        sb.append("DOMAIN_MIN 0.0 0.0 0.0\n")
        sb.append("DOMAIN_MAX 1.0 1.0 1.0\n")

        // Adobe / CubeLutParser standard order: R varies fastest (inner), then G, then B (outer)
        val denom = (size - 1).toFloat()
        for (bi in 0 until size) {
            val b0 = bi / denom
            for (gi in 0 until size) {
                val g0 = gi / denom
                for (ri in 0 until size) {
                    val r0 = ri / denom

                    // 1. Gentle tonal gamma + contrast around 0.5 + optional matte black lift
                    var r = (((r0.pow(gammaPow) - 0.5f) * contrastFactor) + 0.5f) * (1f - fadeLift) + fadeLift
                    var g = (((g0.pow(gammaPow) - 0.5f) * contrastFactor) + 0.5f) * (1f - fadeLift) + fadeLift
                    var b = (((b0.pow(gammaPow) - 0.5f) * contrastFactor) + 0.5f) * (1f - fadeLift) + fadeLift

                    // 2. Saturation DNA scaling around luma
                    val lu = (0.299f * r + 0.587f * g + 0.114f * b).coerceIn(0f, 1f)
                    r = lu + (r - lu) * satFactor
                    g = lu + (g - lu) * satFactor
                    b = lu + (b - lu) * satFactor

                    // 3. Smooth 3-zone (Shadow / Midtone / Highlight) split-tone transfer
                    val wSh = ((0.44f - lu) / 0.44f).coerceIn(0f, 1f)
                    val wHi = ((lu - 0.56f) / 0.44f).coerceIn(0f, 1f)
                    val wMd = (1f - wSh - wHi).coerceIn(0f, 1f)

                    val rOut = (r + dShR * wSh + dMdR * wMd + dHiR * wHi).coerceIn(0f, 1f)
                    val gOut = (g + dShG * wSh + dMdG * wMd + dHiG * wHi).coerceIn(0f, 1f)
                    val bOut = (b + dShB * wSh + dMdB * wMd + dHiB * wHi).coerceIn(0f, 1f)

                    sb.append(String.format(Locale.US, "%.5f %.5f %.5f\n", rOut, gOut, bOut))
                }
            }
        }
        return sb.toString()
    }
}
