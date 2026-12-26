package eu.indukto.zoombox.color

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * On-device Night / HDR Multi-Frame Fusion Engine (TerasFrame v5.0.2).
 *
 * Upgraded with:
 *  1. Coarse-to-fine translation alignment (compensates handheld micro-shake between frames).
 *  2. Motion / shake bailout (discards frames with large movement so hand shake never ghosts).
 *  3. Per-pixel de-ghosting weight (moving subjects or unaligned edges fall back cleanly to Frame 0).
 *  4. Full EXIF metadata preservation (aperture, shutter, ISO, focal length, make/model, orientation)
 *     so watermarks and gallery metadata stay complete.
 */
object AiNightHdrFusion {

    @Suppress("DEPRECATION")
    private val PRESERVED_EXIF_TAGS = arrayOf(
        ExifInterface.TAG_ORIENTATION,
        ExifInterface.TAG_F_NUMBER,
        ExifInterface.TAG_APERTURE_VALUE,
        ExifInterface.TAG_EXPOSURE_TIME,
        ExifInterface.TAG_SHUTTER_SPEED_VALUE,
        ExifInterface.TAG_ISO_SPEED_RATINGS,
        ExifInterface.TAG_FOCAL_LENGTH,
        ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
        ExifInterface.TAG_MAKE,
        ExifInterface.TAG_MODEL,
        ExifInterface.TAG_DATETIME,
        ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_DATETIME_DIGITIZED,
        ExifInterface.TAG_WHITE_BALANCE,
        ExifInterface.TAG_FLASH
    )

    private data class AlignmentResult(
        val dx: Int,
        val dy: Int,
        val meanSad: Float,
        val accepted: Boolean
    )

    private fun extractSmallLuma(bmp: Bitmap, smallW: Int, smallH: Int): IntArray {
        val scaled = Bitmap.createScaledBitmap(bmp, smallW, smallH, true)
        val px = IntArray(smallW * smallH)
        scaled.getPixels(px, 0, smallW, 0, 0, smallW, smallH)
        if (scaled !== bmp) scaled.recycle()
        val luma = IntArray(px.size)
        for (i in px.indices) {
            val c = px[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            luma[i] = (77 * r + 150 * g + 29 * b) shr 8
        }
        return luma
    }

    private fun estimateAlignment(
        refLuma: IntArray,
        candLuma: IntArray,
        smallW: Int,
        smallH: Int,
        fullW: Int,
        fullH: Int
    ): AlignmentResult {
        val maxShift = 14
        val marginX = maxShift + 4
        val marginY = maxShift + 4
        if (smallW <= marginX * 2 + 8 || smallH <= marginY * 2 + 8) {
            return AlignmentResult(0, 0, 0f, true)
        }

        fun evalSad(dx: Int, dy: Int): Float {
            var sum = 0L
            var count = 0
            var y = marginY
            while (y < smallH - marginY) {
                val refRow = y * smallW
                val candRow = (y + dy) * smallW
                var x = marginX
                while (x < smallW - marginX) {
                    sum += abs(refLuma[refRow + x] - candLuma[candRow + x + dx])
                    count++
                    x += 2
                }
                y += 2
            }
            return if (count > 0) sum.toFloat() / count else 255f
        }

        // Coarse search (step 2)
        var bestDx = 0
        var bestDy = 0
        var bestSad = evalSad(0, 0)
        var dy = -maxShift
        while (dy <= maxShift) {
            var dx = -maxShift
            while (dx <= maxShift) {
                val sad = evalSad(dx, dy)
                if (sad < bestSad) {
                    bestSad = sad
                    bestDx = dx
                    bestDy = dy
                }
                dx += 2
            }
            dy += 2
        }

        // Fine search (±2, step 1)
        val cDx = bestDx
        val cDy = bestDy
        for (fdy in (cDy - 2)..(cDy + 2)) {
            if (abs(fdy) > maxShift) continue
            for (fdx in (cDx - 2)..(cDx + 2)) {
                if (abs(fdx) > maxShift) continue
                val sad = evalSad(fdx, fdy)
                if (sad < bestSad) {
                    bestSad = sad
                    bestDx = fdx
                    bestDy = fdy
                }
            }
        }

        val fullDx = (bestDx * (fullW.toFloat() / smallW)).roundToInt()
        val fullDy = (bestDy * (fullH.toFloat() / smallH)).roundToInt()
        // Reject frames with severe camera shake (>5% shift) or high residual mismatch
        val accepted = abs(bestDx) <= 10 && abs(bestDy) <= 10 && bestSad <= 24f
        return AlignmentResult(fullDx, fullDy, bestSad, accepted)
    }

    fun fuseFramesAndClean(
        frames: List<File>,
        totalRamGb: Int
    ): File {
        val valid = frames.filter { it.exists() && it.length() > 0L }
        if (valid.isEmpty()) return frames.first()
        if (valid.size == 1) return valid.first()

        val maxEdge = if (totalRamGb >= 8) 3072 else 2240
        val decoded = mutableListOf<Bitmap>()
        var targetW = 0
        var targetH = 0

        val savedExifValues = LinkedHashMap<String, String>()
        runCatching {
            val srcExif = ExifInterface(valid.first().absolutePath)
            for (tag in PRESERVED_EXIF_TAGS) {
                val v = srcExif.getAttribute(tag)
                if (!v.isNullOrEmpty()) {
                    savedExifValues[tag] = v
                }
            }
        }

        try {
            for (f in valid) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(f.absolutePath, bounds)
                val maxSide = max(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
                var sample = 1
                while (maxSide / sample > maxEdge) sample *= 2
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val bmp = runCatching { BitmapFactory.decodeFile(f.absolutePath, opts) }.getOrNull() ?: continue
                if (targetW == 0) {
                    targetW = bmp.width
                    targetH = bmp.height
                    decoded.add(bmp)
                } else if (bmp.width == targetW && bmp.height == targetH) {
                    decoded.add(bmp)
                } else {
                    val resized = runCatching { Bitmap.createScaledBitmap(bmp, targetW, targetH, true) }.getOrNull()
                    bmp.recycle()
                    if (resized != null) decoded.add(resized)
                }
            }

            if (decoded.size < 2 || targetW < 32 || targetH < 32) {
                for (i in 1 until valid.size) runCatching { valid[i].delete() }
                return valid.first()
            }

            // Align secondary frames against decoded[0] and drop frames with severe shake
            val smallW = 192
            val smallH = (smallW * targetH / targetW).coerceIn(96, 256)
            val refLuma = extractSmallLuma(decoded[0], smallW, smallH)

            val alignedBitmaps = mutableListOf(decoded[0])
            val shiftDx = mutableListOf(0)
            val shiftDy = mutableListOf(0)

            for (k in 1 until decoded.size) {
                val candLuma = extractSmallLuma(decoded[k], smallW, smallH)
                val align = estimateAlignment(refLuma, candLuma, smallW, smallH, targetW, targetH)
                if (align.accepted) {
                    alignedBitmaps.add(decoded[k])
                    shiftDx.add(align.dx)
                    shiftDy.add(align.dy)
                }
            }

            // If hand moved too much across all extra frames, keep Frame 0 untouched (zero ghosting!)
            if (alignedBitmaps.size < 2) {
                for (i in 1 until valid.size) runCatching { valid[i].delete() }
                return valid.first()
            }

            val nFrames = alignedBitmaps.size
            val outBmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
            val rowBufs = Array(nFrames) { IntArray(targetW) }
            val outRow = IntArray(targetW)

            // Mertens well-exposedness lookup table for luma 0..255 (sigma = 0.28)
            val weightLut = FloatArray(256) { i ->
                val v = i / 255f
                val d = v - 0.5f
                exp(-(d * d) / (2f * 0.28f * 0.28f)) + 0.02f
            }

            // Row-by-row aligned + de-ghosted streaming fusion
            for (y in 0 until targetH) {
                alignedBitmaps[0].getPixels(rowBufs[0], 0, targetW, 0, y, targetW, 1)
                val rowValid = BooleanArray(nFrames)
                rowValid[0] = true
                for (k in 1 until nFrames) {
                    val sy = y + shiftDy[k]
                    if (sy in 0 until targetH) {
                        alignedBitmaps[k].getPixels(rowBufs[k], 0, targetW, 0, sy, targetW, 1)
                        rowValid[k] = true
                    }
                }

                for (x in 0 until targetW) {
                    val px0 = rowBufs[0][x]
                    val r0 = (px0 shr 16) and 0xFF
                    val g0 = (px0 shr 8) and 0xFF
                    val b0 = px0 and 0xFF
                    val luma0 = ((77 * r0 + 150 * g0 + 29 * b0) shr 8).coerceIn(0, 255)
                    val w0 = weightLut[luma0]

                    var sumR = r0 * w0
                    var sumG = g0 * w0
                    var sumB = b0 * w0
                    var sumW = w0

                    for (k in 1 until nFrames) {
                        if (!rowValid[k]) continue
                        val sx = x + shiftDx[k]
                        if (sx !in 0 until targetW) continue
                        val px = rowBufs[k][sx]
                        val r = (px shr 16) and 0xFF
                        val g = (px shr 8) and 0xFF
                        val b = px and 0xFF

                        // Per-pixel de-ghosting: suppress moving subjects or rotational edge mismatch
                        val maxDiff = max(abs(r - r0), max(abs(g - g0), abs(b - b0)))
                        if (maxDiff >= 42) continue
                        val ghostGate = if (maxDiff <= 14) 1f else (42 - maxDiff) / 28f

                        val lumaIdx = ((77 * r + 150 * g + 29 * b) shr 8).coerceIn(0, 255)
                        val w = weightLut[lumaIdx] * ghostGate
                        sumR += r * w
                        sumG += g * w
                        sumB += b * w
                        sumW += w
                    }

                    val invW = 1f / sumW.coerceAtLeast(1e-4f)
                    val rF = (sumR * invW).toInt().coerceIn(0, 255)
                    val gF = (sumG * invW).toInt().coerceIn(0, 255)
                    val bF = (sumB * invW).toInt().coerceIn(0, 255)
                    outRow[x] = (0xFF shl 24) or (rF shl 16) or (gF shl 8) or bF
                }
                outBmp.setPixels(outRow, 0, targetW, 0, y, targetW, 1)
            }

            val firstFile = valid.first()
            val fusedFile = File(firstFile.parentFile, "FUSED_${firstFile.name}")
            FileOutputStream(fusedFile).use { fos ->
                outBmp.compress(Bitmap.CompressFormat.JPEG, 94, fos)
            }
            outBmp.recycle()

            // Restore full original EXIF metadata on fused output
            runCatching {
                val dstExif = ExifInterface(fusedFile.absolutePath)
                for ((tag, value) in savedExifValues) {
                    dstExif.setAttribute(tag, value)
                }
                dstExif.saveAttributes()
            }

            // Clean up temporary burst frames
            for (f in valid) runCatching { f.delete() }
            return fusedFile
        } catch (_: Throwable) {
            for (i in 1 until valid.size) runCatching { valid[i].delete() }
            return valid.first()
        } finally {
            for (b in decoded) runCatching { if (!b.isRecycled) b.recycle() }
        }
    }
}
